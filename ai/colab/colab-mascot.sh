#!/usr/bin/env bash
# Runs Gamgam on a Colab T4 GPU and prints the endpoint for GOGO_MASCOT_SLM_ENDPOINT.
# Needs the Colab CLI (Linux/macOS only, so on Windows run it inside WSL; ai/start-colab-mascot.ps1 does that).
#
#   bash ai/colab/colab-mascot.sh start    # create/reuse the "gamgam" session, start the servers, print GAMGAM_ENDPOINT=...
#   bash ai/colab/colab-mascot.sh status   # session state and the current endpoint
#   bash ai/colab/colab-mascot.sh stop     # release the GPU (stop this every time you finish: it uses Colab quota)
#
# Only the session named below is touched, so other Colab sessions on the same account keep running.
set -euo pipefail
export PATH="$HOME/.local/bin:$PATH"
SESSION="${GAMGAM_COLAB_SESSION:-gamgam}"
GPU="${GAMGAM_COLAB_GPU:-T4}"
REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

command -v colab >/dev/null || { echo "Colab CLI not found. Install: uv tool install google-colab-cli" >&2; exit 1; }

# `colab status` exits 0 even for an unknown name, so look the name up in the session list instead.
session_exists() { colab sessions 2>/dev/null | grep -qE "(^|[[:space:]])${SESSION}([[:space:]]|$)"; }

endpoint() {
  local probe; probe="$(mktemp --suffix=.py)"
  printf '%s\n' "from pathlib import Path" "p = Path('/content/gamgam/runs/tunnel-url.txt')" "print(p.read_text().strip() if p.exists() else '')" > "$probe"
  colab exec -s "$SESSION" -f "$probe" 2>/dev/null | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1 || true
  rm -f "$probe"
}

case "${1:-start}" in
  start)
    if ! session_exists; then
      echo "[gamgam-colab] Creating Colab session '$SESSION' ($GPU)..."
      colab new -s "$SESSION" --gpu "$GPU"
    fi
    archive="$(mktemp --suffix=.tgz)"
    trap 'rm -f "$archive"' EXIT
    # The mascot code and the two manifests the VM needs; models come from Drive/Hugging Face on the VM.
    tar czf "$archive" -C "$REPO" --exclude='__pycache__' --exclude='*.pyc' \
      ai/mascot ai/escalation-model.json ai/models-download.json
    colab upload -s "$SESSION" "$archive" /content/gamgam-code.tgz
    # The first run downloads about 5 GB (models, llama.cpp); exec's default 30 s limit is far too short.
    colab exec -s "$SESSION" --timeout 1800 -f "$REPO/ai/colab/colab_vm_setup.py"
    ;;
  status)
    session_exists || { echo "No session '$SESSION'."; exit 0; }
    colab status -s "$SESSION"
    url="$(endpoint)"
    [ -n "$url" ] && echo "GAMGAM_ENDPOINT=$url/v1/mascot/chat" || echo "Servers not started in this session."
    ;;
  stop)
    session_exists && colab stop -s "$SESSION" || echo "No session '$SESSION'."
    ;;
  *)
    echo "Usage: $0 [start|status|stop]" >&2; exit 2 ;;
esac
