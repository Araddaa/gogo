# Runs inside a Colab GPU runtime (sent by ai/colab/colab-mascot.sh through `colab exec -f`).
# Starts the same Gamgam stack as run.bat on a PC, but on the GPU, and opens only the chat server to the internet:
#   8084 llama.cpp  recommendation/chat model (Qwen3-1.7B Q8_0 + LoRA)   <- Drive bundle (ai/models-download.json)
#   8086 llama.cpp  4B second opinion (Qwen3-4B Q4_K_M)                  <- Drive (driveFileId) or Hugging Face
#   8083 server.py  Gamgam chat API, the only port behind the cloudflared tunnel
# Safe to run again: finished downloads are reused and healthy servers are left running.
import hashlib, json, os, re, secrets, shutil, subprocess, sys, tarfile, time, urllib.request, zipfile
from pathlib import Path

ROOT = Path('/content/gamgam')
AI = ROOT / 'ai'
CODE = Path('/content/gamgam-code.tgz')            # uploaded by colab-mascot.sh
RUNS = ROOT / 'runs'
LLAMA_VERSION = 'b11146'                            # same runtime as models/mascot-recommendation-active.json
LLAMA_URL = f'https://github.com/ggml-org/llama.cpp/releases/download/{LLAMA_VERSION}/llama-{LLAMA_VERSION}-bin-ubuntu-cuda-12.8-x64.tar.gz'
CUDART_URL = f'https://github.com/ggml-org/llama.cpp/releases/download/{LLAMA_VERSION}/cudart-llama-{LLAMA_VERSION}-bin-ubuntu-cuda-12.8-x64.tar.gz'
CLOUDFLARED_URL = 'https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64'


def log(message):
    print(f'[gamgam-colab] {message}', flush=True)


def sha256(path):
    digest = hashlib.sha256()
    with open(path, 'rb') as file:
        for block in iter(lambda: file.read(1 << 22), b''):
            digest.update(block)
    return digest.hexdigest()


