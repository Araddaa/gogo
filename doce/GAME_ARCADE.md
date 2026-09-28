# 여행 게임 개편

2026-09-28. 추천 API와 전국 713개 장소를 유지하면서 네 게임의 조작 과정과 화면을 새로 구현했습니다.

## 플레이

- **다트 여행 지도** (`/dart`, JSP·Servlet 페이지): 실제 시·군·구 경계(255곳)를 서버가 SVG로 그린 종이 지도에 다트를 세 발 던집니다.
  1. 좌우로 움직이는 세로 조준선을 멈추고(가로 위치), 위아래로 움직이는 가로 조준선을 멈추면(세로 위치) 두 선이 만나는 곳으로 다트가 날아갑니다. 버튼·지도 탭·Space 모두 같은 동작입니다. 조준선 속도는 천천히·보통·빠르게 중에서 고릅니다.
  2. 서버가 조준점에 손 떨림(표준편차 7, 지도 가로 1000 기준)을 더하고 꽂힌 곳을 판정합니다. 여행 조건 안의 시·군·구면 번호 도장과 **여행 티켓**이 발급되고, 바다·휴전선 너머·국경 너머·조건 밖이면 빗나간 티켓(VOID)이 됩니다.
  3. 세 발로 모은 티켓 중 한 장을 고르면 그 시·도로 기존 `DART`/`PROVINCE` 추천을 만들고 추천 결과 화면(`/#result`)으로 이동합니다. 결과에는 "○○에서 고른 티켓"이 표시됩니다.
  - **다트 여권**: 꽂힌 시·군·구마다 도장이 쌓이고 모은 시·도 수를 보여줍니다(세션 동안 유지).
  - **운에 맡기고 한 발**: 조준 없이 여행 조건 안의 육지 아무 곳에나 꽂힙니다. JavaScript가 꺼져 있어도 이 폼과 티켓 고르기 폼만으로 게임이 진행됩니다.
  - 울릉군은 울릉도·독도 인셋으로 당겨 그리며 티켓 좌표는 실제 위치입니다. 이름이 겹치는 곳은 시·도를 붙입니다(강원 고성군/경남 고성군).
- **지역 룰렛**: 회전 시작 → STOP → 서버 추첨 → 감속 → 티켓 공개. STOP은 감속을 요청하며 확률을 조작하지 않습니다. 서버가 반환한 실제 후보 지역으로 휠을 구성하고, 당첨 칸 중앙이 상단 바늘에 정확하게 정렬되도록 계산합니다. 추천 요청은 서버의 `rouletteToken`을 사용합니다.
- **여행 스토리**: 4개 챕터, 12개 장면에서 두 가지 선택지 중 하나를 고르고 다음 장면으로 진행합니다. 이전 장면의 선택은 복원됩니다. 서버가 기존 EI/SN/TF/JP 점수 규칙으로 성향을 계산합니다. 같은 페이지 안에서 라운지를 오가면 진행을 유지하며, 새로고침하거나 다시 플레이하면 초기화됩니다.
- **여행 타로**: Fisher–Yates 방식으로 8장을 섞고, 한 장을 고른 뒤 앞면을 뒤집습니다. 선택은 공개 전까지 바꿀 수 있습니다. 앞면의 카드 ID와 실제 추천 요청에 쓰는 ID가 같습니다.

룰렛·스토리·타로는 공통 결과창에서 게임 결과를 확인한 다음 추천 여행지로 이동합니다. 추천 결과 보관과 회원별 접근 권한은 기존 구현을 사용합니다.

## 다트 여행 지도의 서버 구조

| 요청 | 처리 |
|---|---|
| `GET /dart` | `DartServlet`이 세션의 판·여권·여행 조건을 모아 `WEB-INF/views/dart.jsp`로 렌더링 (JSTL로 시·군·구 `<path>`, 도장, 티켓, 여권 출력) |
| `POST /dart/throw` | `x`,`y`(조준점) 또는 `lucky=1`. `DartGame`이 손 떨림·판정·티켓·도장을 처리. `X-Requested-With: fetch`면 `dart-throw.jsp` 조각(판정 결과·도장·패널)을, 폼 제출이면 `/dart`로 되돌립니다(PRG) |
| `POST /dart/choose` | 고른 티켓(`ticket`)으로 `RecommendationService.recommend` 호출 후 `303 /#result` |
| `POST /dart/new`, `POST /dart/speed` | 새 판, 조준선 속도 |

모든 POST는 세션 CSRF 토큰(`_csrf`)을 확인합니다. 판정은 화면에 그린 도형과 같은 도형으로 서버에서 하므로 화면과 결과가 어긋나지 않습니다. 브라우저 스크립트(`dart-board.js`)는 조준선 타이밍과 비행 연출만 맡습니다.

## 동작과 접근성

