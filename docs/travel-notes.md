# 후기와 여행 팁 모아보기

## 후기 통합 (2026-10-07)

- 여행 팁 모아보기 카드에는 첫 후기 사진을 우선 표시하고, 없으면 해당 여행지 IMAGE_URL을 사용한다. 후기 사진과 여행지 사진을 명확히 구분하고, 사진 없음/로딩 실패는 대체 배경으로 표시한다. 사진 BLOB은 목록에 싣지 않고 페이지의 사진 ID·URL만 일괄 조회한다.
- 새 작성은 `/travel-notes/new`에서 장소를 찾은 뒤 기존 후기 작성기를 사용한다. 장소 상세에서도 동일한 작성기를 쓴다. 별점·후기·사진은 유지하고 접이식 선택 항목으로 여행 팁(최대 2,000자), 방문일, 태그를 추가한다. 방문일과 태그는 필수가 아니다.
- `POST /api/place-reviews`의 SAVE에 `tip: {content, visitDate, tags}`를 전달한다. `tip:null`은 기존 팁 제거, tip 필드 생략은 기존 팁 유지(구형 클라이언트 호환)다. 사진·후기·팁을 한 트랜잭션에서 저장하고 후기 삭제 시 팁과 태그도 함께 삭제한다.
- `GET /api/place-reviews`의 `filter=tips`는 팁이 있는 후기만 5개씩 조회한다. 응답에는 tip, tipTags, legacyTips가 추가된다. 별점 집계에 기존 노트를 넣거나 임의 별점을 만들지 않는다.
- `/travel-notes`는 TRAVEL_NOTE와 PLACE_REVIEW_TIP를 통합한 공개 팁 목록이다. 10개 단위 페이지, 장소·지역·제목·팁 검색, 태그, 최근 수정·방문·기존 메모 도움 수 정렬을 지원한다. 새 팁은 후기 별점을, 기존 글은 별점 없는 여행자 메모 표시를 사용한다. `/travel-notes/review?placeId=...`에서 해당 장소의 후기와 팁을 읽는다.
- 기존 글·수정·신고·관리 데이터와 URL은 보존한다. 일반 화면에서 별도 노트 작성기를 제공하지 않으며 기존 수정기는 유지한다. 장소별 후기 하단에서도 기존 메모를 최대 5개 연결한다. 숨긴 메모와 비활성 작성자의 글은 제외한다.
- 새 `PLACE_REVIEW_TIP`, `PLACE_REVIEW_TIP_TAG` 테이블은 `src/main/resources/db/reviews.sql`의 CREATE TABLE IF NOT EXISTS로 추가한다. 서버 재시작 후 Database.initialize에서 적용하며 기존 데이터는 변경하지 않는다. 기존 TRAVEL_NOTE의 수동 마이그레이션 정책은 그대로다.
- H2에서 통합 목록·태그·검색·구형 요청 호환·트랜잭션 롤백·권한·삭제 연쇄, 실제 JSP 렌더링과 텍스트 이스케이프, Node에서 선택형 팁·필터·사진 흐름을 검증한다. 아래는 기존 메모 관리 API에 대한 참고 문서다.

## 구조와 구현 범위

기존 Java 17 / Jakarta Servlet 6 / JSP·JSTL / JDBC / MySQL 8 구조를 유지한다. 기존 TRAVEL_NOTE는 원본 보존을 위해 별도로 유지하되, 새 작성과 읽기 경험은 후기에 통합한다. 로그인은 기존 User 세션과 csrfToken을 재사용한다.

목록·상세·작성·수정·삭제, 장소/지역/제목 검색, 7개 태그, 10개 단위 페이지, 최신 작성/최근 방문/도움 수 정렬을 제공한다. 방문 날짜는 한국 시간 기준 오늘까지이며 작성·수정 날짜와 구분한다. 장소명·지역은 요청값 대신 선택한 `TOURISM_PLACE`와 `TOURISM_REGION`에서 가져와 당시 정보로 보존한다. 기존 여행지 데이터가 있으므로 임의 장소 입력은 제공하지 않는다.

`APP_USER.USER_ROLE`의 `ADMIN` 역할과 제약을 쓴다. 이 역할을 매 요청 DB에서 확인하는 신고 관리 화면을 추가했다. 같은 신고는 관리자 콘솔 **신고 관리**(`/admin/reports`)에서도 처리할 수 있다(같은 `moderate` 규칙 사용, [관리자 콘솔](admin-console.md)). 관리자 지정·해제는 관리자 콘솔의 회원 관리에서 **기존 관리자만** 할 수 있고, 자기 자신의 역할은 바꿀 수 없다. 관리자가 한 명도 없다면 운영 담당자가 기존 계정 중 담당자를 정해 DB에서 첫 관리자를 지정하는 절차가 먼저 필요하다. 일반 사용자는 관리자 권한을 스스로 얻을 수 없다.

