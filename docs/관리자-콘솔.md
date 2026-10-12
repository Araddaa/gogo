# 관리자 콘솔 (`/admin`)

서비스 운영자가 서버 상태, 트래픽, 회원, 신고, 기능 설정을 한곳에서 관리하는 화면입니다. 사이트 화면과 따로 왼쪽 메뉴·위쪽 막대가 있는 업무용 레이아웃을 씁니다.

## 들어가는 법과 권한

- **메뉴**: 관리자 계정으로 로그인하면 사이트 위쪽 메뉴 끝에 **관리** 링크가 보입니다. 주소로 바로 열어도 됩니다: `http://localhost:8080/gogo/admin`
- **권한**: `APP_USER.USER_ROLE='ADMIN'`이고 활성(`IS_ACTIVE=1`)인 계정만 들어옵니다. 화면을 열 때와 작업할 때마다 DB에서 다시 확인합니다.
  - 로그인하지 않았으면 로그인 화면(`/#archive`)으로 보냅니다.
  - 관리자가 아니면 **404**로 답해 화면이 있다는 사실도 드러내지 않습니다.
  - DB를 읽지 못하면 503입니다.
- **첫 관리자 지정**: 관리자가 한 명도 없을 때만 DB에서 직접 지정합니다. 그 뒤로는 콘솔의 회원 관리에서 지정·해제합니다.
  ```sql
  UPDATE APP_USER SET USER_ROLE='ADMIN' WHERE LOGIN_ID='아이디' AND IS_ACTIVE=1;
  ```
- **메뉴 링크 표시**: 로그인할 때(자동 로그인 복원 포함) 한 번 역할을 읽어 세션에 기억합니다(`AdminAccess`, 세션 속성 `admin`). 다른 관리자가 권한을 바꾸면 그 회원의 열린 세션에도 바로 반영합니다(`SessionRegistry.setUserAttribute`). 이 값은 링크 표시용일 뿐이고 권한 판단에는 쓰지 않습니다. `GET /api/session`과 로그인 응답에도 `admin`(true/false)이 들어 있어 시작 화면이 링크를 켜고 끕니다.
- **서버 재시작**: 보안상 웹에서는 하지 않습니다. 서버 PC의 `run.bat` 창에서 Enter를 누릅니다.

## 화면

