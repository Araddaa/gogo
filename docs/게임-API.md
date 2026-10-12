# 감감(gogo) 게임 API 명세서

> 기준: 현재 구현된 Servlet·서비스·프런트엔드 코드. 설계 예정안이 아니라 실제 동작을 기록한다. 기본 컨텍스트 경로는 `/gogo`이며 배포한 WAR 이름에 따라 달라질 수 있다. 네 여행 게임은 **다트·룰렛·타로·MBTI**다.

## 먼저 알아둘 기초 정보

### 공통 테마 8종

게임 결과와 관광지에 붙는 태그는 아래 **8개 코드만** 사용한다. 화면에는 한글 이름을 표시하고, 요청·응답과 DB 매핑에는 영문 코드를 사용한다. 한 관광지는 여러 테마를 가질 수 있으며, 현재 추천 후보 조회는 `PLACE_THEME`에 **1~3개 테마가 연결된 활성 관광지**를 대상으로 한다.

| 코드 | 화면 표시 | 분류 기준 예시 |
|---|---|---|
| `NATURE` | 자연 | 숲·산·공원 등 자연을 즐기는 장소 |
| `CITY` | 도시 | 거리·도심 풍경을 즐기는 장소 |
| `SEA` | 바다 | 해변·해안·항구 주변 장소 |
| `FOOD` | 음식 | 식사·먹거리 중심 장소 |
| `CAFE` | 카페 | 카페·차를 즐기는 장소 |
| `CULTURE` | 문화 | 역사·예술·전시·문화 체험 장소 |
| `ACTIVITY` | 활동 | 몸을 움직이는 체험·레저 장소 |
| `RELAX` | 휴식 | 조용히 쉬기 좋은 장소 |

위 분류 기준은 **태그를 붙일 때 쓰는 설명**이다. 관광공사 원본 데이터가 이 8개 코드를 그대로 주는 것은 아니며, 가져온 장소와 이 테마의 연결은 프로젝트의 자동/수동 태그 매핑에 따른다. 예를 들어 한 장소에 `SEA`, `RELAX`가 모두 붙을 수 있다.

### 같은 테마 코드의 네 가지 용도

| 데이터 | 예시 | 의미 |
|---|---|---|
| 관광지 태그 | `place.themes: ["SEA", "RELAX"]` | 그 장소가 어떤 성격인지 나타냄. DB의 `PLACE_THEME` 연결에서 조회 |
| 사용자 취향 | `preferences: {"SEA":2,"RELAX":1}` | 사용자가 각 테마를 얼마나 선호하는지. **0=선호 없음, 1=보통, 2=강한 선호** |
| 게임 결과 테마 | `gameSummary.themes: ["SEA","RELAX"]` | 타로·MBTI 결과를 서버의 매핑표로 해석한 테마. 화면이 임의로 테마를 확정하지 않음 |
| 여행 조건 테마 | `tripCondition.theme: "SEA"` | 지정하면 해당 테마가 붙은 관광지만 후보로 조회. 취향 점수와 별개의 **필터** |

`DART`는 주로 적중한 위치·지역, `ROULETTE`은 서버가 뽑은 지역, `TAROT`와 `MBTI`는 게임 결과를 해석한 테마가 추천 입력이 된다. **게임의 원본 결과와 추천 점수는 동일한 값이 아니다.** 서버가 결과를 검증하고 관광지 후보를 조회한 다음 취향·게임 적합도를 계산한다.

### 지역·여행 조건 코드

- `provinceCode`: 전국 시도 코드 문자열. 예를 들어 부산은 `"26"`이다. `GET /api/catalog`의 `provinces[].code`에서 지원 값을 확인한다.
- `regionId`: `TOURISM_REGION`의 양의 정수 ID. `GET /api/catalog`의 `regions[].regionId`에서 확인한다. `provinceCode`와 서로 바꿔 쓸 수 없다.
- 다트 `POINT`의 위도·경도와 반경은 행정지역 ID가 아니라 **좌표 기반 검색 조건**이다. 반경은 5km 또는 10km만 허용한다.

`tripCondition`에 허용되는 키와 값은 다음과 같다. 모든 항목은 선택 사항이다.