기존 종이색·라임 강조색·Noto Sans KR·상단 내비게이션을 사용한다. 좁은 화면에서는 카드·내용 영역을 한 열로 표시하고 내비게이션을 줄바꿈한다. 여행지 선택에는 JavaScript가 필요하지만 저장과 관리 작업에는 일반 POST 폼도 제공한다. 오류가 발생한 작성·수정 폼은 사용자가 입력한 값을 유지한다.

## 화면과 API

| 주소 | 용도 |
|---|---|
| `/travel-notes` | 공개 목록 (`q`, `tag`, `sort`, `page`) |
| `/travel-notes/view?id=POST_ID` | 공개 상세 |
| `/travel-notes/new` | 작성; `placeId`로 기존 여행지 미리 선택 가능 |
| `/travel-notes/edit?id=POST_ID` | 작성자 전용 수정 |
| `/travel-notes/admin?status=OPEN` | 관리자 신고 목록; `OPEN`, `RESOLVED`, `DISMISSED`, `ALL` |
| `/travel-notes/admin-view?id=POST_ID` | 관리자 확인·숨김·복구 |
| `POST /travel-notes/action` | 일반 폼; 세션 `_csrf` 확인 |
| `/api/travel-notes` | 아래 GET/POST JSON API |

API GET의 `action`은 `LIST`(기본), `DETAIL&id=...`, `PLACES&q=...`, `REPORTS&status=...&page=...`이다. POST는 JSON이며 기존 `ApiFilter`가 `X-CSRF-Token`을 검사한다. 사용자 ID·역할은 세션과 DB에서만 확인한다.

| POST action | 필드 |
|---|---|
| `CREATE` | `placeId`, `title`, `visitDate`, `warning`, `tip`, `tags` |
| `UPDATE` | 작성 필드 + `postId` |
| `DELETE` | `postId` |
| `HELPFUL` | `postId`, `helpful` (원하는 상태를 나타내는 **boolean**) |
| `REPORT` | `postId`, `reason`, `detail` (빈 문자열 가능) |
| `MODERATE` | `postId`, `operation` (`HIDE`/`RESTORE`/`REPORT_STATUS`), `moderatorNote`; 상태 변경이면 `reportId`, `status` 추가 |

태그 코드는 `PARKING`, `TRANSIT`, `ENTRANCE`, `STAIRS`, `WAIT`, `COST`, `HOURS`. 신고 사유 코드는 `FALSE_INFO`, `AD`, `ABUSE`, `PRIVACY`, `OTHER`다.

제목 1~100자, 주의사항 1~3,000자, 해결 팁 1~2,000자, 방문일 1900-01-01~한국 시간 오늘, 태그 1~7개(중복 불가), 신고 설명 최대 500자, 관리 메모 1~500자다. 숫자 ID·boolean·배열 등 JSON 자료형도 확인한다. 필드 검증 오류는 HTTP 422와 `fields` 객체, 인증/권한 오류는 401/403, 비공개·없는 글은 404, DB 오류는 비밀정보를 포함하지 않는 503을 반환한다.

## DB 적용 순서

2026-10-06 사용자 승인 후 현재 연결된 `gamgam` DB에 아래 마이그레이션을 적용했다. 새 테이블 5개와 태그 7개가 생성되었으며 도움·신고의 사용자/게시글 고유 제약을 확인했다. 적용 전후 기존 사용자 6명, 지역 23개, 여행지 31,343개의 데이터 수는 동일하다. 실행 중인 서버에서 게시판 화면·목록 API·여행지 검색·기존 세션 API가 모두 HTTP 200을 반환하고 한글과 빈 게시판 안내도 정상 표시되는 것을 확인했다. 다른 DB에 설치할 때는 아래 승인·적용 절차를 따른다.

