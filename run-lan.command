#!/bin/bash
# 같은 와이파이의 다른 기기에서도 접속되게 서버를 연다 (macOS, 더블클릭). run.command --lan 과 같다.
exec /bin/bash "$(dirname "$0")/run.command" --lan
