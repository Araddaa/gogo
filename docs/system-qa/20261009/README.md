# 2026-10-09 시스템 QA

주요 사용자 흐름과 정상·오류·경계·권한 시나리오를 실행하고, 재현된 오류를 수정했습니다. 아래 실행 범위에서 최종 실패는 0건입니다. 모델 파일과 운영 환경이 필요한 항목은 별도로 기록했습니다. 모든 가능한 오류가 없다는 보증은 아닙니다.

## 실행 환경

- Windows, JDK 21에서 Java 17 대상 Maven WAR 빌드, Node.js 24.11.1, Python 3.12.14, Microsoft Edge/Playwright.
- Jetty 12.0.39, `http://127.0.0.1:8080/gogo`. 통합 테스트 중 재컴파일 영향을 받지 않도록 빌드한 WAR를 실행했습니다.
- 별도 MySQL 9.2 인스턴스: `127.0.0.1:13316`, 전용 `gogo_qa` DB. 기존 `MySQL92` 서비스와 사용자 DB는 검사 대상에서 제외했습니다.
- 실제 장소 정보 대신 17개 시·도 × 40개, 총 680개 합성 장소를 사용했습니다. 여행 기록 마이그레이션도 이 전용 DB에만 적용했습니다.
- 별도 임시 Python 환경에 CPU torch 2.14.1, transformers 4.57.6을 설치했습니다. 저장소의 잠금 파일은 torch 2.14.0+cpu이므로 완전히 동일한 잠금 환경 검증은 아닙니다.
- 로컬 학습 모델이 없어 `GOGO_MASCOT_SLM_ENABLED=false`로 실행했습니다. AI 비활성·개인정보 안내와 모델 대체 응답은 검사했습니다.

## 최종 결과

| 검사 | 결과 | 근거 |
|------|------|------|
| Java 전체 + 실제 HTTP/DB·자동 로그인·오류 페이지·실시간 웹 검색 통합 | 327개 중 326 통과, 1 건너뜀 | [java-final.log](java-final.log) |
| Node 전체 + 실제 브라우저·HTTP·배구 WebSocket | 실행한 155개 모두 통과 | [node-final.log](node-final.log) |
| Python 데이터/평가 파이프라인 | 5개 모두 통과 | [python-pipeline.log](python-pipeline.log) |
| Python 감감 회귀 테스트 | 82개 중 81 통과, 1 건너뜀 | [python-mascot.log](python-mascot.log) |
| 새 HTTP 시스템 감사 테스트 단독 실행 | 15개 모두 통과 (Node 전체 결과에도 포함) | [http-system.log](http-system.log) |
| Maven WAR 패키징 | 성공 | [package.log](package.log) |
| 문서 통합 후 타로 아트 경로 회귀 검사 | 1개 통과 | [docs-path-test.log](docs-path-test.log) |

Node 실행 시 학습 모델에 의존하는 감감 대화 시나리오 8개는 이름 필터로 제외했습니다. 따라서 `skipped 0`이라는 Node 출력이 전체 시나리오 실행을 뜻하지는 않습니다. Python의 상위 `discover -s ai`는 `ai/mascot`을 자동 순회하지 않아 두 디렉터리를 각각 실행했습니다.

## 발견하고 수정한 문제

| 재현 조건 | 수정 전 | 수정 후 / 회귀 근거 |
|-----------|---------|--------------------|
| `Content-Type: application/jsonp` 또는 `application/json-invalid` | JSON으로 수락 | 정확한 JSON 미디어 타입만 수락, 그 외 415 |
| 따옴표 없는 키, 작은따옴표, 주석 등 비표준 JSON | Gson의 관대한 파싱으로 수락 | 엄격한 JSON 객체와 입력 종료 검사, 400 |
| 한글 등 다중 바이트 본문이 32 KiB를 초과 | 문자 수 기준이라 상한 우회 | UTF-8 바이트 기준 32,768까지 수락, 초과 413; 잘못된 UTF-8은 400 |
| 함께 여행 생성의 `fromRoute`에 null·배열·객체·문자열·숫자 전달 | 일부 500 또는 잘못된 형 변환 | 실제 boolean만 수락, 나머지 400 |
| 공유 패널의 `hidden`/`open`에 null·배열·객체 전달 | 500 | primitive boolean 검사 후 400; 기존 상태 보존 |
| `GOGO_ENV_FILE`의 DB 연결 설정과 빈 QA 비밀번호 사용 | 앱은 연결되지만 DB health는 다른 설정을 사용해 503 | 동일한 `Database.open()` 사용, 실제 연결 확인 200 |