1. 운영 적용 승인을 받고 별도 개발/스테이징 DB에서 먼저 검증한다. 기존 DB 백업과 복구 가능 여부를 확인한다.
2. 기존 `APP_USER`, `TOURISM_REGION`, `TOURISM_PLACE`가 있는 MySQL 8.x인지 확인한다. 테이블 키 자료형과 InnoDB 엔진이 기존 스키마와 일치해야 한다. 이 기능을 위해 기존 초기화 SQL을 다시 실행하거나 데이터를 초기화하지 않는다.
3. 승인된 대상 DB에서 **`db/migrations/20261006_travel_notes.sql` 하나를 파일 순서대로 실행**한다. SQL 편집기에서 대상 DB를 먼저 선택한다. CLI를 사용하면 `mysql -h HOST -u USER -p DATABASE`로 접속하고 `SOURCE C:/절대경로/20261006_travel_notes.sql;`을 실행한다. 비밀번호는 프롬프트로 입력한다.
4. 5개 테이블, 7개 기본 태그, FK·고유 제약·인덱스를 확인한다. MySQL DDL은 자동 커밋되므로 실패했다면 원인을 해결하고 파일을 재실행한 뒤 스키마를 확인한다. `IF NOT EXISTS`는 이미 만들어진 테이블의 잘못된 구조를 교정하지 않는다.
5. 애플리케이션을 빌드·시작하고 사용자 두 명과 기존 관리자 역할 계정으로 아래 검증을 수행한다. 관리자가 없다면 위의 권한 지정 절차를 먼저 결정한다.

새 테이블은 `TRAVEL_NOTE`, `TRAVEL_NOTE_TAG`, `TRAVEL_NOTE_POST_TAG`, `TRAVEL_NOTE_HELPFUL`, `TRAVEL_NOTE_REPORT`다. 도움 표시는 `(POST_ID, USER_ID)` 기본키, 신고는 같은 조합의 UNIQUE 제약으로 중복 저장을 막는다. 게시글 삭제 시 연결 태그·도움·신고만 FK cascade로 삭제한다. 기존 사용자·여행지는 삭제하지 않는다.

마이그레이션은 `Database.initialize()`나 서버 시작 코드에 연결하지 않았다. 코드만 실행해도 운영 스키마가 자동 변경되지 않는다. 신규 스키마가 없으면 게시판은 오류 안내/503을 반환하며 기존 기능은 기존 경로를 사용한다. 기능을 되돌릴 때는 이전 코드로 복구하고 새 데이터·테이블은 보존한다. 자동 DROP/초기화 스크립트는 제공하지 않는다.

## 보안·동시 요청

- 모든 사용자 입력 SQL은 PreparedStatement로 바인딩하며 정렬 SQL은 서버의 고정 allowlist를 쓴다. 검색 `%`, `_`, `!`를 이스케이프해 문자 그대로 검색한다.
- 글과 장소명·별명·신고·검색어는 JSP `c:out`, JS `textContent`로 표시한다. HTML 입력은 일반 텍스트로 보존하며 HTML로 실행하지 않는다.
- JSON API와 일반 POST 폼에 세션 CSRF 검증을 적용한다. 인증은 기존 세션 `user`, 작성자·활성 계정·관리자 역할은 DB에서 확인한다. 요청의 사용자 ID나 관리자 flag는 권한에 영향을 주지 않는다.
- 쓰기는 READ COMMITTED 트랜잭션 안에서 요청 사용자→게시글 순서로 잠근다. 도움 상태를 명시적으로 설정해 같은 요청을 재시도해도 중복·반전 집계하지 않는다. 클라이언트에서도 진행 중 버튼을 잠근다. 반대 상태 요청은 DB에서 직렬화한다.
- 신고 재전송은 기존 기록을 그대로 유지한다. 처리 완료를 접수 상태로 되돌리거나 설명을 덮어쓰지 않는다. 신고 수만으로 글을 숨기거나 삭제하지 않는다.
- 숨김 글과 비활성 작성자의 글은 공개 목록·상세·수정·삭제·도움·신고에서 제외한다. 관리자도 공개 상세 URL로는 숨김 글을 볼 수 없고 별도의 권한 확인 화면을 사용한다.
- 신고 상태와 숨김은 별도 변경이다. 관리 사유·담당 사용자·처리 시각을 저장한다. 숨김/복구에는 최근 관리 사유가 기록되며 별도 전체 감사 이력 테이블은 없다.

## 실행과 검증

기존 `.env` 또는 환경변수 설정을 유지한다. 비밀정보를 새 소스·SQL에 추가하지 않았다. 마이그레이션 적용 후 `run.bat`를 실행하고 기본 개발 주소 `http://localhost:8080/gogo/travel-notes`에 접속한다. 포트를 변경했다면 기존 실행 스크립트 설정을 따른다. 표준 빌드는 `mvn package`이며 결과는 `target/gogo.war`다.