| 키 | 허용 값 / 용도 |
|---|---|
| `periodCode` | `DAY_TRIP`, `ONE_NIGHT`, `TWO_NIGHTS`, `LONG_TRIP` |
| `companionCode` | `SOLO`, `COUPLE`, `FRIENDS`, `FAMILY`, `PET` |
| `budgetCode` | `UNDER_100K`, `UNDER_200K`, `UNDER_400K`, `OVER_400K` |
| `travelStyleCode` | `BUSY`, `BALANCED`, `RELAXED` |
| `transportCode` | `PUBLIC`, `CAR`, `RENTAL`, `ANY` |
| `theme` | 빈 문자열 또는 위 8개 테마 코드 중 하나 |
| `provinceCode` | 빈 문자열 또는 서버가 지원하는 시도 코드 |
| `excludedProvinceCodes` | 제외할 시도 코드 배열 |
| `excludedRegionIds` | 제외할 양의 정수 지역 ID 배열, 최대 512개 |

현재 추천 후보 검색에 직접 쓰는 여행 조건은 `theme`, `provinceCode`, 제외 시도·지역이다. 기간·동행·예산·스타일·교통은 검증·보관·응답되지만 **현재 추천 점수 산식에 직접 반영되지 않는다.** 따라서 `budgetCode`가 실제 경비나 가격 조건을 보장한다고 해석하면 안 된다.

### 후보 조회와 점수 계산

1. 서버가 게임 결과를 검증하고 지역·좌표·테마 범위를 정한다.
2. DB에서 활성 관광지 중 태그가 1~3개 붙은 장소를 조회한다. 여행 조건의 `theme`와 지역/제외 조건으로 먼저 후보를 좁힌다.
3. 타로·MBTI는 게임 결과 테마와 **하나도 겹치지 않는 관광지**를 제외한다. 다트 `POINT`는 지정 반경 밖 장소를 제외한다.
4. 남은 장소의 취향 적합도 `p`는 **해당 장소 태그의 선호도 합 ÷ (태그 수 × 2)**다. 게임 적합도 `g`가 있으면 `70 × p + 30 × g`, 없으면 `100 × p`를 반올림해 `score`로 표시한다. `g`는 타로·MBTI의 테마 겹침 정도 또는 다트의 거리 등 게임별 기준에 따라 정해진다.
5. 최종 결과는 최대 12곳이다. 선호도 8개가 모두 0이면 표시용 `score`는 `null`일 수 있으며, 이때도 게임 적합도 등을 이용해 정렬한다.

### 전체 이용 흐름

1. `GET /api/session`으로 세션과 CSRF 토큰을 받는다.
2. 필요하면 `GET /api/catalog`에서 지원 지역·테마를 받고 `POST /api/preferences`로 취향/조건을 설정한다.
3. 게임을 진행한다. **룰렛·MBTI는 JSON API**, **다트·78장 타로는 서버 세션을 사용하는 JSP 폼**이 현재 화면의 구현 방식이다.
4. 추천 결과는 `POST /api/recommendations`에서 만들어진다. 다트/타로 화면은 해당 게임 Servlet이 내부에서 이 추천 서비스를 호출한다.
5. 회원은 추천 결과를 `POST /api/saved-recommendations`로 보관할 수 있다. 비회원도 게임과 추천까지 이용할 수 있다.

## 게임 및 관련 API

아래에는 게임 진행에 직접 필요한 **세션·카탈로그·취향 설정·게임 요청·추천 계산·결과 보관**만 정리했다. 로그인·회원정보 변경·지도/경로 조회·운영용 API는 이 문서 범위가 아니다.

### 공통 규약

| 항목 | 현재 계약 |
|---|---|
| API 기준 경로 | `/gogo/api` |
| API 형식 | `/api/*`는 UTF-8 JSON. POST 요청은 `Content-Type: application/json` |
| 세션 | 동일한 브라우저의 세션 쿠키를 유지해야 룰렛 토큰·추천 결과·타로 리딩이 이어짐 |
| CSRF | `/api/*`의 POST에는 `GET /api/session`의 `csrfToken`을 `X-CSRF-Token` 헤더로 보냄 |
| 게임 폼 CSRF | `/dart/*`, `/tarot/*` POST에는 폼 필드 `_csrf`를 보냄 |
| 일반 오류 | HTTP 상태 코드와 `{ "message": "오류 설명" }` |
| DB 오류 | HTTP 503, `{ "message": "데이터베이스에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.", "code": "DATABASE_UNAVAILABLE" }` |