| 주소 | 메뉴 | 내용 |
|---|---|---|
| `/admin` | 대시보드 | 오늘 방문자·활성 회원(오늘·7일 가입)·지금 접속·처리 대기 신고·서버 오류 카드, 최근 14일 신규 가입 차트, 서비스 상태, 최근 가입 회원, 콘텐츠 현황, 기능 설정 요약, 최근 관리 활동 |
| `/admin/traffic` | 트래픽 | 아래 [트래픽](#트래픽) 참고 |
| `/admin/users` | 회원 관리 | 전체·관리자·활성·비활성 탭(`filter=all·admin·active·inactive`)과 건수, 아이디·별명 검색(`q`), 회원별 후기·여행 팁·보관 수, 20명씩 페이지(`page`). 행의 ⋯ 메뉴로 관리자 지정·해제, 모든 기기 로그아웃, 비활성화·다시 활성화 |
| `/admin/reports` | 신고 관리 | **게시판 신고**(`status=OPEN·RESOLVED·DISMISSED·ALL`): 행을 펼쳐 처리 완료·반려·대기로 되돌리기, 게시글 숨기기·다시 공개(처리 메모 필수). **후기 신고**(`tab=review`): 후기별로 묶은 접수 내역(신고 수, 최근 사유 3개). 후기 신고에는 처리 상태가 없어 목록만 보여줍니다 |
| `/admin/system` | 서버 모니터링 | DB·타로 AI(8081)·감감이 대화(8083)·추천 모델(8084) 상태, 실행 환경, 실시간 접속, 데이터 현황, 작업, 최근 서버 오류 50건 |
| `/admin/features` | 기능 설정 | 기능 스위치(아래), 실제 서버 설정 값(비밀값은 설정 여부만) |
| `/admin/logs` | 감사 로그 | 관리자 작업 기록, 작업 종류 필터(`type`), 30건씩 페이지 |

대시보드·트래픽·서버 모니터링은 **30초 자동 새로고침**을 켤 수 있습니다(브라우저에 기억, 입력 중이거나 창이 열려 있으면 미룸). 차트는 마우스·키보드로 값을 보고 **표로 보기**로 바꿀 수 있습니다.

## 작업 (`POST /admin/action`)

모든 작업은 일반 폼 POST이며 세션 CSRF 토큰(`_csrf`)을 확인합니다. 처리 뒤 `303`으로 원래 화면(같은 필터·검색·페이지)에 돌아오므로 새로고침해도 다시 실행되지 않습니다. 결과는 화면 오른쪽 아래 알림으로 보여 줍니다. 위험한 작업은 확인 창을 거칩니다.

| `action` | 추가 값 | 동작 |
|---|---|---|
| `USER_ROLE` | `userId`, `role=ADMIN·USER` | 관리자 지정·해제. 비활성 계정은 지정 불가 |
| `USER_ACTIVE` | `userId`, `active=true·false` | 비활성화하면 자동 로그인 토큰을 지우고 접속 중인 세션을 끊음 |
| `USER_LOGOUT` | `userId` | 모든 기기에서 로그아웃(자동 로그인 포함) |
| `NOTE_REPORT` | `postId`, `reportId`, `status=RESOLVED·DISMISSED·OPEN`, `note` | 게시판 신고 처리 상태 기록 |
| `NOTE_VISIBILITY` | `postId`, `operation=HIDE·RESTORE`, `note` | 게시글 숨기기·다시 공개 |
| `SWITCH` | `key`, `value=on·off·default` | 기능 스위치 변경. `default`는 관리자 설정을 지우고 `.env` 값으로 되돌림 |
| `RELOAD_SETTINGS` | - | 저장된 기능 스위치를 DB에서 다시 읽음 |
| `RUN_BACKFILL` | - | 음식점 정보 채우기를 지금 백그라운드로 시작(이미 돌고 있으면 409) |
| `CLEAR_ERRORS` | - | 서버 오류 기록을 비움 |

- **내 계정 보호**: 자기 자신의 권한·상태는 바꿀 수 없습니다(다른 관리자가 해야 함). 그래서 마지막 관리자가 스스로 잠기는 일이 없습니다.
- **감사 로그**: 위 작업은 모두 `ADMIN_ACTION_LOG`에 남습니다(누가, 언제, 무엇을). 비밀값이나 게시글 본문은 남기지 않습니다. 기록 저장이 실패해도 작업 자체는 성공으로 처리합니다.
- 게시판 신고 처리는 게시판의 기존 규칙(`TravelNoteRepository.moderate`)을 그대로 씁니다. `/travel-notes/admin` 화면도 계속 쓸 수 있습니다.

## 기능 설정

| 스위치 | 키 | 기본값 | 꺼지면 |
|---|---|---|---|
| 타로 AI 해설 | `GOGO_SLM_ENABLED` | 꺼짐 | 타로 결과를 규칙 기반 해석으로 만듦 |
| 감감이 AI 대화 | `GOGO_MASCOT_SLM_ENABLED` | 꺼짐 | 감감이가 정해진 안내 문구로 답함 |
| 감감이 웹 검색 | `GOGO_MASCOT_WEB_SEARCH_ENABLED` | 꺼짐 | 감감이가 웹 검색을 참고하지 않음 |
| 음식점 정보 자동 채우기 | `GOGO_FOOD_INFO_BACKFILL` | 켜짐 | 3시간마다 도는 채우기 회차를 건너뜀 |

- **값이 정해지는 순서**: 관리자 설정(`APP_SETTING`) → 운영체제 환경변수 → `.env` → 기본값. `Database.settings()`가 이 순서로 합치므로, 설정을 읽는 모든 기능에 서버 재시작 없이 바로 적용됩니다.
- **저장과 캐시**: 바꾼 값은 `APP_SETTING`에 저장해 재시작 뒤에도 유지됩니다. 서버는 이 표를 처음 한 번 읽어 메모리에 두고, 이 서버의 콘솔에서 바꿀 때만 다시 읽습니다. 같은 DB를 쓰는 **다른 서버**나 SQL로 직접 바꾼 값은 그 서버가 다시 켜지거나 그 서버 콘솔에서 **기능 설정 다시 읽기**(서버 모니터링 → 작업)를 누를 때 적용됩니다. DB를 읽지 못하면 관리자 설정 없이 `.env` 값으로 동작하고 1분 뒤 다시 시도합니다.
- **AI 서버는 따로 켜야 함**: 스위치는 웹 서버가 AI 서버를 *부를지*만 정합니다. 타로 AI(8081)는 직접 띄워야 하고([ai/README.md](../ai/README.md)), 감감이 서버(8083·8084)는 `run.bat`이 시작할 때 **`.env`·환경변수의** `GOGO_MASCOT_SLM_ENABLED`만 보고 켭니다. 그래서 `.env`가 `false`인 PC에서 콘솔로 감감이 AI 대화를 켜도 서버가 떠 있지 않아 기본 안내로 답합니다. 서비스 상태(대시보드·서버 모니터링)에서 "응답 없음"으로 확인할 수 있습니다.
- **바꿀 수 없는 값**: 위 4개 키만 바꿀 수 있습니다. DB 주소·계정·API 키 같은 비밀값은 서버 PC의 `.env`에서 바꿉니다.
- **음식점 정보 채우기**: `TOUR_API_KEY`와 DB 설정이 있으면 서버 시작 시 예약하고, 회차마다 스위치를 확인합니다. 그래서 콘솔에서 끄고 켜는 것이 바로 반영됩니다. **지금 실행**은 스위치와 상관없이 한 번 돌립니다.

## 트래픽

`TrafficFilter`가 요청마다 경로·메서드·상태·응답 시간을 `TrafficStats`에 셉니다.

| 지표 | 정의 |
|---|---|
| 요청 | 세는 대상의 모든 요청 |
| 페이지뷰 | 사람이 연 화면: `GET`이고 2xx로 끝났고 `/api/`가 아닌 요청 |
| API 호출 | `/api/`로 시작하는 요청 |
| 기타 | 폼 전송(POST), 이동(3xx), 오류로 끝난 화면 요청 |
| 봇 | User-Agent가 없거나 bot·crawl·spider·curl·python 같은 자동화 도구인 요청. 방문자·페이지뷰·많이 본 화면에서 빼고 따로 셈 |
| 방문자 | 봇이 아닌 (IP, User-Agent) 조합. 하루마다 새로 만드는 무작위 값과 섞은 해시로만 구분하고 수만 저장 |
| 4xx·5xx | 응답 상태. 로그인이 필요한 API에 손님이 접근한 401처럼 `ApiFilter`가 답하는 오류는 그 상태 그대로 셈 |
| 평균 응답·p95 | 최근 1시간. p95는 50·100·250·500ms·1·2.5초 구간으로 센 근삿값 |

- **세지 않는 요청**: 정적 파일(`/assets/`, `/favicon.ico`), 관리자 콘솔(`/admin`), 개발자 화면(`/dev`), 오류 화면(`/errors/`).
- **화면**: 오늘 방문자·페이지뷰, 분당 요청(최근 5분), 평균 응답·p95와 서버 오류율(최근 1시간), 최근 24시간 시간대별 페이지뷰, 최근 14일 일별 방문자, 최근 60분 분당 요청, 오늘 요청 구성, 많이 본 화면 15개(숫자·UUID로 된 주소 조각은 `:id`로 묶음, 경로는 300개까지 따로 세고 나머지는 `(기타)`).
- **저장**:
  - 분 단위(최근 60분)와 많이 본 화면은 메모리에만 있어 서버를 다시 켜면 비워집니다.
  - 시간별·일별 합계는 5분마다, 대시보드·트래픽 화면을 열 때, 서버가 꺼질 때 DB에 **더해서** 저장합니다(`TRAFFIC_HOURLY`, `TRAFFIC_DAILY`). 저장에 실패하면 메모리에 두었다가 다음에 다시 더합니다.
  - 방문자 수는 더하지 않고 큰 값을 남깁니다. 서버를 재시작한 시간·날짜는 재시작 전후 중 큰 값이라 실제보다 조금 적을 수 있습니다.
  - 시간별 기록은 400일이 지나면 지웁니다.
- **개인정보**: IP 주소와 User-Agent는 DB에도 로그에도 남기지 않습니다. 방문자 구분에 쓰는 무작위 값은 메모리에만 있고 날짜가 바뀌면 새로 만듭니다.

## 데이터베이스

모두 `src/main/resources/db/init.sql`에 `CREATE TABLE IF NOT EXISTS`로 있어, 서버가 처음 DB를 쓸 때(`Database.initialize()`) 없으면 만듭니다. 기존 테이블은 바꾸지 않습니다.

| 테이블 | 열 | 내용 |
|---|---|---|
| `APP_SETTING` | `SETTING_KEY`(PK), `SETTING_VALUE`, `UPDATED_BY`, `UPDATED_AT` | 기능 스위치의 관리자 설정 |
| `ADMIN_ACTION_LOG` | `LOG_ID`(PK), `ADMIN_ID`, `ACTION`, `DETAIL`(300자), `CREATED_AT` | 감사 로그 |
| `TRAFFIC_HOURLY` | `HOUR_START`(PK), `REQUESTS`, `PAGE_VIEWS`, `API_CALLS`, `BOT_REQUESTS`, `ERRORS_4XX`, `ERRORS_5XX`, `TOTAL_MS`, `VISITORS` | 시간별 트래픽 합계(서울 시간) |
| `TRAFFIC_DAILY` | `VISIT_DATE`(PK), `VISITORS` | 하루 방문자 수 |

## 개발자 화면(`/dev`)과의 차이

| | 개발자 화면 `/dev` | 관리자 콘솔 `/admin` |
|---|---|---|
| 누가 | 서버 PC에서 직접 접속한 사람(로그인 불필요) | 관리자 계정 |
| 어디서 | `127.0.0.1`·`::1`, 프록시 경유 차단 | 서버에 접속할 수 있는 곳 어디서나 |
| 할 수 있는 일 | 보기만 | 보기와 작업(회원·신고·기능 설정·서버 작업) |
| 끄기 | `GOGO_DEV_DASHBOARD=false` | 관리자 계정이 없으면 아무도 못 들어옴 |

## 구현 파일

| 파일 | 역할 |
|---|---|
| `controller/AdminServlet.java` | 화면 라우팅, 권한 확인, 작업 처리, 돌아갈 주소 |
| `controller/AdminChart.java` | 막대 차트 값(축 최댓값, 표시할 숫자) |
| `controller/AdminTraffic.java` | 트래픽 화면·대시보드 방문자 값 |
| `repository/AdminRepository.java` | 대시보드 집계, 회원 목록·변경, 신고 집계, 감사 로그 |
| `repository/TrafficRepository.java` | 트래픽 합계 저장·조회 |
| `config/AdminAccess.java` | 세션의 관리자 표시(메뉴 링크) |
| `config/FeatureSwitches.java` | 기능 스위치 목록, 저장·캐시, 값 출처 |
| `config/TrafficFilter.java` | 요청 세기, 5분마다 저장하는 리스너(`TrafficFilter.Flusher`) |
| `service/TrafficStats.java` | 메모리 집계(분·시간·경로·방문자) |
| `views/admin/*.jsp`, `_top.jspf`·`_bottom.jspf`·`_chart.jspf`·`_pager.jspf` | 화면과 공통 틀 |
| `assets/css/admin.css`, `assets/js/admin.js` | 콘솔 스타일, 메뉴·확인 창·알림·차트 툴팁·자동 새로고침 |

## 테스트

| 테스트 | 확인하는 것 |
|---|---|
| `AdminRepositoryTest` | 관리자 판정, 검색(와일드카드 그대로), 필터·건수, 활동 수, 서울 기준 가입 추이, 권한·상태 변경과 자동 로그인 삭제, 감사 로그, 선택 테이블이 없을 때 |
| `AdminServletTest` | 허용된 화면 주소, 돌아갈 주소에서 모르는 값·외부 주소 제거, 차트 축 |
| `FeatureSwitchesTest` | 관리자 설정 > `.env` > 기본값, 비밀값 변경 거부 |
| `TrafficStatsTest` | 페이지뷰·API·봇·오류 구분, 경로 묶기, 저장 실패 후 다시 보내기, 자정 넘김, 60분 창, p95 |
| `TrafficRepositoryTest` | `init.sql`의 실제 DDL로 합계 더하기와 방문자 큰 값 유지 |
| `TrafficFilterTest` | `ApiFilter`가 답하는 401을 4xx로 세기, 세지 않는 경로 |

DB 테스트는 H2(MySQL 호환 모드)를 써서 `.env`의 실제 DB에 접속하지 않습니다.