- 소리는 기본 OFF이며 사용자가 켤 때만 Web Audio로 짧은 효과음을 생성합니다. 외부 오디오 파일이나 패키지는 필요하지 않습니다.
- 모든 선택과 진행은 버튼으로 접근할 수 있습니다. 다트·룰렛 화면의 Space, 스토리 화면의 1/2 단축키를 지원합니다. 입력란과 다른 버튼의 기본 키 동작을 가로채지 않습니다.
- OS의 동작 줄이기 설정을 따릅니다. 다트는 비행·도장 애니메이션을, 나머지 게임은 룰렛 감속·셔플·뒤집기·결과 공개 지연을 생략합니다.
- 추천 요청 중 중복 조작을 막습니다. 서버 오류나 빈 후보는 해당 게임에 안내하고 재시도 또는 조건 변경을 허용합니다. 임의의 관광지를 성공 결과로 대신 표시하지 않습니다.
- 좁은 화면에서 다트 조준 버튼은 화면 아래에 고정되고, 티켓·여권은 지도 아래로 내려갑니다.

## 파일

| 파일 | 역할 |
|---|---|
| `src/main/java/com/gogo/controller/DartServlet.java` | `/dart` 페이지와 던지기·티켓 고르기·새 판·속도 요청 |
| `src/main/java/com/gogo/service/DartBoard.java` | 경계 데이터 로드, SVG 경로 생성, 지점 판정, 실제 위경도 환산 |
| `src/main/java/com/gogo/service/DartGame.java` | 손 떨림, 티켓·빗나감 판정, 여행 조건 적용, 추천 요청 본문 |
| `src/main/java/com/gogo/model/DartRound.java`, `DartTicket.java`, `DartPassport.java` | 세션에 저장되는 판(다트 3발), 티켓, 여권 도장 |
| `src/main/webapp/WEB-INF/views/dart.jsp` | 다트 여행 지도 페이지 |
| `src/main/webapp/WEB-INF/views/dart-throw.jsp` | 한 발 던진 뒤 바꿔 끼우는 JSP 조각 |
| `src/main/webapp/WEB-INF/views/partials/dart-marks.jspf`, `dart-panel.jspf` | 지도 도장, 남은 다트·티켓·여권 패널 |
| `src/main/webapp/assets/js/dart-board.js`, `assets/css/dart-board.css` | 조준선·비행 연출, 화면 스타일 |
| `src/main/resources/mapping/korea-map.json` | 시·군·구 경계(약 380KB)와 주변국 윤곽. `tools/build-korea-map.mjs`로 생성 |
| `src/main/webapp/WEB-INF/views/partials/games.jspf` | 룰렛·스토리·타로 화면 및 공통 결과 dialog |
| `src/main/webapp/assets/js/games.js`, `assets/css/games.css` | 룰렛·스토리·타로 조작 상태, 소리, 취소 처리, 화면 |
| `src/test/java/com/gogo/service/DartBoardTest.java` | 경계 판정(명소·바다·북한·일본·독도 인셋), 여행 조건, 3발 규칙, 손 떨림, 추천 요청 본문 |
| `tools/game-math.test.cjs` | 룰렛 정렬, 카드 셔플 |

지도 데이터 출처: 통계청 SGIS 행정구역 경계(공공누리 제1유형)를 vuski/admdongkor가 가공한 2026-04-01 시·군·구 경계(CC BY 4.0), 주변국은 Natural Earth(퍼블릭 도메인). 2026-07-01 판은 광주·전남이 통합되어 서비스의 17개 시·도 코드와 맞지 않으므로 쓰지 않습니다. 출처 표기는 다트 페이지 아래에 있습니다.

JSTL 3.0(`jakarta.tags.core`)은 Tomcat 10.1과 Jetty 모두 기본 제공하지 않으므로 `pom.xml`에서 WAR에 포함합니다.

## 검증

```powershell
node --test tools/game-math.test.cjs
mvn test
mvn '-Dgogo.integration=true' test
mvn -DskipTests package
```

통합 테스트는 DB 설정과 실행 중인 `http://localhost:8080/gogo` 서버가 필요합니다. 2026-09-28 기준 `DartBoardTest`(5개)를 포함한 Java 단위 테스트와 Node 테스트 2개가 통과했습니다.

다트 여행 지도 브라우저·HTTP 검증(2026-09-28, 개발 서버): 조준선 두 번 멈춰 경북 청송군·김천시 티켓 발급, 운에 맡기기로 전북 무주군, 티켓 선택 후 추천 결과(전북 12곳, "무주군에서 고른 티켓") 이동, CSRF 없는 요청 403, 지도 밖 조준 400, JavaScript 없는 폼 제출(PRG), 없는 티켓 선택 거부, 375px 모바일 하단 고정 조준 버튼. 이전 개편에서 룰렛 회전/STOP/당첨 지역 일치, 셔플/선택/카드 공개, 스토리 12문항 및 이전 선택 복원, 모바일 타로, 동작 줄이기, 감속 중 화면 이탈을 확인했습니다.

배포 산출물은 `target/gogo.war`이며 DB 구조를 바꾸거나 기존 장소·보관함을 삭제하지 않습니다.