JSON 본문이 잘못되면 400, 본문이 너무 크면 413(최대 32,768자), `application/json`이 아니면 415가 반환된다. CSRF가 없거나 틀리면 403이다. 게임 폼의 `fetch` 요청은 오류 시 JSON이 아닌 `text/plain`을 반환하므로 API 오류 처리와 구분한다.

### 세션 조회

`GET /gogo/api/session`

```json
{
  "csrfToken": "세션에 발급된 토큰",
  "user": null,
  "preferences": null,
  "tripCondition": null,
  "lastRecommendation": null,
  "admin": false
}
```

로그인 상태라면 `user`가 채워지고, 마지막 추천을 만든 상태라면 `lastRecommendation`에 아래 결과 객체가 들어간다. 프런트는 이를 이용해 결과 화면을 복원한다. `admin`은 로그인한 회원이 관리자일 때만 `true`이며 메뉴의 관리 링크 표시에만 쓴다(관리자 콘솔은 요청마다 DB에서 권한을 다시 확인한다). 로그인·가입 응답에도 같은 `admin` 값이 들어 있다.

### 지원 지역·테마 조회

`GET /gogo/api/catalog`

```json
{
  "regions": [{"regionId": 1, "name": "지역명", "provinceCode": "지역 코드", "latitude": 0, "longitude": 0, "placeCount": 10}],
  "provinces": [{"code": "지역 코드", "name": "시도명", "mapX": 0, "mapY": 0, "placeCount": 10}],
  "themes": {"NATURE": "자연", "CITY": "도시", "SEA": "바다", "FOOD": "음식", "CAFE": "카페", "CULTURE": "문화", "ACTIVITY": "활동", "RELAX": "휴식"},
  "placeCount": 10,
  "cards": {"WIND_PATH": "바람의 길"}
}
```

위 숫자와 지역 코드는 **응답 형태를 보여주는 예시**다. 실제 값은 활성화된 DB 장소 데이터에 따라 달라진다. `cards`는 8종 단순 카드 매핑이며, 현재 타로 화면에서 쓰는 **78장 덱 목록은 아니다**.

### 취향·여행 조건 저장

`POST /gogo/api/preferences`

```json
{
  "preferences": {"NATURE": 2, "SEA": 1, "RELAX": 2},
  "tripCondition": {"periodCode": "ONE_NIGHT", "companionCode": "FRIENDS", "provinceCode": "26"},
  "travelStyleCode": "BALANCED",
  "transportCode": "PUBLIC"
}
```

응답: `{ "preferences": { "NATURE": 2, "CITY": 0, "SEA": 1, "FOOD": 0, "CAFE": 0, "CULTURE": 0, "ACTIVITY": 0, "RELAX": 2 }, "persisted": false }` 형태. `persisted`는 로그인 회원이면 `true`, 비회원이면 `false`다. 누락된 취향은 0으로 채운다. 각 강도는 정수 0~2이며 소문자 키도 허용한다. **비회원도 이 API를 사용할 수 있고, 세션에만 보관된다.** 회원은 DB에도 저장된다.

알 수 없는 조건 키나 허용되지 않은 코드는 400이다. 조건별 허용 값과 실제 점수 반영 여부는 위 **지역·여행 조건 코드**를 참고한다.

### 네 게임의 요청 방식

| 게임 | 현재 화면의 진행 요청 | 추천 계산 호출 |
|---|---|---|
| 다트 | `/dart`의 폼 요청 | `DartServlet` → `RecommendationService` 내부 호출 |
| 룰렛 | `POST /api/roulette` | `POST /api/recommendations` (`ROULETTE`) |
| 타로 | `/tarot`의 폼 요청 | `TarotServlet` → `RecommendationService` 내부 호출 |
| MBTI | 20문항 풀에서 축별 3문항씩 추첨하여 총 12문항 응답 | `POST /api/recommendations` (`MBTI`) |

#### 룰렛 돌리기

`POST /gogo/api/roulette`

```json
{
  "spinScope": "PROVINCE",
  "sessionPreference": {"NATURE": 2, "RELAX": 1},
  "tripCondition": {"theme": "NATURE"}
}
```

`spinScope`은 `PROVINCE`(시도) 또는 `DISTRICT`(시군구)이며 생략하면 `DISTRICT`다. **현재 화면은 `PROVINCE`를 보낸다.** 서버는 여행 조건에 맞는 장소가 있는 지역만 후보로 삼아 무작위로 선택한다.

