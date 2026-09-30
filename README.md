# 감감 (gogo)

전국 관광지를 다트·룰렛·타로·여행 성향 검사로 발견하는 JSP/Servlet 웹 프로젝트입니다.

## 개발 환경

- Java 17 이상 (컴파일 대상: Java 17)
- Maven 3.9 이상
- Apache Tomcat 10.1 (`jakarta.servlet`)
- MySQL 8.x

> 수업에서 Tomcat 9를 지정했다면 `javax.servlet` 계열로 **팀 전체를 함께** 변경해야 합니다. Tomcat 9 코드와 Tomcat 10.1 코드를 섞지 마세요.

## 구현 현황

Figma Make의 색상·타이포그래피·화면 구성을 참고한 JSP 화면 10개와 Servlet/JDBC 서버를 구현했습니다. 회원가입·로그인, 비회원 세션, 네 가지 게임, 취향 기반 추천, 회원별 결과 보관과 방문 상태가 실제 MySQL에 연결됩니다.

실행 설정, 실제 API와 검증 범위는 [`doce/JSP_IMPLEMENTATION.md`](doce/JSP_IMPLEMENTATION.md)에 정리했습니다. 현재는 전국 17개 여행 지역, 실제 관광지·음식점·카페 **31,343곳**을 지원합니다. 한국관광공사 TourAPI 적재 방법은 [`doce/TOURAPI_IMPORT.md`](doce/TOURAPI_IMPORT.md)에, 처음 공공데이터 713곳의 출처·전국 필터는 [`doce/NATIONWIDE_IMPLEMENTATION.md`](doce/NATIONWIDE_IMPLEMENTATION.md)에 정리했습니다.

게임은 JSP·Servlet으로 만든 다트 여행 지도(`/dart`: 다트를 직접 당겼다 놓아 세 발 던지고 여행 티켓 고르기, 서버 판정·다트 여권), STOP 룰렛, 12장면 여행 스토리, 78장 여행 타로(`/tarot`: 직접 섞고 떼고 부채꼴에서 세 장을 뽑아 순서대로 뒤집기, 정·역방향 읽기)로 개편했습니다. 조작 방법·상태 처리·검증은 [`doce/GAME_ARCADE.md`](doce/GAME_ARCADE.md)를 확인하세요.

숨은 게임 감귤 배구(`/volley`)에는 혼자 하기·한 기기 둘이 하기·온라인 대전이 있습니다. 온라인 대전은 방을 만들어 네 글자 코드를 공유하거나 열린 방 목록에서 참가합니다. 다른 기기의 LAN 접속 방법은 [`doce/GAME_ARCADE.md`](doce/GAME_ARCADE.md)에 있습니다.

추천 결과 화면의 **여행 루트 짜기**는 여행 기간·스타일·이동 수단에 맞춰 날짜별 동선과 시간표를 자동으로 짜고, 지도와 카카오맵 길찾기 링크로 보여줍니다(`/route`). 규칙은 [`doce/ROUTE_PLANNER.md`](doce/ROUTE_PLANNER.md)를 확인하세요.

## DB 설정

프로젝트 루트의 `.env.example`을 `.env`로 복사해 접속 정보를 설정합니다. `.env`는 Git과 WAR에 포함되지 않습니다. 현재 작업 환경은 전달받은 DB의 `gamgam` 스키마에 연결되어 있습니다. 다른 환경에서는 DB를 먼저 생성하고 접속 값을 지정하세요.

처음 DB를 사용하는 요청에서 `src/main/resources/db/init.sql`을 적용합니다. 기존 테이블을 삭제하지 않으며, 보관함의 방문 상태 컬럼만 없을 때 추가합니다. `db/schema.sql`은 초기 설계용 DROP 구문이 있으므로 데이터가 있는 DB에 실행하지 마세요.

## 빌드

```bash
mvn clean package
```

성공하면 `target/gogo.war`가 생성됩니다. 이를 Tomcat에 배포하면 애플리케이션 경로는 기본적으로 `/gogo`입니다. `/gogo/api/health`는 초기 연결 확인용 엔드포인트이고, `/gogo/api/health/db`는 실제 MySQL 연결과 `SELECT 1`까지 확인합니다(성공 `{"status":"ok","database":"connected"}`, 실패 503).

## 개발 서버 실행

