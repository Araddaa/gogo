# run.bat helper: installs whatever the server needs and is missing, then returns.
# - JDK 17+ and Maven: uses the installed ones; otherwise downloads portable copies into .tools\
#   and writes .tools\env.cmd (JAVA_HOME / MAVEN_HOME) for run.bat to load.
# - .env: copies .env.example when no database configuration exists.
# - Gamgam SLM (only when GOGO_MASCOT_SLM_ENABLED=true): Python venv, packages, Qwen3-1.7B,
#   llama.cpp runtime and GGUF conversion. The trained LoRA adapter cannot be downloaded;
#   copy ai\models\mascot-v4\adapter from a PC that has it.
# Every download is pinned to a version and SHA-256/512. Exit 1 only when JDK, Maven or .env
# could not be prepared; SLM problems are warnings because the site works without the SLM.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$tools = Join-Path $root '.tools'
$envCmd = Join-Path $tools 'env.cmd'

$jdkVersion = '17.0.20.1+1'
$jdkUrl = 'https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.20.1%2B1/OpenJDK17U-jdk_x64_windows_hotspot_17.0.20.1_1.zip'
$jdkSha256 = 'e53a79c3c3d86865bd7e787903884331068e71321714ffd44f145785affc7cb0'
$mavenVersion = '3.9.16'
$mavenUrl = "https://archive.apache.org/dist/maven/maven-3/$mavenVersion/binaries/apache-maven-$mavenVersion-bin.zip"
$mavenSha512 = 'ed41650d42485cfc243fad22158caf9cbb5dc408ce7a09ddb94dd42a019de929ca43065bfa450612cf12bf78b5cafa3884b96c090de326ff590448c933454af3'
$pythonVersion = '3.12.10'
$pythonUrl = "https://www.nuget.org/api/v2/package/python/$pythonVersion"
$pythonSha256 = '0eb85c2dfccccf1b17352de4c397f69194035b7d37149eacc16f1147d93de3b8'
$llamaTag = 'b11146'
$llamaRuntimeUrl = "https://github.com/ggml-org/llama.cpp/releases/download/$llamaTag/llama-$llamaTag-bin-win-cpu-x64.zip"
$llamaRuntimeSha256 = '14cf1303ca9ac3abd94816850532f9f9a69ac66fbaca3776fc6f9061c2fac1d1'
$llamaSourceUrl = "https://github.com/ggml-org/llama.cpp/archive/refs/tags/$llamaTag.zip"
$llamaSourceSha256 = 'af6dbf88b41d83912bc612069f9da4560b4d225fc6939c75ffa28134c7ffe64c'
$baseRepo = 'Qwen/Qwen3-1.7B'
$baseRevision = '70d244cc86ccca08cf5af4e1e306ecf908b1ad5e'

function Write-Step([string]$message) { Write-Host "[setup] $message" -ForegroundColor Cyan }

function Get-Download([string]$url, [string]$destination, [string]$algorithm, [string]$expected) {
    if (Test-Path -LiteralPath $destination) { return }
    New-Item -ItemType Directory -Path (Split-Path $destination) -Force | Out-Null
    $partial = "$destination.partial"
    Write-Step "Downloading $url"
    Invoke-WebRequest -Uri $url -OutFile $partial -UseBasicParsing
    $actual = (Get-FileHash -LiteralPath $partial -Algorithm $algorithm).Hash
    if ($actual -ne $expected) {
        Remove-Item -LiteralPath $partial -Force
        throw "Checksum mismatch for $url (expected $expected, got $actual)."
    }
    Move-Item -LiteralPath $partial -Destination $destination
}

function Expand-Zip([string]$zip, [string]$destination) {
    $partial = "$destination.partial"
    if (Test-Path -LiteralPath $partial) { Remove-Item -LiteralPath $partial -Recurse -Force }
    [IO.Compression.ZipFile]::ExtractToDirectory($zip, $partial)
    Move-Item -LiteralPath $partial -Destination $destination
}