시도 범위 응답:

```json
{"provinceCode":"선택 코드","provinceName":"시도명","candidateProvinceCodes":["후보 코드"],"rouletteToken":"발급된 UUID"}
```

시군구 범위 응답:

```json
{"regionId":1,"candidateRegionIds":[1,2],"rouletteToken":"발급된 UUID"}
```

`rouletteToken`은 **동일 세션에서 10분 유효**하다. 새로 돌리면 이전 토큰은 덮어써진다. 해당 조건에 가능한 지역이 없으면 422. 이후 클라이언트는 아래 공통 추천 API에 `gameType: "ROULETTE"`, `gamePayload: {"rouletteToken": "..."}`을 전송한다. 지역 선택값을 클라이언트가 임의로 확정해 보내는 방식이 아니다.

현재 화면의 룰렛 진행 순서는 다음과 같다.

1. 첫 클릭은 브라우저의 회전 애니메이션만 시작한다. 서버 요청은 없다.
2. 사용자가 `STOP`을 누르면 `POST /api/roulette`를 호출한다. 서버는 필터를 통과한 관광지가 있는 **고유 시도 코드 중 하나를 동일 확률**로 뽑는다. 관광지 개수에 비례한 가중 추첨이 아니다.
3. 화면은 `candidateProvinceCodes`로 룰렛 칸을 다시 만들고, `provinceCode`가 가리키는 칸에서 멈추도록 감속한다.
4. 같은 `sessionPreference`와 `tripCondition`을 포함하여 `POST /api/recommendations`에 `rouletteToken`을 보낸다.
5. 서버는 토큰과 같은 세션의 당첨 지역을 확인한 뒤 그 지역 관광지를 최대 12곳 추천한다.

토큰은 추천 후 즉시 소모되지 않아 만료 전에는 같은 토큰으로 다시 요청할 수 있다. 이전 기획안의 별도 `prepare` API·`attemptId` 계약은 **현재 코드에 없다**. 기간·예산·동행 조건도 지금 룰렛 후보 선정이나 추천 점수에는 직접 반영되지 않는다.

#### 공통 추천 계산

`POST /gogo/api/recommendations`

```json
{
  "gameType": "MBTI",
  "gamePayload": {"answers": ["A","B","A","A","B","A","B","A","B","A","B","A"]},
  "sessionPreference": {"NATURE": 2, "RELAX": 1},
  "tripCondition": {"theme": "NATURE"}
}
```

`gameType`과 해당 게임의 `gamePayload`가 필수다. `sessionPreference`를 보내면 저장된 취향보다 우선한다. 생략하면 세션 취향, 로그인 회원의 DB 취향, 전부 0인 기본값 순으로 사용한다. `tripCondition`을 생략하면 빈 객체로 처리하고 현재 세션 조건도 갱신하므로, 앞서 정한 조건을 추천에 적용하려면 요청에 다시 포함해야 한다.

| `gameType` | `gamePayload` | 검증·효과 |
|---|---|---|
| `DART` | `{"mode":"PROVINCE","provinceCode":"지원 시도 코드","landing":"표시 이름","latitude":35.1,"longitude":129.0}` | 시도 내 장소. `landing`과 좌표는 선택; 좌표를 보내면 두 값 모두 필요하며 가까운 장소를 우대한다. 현재 다트 UI는 이 형태로 서비스를 **내부 호출**한다. |
| `DART` | `{"mode":"DISTRICT","regionId":1}` | 해당 지역 ID 안에서 조회 |
| `DART` | `{"mode":"POINT","latitude":35.1,"longitude":129.0,"radiusKm":5}` | 지원 경계 내부 좌표, 반경은 정확히 5 또는 10km. 반경 밖 후보 제외 |
| `ROULETTE` | `{"rouletteToken":"앞서 발급받은 UUID"}` | 같은 세션의 미만료 룰렛 결과만 인정. 틀리거나 만료되면 409 |
| `TAROT` | `{"readingId":"현재 타로 리딩 ID"}` | **현재 78장 타로 화면 방식.** 같은 세션의 완성된 3장 리딩만 인정. 현재 화면은 Servlet이 내부 호출 |
| `TAROT` | `{"cardId":"WIND_PATH"}` | 별도로 남아 있는 **8종 단순 카드 직접 호출 경로**. 현재 78장 타로 UI와 구별해야 함 |
| `MBTI` | `{"answers":["A","B", ... 총 12개]}` | 답은 각각 `A`/`B`; 3문항씩 E/I, S/N, T/F, J/P를 결정하고 테마 매핑. 로그인 회원의 MBTI 결과를 취향 정보에 저장 |

