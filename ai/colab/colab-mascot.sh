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
# The list prints "[gamgam] gpu-t4-... | Hardware: T4"; an existing session must be reused, because `colab new` with
# the same name leaves the old runtime running without a name ("[?]") that `colab stop` cannot reach.
session_exists() { colab sessions 2>/dev/null | grep -qF "[${SESSION}] "; }

# `colab sessions` drops a session from the CLI's local state when the server list misses it once ("pruned"), even
# though the runtime keeps running (2026-10-13, 17:12); `colab stop` then cannot reach it and the GPU stays assigned.
# So `start` saves the runtime's endpoint, and `stop` (or the next `start`) releases that runtime by its endpoint.
SAVED="$HOME/.config/gamgam-colab/endpoint"
local_endpoint() { python3 -c "from colab_cli.common import state; s = state.store.get('$SESSION'); print(s.endpoint if s else '')" 2>/dev/null || true; }
release_saved() {
  [ -s "$SAVED" ] || return 0
  python3 -c "import sys; from colab_cli.common import state; state.client.unassign(sys.argv[1])" "$(cat "$SAVED")" >/dev/null 2>&1 \
    && echo "[gamgam-colab] Released the previous runtime." || true
  rm -f "$SAVED"
}

endpoint() {
  local probe; probe="$(mktemp --suffix=.py)"
  printf '%s\n' "from pathlib import Path" "p = Path('/content/gamgam/runs/tunnel-url.txt')" "print(p.read_text().strip() if p.exists() else '')" > "$probe"
  colab exec -s "$SESSION" -f "$probe" 2>/dev/null | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1 || true
  rm -f "$probe"
}

# While `start` runs, `hold` sends no heartbeat cell.
STARTING=/tmp/gamgam-colab-starting

case "${1:-start}" in
  start)
    touch "$STARTING"
    trap 'rm -f "$STARTING"' EXIT
    if ! session_exists; then
      release_saved
      echo "[gamgam-colab] Creating Colab session '$SESSION' ($GPU)..."
      colab new -s "$SESSION" --gpu "$GPU"
    fi
    mkdir -p "$(dirname "$SAVED")"
    local_endpoint > "$SAVED"
    archive="$(mktemp --suffix=.tgz)"
    trap 'rm -f "$archive" "$STARTING"' EXIT
    # The mascot code and the two manifests the VM needs; models come from Drive/Hugging Face on the VM.
    tar czf "$archive" -C "$REPO" --exclude='__pycache__' --exclude='*.pyc' \
      ai/mascot ai/escalation-model.json ai/models-download.json
    if ! colab upload -s "$SESSION" "$archive" /content/gamgam-code.tgz; then
      # On 2026-10-13 `colab upload` (CLI 0.6.0) began failing for every file ("File or directory not found");
      # the archive (about 170 KB) then travels inside a script that `colab exec` runs on the VM.
      sender="$(mktemp --suffix=.py)"
      trap 'rm -f "$archive" "$sender" "$STARTING"' EXIT
      { printf "import base64, pathlib\npathlib.Path('/content/gamgam-code.tgz').write_bytes(base64.b64decode('"
        base64 -w0 "$archive"; printf "'))\nprint('[gamgam-colab] code archive written by exec')\n"; } > "$sender"
      colab exec -s "$SESSION" -f "$sender"
    fi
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
    if session_exists; then colab stop -s "$SESSION"; rm -f "$SAVED"; else echo "No session '$SESSION'."; release_saved; fi
    ;;
  hold)
    # Runs as long as run.bat does (tools/colab-watchdog.ps1 keeps it open). The CLI's keep-alive daemon pinged every
    # minute, yet on 2026-10-13 Colab took back each runtime that ran no code for about 20 minutes (26-28 minutes after
    # it was created); the first one, used every few minutes, lasted an hour. So a trivial cell runs every 5 minutes,
    # except while `start` is setting a session up (a second cell would wait behind the setup and time out).
    # One holder at a time: a holder restarted by the watchdog replaces the previous one.
    pidfile=/tmp/gamgam-colab-hold.pid
    old="$(cat "$pidfile" 2>/dev/null || true)"
    [ -n "$old" ] && [ "$old" != "$$" ] && kill "$old" 2>/dev/null || true
    echo $$ > "$pidfile"
    beat="$(mktemp --suffix=.py)"
    trap 'rm -f "$beat"' EXIT
    echo "print('gamgam heartbeat')" > "$beat"
    while true; do
      sleep 300
      # A marker older than the 30-minute setup limit was left by a start that was killed. The session is looked up in
      # the local state, not with `colab sessions`, which can drop a running session (see SAVED above).
      [ -n "$(find "$STARTING" -mmin -30 2>/dev/null)" ] || [ -z "$(local_endpoint)" ] \
        || colab exec -s "$SESSION" -f "$beat" >/dev/null 2>&1 || true
    done
    ;;
  *)
    echo "Usage: $0 [start|status|stop|hold]" >&2; exit 2 ;;
esac