Windows에서는 프로젝트 루트의 **`run.bat`을 더블클릭**하면 개발용 Jetty 서버가 실행됩니다. 별도 Tomcat 설치나 WAR 복사는 필요하지 않습니다. 콘솔에 `Started ServerConnector`가 표시되면 **http://localhost:8080/** 으로 접속하세요.

`run.bat`은 JDK 17 이상과 DB 설정을 확인하고, `MAVEN_HOME` → `M2_HOME` → PATH → `Program Files/JetBrains`의 IntelliJ 내장 Maven 순서로 실행 도구를 찾습니다. 다른 폴더에서 실행해도 프로젝트 위치를 기준으로 `.env`와 설정을 읽습니다. 서버 시작 시 테스트 컴파일·실행은 생략합니다.

종료는 실행 창에서 **Ctrl+C**를 누르고, Windows가 일괄 작업 종료 여부를 물으면 **Y**를 입력합니다. 시작에 실패하면 오류를 읽을 수 있도록 창을 유지합니다. 자동 실행 환경에서는 `GOGO_NO_PAUSE=1`로 이 대기를 끌 수 있습니다.

### macOS

Finder에서 프로젝트 루트의 **`run.command`를 더블클릭**하면 터미널이 열리며 서버가 실행됩니다. 같은 와이파이의 다른 기기도 접속하게 하려면 **`run-lan.command`**를 더블클릭합니다. 창에 이 Mac의 접속 주소(`http://<IP>:8080/gogo/`)가 표시됩니다. 터미널에서는 `./run.command` 또는 `./run.command --lan`으로 실행합니다.

- **JDK 17 이상**: `JAVA_HOME` → `/usr/libexec/java_home -v 17+` → Homebrew `openjdk` → PATH 순서로 찾습니다. 없으면 `brew install openjdk@21` 등으로 설치합니다.
- **Maven**: `MAVEN_HOME` → `M2_HOME` → PATH → Homebrew(`/opt/homebrew/bin/mvn`, `/usr/local/bin/mvn`) → `/Applications`·`~/Applications`의 IntelliJ 내장 Maven 순서로 찾습니다. 없으면 `brew install maven`으로 설치합니다.
- **확인하는 것**: DB 설정(`.env`, `GOGO_ENV_FILE`, `GOGO_DB_URL`)과 포트가 비어 있는지 확인합니다. 이미 켜 둔 서버가 있으면 알려 주고 멈춥니다. 포트는 `GOGO_PORT`로 바꿀 수 있습니다.
- **종료와 실패**: 종료는 **Ctrl+C**입니다. 시작에 실패하면 Enter를 누를 때까지 창을 유지합니다(`GOGO_NO_PAUSE=1`로 끔).
- **처음 한 번만 필요할 수 있는 것**:
  - ZIP으로 받았거나 "확인되지 않은 개발자" 경고가 나오면, Finder에서 파일을 **Control-클릭 → 열기**로 한 번 허용합니다. 또는 터미널에서 `xattr -d com.apple.quarantine run.command run-lan.command`를 실행합니다.
  - 실행 권한이 없다는 메시지가 나오면 `chmod +x run.command run-lan.command`를 실행합니다(Git에는 실행 권한을 붙여 두었습니다).
  - `run-lan.command`로 켰을 때 macOS가 Java의 네트워크 연결을 물으면 허용합니다.
- **줄바꿈**: 두 파일은 `.gitattributes`로 줄바꿈을 LF로 고정했습니다. Windows에서 편집해도 Mac에서 실행됩니다.

터미널에서 Maven을 직접 사용할 수도 있습니다.

```bash
mvn jetty:run
```

실행 후 `http://localhost:8080/`로 접속하면 `/gogo/`로 자동 이동합니다. `http://localhost:8080/gogo/api/health`에서 `{"status":"ok"}`가 나오면 Servlet도 정상입니다. 종료는 실행 중인 터미널에서 `Ctrl+C`를 누릅니다. 처음 실행할 때는 Maven이 서버 의존성을 다운로드하므로 시간이 걸릴 수 있습니다. 이미 Tomcat 등 다른 서버가 8080 포트를 사용 중이면 먼저 그 서버를 종료하세요.

기본 주소의 이동 규칙은 `config/jetty-root-redirect.xml`에 있으며 `mvn jetty:run`에 자동 적용됩니다. `/` 요청만 HTTP 302로 이동하고 쿼리 문자열을 유지합니다. 이 설정은 Jetty 개발 서버용이므로 Tomcat에 WAR를 배포할 때는 Tomcat의 ROOT 애플리케이션이나 앞단 웹 서버에도 같은 이동 규칙을 설정해야 합니다.