```powershell
mvn test
node --test tools/travel-notes.test.cjs
# 기존 JS 회귀 테스트까지 실행
$tests = @(Get-ChildItem tools -Filter '*.test.cjs' | ForEach-Object { $_.FullName })
node --test @tests
```

게시판 테스트는 설정 파일의 실제 DB를 사용하지 않는다. H2 MySQL 호환 모드에 기존 테이블의 최소 fixture와 **실제 신규 마이그레이션 파일**을 적용한다. H2에는 지원하지 않는 MySQL `SET NAMES`·엔진·문자셋 지정만 제거한다. HTTP 테스트는 임의의 로컬 포트에 기존 Jetty/JSP를 실행하고 주입된 H2 DAO만 연결한다. 운영 Servlet의 annotation 검색은 비활성화하고 기존 `/api/session` GET만 연결한다. 테스트용 로그인 endpoint는 테스트 코드에만 있고 WAR에 포함되지 않는다.

검증 항목: CRUD/작성자 권한, 비로그인과 CSRF, 실제 JSP 전체 렌더링과 HTML 이스케이프, 잘못된 날짜·한국 시간 경계·필드별 검증, 폼 입력 보존, 장소 검색·정식 데이터 연결, 조건 유지/페이지/빈 결과/정렬, 도움·신고 동시 요청 및 DB 고유 제약, 신고 처리 유지, 관리자 역할 변경, 숨김 URL 차단과 복구, 비활성 사용자, 기존 로그인 세션과 CSRF 호환성, 기존 Java/JS 회귀 테스트.

**실행하지 않은 검증과 남은 운영 작업:** 실제 MySQL에서 게시글 작성·수정·삭제와 동시 요청의 잠금·정렬 동작, 실제 계정으로 로그인/회원가입·여행 추천의 HTTP/DB 통합 테스트, 실제 모바일 브라우저 시각 확인. 이번 승인은 게시판 스키마와 기본 태그 적용 범위이므로 실제 DB에 테스트 계정이나 테스트 게시글을 만들지 않았다. H2/격리 HTTP 통과가 실제 MySQL 쓰기 통합 검증을 대신하지 않는다.

2026-10-06 검증 결과: Java 183개 중 173개 통과·기존 통합 테스트 10개 생략, Node 105개 중 66개 통과·기존 브라우저/서버 통합 테스트 39개 생략. 신규 게시판 Java 28개와 JS 7개는 모두 통과했다. `mvn package` 성공 및 WAR에 H2/테스트용 Jetty 라이브러리가 포함되지 않는 것을 확인했다.

## 변경 파일 목록

- `pom.xml`: H2와 기존 Jetty의 JSP 테스트용 의존성만 추가(WAR 제외).
- `db/migrations/20261006_travel_notes.sql`: 추가형 MySQL 스키마·태그 seed.
- `src/main/java/com/gogo/repository/TravelNoteRepository.java`: JDBC DAO, 소유권·역할 확인, 검색·트랜잭션.
- `src/main/java/com/gogo/service/TravelNoteService.java`: 필드·날짜·검색·작업 검증.
- `src/main/java/com/gogo/controller/TravelNoteServlet.java`, `TravelNoteApiServlet.java`: JSP/JSON 요청 연결.
- `src/main/webapp/WEB-INF/views/travel-note-{list,detail,form,admin,error}.jsp`: 새 화면 5개.
- `src/main/webapp/WEB-INF/views/partials/travel-note-{top,bottom,query}.jspf`: 공통 레이아웃·조건 유지.
- `src/main/webapp/WEB-INF/views/{home,dart,tarot,route,volley,error}.jsp`: 공통 메뉴 링크.
- `src/main/webapp/assets/css/travel-notes.css`, `assets/js/travel-notes.js`: 반응형 화면·요청·검색.
- `src/main/webapp/assets/css/app.css`: 좁은 화면 공통 메뉴 줄바꿈.
- `src/test/java/com/gogo/repository/TravelNoteFixture.java`, `TravelNoteRepositoryTest.java`: 격리 DB·제약·권한·동시성.
- `src/test/java/com/gogo/service/TravelNoteServiceTest.java`: 입력 검증.
- `src/test/java/com/gogo/controller/TravelNoteHttpTest.java`, `src/test/resources/travel-notes-web.xml`: 격리 실제 Servlet/JSP/필터 검증.
- `tools/travel-notes.test.cjs`: 연속 클릭·입력 보존·안전한 장소 표시·조건 유지.
- `README.md`, `docs/travel-notes.md`: 사용·적용·검증 안내.
