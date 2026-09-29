# 감감 (gogo)

부산 관광지를 다트·룰렛·타로·여행 성향 검사로 발견하는 JSP/Servlet 웹 프로젝트입니다.

## 개발 환경

- Java 17 이상 (컴파일 대상: Java 17)
- Maven 3.9 이상
- Apache Tomcat 10.1 (`jakarta.servlet`)
- MySQL 8.x

> 수업에서 Tomcat 9를 지정했다면 `javax.servlet` 계열로 **팀 전체를 함께** 변경해야 합니다. Tomcat 9 코드와 Tomcat 10.1 코드를 섞지 마세요.

## 빌드

```bash
mvn clean package
```

성공하면 `target/gogo.war`가 생성됩니다. 이를 Tomcat에 배포하면 애플리케이션 경로는 기본적으로 `/gogo`입니다. `/gogo/api/health`는 초기 연결 확인용 엔드포인트입니다.

## 개발 서버 실행

프로젝트 루트에서 다음 명령 하나로 개발용 Jetty 서버를 실행할 수 있습니다. 별도 Tomcat 설치나 WAR 복사는 필요하지 않습니다.

```bash
mvn jetty:run
```

실행 후 `http://localhost:8080/gogo/`로 접속합니다. `http://localhost:8080/gogo/api/health`에서 `{"status":"ok"}`가 나오면 Servlet도 정상입니다. 종료는 실행 중인 터미널에서 `Ctrl+C`를 누릅니다. 처음 실행할 때는 Maven이 서버 의존성을 다운로드하므로 시간이 걸릴 수 있습니다. 이미 Tomcat 등 다른 서버가 8080 포트를 사용 중이면 먼저 그 서버를 종료하세요.

## MySQL 연결

현재 개발 DB는 원격 MySQL의 `gamgam` 데이터베이스입니다. 프로젝트 루트의 `.env`에 **비밀번호를 직접 입력한 다음** `mvn jetty:run`을 실행하세요. `.env`는 Git에서 제외되며, `.env.example`에는 비밀번호가 없습니다. 비밀번호는 소스코드나 `pom.xml`에 넣지 마세요.

```powershell
mvn jetty:run
```

서버가 이미 실행 중이었다면 종료 후 다시 시작하세요. 앱은 운영체제 환경변수를 우선 사용하고, 값이 없으면 실행 위치의 `.env`를 읽습니다. 이전에 설정한 `GOGO_DB_*` 환경변수가 잘못됐다면 지우거나 수정하세요. `.env` 자동 읽기는 프로젝트 루트에서 실행하는 개발용 설정이며, WAR 배포 시에는 서버 환경변수를 설정하세요. 네트워크 확인: `Test-NetConnection cdn.ditanet.duckdns.org -Port 8306`.

`http://localhost:8080/gogo/api/health/db`에서 `{"status":"ok","database":"connected"}`가 나오면 실제 MySQL 연결과 `SELECT 1`이 성공한 것입니다. `503`이 나오면 서버 터미널의 로그와 DB 주소·계정·권한·실행 상태를 확인하세요. 기존 `/api/health`는 DB를 검사하지 않습니다. 비밀번호는 소스코드, Git 커밋, JSP에 저장하지 마세요.

Repository/DAO에서는 `DatabaseConfig.getConnection()`을 호출하고 `try-with-resources`로 연결을 닫습니다. 이 연결 확인은 테이블 존재 여부나 관광지 데이터 적재 여부까지 검증하지는 않습니다.

개발 서버는 변경된 웹 리소스와 컴파일된 클래스를 5초 간격으로 확인합니다. Java 코드를 수정했다면 IDE에서 컴파일하거나 서버를 재시작하세요. 최종 배포는 기존처럼 `mvn clean package`로 만든 WAR를 Tomcat 10.1에 올립니다.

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
| `db` | 추후 확정할 MySQL DDL·시드 |

## 첫 구현 순서

1. `db/schema.sql`과 테마 시드를 실제 MySQL에서 검증합니다. 지금 `db/`에는 검증되지 않은 DDL을 넣지 않았습니다.
2. 부산 관광지 적재 및 태그 검수 후 지원 구·군을 확정합니다.
3. 공통 `POST /api/recommendations`를 먼저 완성합니다.
4. 다트·룰렛·타로·여행 성향 검사 화면을 공통 API에 연결합니다.
5. 로그인·비회원 세션·명시적 결과 보관을 완성합니다.

서비스가 정한 태그와 검수 기준은 [`THEME_MAPPING_AND_TAGGING_MVP.md`](THEME_MAPPING_AND_TAGGING_MVP.md)를 참조하세요. 이 파일의 MBTI형 매핑은 여행 놀이 규칙이며 과학적 성격 진단을 주장하지 않습니다.

## 보안

관광공사 API 키, MySQL 비밀번호, 실제 `.env` 파일은 Git에 올리지 않습니다. 화면용 JSP에 SQL이나 비밀키를 넣지 않습니다.