JSON 회귀 검사는 [`JsonTest.java`](../../../src/test/java/com/gogo/config/JsonTest.java), 공유 패널 검사는 [`SharedTripServiceTest.java`](../../../src/test/java/com/gogo/service/SharedTripServiceTest.java)에 추가했습니다. 실서버에서는 [`system-http.test.cjs`](../../../tools/system-http.test.cjs)가 위 오류와 권한·정상 시나리오를 함께 검증합니다.

## 사용자와 시스템 흐름

| 범위 | 실행한 검사 |
|------|-------------|
| 직접 브라우저 조작 | 홈 → 비회원 시작 → 취향 3개 선택 → 서울·당일·자차 설정 → 룰렛 돌리기/정지 → 결과 → 추천 장소 상세 |
| 인증 | 가입, 로그인/로그아웃, 비밀번호 해시, 자동 로그인 복원과 각 해제 경로, 세션 종료 후 이전 CSRF 무효화 |
| 추천과 보관함 | 게임 4종, 전국 17개 시·도 필터, 전 지역 제외와 빈 결과, 위조 결과 토큰, 저장 중복 방지, 소유자별 조회·방문·삭제 |
| 후기와 여행 기록 | 생성·수정·삭제·중복 신고, 남의 글 삭제 차단, 관리자 기능 403, 미래 방문일 422, JSP에서 HTML 문자열 이스케이프 |
| 방문 지도 | 비회원 차단, 반복 추가의 중복 방지, 계정별 데이터 격리, 잘못된 행정 코드 거부 |
| 함께 여행 | 방 생성, 외부 계정 조회 거부, 이전 revision의 변경 409, 잘못된 패널 상태의 400, 방 종료 |
| 오류 처리 | 실제 오류 페이지 26개 검사, CSRF 403, 없는 API 404, HEAD와 세션 생성 여부 |
| 감감 UI | 페이지 이동, 드래그·클릭, 숨김/일시정지 유지, 모바일 메뉴, 모션 감소, 저장소 차단, 대화 초점·악성 문자열·재시도 |
| 게임 | 이스터에그 11개 완료, 배구 양쪽 WebSocket 상태 동기화와 호스트 입력 중단, 게임 물리·AI 회귀 검사 |
| 페이지와 자원 | 10개 JSP 경로와 서로 다른 로컬 정적 자원 48개가 모두 200 |
| 가벼운 동시 요청 | 세션·카탈로그 50회, 동시성 10, 모두 정상. 전체 Node 실행에서 로컬 p95 9.0 ms; 운영 용량 측정은 아님 |

![직접 브라우저에서 추천 결과와 장소 상세 확인](desktop-result.png)

## 재실행

통합 검사는 **폐기 가능한 로컬 DB**에 연결한 서버를 먼저 실행해야 합니다. 신규 HTTP 검사는 계정을 생성하고 후기·여행 기록·공유 방을 변경하며, 마지막에 테스트 계정을 탈퇴 처리합니다. 운영 DB에 연결해서 실행하지 마세요.

당시 임시 설정은 `$env:TEMP\gogo-qa-20261009.env`, 합성 카탈로그 SQL은 `$env:TEMP\gogo-qa-seed-20261009.sql`, MySQL 데이터는 `$env:TEMP\gogo-qa-mysql-20261009\data`에 남겨 두었습니다. AI 의존성은 `$env:TEMP\gogo-qa-python-20261009`에 설치했습니다. 임시 파일은 시스템 정리로 없어질 수 있습니다.

검사 종료 후 QA Jetty와 별도 MySQL 인스턴스를 중지하고 포트 8080·13316의 종료를 확인했습니다. 기존 `MySQL92` 서비스는 실행 상태를 유지합니다. 재실행하려면 보존된 전용 데이터 디렉터리로 QA MySQL 인스턴스도 먼저 시작해야 합니다.