function Get-JavacMajor([string]$javac) {
    try {
        $output = (& $javac -version 2>&1 | Out-String).Trim()
        if ($output -match 'javac\s+(\d+)') { return [int]$Matches[1] }
    } catch { }
    return 0
}

function Get-EnvFlag([string]$name, [string]$envFile) {
    $value = [Environment]::GetEnvironmentVariable($name)
    if ($value) { return $value -eq 'true' }
    if (!(Test-Path -LiteralPath $envFile)) { return $false }
    return [bool](Select-String -LiteralPath $envFile -Pattern "^\s*$name\s*=\s*[`"']?true[`"']?\s*$" -Quiet)
}

# ---------- JDK / Maven / .env ----------
$envLines = @()
try {
    $javaOk = $false
    # run.bat trusts JAVA_HOME when it is set, so an invalid JAVA_HOME is replaced by the portable JDK.
    if ($env:JAVA_HOME) {
        $javac = Join-Path $env:JAVA_HOME 'bin\javac.exe'
        $javaOk = (Test-Path -LiteralPath $javac) -and (Get-JavacMajor $javac) -ge 17
    } elseif (Get-Command javac.exe -ErrorAction SilentlyContinue) {
        $javaOk = (Get-JavacMajor 'javac.exe') -ge 17
    }
    if (!$javaOk) {
        $jdkHome = Join-Path $tools "jdk-$jdkVersion"
        if (!(Test-Path -LiteralPath (Join-Path $jdkHome 'bin\javac.exe'))) {
            Write-Step "JDK 17+ not found. Installing portable Temurin JDK $jdkVersion into .tools (about 190 MB)."
            $jdkZip = Join-Path $tools 'downloads\temurin-jdk.zip'
            Get-Download $jdkUrl $jdkZip 'SHA256' $jdkSha256
            $jdkExtract = Join-Path $tools 'jdk-extract'
            if (Test-Path -LiteralPath $jdkExtract) { Remove-Item -LiteralPath $jdkExtract -Recurse -Force }
            Expand-Zip $jdkZip $jdkExtract
            Move-Item -LiteralPath (Get-ChildItem -LiteralPath $jdkExtract -Directory | Select-Object -First 1).FullName -Destination $jdkHome
            Remove-Item -LiteralPath $jdkExtract -Recurse -Force
            Remove-Item -LiteralPath $jdkZip -Force
        }
        $envLines += "set `"JAVA_HOME=$jdkHome`""
    }

    $mavenFound = ($env:MAVEN_HOME -and (Test-Path -LiteralPath (Join-Path $env:MAVEN_HOME 'bin\mvn.cmd'))) -or
        ($env:M2_HOME -and (Test-Path -LiteralPath (Join-Path $env:M2_HOME 'bin\mvn.cmd'))) -or
        [bool](Get-Command mvn.cmd -ErrorAction SilentlyContinue) -or
        [bool](Get-ChildItem -Path (Join-Path $env:ProgramFiles 'JetBrains\IntelliJ IDEA *\plugins\maven-plugin\lib\maven3\bin\mvn.cmd') -ErrorAction SilentlyContinue)
    if (!$mavenFound) {
        $mavenHome = Join-Path $tools "apache-maven-$mavenVersion"
        if (!(Test-Path -LiteralPath (Join-Path $mavenHome 'bin\mvn.cmd'))) {
            Write-Step "Maven not found. Installing portable Maven $mavenVersion into .tools (about 10 MB)."
            $mavenZip = Join-Path $tools 'downloads\maven.zip'
            Get-Download $mavenUrl $mavenZip 'SHA512' $mavenSha512
            $mavenExtract = Join-Path $tools 'maven-extract'
            if (Test-Path -LiteralPath $mavenExtract) { Remove-Item -LiteralPath $mavenExtract -Recurse -Force }
            Expand-Zip $mavenZip $mavenExtract
            Move-Item -LiteralPath (Join-Path $mavenExtract "apache-maven-$mavenVersion") -Destination $mavenHome
            Remove-Item -LiteralPath $mavenExtract -Recurse -Force
            Remove-Item -LiteralPath $mavenZip -Force
        }
        $envLines += "set `"MAVEN_HOME=$mavenHome`""
    }

    if ($envLines.Count) {
        New-Item -ItemType Directory -Path $tools -Force | Out-Null
        Set-Content -LiteralPath $envCmd -Value (@('@echo off') + $envLines) -Encoding ASCII
    } elseif (Test-Path -LiteralPath $envCmd) {
        Remove-Item -LiteralPath $envCmd -Force
    }

    $envFile = Join-Path $root '.env'
    if (!$env:GOGO_DB_URL -and !$env:GOGO_ENV_FILE -and !(Test-Path -LiteralPath $envFile)) {
        Copy-Item -LiteralPath (Join-Path $root '.env.example') -Destination $envFile
        Write-Step 'Created .env from .env.example. Edit it if you use a different database.'
    }
} catch {
    Write-Host "[ERROR] Environment setup failed: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}

# ---------- Gamgam SLM (optional) ----------
$envFile = if ($env:GOGO_ENV_FILE) { $env:GOGO_ENV_FILE } else { Join-Path $root '.env' }
if (!(Get-EnvFlag 'GOGO_MASCOT_SLM_ENABLED' $envFile)) { exit 0 }

$ai = Join-Path $root 'ai'
try {
    # Python 3.12 virtual environment
    $venvPython = Join-Path $ai '.venv\Scripts\python.exe'
    $venvOk = $false
    if (Test-Path -LiteralPath $venvPython) {
        try { $venvOk = (& $venvPython -c 'import sys; print(sys.version_info[:2] == (3, 12))' 2>$null) -eq 'True' } catch { }
    }
    if (!$venvOk) {
        $basePython = $null
        foreach ($candidate in @(@('py', '-3.12'), @('python'))) {
            if (!(Get-Command $candidate[0] -ErrorAction SilentlyContinue)) { continue }
            try {
                $arguments = @($candidate | Select-Object -Skip 1) + @('-c', 'import sys; print(sys.version_info[:2] == (3, 12))')
                if ((& $candidate[0] @arguments 2>$null) -eq 'True') { $basePython = $candidate; break }
            } catch { }
        }
        if (!$basePython) {
            $portablePython = Join-Path $tools "python-$pythonVersion\tools\python.exe"
            if (!(Test-Path -LiteralPath $portablePython)) {
                Write-Step "Python 3.12 not found. Installing portable Python $pythonVersion into .tools (about 15 MB)."
                $pythonZip = Join-Path $tools 'downloads\python.nupkg'
                Get-Download $pythonUrl $pythonZip 'SHA256' $pythonSha256
                Expand-Zip $pythonZip (Join-Path $tools "python-$pythonVersion")
                Remove-Item -LiteralPath $pythonZip -Force
            }
            $basePython = @($portablePython)
        }
        $venv = Join-Path $ai '.venv'
        if (Test-Path -LiteralPath $venv) { Remove-Item -LiteralPath $venv -Recurse -Force }
        Write-Step 'Creating ai\.venv'
        $arguments = @($basePython | Select-Object -Skip 1) + @('-m', 'venv', $venv)
        & $basePython[0] @arguments
        if ($LASTEXITCODE -ne 0) { throw 'Could not create ai\.venv.' }
    }

    # Packages: reinstall only when the lock file changes.
    $lock = Join-Path $ai 'requirements-lock.txt'
    $marker = Join-Path $ai '.venv\gogo-setup.txt'
    $stamp = (Get-FileHash -LiteralPath $lock -Algorithm SHA256).Hash + ' sentencepiece==0.2.2'
    if (!(Test-Path -LiteralPath $marker) -or (Get-Content -LiteralPath $marker -Raw).Trim() -ne $stamp) {
        Write-Step 'Installing Python packages for the SLM (CPU torch, about 1 GB on first run).'
        & $venvPython -m pip install --disable-pip-version-check -r $lock 'sentencepiece==0.2.2' --extra-index-url https://download.pytorch.org/whl/cpu
        if ($LASTEXITCODE -ne 0) { throw 'pip install failed.' }
        Set-Content -LiteralPath $marker -Value $stamp -Encoding ASCII
    }

    # Base model (Hugging Face cache layout that start-mascot.ps1 expects)
    $cache = Join-Path $ai 'runs\benchmark\cache'
    $baseModel = Join-Path $cache "models--Qwen--Qwen3-1.7B\snapshots\$baseRevision"
    $baseFiles = @('config.json', 'model.safetensors.index.json', 'model-00001-of-00002.safetensors', 'model-00002-of-00002.safetensors', 'tokenizer.json')
    if (@($baseFiles | Where-Object { !(Test-Path -LiteralPath (Join-Path $baseModel $_)) }).Count) {
        Write-Step "Downloading $baseRepo@$($baseRevision.Substring(0, 8)) from Hugging Face (about 4 GB)."
        $env:HF_HUB_DISABLE_SYMLINKS_WARNING = '1'
        & $venvPython -c "import sys; from huggingface_hub import snapshot_download; snapshot_download(repo_id=sys.argv[1], revision=sys.argv[2], cache_dir=sys.argv[3])" $baseRepo $baseRevision $cache
        if ($LASTEXITCODE -ne 0) { throw 'Base model download failed.' }
    }

    # Trained adapter: not downloadable.
    $adapter = Join-Path $ai 'models\mascot-v4\adapter'
    if (!(Test-Path -LiteralPath (Join-Path $adapter 'adapter_model.safetensors'))) {
        Write-Warning 'Trained Gamgam adapter is missing: ai\models\mascot-v4\adapter. Copy that folder from a PC that has it, then run run.bat again. The site will use basic mascot guidance until then.'
        exit 0
    }

    # Local model selection files (Git ignored)
    $models = Join-Path $ai 'models'
    $chatSelection = Join-Path $models 'mascot-active.json'
    if (!(Test-Path -LiteralPath $chatSelection)) {
        [ordered]@{
            adapter = 'models/mascot-v4/adapter'
            baseModel = "runs/benchmark/cache/models--Qwen--Qwen3-1.7B/snapshots/$baseRevision"
            modelVersion = 'gamgam-qwen3-1.7b-lora-v4'
            userContextVersion = 'gamgam-user-context-v1'
            stage = 'local-prototype'
            productionQualityEstablished = $false
        } | ConvertTo-Json | Set-Content -LiteralPath $chatSelection -Encoding UTF8
    }
    $recommendationSelection = Join-Path $models 'mascot-recommendation-active.json'
    if (!(Test-Path -LiteralPath $recommendationSelection)) {
        [ordered]@{
            modelVersion = 'gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1'
            endpoint = 'http://127.0.0.1:8084/v1/chat/completions'
            runtime = "runs/llama-$llamaTag/bin/llama-server.exe"
            model = 'models/mascot-recommendation/Qwen3-1.7B-Q8_0.gguf'
            adapter = 'models/mascot-recommendation/gamgam-v4-lora.gguf'
            baseModel = $baseRepo
            baseRevision = $baseRevision
            adapterSource = 'models/mascot-v4/adapter'
            runtimeVersion = $llamaTag
            quantization = 'Q8_0'
            device = 'cpu'
            productionQualityEstablished = $false
        } | ConvertTo-Json | Set-Content -LiteralPath $recommendationSelection -Encoding UTF8
    }

    # llama.cpp CPU runtime
    $llama = Join-Path $ai "runs\llama-$llamaTag"
    if (!(Test-Path -LiteralPath (Join-Path $llama 'bin\llama-server.exe'))) {
        Write-Step "Installing llama.cpp $llamaTag CPU runtime (about 18 MB)."
        $runtimeZip = Join-Path $llama 'runtime.zip'
        Get-Download $llamaRuntimeUrl $runtimeZip 'SHA256' $llamaRuntimeSha256
        if (Test-Path -LiteralPath (Join-Path $llama 'bin')) { Remove-Item -LiteralPath (Join-Path $llama 'bin') -Recurse -Force }
        Expand-Zip $runtimeZip (Join-Path $llama 'bin')
    }

    # GGUF conversion (same commands as ai\mascot\README.md)
    $gguf = Join-Path $models 'mascot-recommendation'
    $ggufModel = Join-Path $gguf 'Qwen3-1.7B-Q8_0.gguf'
    $ggufAdapter = Join-Path $gguf 'gamgam-v4-lora.gguf'
    if (!(Test-Path -LiteralPath $ggufModel) -or !(Test-Path -LiteralPath $ggufAdapter)) {
        $source = Join-Path $llama 'source'
        if (!(Test-Path -LiteralPath (Join-Path $source 'convert_lora_to_gguf.py'))) {
            Write-Step "Downloading llama.cpp $llamaTag conversion scripts (about 40 MB)."
            $sourceZip = Join-Path $llama 'source.zip'
            Get-Download $llamaSourceUrl $sourceZip 'SHA256' $llamaSourceSha256
            $sourceExtract = Join-Path $llama 'source-extract'
            if (Test-Path -LiteralPath $sourceExtract) { Remove-Item -LiteralPath $sourceExtract -Recurse -Force }
            Expand-Zip $sourceZip $sourceExtract
            $sourceTree = Join-Path $sourceExtract "llama.cpp-$llamaTag"
            if (Test-Path -LiteralPath $source) { Remove-Item -LiteralPath $source -Recurse -Force }
            New-Item -ItemType Directory -Path $source -Force | Out-Null
            foreach ($item in @('convert_hf_to_gguf.py', 'convert_lora_to_gguf.py', 'conversion', 'gguf-py')) {
                Move-Item -LiteralPath (Join-Path $sourceTree $item) -Destination $source
            }
            Remove-Item -LiteralPath $sourceExtract -Recurse -Force
        }
        New-Item -ItemType Directory -Path $gguf -Force | Out-Null
        $env:PYTHONPATH = Join-Path $source 'gguf-py'
        if (!(Test-Path -LiteralPath $ggufModel)) {
            Write-Step 'Converting Qwen3-1.7B to GGUF Q8_0 (a few minutes, about 2.2 GB).'
            & $venvPython (Join-Path $source 'convert_hf_to_gguf.py') $baseModel --outtype q8_0 --outfile "$ggufModel.partial"
            if ($LASTEXITCODE -ne 0) { throw 'Base model GGUF conversion failed.' }
            Move-Item -LiteralPath "$ggufModel.partial" -Destination $ggufModel
        }
        if (!(Test-Path -LiteralPath $ggufAdapter)) {
            Write-Step 'Converting the Gamgam adapter to GGUF F16.'
            & $venvPython (Join-Path $source 'convert_lora_to_gguf.py') $adapter --outtype f16 --base $baseModel --outfile "$ggufAdapter.partial"
            if ($LASTEXITCODE -ne 0) { throw 'Adapter GGUF conversion failed.' }
            Move-Item -LiteralPath "$ggufAdapter.partial" -Destination $ggufAdapter
        }
    }
} catch {
    Write-Warning "Gamgam SLM setup failed: $($_.Exception.Message) The site will use basic mascot guidance. See ai\mascot\README.md."
}
exit 0