`TAROT`와 `MBTI`에는 선택적으로 `regionId`를 넣어 지원 지역으로 범위를 좁힐 수 있다. 다트 `PROVINCE`의 `landing`은 한글/공백 2~30자다. `POINT`의 좌표가 지원 행정경계 밖이면 422. 잘못된 게임 종류·입력은 400이다.

추천 성공 응답(`200 OK`)의 구조:

```json
{
  "algorithmVersion": "REC-V1",
  "resultToken": "결과 UUID",
  "gameType": "MBTI",
  "gameSummary": {"gameType":"MBTI","mbtiType":"INFP","themes":["NATURE","CAFE"]},
  "candidates": [
    {
      "placeId": 1,
      "regionId": 1,
      "regionName": "지역명",
      "provinceCode": "시도 코드",
      "provinceName": "시도명",
      "name": "장소명",
      "address": "주소",
      "latitude": 0,
      "longitude": 0,
      "themes": ["NATURE"],
      "score": 85,
      "reasons": ["추천 근거"],
      "source": {"sourceCode":"원천 코드","externalId":"원천 ID"},
      "tagMappingVersion": "태그 버전",
      "imageUrl": null,
      "imageCopyrightCode": null
    }
  ],
  "emptyReason": null,
  "tripCondition": {"theme":"NATURE"},
  "appliedPreference": {"NATURE":2,"CITY":0,"SEA":0,"FOOD":0,"CAFE":0,"CULTURE":0,"ACTIVITY":0,"RELAX":1},
  "tarotMapVersion": "TAROT-MAP-V1",
  "mbtiMapVersion": "MBTI-MAP-V1",
  "createdAt": 0
}
```

위 ID·장소·점수는 **구조 설명용 예시**다. `createdAt`은 Unix 밀리초다. 실제 결과는 최대 12곳이며, 조건에 맞는 장소가 없으면 **200 + 빈 `candidates` + `emptyReason` 문자열**을 반환한다. 취향값이 모두 0이면 `score`는 `null`일 수 있다. 일반적으로 음식점·카페 후보는 최대 3곳이지만 여행 조건의 테마가 `FOOD` 또는 `CAFE`면 이 제한을 적용하지 않는다. 점수는 취향 적합도와 게임 적합도를 결합하며, `TAROT`/`MBTI`는 게임 테마와 하나도 겹치지 않는 장소를 후보에서 제외한다.

#### 다트 JSP 폼

`GET /gogo/dart`: 전체 HTML 페이지. 세션에 다트 라운드·CSRF 토큰을 준비한다.

| 메서드·경로 | 폼 필드 | 현재 동작 |
|---|---|---|
| `POST /gogo/dart/throw` | `_csrf`와 `x`,`y`(SVG 좌표), 또는 `_csrf`와 `lucky=1` | 다트를 던져 적중 지역과 티켓을 세션에 기록. 한 라운드 최대 3회 |
| `POST /gogo/dart/choose` | `_csrf`, `ticket`(발급받은 1~3번 티켓) | 해당 적중 위치로 추천을 계산하고 `303`으로 `/gogo/#result` 이동 |
| `POST /gogo/dart/new` | `_csrf` | 새 라운드 시작. 방문 기록(passport)은 유지 |

`/throw`에 `X-Requested-With: fetch`를 보내면 전체 페이지 대신 `200 text/html`의 `#db-throw`, `#db-marks`, `#db-panel` 조각을 반환한다. `#db-throw`의 `data-hit`, `data-x`, `data-y`, `data-code`, `data-darts-left`를 화면 갱신에 쓴다. 일반 폼 요청은 리다이렉트한다. 좌표 오류 400, 던질 횟수 초과 409, CSRF 오류 403(조각 요청 기준)이다. `/choose`는 현재 화면에서 일반 폼 제출을 사용한다.

#### 78장 타로 JSP 폼