```powershell
# 프로젝트 루트에서. 아래 설정 파일은 폐기 가능한 QA DB만 가리켜야 합니다.
$env:GOGO_ENV_FILE = "$env:TEMP\gogo-qa-20261009.env"
.\mvnw.cmd -B package
.\mvnw.cmd -B '-Djetty.http.port=8080' '-Djetty.scan=-1' '-Dmaven.test.skip=true' jetty:run-war

# 서버가 실행된 상태에서 별도 터미널
$env:GOGO_ENV_FILE = "$env:TEMP\gogo-qa-20261009.env"
.\mvnw.cmd -B '-Dgogo.integration=true' '-Dgogo.auth.integration=true' '-Dgogo.auth.base=http://127.0.0.1:8080/gogo' '-Dgogo.errors.integration=true' '-Dgogo.webSearch.live=true' test

$env:NODE_PATH = 'C:\Users\User\.cache\codex-runtimes\codex-primary-runtime\dependencies\node\node_modules'
$env:GOGO_BASE_URL = 'http://127.0.0.1:8080/gogo'
$env:GOGO_MASCOT_INTEGRATION = 'true'
$env:GOGO_EASTER_INTEGRATION = 'true'
$env:GOGO_VOLLEY_INTEGRATION = 'true'
$env:GOGO_VOLLEY_WS_URL = 'ws://127.0.0.1:8080/gogo/ws/volley'
$env:GOGO_SYSTEM_INTEGRATION = 'true'
node --test --test-skip-pattern='reported vague|place follow-ups|Busan restaurant|empty saved travel scope|real trained|the Python interface guide|the trained model understands|the trained model remembers' tools/*.test.cjs

$qaPython = "$env:TEMP\gogo-qa-python-20261009\Scripts\python.exe"
& $qaPython -m unittest discover -s ai -p 'test_*.py' -v
& $qaPython -m unittest discover -s ai\mascot -p 'test_*.py' -v

# 문서 경로 변경 회귀 검사
.\mvnw.cmd -B '-Dtest=TarotArtworkTest' test
```

## 미검증 항목과 해석 한계

- 실제 학습 모델의 추론 품질, 지역/취향을 기억하는 대화 8개, 로컬 tokenizer를 요구하는 Python 1개는 모델 파일 부재로 미검증입니다. 테스트의 모델 대역은 실제 추론 품질의 근거가 아닙니다.
- Java 1개는 저장된 네이버 HTML 표본이 없어 건너뛰었습니다. 별도의 실시간 네이버 검색 검사는 통과했습니다.
- 합성 카탈로그를 사용했으므로 실제 전국 장소 데이터의 품질, 운영 DB 권한·백업·마이그레이션, MySQL 8 호환성은 이 실행으로 검증되지 않습니다.
- OSRM 경로 품질, TourAPI 실적재, 장시간 부하, 실제 휴대전화·Safari·Firefox, 스크린리더와 전면적인 접근성 감사는 미실행입니다. 키보드 조작·모바일 뷰포트·모션 감소 검사는 포함했습니다.
- 초기 서버 실행 중 `target/classes` 재컴파일과 카탈로그 시드 이전 캐시로 생긴 일시 실패는 WAR 실행과 서버 재시작으로 제거한 뒤 다시 검증했습니다.

## 문서 통합

문서 23개를 `docs/`로 이동하기 전후 SHA-256을 비교해 원본 보존을 확인했습니다. 이동 후 프로젝트 README, DB 안내, 내부 문서, 타로 미리보기·가져오기 도구, 타로 아트 테스트와 AI 학습 자료의 출처 경로를 갱신했습니다. 통합 목차의 상대 링크, JSON 자료의 구문, 관련 Java 테스트와 도구 구문도 검사했습니다.

최종 확인: 원래 `docs/`에 있던 버전 관리 파일 236개를 모두 보존했고, 이동한 22개 자료는 의도한 경로 치환 외에 내용 변화가 없으며 나머지 1개는 확장한 목차입니다. 주요 README와 이 보고서의 상대 링크 62개가 모두 존재하는 대상을 가리킵니다.