def download(url, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    part = target.with_suffix(target.suffix + '.part')
    subprocess.run(['curl', '-L', '--fail', '--retry', '3', '--connect-timeout', '20', '-sS', '-o', str(part), url], check=True)
    part.replace(target)


def drive(file_id, target, size, digest):
    """Large Drive files answer first with a warning page; repeat with its uuid, as ai/fetch-models.ps1 does."""
    if target.exists() and target.stat().st_size == size and sha256(target) == digest:
        return
    base = f'https://drive.usercontent.google.com/download?id={file_id}&export=download&confirm=t'
    download(base, target)
    if target.stat().st_size < 1 << 20:
        uuid = re.search(r'name="uuid"\s+value="([^"]+)"', target.read_text(errors='ignore'))
        if not uuid:
            raise SystemExit(f'Drive did not return {target.name}. Is it shared as "anyone with the link"?')
        download(f'{base}&uuid={uuid.group(1)}', target)
    if target.stat().st_size != size or sha256(target) != digest:
        target.unlink()
        raise SystemExit(f'{target.name} does not match its size/SHA-256 in the repository.')


def unpack_code():
    if not CODE.exists():
        raise SystemExit(f'{CODE} is missing. Run ai/colab/colab-mascot.sh start from the PC.')
    shutil.rmtree(AI / 'mascot', ignore_errors=True)
    with tarfile.open(CODE) as archive:
        for member in archive.getmembers():
            if member.name.startswith('/') or '..' in Path(member.name).parts:
                raise SystemExit(f'Unsafe path in code archive: {member.name}')
        archive.extractall(ROOT, filter='data')


def install_bundle():
    manifest = json.loads((AI / 'models-download.json').read_text(encoding='utf-8'))
    marker = AI / 'models/.bundle-sha256'
    if marker.exists() and marker.read_text().strip() == manifest['sha256']:
        return
    log(f"Downloading {manifest['bundle']} ({manifest['size'] / 2**30:.2f} GB) from Drive")
    zip_path = RUNS / manifest['bundle']
    drive(manifest['driveFileId'], zip_path, manifest['size'], manifest['sha256'])
    with zipfile.ZipFile(zip_path) as archive:
        for name in archive.namelist():
            destination = (AI / name).resolve()
            if not str(destination).startswith(str(AI.resolve()) + os.sep):
                raise SystemExit(f'Unsafe path in bundle: {name}')
        archive.extractall(AI)
    marker.write_text(manifest['sha256'])
    zip_path.unlink()


def install_escalation():
    config = json.loads((AI / 'escalation-model.json').read_text(encoding='utf-8'))
    target = AI / config['model']
    # Already verified in this session: skip hashing 2.5 GB again on every start.
    marker = target.with_suffix('.verified')
    if target.exists() and marker.exists() and marker.read_text().strip() == config['sha256'] and target.stat().st_size == int(config['size']):
        return config
    if target.exists() and target.stat().st_size == int(config['size']) and sha256(target) == config['sha256']:
        pass
    elif config.get('driveFileId'):
        log('Downloading the 4B model from Drive')
        drive(config['driveFileId'], target, int(config['size']), config['sha256'])
    else:
        log('Downloading the 4B model from Hugging Face (no driveFileId in escalation-model.json)')
        download(config['source'], target)
        if target.stat().st_size != int(config['size']) or sha256(target) != config['sha256']:
            target.unlink()
            raise SystemExit('The 4B model does not match escalation-model.json.')
    marker.write_text(config['sha256'])
    return config


def cuda_env(binary):
    """llama.cpp loads its CUDA backend at run time: libcudart/libcublas must be on LD_LIBRARY_PATH or it silently
    runs on the CPU (2026-10-13: 3 tokens/s and every chat timed out)."""
    dirs = [str(binary.parent)] + sorted({str(p.parent) for pattern in ('libcudart.so*', 'libcublas*.so*') for p in ROOT.glob('llama/**/' + pattern)})
    return dict(os.environ, LD_LIBRARY_PATH=':'.join(dirs + [os.environ.get('LD_LIBRARY_PATH', '')]))


def sees_gpu(binary, env):
    listing = subprocess.run([str(binary), '--list-devices'], env=env, capture_output=True, text=True)
    return 'CUDA' in listing.stdout + listing.stderr


def llama_server():
    """The llama.cpp binary and its environment, plus whether the CUDA libraries were just installed."""
    binary = next(ROOT.glob('llama/**/llama-server'), None)
    if binary is None:
        log(f'Downloading llama.cpp {LLAMA_VERSION} (CUDA 12.8)')
        archive = RUNS / 'llama.tar.gz'
        download(LLAMA_URL, archive)
        with tarfile.open(archive) as tar:
            tar.extractall(ROOT / 'llama', filter='data')
        binary = next(ROOT.glob('llama/**/llama-server'))
        binary.chmod(0o755)
    env = cuda_env(binary)
    installed = False
    if not sees_gpu(binary, env):
        log('llama.cpp does not see the GPU; downloading the CUDA runtime libraries')
        archive = RUNS / 'cudart.tar.gz'
        download(CUDART_URL, archive)
        with tarfile.open(archive) as tar:
            tar.extractall(ROOT / 'llama', filter='data')
        env, installed = cuda_env(binary), True
        if not sees_gpu(binary, env):
            raise SystemExit('llama.cpp still sees no CUDA GPU; refusing to run the models on the slow Colab CPU.')
    log('llama.cpp GPU: ' + next((line.strip() for line in subprocess.run([str(binary), '--list-devices'], env=env, capture_output=True, text=True).stdout.splitlines() if 'CUDA' in line), 'CUDA'))
    return binary, env, installed


def healthy(url):
    try:
        with urllib.request.urlopen(url, timeout=3) as response:
            return response.status == 200
    except Exception:
        return False


def start(name, command, env, health, wait=180):
    if healthy(health):
        log(f'{name} already running')
        return
    out = open(RUNS / f'{name}.log', 'ab')
    process = subprocess.Popen(command, env=env, stdout=out, stderr=subprocess.STDOUT, start_new_session=True)
    for _ in range(wait):
        if process.poll() is not None:
            raise SystemExit(f'{name} exited during startup. Check {RUNS / (name + ".log")}')
        if healthy(health):
            log(f'{name} ready')
            return
        time.sleep(1)
    raise SystemExit(f'{name} did not become ready in {wait}s.')


def warm_up(port, alias):
    """The first completion reads the whole GGUF from disk (over 45 s for the 4B, 2026-10-13), longer than the site's
    request budget; while it runs, every other question is turned away as busy. Pay that cost here, before the
    endpoint is handed to the site."""
    body = {'model': alias, 'messages': [{'role': 'user', 'content': '안녕'}], 'max_tokens': 4, 'chat_template_kwargs': {'enable_thinking': False}}
    request = urllib.request.Request(f'http://127.0.0.1:{port}/v1/chat/completions', data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    started = time.time()
    with urllib.request.urlopen(request, timeout=600) as response:
        response.read()
    log(f'{alias} warmed up in {time.time() - started:.1f}s')


def tunnel():
    url_file = RUNS / 'tunnel-url.txt'
    if url_file.exists():
        url = url_file.read_text().strip()
        if healthy(url + '/health'):
            return url
    binary = ROOT / 'cloudflared'
    if not binary.exists():
        download(CLOUDFLARED_URL, binary)
        binary.chmod(0o755)
    subprocess.run(['pkill', '-f', 'cloudflared tunnel'], check=False)
    log_path = RUNS / 'cloudflared.log'
    log_path.write_text('')
    subprocess.Popen([str(binary), 'tunnel', '--no-autoupdate', '--url', 'http://127.0.0.1:8083'],
                     stdout=open(log_path, 'ab'), stderr=subprocess.STDOUT, start_new_session=True)
    for _ in range(60):
        found = re.search(r'https://[a-z0-9-]+\.trycloudflare\.com', log_path.read_text(errors='ignore'))
        if found and healthy(found.group(0) + '/health'):
            url_file.write_text(found.group(0))
            return found.group(0)
        time.sleep(2)
    raise SystemExit(f'The cloudflared tunnel did not come up. Check {log_path}')


def main():
    RUNS.mkdir(parents=True, exist_ok=True)
    gpu = subprocess.run(['nvidia-smi', '--query-gpu=name,memory.total', '--format=csv,noheader'], capture_output=True, text=True)
    if gpu.returncode != 0:
        raise SystemExit('No GPU in this runtime. Create the session with: colab new -s gamgam --gpu T4')
    log(f'GPU: {gpu.stdout.strip()}')
    unpack_code()
    install_bundle()
    escalation = install_escalation()
    binary, env, cuda_installed = llama_server()
    if cuda_installed:
        # Servers started before the CUDA libraries were present are running on the CPU: start them again on the GPU.
        subprocess.run(['pkill', '-f', 'llama-server'], check=False)
        time.sleep(2)

    profile = json.loads((AI / 'models/mascot-recommendation-active.json').read_text(encoding='utf-8'))
    loras = ['--lora', str(AI / profile['adapter'])]
    if profile.get('chatAdapter'):
        loras += ['--lora', str(AI / profile['chatAdapter'])]
    common = ['--host', '127.0.0.1', '-ngl', '99', '-np', '1', '--ctx-size', '4096', '--jinja', '--reasoning', 'off', '--no-webui', '--log-disable']
    start('recommendation-8084', [str(binary), '-m', str(AI / profile['model']), *loras, '--port', '8084', '--alias', 'gamgam-recommendation', *common],
          env, 'http://127.0.0.1:8084/health')
    start('escalation-8086', [str(binary), '-m', str(AI / escalation['model']), '--port', '8086', '--alias', escalation['alias'], *common],
          env, 'http://127.0.0.1:8086/health')
    warm_up(8084, 'gamgam-recommendation')
    warm_up(8086, escalation['alias'])

    import transformers
    if tuple(int(part) for part in transformers.__version__.split('.')[:2]) < (4, 51):
        subprocess.run([sys.executable, '-m', 'pip', 'install', '-q', 'transformers==4.57.6'], check=True)
    chat = json.loads((AI / 'models/mascot-active.json').read_text(encoding='utf-8'))
    # The tunnel is public: the chat API only answers requests carrying this key (kept for the whole Colab session).
    key_file = RUNS / 'api-key.txt'
    if not key_file.exists():
        key_file.write_text(secrets.token_urlsafe(32))
    key = key_file.read_text().strip()
    # Always restart 8083 so freshly uploaded code and the key take effect; the llama.cpp servers keep running.
    subprocess.run(['pkill', '-f', 'mascot/server.py'], check=False)
    time.sleep(1)
    start('mascot-8083', [sys.executable, '-u', str(AI / 'mascot/server.py'), '--model', str(AI / chat['baseModel']),
                          '--adapter', str(AI / chat['adapter']), '--port', '8083', '--threads', '2'],
          dict(os.environ, GAMGAM_API_KEY=key), 'http://127.0.0.1:8083/health', wait=300)

    url = tunnel()
    with urllib.request.urlopen(url + '/health', timeout=10) as response:
        health = json.loads(response.read())
    log(f"health: chatBackend={health.get('chatBackend')} modelVersion={health.get('modelVersion')} escalation={health.get('escalationModelVersion')}")
    print(f'GAMGAM_ENDPOINT={url}/v1/mascot/chat', flush=True)
    print(f'GAMGAM_KEY={key}', flush=True)


main()