`GET /gogo/tarot`: 전체 HTML 페이지. 카드 덱·리딩 상태·CSRF 토큰을 세션에 둔다. 아래 POST는 모두 `application/x-www-form-urlencoded`이며 `_csrf`가 필요하다.

| 메서드·경로 | 추가 폼 필드 | 진행 조건 / 효과 |
|---|---|---|
| `POST /gogo/tarot/shuffle` | 없음 | 덱 셔플 |
| `POST /gogo/tarot/reversals` | `on=1` 또는 `on=0` | 셔플 단계에서 역방향 허용 여부 선택 |
| `POST /gogo/tarot/split` | 없음 | 최소 1회 셔플 후 덱 분할 |
| `POST /gogo/tarot/cut` | `pile=1`~`3` | 더미 선택 |
| `POST /gogo/tarot/draw` | `pos=0`~`77` | 서로 다른 카드 3장 선택 |
| `POST /gogo/tarot/flip` | `slot=1`~`3` | 선택한 3장을 순서대로 공개 |
| `POST /gogo/tarot/choose` | 없음 | 공개까지 완료한 리딩으로 추천 계산 후 `303`으로 `/gogo/#result` 이동 |
| `POST /gogo/tarot/style` | `style=classic` 또는 `style=cute` | 카드 그림 변경. 진행 중인 덱·카드·해석은 유지 |
| `POST /gogo/tarot/new` | 없음 | 새 리딩 시작 |

진행 상태는 `SHUFFLE → CUTTING → SPREAD → REVEAL → READ`이며 서버가 검증한다. `X-Requested-With: fetch`가 있으면 대부분의 진행 요청은 `200 text/html`의 `#tr-table` 조각을 반환한다. `/choose`는 현재 화면에서 일반 폼 제출·리다이렉트를 사용한다. 진행 단계나 값이 틀리면 조각 요청은 409 `text/plain`이고, 일반 폼 요청은 오류 메시지를 세션에 담아 타로 페이지로 돌려보낸다. 카드 앞면은 뒤집기 전에는 전달하지 않는다.

### 결과 보관(회원 전용)

`POST /gogo/api/saved-recommendations`

```json
{"resultToken":"추천 응답의 resultToken","saveKey":"중복 방지 키"}
```

`saveKey`는 영문·숫자·`_`·`-`로 된 8~64자이며 현재 프런트는 `resultToken`을 그대로 사용한다. 방금 만든 **동일 세션의 마지막 추천**, 생성 후 30분 이내, 후보 1곳 이상일 때 저장할 수 있다. 응답은 `{ "savedId": 1, "savedAt": "저장 시각" }`이다. 비로그인 401, 결과 만료·불일치 409다.

`GET /gogo/api/saved-recommendations`는 회원의 보관 목록을 반환한다. `?savedId=1`을 붙이면 해당 항목만 조회한다. 목록 항목은 `savedId`, 추천 결과 전체를 담은 `snapshot`, `savedAt`, `visitStatus`를 가진다. `POST /gogo/api/saved-recommendations`에 `{ "savedId": 1, "action": "WISH" }`를 보내면 `WISH`/`VISITED`/`REMOVE` 중 하나로 상태를 바꾸고 `{ "ok": true }`를 반환한다.

### 연동 시 주의사항

- 게임별로 URL을 `/api/recommendations/tarot`처럼 나누지 않았다. JSON 추천 계산의 단일 엔드포인트가 `gameType`으로 분기한다. 다만 다트·78장 타로의 **현재 화면은 별도 JSP Servlet 경로**로 진행한다.
- 룰렛은 서버 발급 `rouletteToken`, 78장 타로는 서버 세션의 완료된 `readingId`가 필요하다. 클라이언트가 결과 지역·카드를 임의로 확정했다고 신뢰하지 않는다.
- `GET /api/catalog`의 8종 `cards`와 `/tarot`의 78장 카드 리딩은 서로 다른 구현 경로다.
- 성공/오류 HTTP 상태와 `Content-Type`이 JSON API와 JSP 조각 요청에서 다르다. 프런트에서 하나의 JSON 파서로 처리하면 실패한다.
- 현재 구현의 정확한 출처: `TravelServlet`, `RecommendationService`, `TravelRules`, `DartServlet`, `TarotServlet`, `ApiFilter`, `assets/js/app.js`, `assets/js/games.js`, `assets/js/dart-board.js`, `assets/js/tarot.js`.
