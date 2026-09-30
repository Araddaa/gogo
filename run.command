#!/bin/bash
# 감감 gogo 개발 서버 (macOS). Finder에서 더블클릭하면 터미널이 열리며 실행된다. run.bat의 Mac 버전.
#   ./run.command          이 Mac에서만 접속 (http://localhost:8080/)
#   ./run.command --lan    같은 와이파이의 다른 기기도 접속 (run-lan.command를 더블클릭해도 같다)
# 환경변수: GOGO_BIND_HOST(받을 주소), GOGO_PORT(기본 8080), GOGO_NO_PAUSE=1(실패해도 창을 기다리지 않음)

PORT="${GOGO_PORT:-8080}"
BIND_HOST="${GOGO_BIND_HOST:-127.0.0.1}"
if [ "${1:-}" = "--lan" ]; then BIND_HOST="0.0.0.0"; fi

printf '\033]0;GOGO server - localhost:%s\007' "$PORT"

finish() {
    code="$1"
    # 0 정상 종료, 130 Ctrl+C 종료는 바로 닫는다. 그 밖에는 오류를 읽을 수 있게 기다린다.
    if [ "$code" != "0" ] && [ "$code" != "130" ] && [ -z "${GOGO_NO_PAUSE:-}" ]; then
        echo
        echo "서버를 시작하지 못했어요. 위의 메시지를 확인해 주세요."
        read -r -p "Enter를 누르면 창을 닫아요. " _
    fi
    exit "$code"
}

# 어디서 실행해도 이 프로젝트 폴더를 기준으로 .env와 설정을 읽는다.
cd "$(dirname "$0")" || finish 1

# ---------- JDK 17 이상 ----------
if [ -n "${JAVA_HOME:-}" ] && [ ! -x "$JAVA_HOME/bin/javac" ]; then
    echo "[오류] JAVA_HOME($JAVA_HOME)에 javac가 없어요. JDK 설치 폴더로 다시 지정해 주세요."
    finish 1
fi
if [ -z "${JAVA_HOME:-}" ] && [ -x /usr/libexec/java_home ]; then
    JAVA_HOME="$(/usr/libexec/java_home -v 17+ 2>/dev/null)"
fi
if [ -z "${JAVA_HOME:-}" ]; then
    for candidate in /opt/homebrew/opt/openjdk /usr/local/opt/openjdk; do
        if [ -x "$candidate/bin/javac" ]; then JAVA_HOME="$candidate"; break; fi
    done
fi
if [ -n "${JAVA_HOME:-}" ]; then export JAVA_HOME; export PATH="$JAVA_HOME/bin:$PATH"; fi

if ! command -v javac >/dev/null 2>&1 || ! command -v java >/dev/null 2>&1; then
    echo "[오류] JDK 17 이상이 필요해요."
    echo "  설치 예: brew install openjdk@21  (또는 https://adoptium.net 에서 macOS용 JDK)"
    finish 1
fi
JAVA_VERSION="$(javac -version 2>&1 | awk '{print $2}')"
JAVA_MAJOR="${JAVA_VERSION%%.*}"
case "$JAVA_MAJOR" in ''|*[!0-9]*) JAVA_MAJOR=0 ;; esac
if [ "$JAVA_MAJOR" -lt 17 ]; then
    echo "[오류] JDK 17 이상이 필요해요. 지금 찾은 버전: ${JAVA_VERSION:-알 수 없음}"
    finish 1
fi

# ---------- Maven: MAVEN_HOME → M2_HOME → PATH → Homebrew → IntelliJ 내장 ----------
MAVEN=""
for candidate in "${MAVEN_HOME:+$MAVEN_HOME/bin/mvn}" "${M2_HOME:+$M2_HOME/bin/mvn}" "$(command -v mvn 2>/dev/null)" /opt/homebrew/bin/mvn /usr/local/bin/mvn; do
    if [ -n "$candidate" ] && [ -f "$candidate" ]; then MAVEN="$candidate"; break; fi
done
if [ -z "$MAVEN" ]; then
    for app in /Applications/IntelliJ\ IDEA*.app "$HOME"/Applications/IntelliJ\ IDEA*.app "$HOME"/Applications/JetBrains\ Toolbox/IntelliJ\ IDEA*.app; do
        for plugin in maven maven-plugin; do
            candidate="$app/Contents/plugins/$plugin/lib/maven3/bin/mvn"
            if [ -f "$candidate" ]; then MAVEN="$candidate"; break 2; fi
        done
    done
fi
if [ -z "$MAVEN" ]; then
    echo "[오류] Maven을 찾지 못했어요."
    echo "  설치 예: brew install maven  (또는 MAVEN_HOME에 Maven 설치 폴더를 지정)"
    finish 1
fi

# ---------- DB 설정 ----------
if [ -z "${GOGO_DB_URL:-}" ]; then
    if [ -n "${GOGO_ENV_FILE:-}" ]; then
        if [ ! -f "$GOGO_ENV_FILE" ]; then echo "[오류] GOGO_ENV_FILE($GOGO_ENV_FILE) 파일이 없어요."; finish 1; fi
    elif [ ! -f .env ]; then
        echo "[오류] DB 설정을 찾지 못했어요."
        echo "  .env.example을 .env로 복사하고 DB 설정을 적어 주세요:  cp .env.example .env"
        echo "  GOGO_ENV_FILE 또는 GOGO_DB_URL 환경변수로 지정해도 돼요."
        finish 1
    fi
fi

# ---------- 포트 ----------
if command -v lsof >/dev/null 2>&1 && lsof -nP -iTCP:"$PORT" -sTCP:LISTEN >/dev/null 2>&1; then
    echo "[오류] $PORT 포트를 이미 다른 프로그램이 쓰고 있어요. 먼저 켜 둔 서버를 끄거나 GOGO_PORT로 다른 포트를 지정해 주세요."
    lsof -nP -iTCP:"$PORT" -sTCP:LISTEN
    finish 1
fi

echo
echo "=================================================="
echo " GOGO server"
echo " URL  : http://localhost:$PORT/  (/gogo/ 로 이동)"
if [ "$BIND_HOST" = "0.0.0.0" ]; then
    LAN_IP=""
    for iface in en0 en1; do
        candidate="$(ipconfig getifaddr "$iface" 2>/dev/null)"
        if [[ "$candidate" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then LAN_IP="$candidate"; break; fi
    done
    echo " LAN  : 같은 와이파이의 다른 기기에서 http://${LAN_IP:-<이 Mac의 IP>}:$PORT/gogo/"
    echo "        (macOS가 Java의 네트워크 연결을 물으면 허용해 주세요)"
fi
echo " Bind : $BIND_HOST  (같은 네트워크에 열려면 run-lan.command 또는 ./run.command --lan)"
echo " Stop : Ctrl+C"
echo "=================================================="
echo " JDK  : $JAVA_VERSION"
echo " Maven: $MAVEN"
echo
echo "서버를 시작해요. 처음에는 필요한 파일을 내려받느라 시간이 걸릴 수 있어요."
echo "\"Started ServerConnector\"가 보이면 주소를 열어 주세요."
echo

set -- -B -ntp -Dmaven.test.skip=true -Djetty.http.port="$PORT" -Djetty.http.host="$BIND_HOST" jetty:run
if [ -n "${GOGO_DRY_RUN:-}" ]; then echo "[확인용] $MAVEN $*"; exit 0; fi
# IntelliJ 내장 Maven처럼 실행 권한이 없는 mvn도 sh로 실행한다.
if [ -x "$MAVEN" ]; then "$MAVEN" "$@"; else sh "$MAVEN" "$@"; fi
finish $?
