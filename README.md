# 감감 (gogo)

전국 관광지를 게임으로 발견하는 JSP/Servlet 웹 프로젝트입니다. 다트·룰렛·여행 스토리·타로 게임으로 여행지를 추천받고, 날짜별 여행 루트와 지도까지 한 번에 짭니다. 숨은 게임 "감귤 배구"에는 온라인 대전도 있습니다.

- 전국 17개 시·도, 실제 관광지·음식점·카페 **31,343곳** (한국관광공사 TourAPI 등)
- 회원가입·로그인, 비회원 세션, 추천 결과 보관과 방문 상태, 마이페이지
- 실제 MySQL 연결, 서버에서 판정하는 게임, 보안 점검 반영
- 여행 실패담·주의사항 공유 게시판 (`/travel-notes`): [기능·DB 적용·검증 안내](docs/travel-notes.md). 신규 스키마는 별도 승인 후 수동 적용합니다.
- 관리자 콘솔 (`/admin`): 대시보드, 트래픽, 회원·신고 관리, 서버 모니터링, 기능 설정, 감사 로그. [자세한 안내](docs/admin-console.md)

## 목차

1. [기술 스택](#기술-스택)
2. [기능 전체](#기능-전체)
3. [페이지 주소 (JSP)](#페이지-주소-jsp)
4. [JSON API](#json-api)
5. [WebSocket API (감귤 배구 온라인)](#websocket-api-감귤-배구-온라인)
6. [외부 API·서비스·데이터 출처](#외부-api서비스데이터-출처)
7. [데이터베이스](#데이터베이스)
8. [설정과 환경변수](#설정과-환경변수)
9. [관리자 콘솔](#관리자-콘솔)
10. [개발자 화면](#개발자-화면)
11. [보안](#보안)
12. [실행과 빌드](#실행과-빌드)
13. [데이터 적재 배치와 도구](#데이터-적재-배치와-도구)
14. [테스트](#테스트)
15. [디렉터리](#디렉터리)
16. [문서](#문서)

## 기술 스택

타로 SLM 확장: [AI 폴더 · CPU 학습·평가·서비스 연동 안내](ai/README.md). 기능 플래그는 기본적으로 꺼져 있으며 검수·품질 평가 이후 활성화합니다.

| 구분 | 사용 기술 |
|---|---|
| 언어 | Java 17 이상 (컴파일 대상 17), JavaScript(브라우저, Node 테스트) |
| 웹 | Jakarta Servlet 6.0, JSP, JSTL 3.0(`jakarta.tags.core`·`functions`, WAR에 포함), Jakarta WebSocket 2.1 |
| 서버 | 배포: Apache Tomcat 10.1 · 개발: Jetty 12(ee10) Maven 플러그인(`jetty-rewrite`, `jetty-ee10-websocket-jakarta-server`) |
| 데이터 | MySQL 8.x, MySQL Connector/J 9.7, JDBC(연결 풀 없이 요청마다 열고 닫음), Gson 2.13 |
| 지도·화면 | Leaflet 1.9.4(cdnjs), OpenStreetMap 타일, 서버에서 그리는 SVG 지도, Canvas(감귤 배구), Web Audio(효과음) |
| 테스트 | JUnit 5.10, Node 내장 테스트(`node --test`), 헤드리스 Chrome(수동 화면 검증) |
| 빌드 | Maven 3.9 이상, `maven-war-plugin` → `target/gogo.war` |

> 수업에서 Tomcat 9를 지정했다면 `javax.servlet` 계열로 **팀 전체를 함께** 변경해야 합니다. Tomcat 9 코드와 Tomcat 10.1 코드를 섞지 마세요.

## 기능 전체

### 시작과 여행 준비 (`/`, 한 페이지 앱: `home.jsp` + `app.js`)

- **시작 화면** (`screen-start`): 여행지 사진 슬라이드(7초마다 넘김, 불러오지 못한 사진은 건너뜀, 동작 줄이기 설정이면 멈춤). 로그인하고 시작하거나 비회원으로 시작합니다.
- **취향 설정** (`screen-preferences`): 8개 테마(자연·도시·바다·음식·카페·문화·액티비티·휴식) 중 3개 이상을 고르면 추천 점수에 반영합니다. 로그인하면 DB에도 저장합니다.
- **여행 조건** (`screen-conditions`): 여행 지역(시·도), 제외 지역, 테마, 기간, 동행, 예산, 여행 스타일, 이동 수단. 지역·테마·제외 지역은 추천 범위에, 기간·스타일·이동 수단은 여행 루트에 쓰입니다.
- **게임 라운지** (`screen-games`): 네 가지 게임 중 하나를 고릅니다.

### 게임

| 게임 | 방식 | 주소·구현 |
|---|---|---|
| **다트 여행 지도** | 지도 아래 발사대의 다트를 당겼다 놓아 전국 시·군·구(255곳) 지도에 세 발을 던집니다. 서버가 손 떨림을 더해 꽂힌 곳을 판정하고, 여행 티켓을 발급하고, 다트 여권에 도장을 찍습니다. 세 장 중 한 장을 고르면 그 시·도를 추천합니다. 조준 없이 "운에 맡기기"도 있습니다. | `/dart` (JSP, 서버 판정) |
| **지역 룰렛** | 룰렛을 돌리다 STOP을 누르면 서버가 지역을 추첨하고, 바늘이 그 칸에 정확히 멈춥니다. | `screen-roulette`, `/api/roulette` |
| **여행 스토리** | 4개 챕터 12장면에서 둘 중 하나를 고르면, 서버가 EI/SN/TF/JP 점수로 여행 성향(MBTI형 놀이)을 정해 테마를 추천합니다. | `screen-mbti` |
| **여행 타로** | 실제 타로 78장(메이저 22 + 마이너 56)을 직접 섞고, 세 더미로 떼고, 부채꼴에서 세 장을 뽑아 순서대로 뒤집습니다. 정·역방향이 있고, 칸 무게(1 : 1.5 : 2)로 테마를 정합니다. 카드 그림은 클래식·귀여운 두 가지이며, AI로 생성한 그림이라는 반투명 표시를 붙였습니다. | `/tarot` (JSP, 서버 판정) |

### 추천과 결과

- **추천** (`/api/recommendations`): 게임 결과(지역·테마·다트 지점)와 여행 조건으로 후보를 거르고, 취향 점수와 게임 점수로 12곳을 고릅니다.
  - 음식·카페는 3곳까지만 넣습니다(음식·카페 테마를 골랐으면 제한 없음).
  - 다트는 꽂힌 지점에서 60km 안을 가까운 순으로 앞에 둡니다.
  - 점수가 같으면 요청마다 새로 섞어서, 같은 곳만 반복되지 않게 합니다.
- **추천 결과** (`screen-result`): 대표 여행지, 추천 이유, 테마 태그, 12곳 카드를 보여줍니다.
  - 사진이 있는 장소는 대표 사진을 보여줍니다. 한국관광공사 사진에는 출처를 표시하고, 사진이 없으면 테마 일러스트를 씁니다.
- **장소 상세** (`place-dialog`): 주소, 테마, 카카오맵 링크, 원본 안내 링크(한국관광공사·비짓부산·공공데이터포털)를 보여줍니다.
- **보관함** (`screen-archive`, 로그인 필요): 추천 결과를 보관하고, 가고 싶어요·다녀왔어요 상태를 바꾸거나 삭제합니다.
- **마이페이지** (`screen-mypage`, 로그인 필요): 취향, 여행 성향, 여행 스타일·이동 수단, 보관·방문 수를 봅니다. 계정 창(`account-dialog`)에서 아이디 변경, 비밀번호 변경, 회원 탈퇴를 합니다(현재 비밀번호 확인, 다른 기기 세션 종료).
- **로그인·회원가입** (`login-dialog`): 아이디 기억과 30일 자동 로그인을 선택할 수 있습니다. 비밀번호 입력란은 브라우저의 비밀번호 관리자 자동완성을 지원하며, 앱은 비밀번호를 브라우저 저장소에 저장하지 않습니다. 자동 로그인은 HttpOnly 쿠키의 임의 토큰으로 복원하고 DB에는 토큰 해시만 보관합니다. 로그아웃은 현재 기기 토큰을, 아이디·비밀번호 변경과 탈퇴는 모든 자동 로그인 토큰을 폐기합니다. `REMEMBER_LOGIN` 테이블은 기존의 추가형 DB 초기화에서 생성됩니다.

자동 로그인 검증은 `mvn test`와 `node --test tools/login-memory.test.cjs`로 실행합니다. 로컬 서버를 9088 포트에 실행한 상태에서 `mvn -Dtest=RememberMeIntegrationTest -Dgogo.auth.integration=true test`를 실행하면 실제 HTTP·DB 복원과 토큰 폐기도 검사합니다. 이 통합 테스트는 고유한 임시 계정을 만들고 종료 시 그 계정과 토큰만 삭제합니다.

### 여행 루트 (`/route`)

- **방문 수**: 여행 기간 × 여행 스타일로 정하고, 추천 후보 중 가까운 곳과 추천 순위를 함께 따져 고릅니다.
- **동선**: 최근접 이웃 → 2-opt → Or-opt 순으로 줄입니다.
- **시간표**: 날짜를 나누고, 10시 출발로 체류·이동 시간을 넣습니다.
- **상세 지도(Leaflet)**:
  - 날짜별 색 실선은 실제 도로 경로, 검은 점선은 4km 이하 구간의 실제 도보 경로입니다.
  - 도로·도보·둘 다 전환이 있고, 일정표의 번호를 누르면 지도가 그 장소로 이동합니다.
  - 도로·도보 경로는 서버가 OSRM에서 받습니다(동시 3개, 페이지당 6초, 24시간 캐시, 연속 실패 시 5분 쉬기). 받지 못하면 직선과 추정 시간을 씁니다.
- **카카오맵 길찾기 링크**: 자동차는 하루 전체와 구간별, 대중교통은 구간별로 줍니다. 전날 마지막 장소에서 다음 날 첫 장소로 가는 아침 이동 구간에도 링크가 있습니다.
- **출발지 바꾸기**: 방문지나 남은 후보에서 "여기서 출발"로 다시 짭니다. 보관한 결과로도 짤 수 있습니다(`?saved=`).

### 숨은 게임: 감귤 배구 (`/volley`)

- **들어가는 법**: 메뉴에는 없습니다(이스터 에그, `easter.js`). 홈·다트·타로·루트·오류 페이지에서 `p` `i` `k` `a`를 누르거나, 코나미 커맨드(↑↑↓↓←→←→BA)를 입력하거나, 왼쪽 위 ㄱㄱ 로고를 빠르게 5번 누릅니다.
- **게임**: 1997년 프리웨어 "피카츄 배구"의 규칙을 따른 오마주로, 캐릭터는 감 vs 귤입니다. Canvas로 그리고, 경기장은 432×304, 7점 또는 15점 승부입니다.
- **혼자 하기(컴퓨터)**:
  - **쉬움**은 떨어질 곳을 예측하는 방식입니다.
  - **보통·어려움·고수**는 서는 자리, 점프 시각, 스파이크 방향, 다이빙을 같은 물리로 미리 시뮬레이션해서, 상대가 닿지 못할 곳을 고릅니다.
- **플레이어 어시스트** (혼자 하기, 끄기·약하게·강하게):
  - 공이 떨어질 자리를 표시하고, 몸 판정을 넓히고, 스파이크 입력을 넉넉하게 받습니다.
  - 받아 올린 공을 상대 쪽으로 조금 더 보내고, 강한 공이 넘어올 때 속도를 줄입니다.
  - 강하게에서는 받기 좋은 자리로 끌어 주고, 방향 없이 치면 스파이크를 자동 조준합니다.
- **한 기기 둘이 하기**: 감은 WASD+F, 귤은 방향키+Enter로 조작합니다.
- **온라인 대전** (서버 호스팅):
  - 방을 만들어 네 글자 코드를 공유하거나, 열린 방 목록에서 참가합니다.
  - 서버(`VolleyMatch`)가 초당 60번 판정하고, 초당 30번 두 사람에게 같은 상태를 보냅니다.
  - 브라우저는 같은 물리로 예측하고 부드럽게 보정합니다.
  - 일시정지는 누구든 걸 수 있고, 두 사람 모두 준비하면 재경기합니다.
  - 서버와 브라우저의 물리는 비트 단위로 같은지 테스트로 확인합니다.
  - 서버와 브라우저의 메시지 형식 버전이 다르면 "서버를 다시 시작해 주세요"라고 알립니다.
- **기타**: 효과음(Web Audio, 기본 꺼짐), 동작 줄이기 설정 존중, 터치 버튼, 컴퓨터 상대 전적(브라우저 저장).

### 오류 페이지 (`/errors/{상태코드}`)

400·401·403·404·405·408·409·413·415·422·429·500·502·503·504를 여행 문구로 보여줍니다. `/api/` 요청의 오류는 JSON(`{"message","code"}`)으로 답합니다. 예외 메시지·주소·요청 값은 화면에 내보내지 않습니다.

## 페이지 주소 (JSP)

모든 주소 앞에는 애플리케이션 경로 `/gogo`가 붙습니다(개발 서버에서 `/`는 `/gogo/`로 이동). JSP는 `WEB-INF/views`에 있어 직접 열 수 없고, Servlet을 거칩니다.

| 주소 | 방식 | Servlet → 화면 | 설명 |
|---|---|---|---|
| `/`, `/home` | GET | `index.jsp` → `HomeServlet` → `home.jsp` | 한 페이지 앱(시작·취향·조건·게임·결과·보관함·마이페이지) |
| `/dart` | GET | `DartServlet` → `dart.jsp` | 다트 여행 지도 |
| `/dart/throw` | POST | `DartServlet` → `dart-throw.jsp`(fetch) | 한 발 던지기. `x`,`y`(조준점) 또는 `lucky=1` |
| `/dart/choose` | POST | `DartServlet` | 고른 티켓(`ticket`)으로 추천을 만들고 `303 /#result` |
| `/dart/new` | POST | `DartServlet` | 새 판 |
| `/tarot` | GET | `TarotServlet` → `tarot.jsp` | 여행 타로 |
| `/tarot/shuffle` | POST | `TarotServlet` → `tarot-table.jsp`(fetch) | 한 번 섞기 |
| `/tarot/split` | POST | 〃 | 세 더미로 떼기 |
| `/tarot/cut` | POST | 〃 | `pile=1~3` 더미를 맨 위로 |
| `/tarot/draw` | POST | 〃 | 부채꼴 `pos=0~77` 자리 카드 뽑기 |
| `/tarot/flip` | POST | 〃 | `slot=1~3` 순서대로 뒤집기 |
| `/tarot/reversals` | POST | 〃 | `on=1/0` 역방향 읽기 |
| `/tarot/style` | POST | 〃 | `style=classic/cute` 카드 그림 선택(진행 상태 유지) |
| `/tarot/choose` | POST | `TarotServlet` | 다 읽은 세 장으로 추천을 만들고 `303 /#result` |
| `/tarot/new` | POST | `TarotServlet` | 새로 시작 |
| `/route` | GET | `RouteServlet` → `route.jsp` | 여행 루트. `?saved={id}` 보관한 결과, `?start={placeId}` 출발지 변경 |
| `/volley` | GET | `VolleyServlet` → `volley.jsp` | 감귤 배구(검색 제외 `noindex`) |
| `/errors/{4xx·5xx}` | 모두 | `ErrorServlet` → `error.jsp` | 오류 페이지(`web.xml`의 오류 페이지로도 연결) |
| `/admin` | GET | `AdminServlet` → `admin/dashboard.jsp` | 관리자 콘솔 대시보드(관리자만, 아니면 404) |
| `/admin/{traffic·users·reports·system·features·logs}` | GET | `AdminServlet` → `admin/{이름}.jsp` | 트래픽, 회원 관리, 신고 관리, 서버 모니터링, 기능 설정, 감사 로그 |
| `/admin/action` | POST | `AdminServlet` | 관리 작업(`action`, `_csrf`) 뒤 `303`으로 원래 화면 |
| `/dev` | GET | `DevServlet` → `dev.jsp` | 개발자 화면(서버 PC에서 직접 접속할 때만) |

- **CSRF**: 다트·타로·관리자 콘솔 POST는 폼의 `_csrf` 값을 세션 토큰과 비교합니다.
- **fetch와 폼 제출**: `X-Requested-With: fetch`로 보내면 바뀐 JSP 조각만 돌려주고, 일반 폼 제출이면 원래 페이지로 되돌립니다(PRG). 그래서 JavaScript가 꺼져 있어도 게임을 진행할 수 있습니다.

## JSON API

- 모든 `/api/*` 응답은 `application/json;charset=UTF-8`이며, `Cache-Control: no-store`와 `nosniff`가 붙습니다(`ApiFilter`).
- **GET이 아닌 요청**은 `X-CSRF-Token` 헤더가 필요합니다. 토큰은 `GET /api/session`으로 받습니다.
- **요청 본문**은 `application/json`, 32KB 이하, 문자열 필드는 256자 이하입니다.
- **오류 응답**은 `{"message": "..."}`와 상태 코드(400·401·403·404·405·409·413·415·422·429·503)입니다. DB 연결 실패는 `503 {"message", "code": "DATABASE_UNAVAILABLE"}`입니다.

| 메서드 | 주소 | 로그인 | 요청 | 응답 |
|---|---|---|---|---|
| GET | `/api/health` | - | - | `{"status":"ok"}` (DB 확인 없음) |
| GET | `/api/health/db` | - | - | `{"status":"ok","database":"connected"}` 또는 503. 결과를 10초 동안 재사용 |
| GET | `/api/session` | - | - | `csrfToken`, `user`, `preferences`, `tripCondition`, `lastRecommendation`, `admin`(관리자면 true, 메뉴 표시용) |
| POST | `/api/auth/register` | - | `loginId`(영문·숫자·밑줄 3~40), `password`(10~128), `nickname`(1~30) | 201 `user`, `csrfToken`, `preferences`, `admin` · 중복 아이디 409 |
| POST | `/api/auth/login` | - | `loginId`, `password` | `user`, `csrfToken`, `preferences`, `admin` · 실패 401 · 너무 많으면 429 |
| POST | `/api/auth/logout` | - | - | `{"ok":true}` (세션 종료) |
| POST | `/api/auth/change-id` | 필요 | `currentPassword`, `newLoginId` | `user` · 다른 기기 세션 종료 |
| POST | `/api/auth/change-password` | 필요 | `currentPassword`, `newPassword`, `newPasswordConfirm` | `{"ok":true}` · 모든 세션 종료 |
| POST | `/api/auth/deactivate-account` | 필요 | `currentPassword`, `confirmation: "탈퇴"` | `{"ok":true}` · 계정 비활성화, 모든 세션 종료 |
| GET | `/api/catalog` | - | - | `regions`, `provinces`, `themes`, `placeCount`, `cards` |
| POST | `/api/preferences` | - | `preferences{테마:0~2}`, `tripCondition`, `travelStyleCode`, `transportCode` | `preferences`, `persisted`(로그인이면 DB 저장) |
| POST | `/api/roulette` | - | `tripCondition`, `spinScope: PROVINCE·DISTRICT` | 당첨 `provinceCode`·`provinceName`(또는 `regionId`), 후보 목록, `rouletteToken`(10분) |
| POST | `/api/recommendations` | - | `gameType`, `gamePayload`, `tripCondition`, (`sessionPreference`) | 추천 결과(아래) |
| GET | `/api/saved-recommendations` | 필요 | (`?savedId=`) | `[{savedId, snapshot, savedAt, visitStatus}]` (최근 200개) |
| POST | `/api/saved-recommendations` | 필요 | 보관: `resultToken`, `saveKey`(8~64자) · 상태: `action: WISH·VISITED·REMOVE`, `savedId` | 보관: `savedId`, `savedAt` · 상태: `{"ok":true}` |
| GET | `/api/mypage` | 필요 | - | `user`, `preferences`, `mbtiType`, `travelStyleCode`, `transportCode`, `savedCount`, `visitedCount` |

**여행 조건(`tripCondition`) 필드**

| 필드 | 값 |
|---|---|
| `provinceCode`, `excludedProvinceCodes` | 17개 시·도 코드 |
| `excludedRegionIds` | 제외할 시·군·구 ID 배열 |
| `theme` | `NATURE`, `CITY`, `SEA`, `FOOD`, `CAFE`, `CULTURE`, `ACTIVITY`, `RELAX` |
| `periodCode` | `DAY_TRIP`, `ONE_NIGHT`, `TWO_NIGHTS`, `LONG_TRIP` |
| `companionCode` | `SOLO`, `COUPLE`, `FRIENDS`, `FAMILY`, `PET` |
| `budgetCode` | `UNDER_100K`, `UNDER_200K`, `UNDER_400K`, `OVER_400K` |
| `travelStyleCode` | `BUSY`, `BALANCED`, `RELAXED` |
| `transportCode` | `PUBLIC`, `CAR`, `RENTAL`, `ANY` |

**게임별 `gamePayload`**

| `gameType` | `gamePayload` |
|---|---|
| `DART` | `mode: PROVINCE`(`provinceCode`, 선택 `latitude`·`longitude`·`landing`) · `DISTRICT`(`regionId`) · `POINT`(`latitude`, `longitude`, `radiusKm: 5·10`) |
| `ROULETTE` | `rouletteToken` (서버가 추첨한 결과만 인정) |
| `TAROT` | `readingId` (세션의 78장 리딩, `/tarot`에서 사용) 또는 예전 8장 `cardId` |
| `MBTI` | `answers` (12개 선택, 로그인이면 성향 저장) |

**추천 결과**는 `algorithmVersion`, `resultToken`, `gameType`, `gameSummary`, `candidates`, `emptyReason`, `tripCondition`, `appliedPreference`, `createdAt`로 구성됩니다. `candidates`는 최대 12곳이고, 각 장소는 `placeId`, `name`, `address`, `latitude`, `longitude`, `themes`, `score`, `reasons`, `source`, `imageUrl`, `imageCopyrightCode` 등을 담습니다. 결과는 세션의 `lastRecommendation`에도 저장되어 보관·루트에 쓰입니다.

## WebSocket API (감귤 배구 온라인)

주소는 `ws(s)://<호스트>/gogo/ws/volley`(`VolleyEndpoint`)이고, 메시지는 모두 JSON이며 `type`으로 구분합니다. 서버가 경기를 돌리고, 브라우저는 입력만 보냅니다.

| 방향 | `type` | 내용 |
|---|---|---|
| 브라우저 → 서버 | `hello` | `name` 별명(글자·숫자로 시작, 12자 이내) |
| 〃 | `list` | 열린 방 목록 요청 |
| 〃 | `create` | `target: 7·15` 방 만들기(방장 = 감, 왼쪽) |
| 〃 | `join` | `code` 네 글자로 참가(참가자 = 귤, 오른쪽) → 서버가 경기 시작 |
| 〃 | `input` | `left`, `right`, `up`, `down`, `power` (모두 true/false) |
| 〃 | `pause` | 일시정지·이어하기 (누구든) |
| 〃 | `ready` | 경기 끝난 뒤 다시 하기 준비 (둘 다 준비하면 재경기) |
| 〃 | `leave` | 방 나가기 |
| 〃 | `ping` | 연결 유지. `t`(시각)를 보내면 `pong`으로 돌려받아 지연을 잼 |
| 서버 → 브라우저 | `rooms` | 열린 방 목록(최대 30개)과 메시지 형식 버전 `protocol`(현재 2) |
| 〃 | `created` | `code`, `target` |
| 〃 | `joined` | `code`, `target`, `opponent` (참가자에게) |
| 〃 | `peer-joined` | `opponent` (방장에게) |
| 〃 | `state` | `tick`(순서 번호), `game`(선수·공·점수·단계), `paused`, `events`(소리·연출) · 초당 30번 |
| 〃 | `ready` | 상대가 다시 하기를 골랐음 |
| 〃 | `peer-left` | `reason` (방장이 나가면 방이 없어지고, 참가자가 나가면 방장은 다시 기다림) |
| 〃 | `pong` | `t` |
| 〃 | `error` | `message` |

**보호 장치**
- **접속 제한**: 다른 사이트에서 오는 접속은 Origin을 Host와 비교해 막습니다(허용 목록은 `GOGO_ALLOWED_ORIGINS`).
- **남용 제한**: 동시 연결 400개, 연결당 초당 메시지 150개, 분당 방 만들기 10번, 메시지 4KB까지입니다. 넘으면 연결을 끊습니다(1008).
- **정리**: 90초 동안 메시지가 없으면 연결을 끊습니다. 30분 넘게 비어 있는 대기 방과 방장이 끊긴 방은 정리합니다.
- **보내기**: 연결마다 대기열을 두고 비동기로 보내며, 경기 상태는 최신 것 하나만 남깁니다.

## 외부 API·서비스·데이터 출처

| 서비스 | 주소 | 쓰는 곳 | 용도·조건 |
|---|---|---|---|
| 한국관광공사 TourAPI (국문 관광정보 KorService2 `areaBasedList2`) | `apis.data.go.kr` | `ImportTourApiPlaces` 배치 | 관광지·문화시설·레포츠·쇼핑·음식점(콘텐츠 유형 12·14·28·38·39) 적재. `TOUR_API_KEY` 필요(공공데이터포털 활용신청) |
| 공공데이터포털 전국관광지정보표준데이터 | `www.data.go.kr` (데이터 15021141) | `download-national-data.ps1`, `prepare-national-data.cjs`, 장소 상세 링크 | 첫 전국 713곳 적재 원본과 출처 링크 |
| OSRM 길찾기 (FOSSGIS 운영) | `routing.openstreetmap.de` (`routed-car`, `routed-foot`) | `RouteGeometryService` | 여행 루트의 실제 도로·도보 경로와 시간. 키 없음, 공개 서버라 호출 제한·캐시 적용 |
| OpenStreetMap 지도 타일 | `tile.openstreetmap.org`, 저작권 표기 `www.openstreetmap.org` | `route-map.js` | 여행 루트 상세 지도 배경 |
| Leaflet 1.9.4 (cdnjs) | `cdnjs.cloudflare.com` | `route.jsp` | 상세 지도 라이브러리. SRI(SHA-512) 무결성 검사 적용 |
| 카카오맵 링크 | `map.kakao.com` | `app.js`, `RouteService`, `DartTicket` | 장소 지도 보기, 자동차·대중교통 길찾기 링크(API 키 없이 링크만) |
| 한국관광공사 무장애 여행 상세 | `access.visitkorea.or.kr` | `app.js` | 장소 상세의 원본 안내 링크 |
| 비짓부산 | `www.visitbusan.net` | `app.js` | 부산 큐레이션 장소의 원본 안내 링크 |
| Wikimedia Commons | `thumb.wikimedia.org`, `commons.wikimedia.org` | `app.js` 시작 화면 | 서울·제주·경주 사진(CC0)과 출처 링크 |
| Google Fonts | `fonts.googleapis.com` | `app.css` | Noto Sans KR 글꼴 |
| 피카츄 배구 웹 복각판 | `gorisanson.github.io` | `volley.jsp` | 원작 안내 링크(오마주 표기) |
| vuski/admdongkor (통계청 SGIS 행정구역 경계 가공, CC BY 4.0) | `raw.githubusercontent.com` | `build-korea-map.mjs` | 다트·루트 지도의 시·군·구 경계 → `korea-map.json` |
| Natural Earth (퍼블릭 도메인) | `raw.githubusercontent.com` | `build-korea-map.mjs`, `download-national-data.ps1` | 주변국 윤곽 |
| OpenAI 이미지 생성 | (개발 중 오프라인 사용) | `docs/tarot-art-prompts.json`, `tools/import-tarot-art.ps1` | 타로 카드 그림 78장 × 2스타일. 서버는 저장된 JPG만 제공 |

서버가 실행 중에 직접 호출하는 외부 API는 **OSRM**뿐입니다. TourAPI는 배치를 실행할 때만 부릅니다. 나머지는 브라우저가 불러오는 자원이거나 링크입니다.

## 데이터베이스

처음 DB를 쓰는 요청에서 `src/main/resources/db/init.sql`(그리고 `reviews.sql`·`visits.sql`·`shared-trips.sql`)을 적용합니다(`Database.initialize()`). 기존 테이블은 지우거나 바꾸지 않고, **없는 테이블과 컬럼만 추가**합니다(보관함 방문 상태, 회원 활성 여부·탈퇴 시각 컬럼 등). `db/schema.sql`은 초기 설계용 DROP 구문이 있으므로 데이터가 있는 DB에 실행하지 마세요. 여행 팁 게시판 테이블은 자동으로 만들지 않습니다([안내](docs/travel-notes.md)).

| 테이블 | 내용 |
|---|---|
| `APP_USER` | 회원(아이디, PBKDF2 비밀번호 해시, 별명, 역할 `USER`·`ADMIN`, 활성 여부·탈퇴 시각) |
| `USER_PREFERENCE` | 테마별 취향(0~2), 여행 스타일, 이동 수단, 여행 성향 |
| `TOURISM_REGION` | 시·군·구(법정동 코드, 중심 좌표, 경계) |
| `THEME` | 8개 테마 (init.sql이 채움) |
| `TOURISM_PLACE` | 장소(출처·외부 ID, 이름, 주소, 좌표, 관광공사 분류·콘텐츠 유형, 대표 사진·저작권 유형, 활성 여부) |
| `PLACE_THEME` | 장소별 테마(자동·수동 태그) |
| `SAVED_RECOMMENDATION` | 보관한 추천 결과(게임, 조건, 취향, 결과 스냅숏 JSON, 방문 상태) |
| `APP_SETTING` | 관리자 콘솔에서 바꾼 기능 스위치 값(`.env`보다 우선) |
| `ADMIN_ACTION_LOG` | 관리자 작업 기록(감사 로그) |
| `TRAFFIC_HOURLY`, `TRAFFIC_DAILY` | 시간별 요청·페이지뷰·오류·응답 시간 합계, 하루 방문자 수(IP 등 개인정보 없음) |

장소 목록과 지역은 서버 메모리에 10분 동안 캐시합니다(`TravelRepository`).

## 설정과 환경변수

프로젝트 루트의 `.env.example`을 `.env`로 복사해 값을 적습니다. `.env`는 Git과 WAR에 포함되지 않습니다. 운영체제 환경변수가 `.env`보다 우선하고, 아래 표에서 **(콘솔)** 표시가 있는 기능 스위치는 관리자 콘솔에서 바꾼 값이 둘 다보다 우선합니다.

| 이름 | 쓰는 곳 | 설명 |
|---|---|---|
| `GOGO_DB_URL` | 서버, 배치 | MySQL JDBC 주소(`jdbc:mysql://…`) |
| `GOGO_DB_USER`, `GOGO_DB_PASSWORD` | 서버, 배치 | DB 계정 |
| `GOGO_ENV_FILE` | 서버, `run.bat` | `.env` 대신 쓸 파일 경로(Tomcat 배포 시 절대 경로) |
| `TOUR_API_KEY` | 배치, 서버(음식점 정보·숙소 조회) | 한국관광공사 TourAPI 인증키. 없어도 서버는 켜지고, 음식점 메뉴·숙소 정보만 받지 않음 |
| `GOGO_SLM_ENABLED` (콘솔), `GOGO_SLM_ENDPOINT`, `GOGO_SLM_MODEL`, `GOGO_SLM_TIMEOUT_MS` | 여행 타로 | 타로 AI 해설(로컬 llama.cpp 서버, 기본 8081). 꺼지거나 응답이 없으면 규칙 기반 해석. 기본 꺼짐. [AI 안내](ai/README.md) |
| `GOGO_MASCOT_SLM_ENABLED` (콘솔), `GOGO_MASCOT_SLM_ENDPOINT`, `GOGO_MASCOT_SLM_TIMEOUT_MS` | 감감이 대화 | 감감이 AI 대화 서버(8083)·추천 모델(8084). 기본 꺼짐. `true`면 `run.bat`이 모델을 준비하고 서버를 켬 |
| `GOGO_FOOD_INFO_BACKFILL` (콘솔) | 서버 | `false`면 3시간마다 도는 음식점 메뉴 채우기 회차를 건너뜀. 기본 켜짐 |
| `GOGO_SECURE_COOKIE` | 서버 | `true`면 세션 쿠키에 Secure(HTTPS 배포용) |
| `GOGO_ALLOWED_ORIGINS` | 감귤 배구 온라인 | 추가로 허용할 접속 출처(쉼표 구분) |
| `GOGO_BIND_HOST` | `run.bat` | 받을 주소. 기본 `127.0.0.1`, 같은 네트워크 공개는 `0.0.0.0` |
| `GOGO_NO_PAUSE` | `run.bat` | 시작 실패 시 창 대기를 끔 |
| `gogo.integration` | Maven 테스트(`-Dgogo.integration=true`) | 실행 중인 서버·DB가 필요한 Java 통합 테스트 켜기 |
| `GOGO_MASCOT_WEB_SEARCH_ENABLED` (콘솔) | 감감 대화 서버 | `true`이면 API 키 없이 네이버 공개 검색에서 출처·발췌를 조회. 미설정 시 꺼짐. [설정·제약·검증](docs/mascot-web-search.md) |
| `GOGO_DEV_DASHBOARD` | 서버 | `false`면 개발자 화면(`/dev`)을 끔. 기본은 켜짐이며 서버 PC에서 직접 접속할 때만 열림 |
| `GOGO_VOLLEY_INTEGRATION`, `GOGO_VOLLEY_WS_URL` | `tools/volley-online.test.cjs` | 온라인 대전 통합 테스트 켜기와 대상 주소 |

## 관리자 콘솔

관리자 계정(`APP_USER.USER_ROLE='ADMIN'`)으로 로그인하면 사이트 위쪽 메뉴에 **관리** 링크가 생기고, **http://localhost:8080/gogo/admin** 에서 서비스를 운영합니다. 자세한 내용은 [docs/admin-console.md](docs/admin-console.md)에 있습니다.

| 화면 | 내용 |
|---|---|
| 대시보드 `/admin` | 오늘 방문자, 활성 회원, 접속 중, 처리 대기 신고, 서버 오류, 14일 가입 추이, 서비스 상태, 최근 활동 |
| 트래픽 `/admin/traffic` | 방문자·페이지뷰(24시간·14일), 분당 요청(60분), 응답 시간·p95, 오류율, 많이 본 화면 |
| 회원 관리 `/admin/users` | 검색·필터, 회원별 활동 수, 관리자 지정·해제, 비활성화·재활성화, 모든 기기 로그아웃 |
| 신고 관리 `/admin/reports` | 게시판 신고 처리(상태·메모·게시글 숨김), 후기 신고 접수 내역 |
| 서버 모니터링 `/admin/system` | 서비스 상태, 실행 환경, 데이터 현황, 서버 오류, 작업(음식점 정보 채우기, 기능 설정 다시 읽기, 오류 기록 비우기) |
| 기능 설정 `/admin/features` | 타로 AI·감감이 AI 대화·감감이 웹 검색·음식점 정보 채우기 켜고 끄기, 실제 설정 값 |
| 감사 로그 `/admin/logs` | 관리자 작업 기록 |

- **권한**: 화면을 열 때와 작업할 때마다 DB에서 역할을 확인합니다. 로그인하지 않았으면 로그인 화면으로, 관리자가 아니면 404입니다. 자기 계정의 권한·상태는 바꿀 수 없습니다.
- **첫 관리자**: 관리자가 없을 때만 DB에서 `UPDATE APP_USER SET USER_ROLE='ADMIN' WHERE LOGIN_ID='아이디' AND IS_ACTIVE=1;`로 지정하고, 그 뒤로는 콘솔에서 관리합니다.
- **트래픽 개인정보**: IP·브라우저 정보는 저장하지 않습니다. 방문자는 하루마다 바뀌는 무작위 값으로만 구분하고, DB에는 시간·날짜별 숫자만 남깁니다(5분마다 저장). 정적 파일·관리자 콘솔·개발자 화면은 세지 않습니다.
- **서버 재시작**은 웹에서 하지 않습니다. `run.bat` 창에서 Enter를 누릅니다.

## 개발자 화면

서버 PC의 브라우저에서 **http://localhost:8080/gogo/dev** 를 열면 운영 상태를 한 화면에서 봅니다(로그인 불필요, 보기 전용). 회원·신고·기능 설정을 바꾸려면 관리자 콘솔을 씁니다.

- **시스템 상태**: DB 연결·응답 시간, 타로 AI(8081)·감감이 대화 서버(8083)·추천 모델(8084)의 `/health`
- **실행 환경·실시간 현황**: 서버·Java 버전, 가동 시간, 메모리, 세션 수, 배구 방·공유 여행 접속자
- **데이터 현황**: 장소·사용자·후기·여행 팁·게시글·공유 여행방·음식점 정보 개수
- **최근 서버 오류**: 서버 시작 후 500번대 응답 최근 50건(시각·메서드·경로·예외 종류만, 메시지·파라미터는 남기지 않음)
- **기능 설정**: 기능 켜짐·엔드포인트. DB 계정·API 키는 `설정됨/비어 있음`만 표시

접속한 주소가 `127.0.0.1`·`::1`일 때만 열리고, 그 밖에는 404로 화면이 있다는 사실도 드러내지 않습니다. 같은 PC의 프록시(nginx 등)를 거친 요청은 `X-Forwarded-For`·`Forwarded`·`X-Real-IP` 헤더로 판단해 막습니다. 프록시가 이런 헤더를 붙이지 않게 설정돼 있다면 외부 요청도 로컬로 보일 수 있으니, 그런 배포에서는 `GOGO_DEV_DASHBOARD=false`로 끄세요.

## 보안

- **로그인**:
  - 비밀번호는 PBKDF2-SHA256(60만 회)으로 저장합니다. 없는 아이디도 같은 시간이 걸리게 비교합니다.
  - 로그인하면 세션 ID를 교체합니다.
  - 시도 제한은 (IP, 아이디)당 12번, IP당 실패 40번입니다(15분).
  - 아이디나 비밀번호를 바꾸거나 탈퇴하면, 이 서버의 다른 세션을 모두 끝냅니다(`SessionRegistry`).
- **요청 위조 방지**: API는 `X-CSRF-Token`, 다트·타로·관리자 콘솔 폼은 `_csrf`로 막습니다. 세션 쿠키는 HttpOnly·SameSite=Lax이고, 선택하면 Secure도 켭니다.
- **관리자 콘솔**: 역할을 요청마다 DB에서 확인하고, 관리자가 아니면 404로 답합니다. 작업 뒤 돌아갈 주소는 알려진 화면·필터 값만 받아 다른 사이트로 보내지 않습니다. 관리 작업은 감사 로그에 남고, DB 계정·API 키 같은 비밀값은 콘솔에서 보거나 바꿀 수 없습니다.
- **공통 보안 헤더** (`SecurityHeadersFilter`):
  - `X-Frame-Options: DENY`와 CSP `frame-ancestors 'none'`로 클릭재킹을 막습니다.
  - `base-uri`·`form-action`을 이 사이트로 제한하고, `object-src 'none'`을 겁니다.
  - `nosniff`, `Referrer-Policy`, `Permissions-Policy`(카메라·마이크·위치 끔)도 붙입니다.
- **입력과 출력**:
  - SQL은 모두 PreparedStatement로 실행합니다.
  - JSP 출력은 `c:out` 또는 HTML 이스케이프, 지도 팝업도 이스케이프합니다. 페이지에 넣는 JSON은 HTML 안전 인코딩을 씁니다.
  - 추천 사진 주소는 https만 받습니다.
- **판정은 서버에서**: 다트·룰렛·타로·감귤 배구 온라인의 결과는 서버가 정합니다. 타로 카드는 뒤집기 전까지 화면에 보내지 않습니다.
- **비밀 값**: 관광공사 API 키, MySQL 비밀번호, 실제 `.env` 파일은 Git에 올리지 않습니다. 화면용 JSP에 SQL이나 비밀키를 넣지 않습니다.

## 실행과 빌드

### 개발 서버 (Jetty)

Windows에서는 프로젝트 루트의 **`run.bat`을 더블클릭**하면 개발용 Jetty 서버가 실행됩니다. 별도 Tomcat 설치나 WAR 복사는 필요하지 않습니다. 콘솔에 `Started ServerConnector`가 표시되면 **http://localhost:8080/** 으로 접속하세요.

- **실행 도구 찾기**: JDK 17 이상과 DB 설정을 확인하고, `MAVEN_HOME` → `M2_HOME` → PATH → `Program Files/JetBrains`의 IntelliJ 내장 Maven → 프로젝트의 Maven Wrapper(`mvnw.cmd`) 순서로 찾습니다. 다른 폴더에서 실행해도 프로젝트 위치를 기준으로 `.env`와 설정을 읽고, 서버 시작 시 테스트 컴파일·실행은 생략합니다.
- **같은 와이파이의 다른 기기에서 접속**: `$env:GOGO_BIND_HOST='0.0.0.0'; .\run.bat`로 켜고 `http://<이 PC의 IP>:8080/gogo/`로 접속합니다. 서버는 하나만 켜야 모든 기기가 같은 방 목록을 봅니다.
- **`Cannot assign requested address` 오류**: `GOGO_BIND_HOST`에 지정한 IP가 현재 PC에 없는 경우입니다. 기본값은 `127.0.0.1`이며, 오래된 IP를 환경변수에 지정했다면 PowerShell에서 `$env:GOGO_BIND_HOST='127.0.0.1'; .\run.bat`로 다시 실행하세요. 실행 도우미가 현재 PC에 없는 주소를 미리 검사합니다. 실행 중인 창의 Enter는 기존 설정을 사용하므로 주소를 바꾼 뒤에는 창을 닫고 다시 실행해야 합니다.
- **다시 빌드하고 재시작**: 서버 창에서 **Enter**를 누르면 서버를 끄고 Java를 다시 컴파일한 뒤 새로 켭니다(`tools/run-server.ps1`). Java 코드를 고친 뒤 쓰면 됩니다. 컴파일에 실패하면 오류를 보여 주고 기다리며, 고친 뒤 Enter를 누르면 다시 빌드합니다. 재시작하면 로그인·게임 진행·배구 방처럼 메모리에 있던 상태는 사라집니다.
- **종료**: **Ctrl+C**를 누르고, Windows가 묻으면 **Y**를 입력합니다. 시작에 실패하면 창을 유지하며, `GOGO_NO_PAUSE=1`로 이 대기를 끌 수 있습니다.

터미널에서는 `mvn jetty:run`으로도 실행합니다(기본 `127.0.0.1:8080`).

```bash
mvn jetty:run
```

Maven을 설치하지 않았다면 이 문서의 `mvn` 대신 Maven Wrapper를 쓰면 됩니다. Windows는 `mvnw.cmd`, macOS·Linux·Git Bash는 `./mvnw`이며, 처음 실행할 때 고정된 Maven 3.9.16을 `~/.m2/wrapper`에 내려받습니다.

```bash
./mvnw jetty:run
```

- **주소 이동**: 실행 후 `http://localhost:8080/`로 접속하면 `/gogo/`로 이동합니다. 이 규칙은 `config/jetty-root-redirect.xml`에 있으며, Tomcat 배포 때는 ROOT 앱이나 앞단 웹 서버에 따로 설정해야 합니다.
- **파일 수정 반영**: 자동 재배포는 꺼져 있으므로 Java·설정을 바꾸면 `run.bat` 창에서 Enter를 누르거나 서버를 재시작합니다. `mvn jetty:run`을 직접 실행했을 때의 Enter는 Jetty 기본 기능으로, 컴파일 없이 `target/classes`만 다시 읽습니다. `web.xml`에서 Jetty 파일 메모리 매핑을 꺼 두어서, CSS·JS·JSP는 실행 중에 고치고 새로고침하면 됩니다.

### 감감이 AI 모델 받기

감감이 모델(약 2.1GB)과 Python 환경은 Git에 없습니다. `.env`에 `GOGO_MASCOT_SLM_ENABLED=true`를 넣고 `run.bat`을 실행하면 처음 한 번 자동으로 준비합니다(`ai/fetch-models.ps1`).

1. **Python 환경**: `ai/.venv`가 없으면 Python 3.12·3.13·3.14 중 설치된 것으로 만들고 `ai/requirements-lock.txt`를 설치합니다(약 1GB). [python.org](https://www.python.org/downloads/)에서 설치할 때 **py launcher**를 함께 설치하세요.
2. **모델 묶음**: `ai/models-download.json`에 적힌 구글 드라이브 파일을 받아 크기·SHA-256을 확인한 뒤 `ai/` 아래에 풉니다. 받은 zip은 설치 후 지웁니다.

이미 준비돼 있으면 아무것도 받지 않고 바로 감감이 서버를 켭니다. 준비에 실패해도 사이트는 켜지고, 감감이는 기본 안내로 답하며 원인을 창에 경고로 보여 줍니다. 직접 만든 `ai/.venv`나 이 PC에서 학습한 모델은 건드리지 않습니다.

**모델 담당자 (묶음 갱신)**: 활성 모델을 바꾼 뒤 아래를 실행하면 실행에 필요한 파일만 담은 zip을 `ai/runs/ai-models-dist/`에 만들고 크기·SHA-256을 `ai/models-download.json`에 적습니다. 학습 데이터·체크포인트·기본 모델 가중치(llama.cpp 대화에 쓰지 않음)는 넣지 않습니다.

```bash
pwsh -File tools/package-ai-models.ps1
```

zip을 구글 드라이브에 올리고 **링크가 있는 모든 사용자**로 공유한 다음, 링크를 기록하고 커밋합니다. 링크를 아는 사람은 누구나 받을 수 있으므로 링크를 저장소 밖에 공유하지 마세요.

```bash
pwsh -File tools/package-ai-models.ps1 -DriveLink "https://drive.google.com/file/d/…/view?usp=sharing"
```

### 빌드와 배포 (Tomcat 10.1)

```bash
mvn clean package
```

`target/gogo.war`를 Tomcat 10.1에 배포하면 경로는 `/gogo`입니다. 환경변수나 `GOGO_ENV_FILE`로 DB 설정을 넘기고, HTTPS라면 `GOGO_SECURE_COOKIE=true`를 권장합니다. `/gogo/api/health`와 `/gogo/api/health/db`로 동작을 확인합니다.

`target/`는 실행·빌드 시 생깁니다. `tmp/`(자료 수집 캐시, TourAPI `tmp/tourapi/`)와 `output/`(화면 검증·그림 적재 기록)은 서버 실행에 필요하지 않습니다.

`tmp/`, `output/`, Python의 `__pycache__/`·`.pytest_cache/`는 필요할 때 삭제해도 됩니다. 화면 캡처와 가져오기 기록은 다음 검증·적재 실행에서 다시 생성합니다. `target/gogo.war`는 `mvn package`로 다시 만들 수 있습니다. 실행 중인 서버가 사용하는 `target/classes/`·`target/tmp/`와 AI 모델·가상환경은 유지하세요. 버전 관리 중인 `docs/`, `design/`, `artifacts/`는 설계·검증 기록입니다.

## 데이터 적재 배치와 도구

**배치** (`src/main/java/com/gogo/batch`, 명시적으로 실행할 때만 DB에 씀)

| 클래스 | 실행 | 내용 |
|---|---|---|
| `ImportTourApiPlaces` | `mvn -q compile exec:java -Dexec.mainClass=com.gogo.batch.ImportTourApiPlaces` (`--dry-run`, `--refresh`) | TourAPI 전국 적재. 테마 자동 매핑, 500m 안 중복 제외, 사라진 장소 비활성화. 자세한 내용은 `docs/TOURAPI_IMPORT.md` |
| `ImportNationalPlaces` | 〃 `-Dexec.mainClass=com.gogo.batch.ImportNationalPlaces` | `db/national-places.json`(전국관광지정보표준데이터 가공본) 적재 |
| `ImportCuratedPlaces` | 〃 `-Dexec.mainClass=com.gogo.batch.ImportCuratedPlaces` | `db/curated-places.tsv`(부산 큐레이션) 적재, 기존 기록·수동 태그 보존 |

**도구** (`tools/`)

| 파일 | 내용 |
|---|---|
| `run-server.ps1` | `run.bat`이 부르는 개발 서버 실행기. Enter를 누르면 다시 빌드하고 재시작 |
| `build-korea-map.mjs` | 시·군·구 경계와 주변국 윤곽으로 `mapping/korea-map.json` 생성 |
| `download-national-data.ps1` | 전국관광지정보표준데이터 JSON 내려받기와 검증 번들 준비(DB에는 쓰지 않음) |
| `prepare-national-data.cjs` | 내려받은 원본을 `db/national-places.json`으로 가공(이름·주소·좌표만 재배포) |
| `import-tarot-art.ps1` | 생성한 타로 그림을 600px JPG로 줄여 `assets/images/tarot/`에 넣고 해시 기록 |
| `tarot-art-review.cjs` | 타로 78장 × 2스타일 미리보기(`http://127.0.0.1:8091/`) |
| `volley-parity.cjs` | 브라우저 물리로 경기 기록을 만들어 `src/test/resources/volley-parity.json` 생성(`--check`로 최신인지 확인) |
| `game-math.test.cjs` | 다트 당기기 조준·룰렛 정렬·카드 섞기 테스트 |
| `tarot-ui.test.cjs` | 타로 화면 스크립트의 중복 제출·취소·동작 줄이기 테스트 |
| `route-map.test.cjs` | 여행 루트 상세 지도의 도로·도보·둘 다 전환 테스트(경로 일부가 빠진 자료 포함, 외부 타일 요청 없음) |
| `volley.test.cjs` | 감귤 배구 물리·판정·컴퓨터·어시스트·예측, 서버 물리 기록 최신 여부 테스트 |
| `volley-online.test.cjs` | 실행 중인 서버에서 온라인 대전 전체 흐름 테스트 |

## 테스트

```bash
mvn test
node --test tools/game-math.test.cjs tools/volley.test.cjs tools/tarot-ui.test.cjs tools/route-map.test.cjs
```

서버와 DB가 필요한 통합 테스트는 켜야 돌아갑니다.

```bash
mvn "-Dgogo.integration=true" test
```

```bash
$env:GOGO_VOLLEY_INTEGRATION='true'; node --test tools/volley-online.test.cjs
```

| Java 테스트 | 확인하는 것 |
|---|---|
| `DartBoardTest` | 경계 판정(명소·바다·북한·일본·독도 인셋), 여행 조건, 3발 규칙, 손 떨림, 추천 요청 |
| `NationalAreasTest`, `TravelRulesTest` | 시·도 코드, 여행 조건 검증, 점수 규칙 |
| `TourApiMappingTest` | 관광공사 분류 → 테마, 시·도 판정, 음식점 제한 |
| `RouteServiceTest`, `RouteLabelTest`, `RouteGeometryTest` | 방문 수·순서 최적화·시간, 지도 범위·이름표, 경로 응답 해석·실측 시간 반영 |
| `TarotGameTest`, `TarotArtworkTest`, `TarotStyleTest` | 78장 구성·섞기·떼기·비공개·역방향·테마, 카드 그림 파일, 그림 스타일 선택 |
| `VolleyEndpointTest`, `VolleyMatchTest`, `VolleyPhysicsTest` | 접속 출처 검사, 서버 경기 규칙, 브라우저와 물리 일치 |
| `ErrorServletTest` | 오류 페이지 상태·문구 |
| `AdminRepositoryTest`, `AdminServletTest`, `FeatureSwitchesTest` | 관리자 콘솔: 회원 검색·필터·권한·상태 변경, 가입 추이, 감사 로그, 돌아갈 주소, 기능 스위치 우선순위 |
| `TrafficStatsTest`, `TrafficRepositoryTest`, `TrafficFilterTest` | 트래픽: 페이지뷰·API·봇·오류 구분, 경로 묶기, 저장 실패 후 재시도, 합계 저장(`init.sql` 실제 DDL) |
| `ErrorPageIntegrationTest`, `HttpIntegrationTest`, `NationalIntegrationTest` | 실행 중인 서버·DB 대상 통합 테스트(`gogo.integration`) |

## 디렉터리

| 경로 | 책임 |
|---|---|
| `src/main/java/com/gogo/controller` | Servlet(페이지·API) 및 요청 검증 |
| `src/main/java/com/gogo/service` | 추천, 게임 규칙(다트·타로), 루트·경로, 관광공사 매핑, 비밀번호, 개발자 화면 집계, 트래픽 집계(`TrafficStats`) |
| `src/main/java/com/gogo/repository` | JDBC 기반 MySQL 조회·저장(관리자 콘솔 `AdminRepository`, 트래픽 `TrafficRepository` 포함) |
| `src/main/java/com/gogo/model` | 화면·세션 모델(장소, 다트 판·티켓·여권, 타로 카드·리딩·그림 스타일, 루트) |
| `src/main/java/com/gogo/realtime` | 감귤 배구 온라인(WebSocket, 서버 경기·물리) |
| `src/main/java/com/gogo/config` | DB 연결, JSON, API·보안 헤더·트래픽 필터, 세션 쿠키·세션 목록, 기능 스위치(`FeatureSwitches`), 관리자 메뉴 표시(`AdminAccess`) |
| `src/main/java/com/gogo/batch` | 장소 데이터 적재 배치 |
| `src/main/resources/db` | `init.sql`, 전국·큐레이션 장소 원본 |
| `src/main/resources/mapping` | 시·군·구 지도, 시·도 목록, 타로·성향 → 테마 매핑 |
| `src/main/webapp/WEB-INF/views` | JSP 화면: `home.jsp`, `dart.jsp`, `dart-throw.jsp`, `tarot.jsp`, `tarot-table.jsp`, `route.jsp`, `volley.jsp`, `error.jsp` |
| `src/main/webapp/WEB-INF/views/partials` | `onboarding.jspf`, `games.jspf`, `dart-marks.jspf`, `dart-panel.jspf`, `tarot-table.jspf`, `tarot-face.jspf` |
| `src/main/webapp/WEB-INF/views/admin` | 관리자 콘솔 화면(`dashboard`·`traffic`·`users`·`reports`·`system`·`features`·`logs`.jsp)과 공통 틀(`_top`·`_bottom`·`_chart`·`_pager`.jspf) |
| `src/main/webapp/assets` | CSS·JavaScript·이미지(타로 카드 그림 `images/tarot/`, `images/tarot/cute/`) |
| `src/test/java`, `src/test/resources` | Java 테스트, 물리 일치 기록 |
| `tools` | 데이터·지도·그림 도구와 Node 테스트 |
| `config` | Jetty 개발 서버 설정(`/` → `/gogo/` 이동) |
| `db` | 초기 설계 DDL·테마 시드(데이터가 있는 DB에 실행 금지) |
| `docs` | 설계·기능·API 문서와 검증 기록 |

## 문서

목차는 [`docs/README.md`](docs/README.md)에 있습니다.

| 문서 | 내용 |
|---|---|
| [`docs/ai-audit/20261008-10000/README.md`](docs/ai-audit/20261008-10000/README.md) | 감감이 서로 다른 1만 질문의 실제 응답·수정 전후 비교·검증 범위 |
| [`docs/admin-console.md`](docs/admin-console.md) | 관리자 콘솔: 권한, 화면, 작업, 기능 설정, 트래픽, DB 테이블 |
| [`docs/JSP_IMPLEMENTATION.md`](docs/JSP_IMPLEMENTATION.md) | 실행 설정, API, 검증 범위 |
| [`docs/GAME_ARCADE.md`](docs/GAME_ARCADE.md) | 게임 조작·상태·검증(다트, 룰렛, 스토리, 타로, 감귤 배구와 온라인·LAN 접속) |
| [`docs/ROUTE_PLANNER.md`](docs/ROUTE_PLANNER.md) | 여행 루트 규칙과 상세 지도 |
| [`docs/TOURAPI_IMPORT.md`](docs/TOURAPI_IMPORT.md) | TourAPI 적재 방법과 매핑 |
| [`docs/NATIONWIDE_IMPLEMENTATION.md`](docs/NATIONWIDE_IMPLEMENTATION.md) | 첫 전국 713곳의 출처·전국 필터 |
| [`docs/TAROT_ART.md`](docs/TAROT_ART.md) | 타로 카드 그림 제작 |
| [`docs/ERROR_PAGES.md`](docs/ERROR_PAGES.md) | 오류 페이지 |
| [`docs/API_SPEC.md`](docs/API_SPEC.md) | 초기 API 설계 |
| [`docs/MYSQL_INTEGRATED_DESIGN_v3.2.md`](docs/MYSQL_INTEGRATED_DESIGN_v3.2.md) | MySQL 설계 v3.2 |
| [`docs/FUNCTIONAL_DESIGN_BUSAN_SCOPE.md`](docs/FUNCTIONAL_DESIGN_BUSAN_SCOPE.md) | 기능설계서(부산 적용) |
| [`docs/THEME_MAPPING_AND_TAGGING_MVP.md`](docs/THEME_MAPPING_AND_TAGGING_MVP.md) | 테마 태그 기준 (MBTI형 매핑은 여행 놀이 규칙이며 과학적 성격 진단이 아님) |
| [`docs/IMPLEMENTATION_CHECKLIST.md`](docs/IMPLEMENTATION_CHECKLIST.md) | 구현 체크리스트 |