`target/`는 실행·빌드 시 자동 생성됩니다. `tmp/`는 자료 수집·개발용 임시 파일, `output/`은 화면 검증 산출물용이며 서버 실행에는 필요하지 않습니다. TourAPI를 다시 수집하면 `tmp/tourapi/` 캐시가 생성됩니다. 소스·테스트·설계 문서·데이터 수집 도구는 유지보수를 위해 보관합니다.

개발 서버는 이 컴퓨터의 127.0.0.1에만 바인딩합니다. 자동 재배포는 꺼져 있으므로 Java·설정 변경 후 서버를 재시작하세요. `web.xml`에서 Jetty의 파일 메모리 매핑을 꺼 두었으므로 서버 실행 중에도 CSS·JS·JSP를 수정할 수 있습니다(새로고침으로 반영). 최종 배포는 `mvn clean package`로 만든 WAR를 Tomcat 10.1에 올립니다. Tomcat에서는 환경변수 또는 `GOGO_ENV_FILE`로 `.env`의 절대 경로를 지정하세요.

## 디렉터리

| 경로 | 책임 |
|---|---|
| `src/main/java/com/gogo/controller` | Servlet 및 요청 검증 |
| `src/main/java/com/gogo/service` | 추천·회원·보관 비즈니스 로직 |
| `src/main/java/com/gogo/repository` | JDBC 기반 MySQL 조회·저장 |
| `src/main/java/com/gogo/model` | DB 엔티티에 대응하는 모델 |
| `src/main/java/com/gogo/dto` | API 입력·출력 객체 |
| `src/main/java/com/gogo/game` | 네 게임 결과를 공통 추천 신호로 변환 |
| `src/main/java/com/gogo/batch` | 관광공사 API 데이터를 사전 적재 |
| `src/main/java/com/gogo/config` | DB 연결 및 서버 설정 |
| `src/main/resources/mapping` | 카드·MBTI 결과와 공통 테마 매핑 |
| `src/main/webapp/WEB-INF/views` | 직접 URL 접근을 막은 JSP 화면 |
| `src/main/webapp/assets` | CSS·JavaScript·이미지 |
| `src/test/java` | 점수·매핑·조회 테스트 |
| `db` | MySQL DDL·테마 시드 (실행 검증은 팀 DB에서) |
| `doce` | 통합 설계·API·기능설계 매트릭스·체크리스트 |

## 문서

팀 공유 PDF 두 종을 저장소 문서로 정리했습니다. 목차는 [`doce/README.md`](doce/README.md)를 보세요.

- MySQL v3.2: [`doce/MYSQL_INTEGRATED_DESIGN_v3.2.md`](doce/MYSQL_INTEGRATED_DESIGN_v3.2.md)
- 기능설계서(부산 적용): [`doce/FUNCTIONAL_DESIGN_BUSAN_SCOPE.md`](doce/FUNCTIONAL_DESIGN_BUSAN_SCOPE.md)
- API: [`doce/API_SPEC.md`](doce/API_SPEC.md)
- 구현 체크리스트: [`doce/IMPLEMENTATION_CHECKLIST.md`](doce/IMPLEMENTATION_CHECKLIST.md)

## 초기 설계의 구현 순서 (구현 이력)

1. `db/schema.sql`과 `db/seed_themes.sql`을 실제 MySQL에서 검증합니다.
2. 부산 관광지 적재 및 태그 검수 후 지원 구·군을 확정합니다.
3. 공통 `POST /api/recommendations`를 먼저 완성합니다.
4. 다트·룰렛·타로·여행 성향 검사 화면을 공통 API에 연결합니다.
5. 로그인·비회원 세션·명시적 결과 보관을 완성합니다.

서비스가 정한 태그와 검수 기준은 [`doce/THEME_MAPPING_AND_TAGGING_MVP.md`](doce/THEME_MAPPING_AND_TAGGING_MVP.md)를 참조하세요. 이 파일의 MBTI형 매핑은 여행 놀이 규칙이며 과학적 성격 진단을 주장하지 않습니다.

## 보안

관광공사 API 키, MySQL 비밀번호, 실제 `.env` 파일은 Git에 올리지 않습니다. 화면용 JSP에 SQL이나 비밀키를 넣지 않습니다.
