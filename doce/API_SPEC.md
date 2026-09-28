# gogo REST API 명세 (MVP)

**베이스 URL:** `/gogo` (WAR 컨텍스트)  
**Content-Type:** `application/json; charset=UTF-8`  
**알고리즘 버전:** `REC-V1` (응답 필드 `algorithmVersion`)

상세 DB·게임 계약: [`MYSQL_INTEGRATED_DESIGN_v3.2.md`](MYSQL_INTEGRATED_DESIGN_v3.2.md)

---

## GET `/api/health`

연결 확인. `{ "status": "ok" }`

---

## POST `/api/preferences`

**인증:** 회원 세션 필요.

### 요청

```json
{
  "nature": 2,
  "city": 0,
  "sea": 1,
  "food": 2,
  "cafe": 1,
  "culture": 1,
  "activity": 0,
  "relax": 1,
  "travelStyleCode": "RELAXED",
  "transportCode": "PUBLIC"
}
```

각 테마 필드: 정수 **0..2**.

### 응답

```json
{
  "userId": 1,
  "setupCompletedAt": "2026-09-28T12:00:00"
}
```

**비회원:** 동일 필드를 **세션**에만 저장 (별도 엔드포인트 또는 추천 요청 body에 포함 — 팀에서 하나로 통일).

---

## POST `/api/recommendations`

**인증:** 없음 (비회원 가능). 회원이면 저장된 `USER_PREFERENCE`와 이번 `tripCondition`·`sessionPreference` 병합.

### 공통 body

```json
{
  "gameType": "DART",
  "tripCondition": {
    "periodCode": "DAY_TRIP",
    "companionCode": "FRIENDS",
    "budgetCode": "UNDER_100K",
    "transportCode": "ANY"
  },
  "sessionPreference": { },
  "gamePayload": { }
}
```

`gameType`: `DART` | `ROULETTE` | `TAROT` | `MBTI`

### gamePayload 예시

**DART — 구·군**

```json
{
  "mode": "DISTRICT",
  "regionId": 3
}
```

**DART — 지점**

```json
{
  "mode": "POINT",
  "latitude": 35.158,
  "longitude": 129.160,
  "radiusKm": 5
}
```

**ROULETTE**

```json
{
  "rouletteToken": "issued-by-server-after-spin-request"
}
```

(실제 2단계 API — 후보 발급 + 결과 확정 — 는 팀 Servlet 설계에서 분리 가능. 토큰 재검증 원칙은 v3.2 유지.)

**TAROT**

```json
{
  "cardId": "BLUE_REST",
  "regionId": null
}
```

**MBTI**

```json
{
  "answers": [ "A", "B", "A", "..." ],
  "regionId": null
}
```

또는 서버가 이미 채점한 `resultToken` (조작 방지를 위해 **서버 채점 우선**).

### 성공 응답

```json
{
  "algorithmVersion": "REC-V1",
  "resultToken": "opaque-session-token",
  "gameSummary": { },
  "candidates": [
    {
      "placeId": 101,
      "regionId": 3,
      "name": "○○공원",
      "score": 83,
      "reasons": ["바다·휴식 테마와 잘 맞아요"],
      "source": { "sourceCode": "KTO", "externalId": "1234567" }
    }
  ],
  "emptyReason": null
}
```

- `score`: 0..100 정수, **G·P 모두 없으면 null** (발견 추천)
- 후보 0건: `candidates: []`, `emptyReason`에 사용자 안내 코드/메시지

### 오류 (예시)

| HTTP | code | 설명 |
|------|------|------|
| 400 | `INVALID_COORDINATE` | 부산 밖 좌표 |
| 400 | `INVALID_REGION` | 미지원/조작 regionId |
| 400 | `INVALID_GAME_PAYLOAD` | gameType별 필드 누락 |
| 409 | `ROULETTE_TOKEN_MISMATCH` | 룰렛 토큰 불일치 |

---

## POST `/api/saved-recommendations`

**인증:** 회원 필수.

### 요청

```json
{
  "resultToken": "from-recommendations-response",
  "saveKey": "client-generated-or-hash-per-click"
}
```

### 응답

```json
{
  "savedId": 42,
  "savedAt": "2026-09-28T12:05:00"
}
```

`UNIQUE(USER_ID, SAVE_KEY)` — 중복 클릭 시 기존 `savedId` 반환(멱등) 권장.

---

## GET `/api/saved-recommendations`

**인증:** 회원.

### 쿼리

- `savedId` (optional) — 없으면 목록, 있으면 상세

목록 항목은 `RESULT_SNAPSHOT` 기준 표시. 현재 `TOURISM_PLACE` 값과 다를 수 있음을 UI에 짧게 안내.

---

## 세션 데이터 (비회원)

| 키 | 내용 |
|----|------|
| `tripCondition` | 이번 여행 조건 |
| `sessionPreference` | 8테마 0..2 |
| `lastRecommendation` | `resultToken` + 후보 (보관 전) |
| `gameState` | 룰렛 토큰, MBTI 진행 등 |

로그인 후 보관 시 `resultToken`만 서버가 검증해 DB 저장.

---

## 버전·매핑 필드 (보관 스냅샷에 포함 권장)

- `algorithmVersion`: `REC-V1`
- `tarotMapVersion`: `TAROT-MAP-V1`
- `mbtiMapVersion`: `MBTI-MAP-V1`
- `tagMappingVersion`: 장소별 `TOURISM_PLACE.TAG_MAPPING_VERSION`
