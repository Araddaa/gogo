# 감감(gogo) MySQL 통합 설계 v3.2 (테마 필터)

**기준일:** 2026-09-28 · **범위:** 부산광역시 한정 · **팀:** 4인 · 2주  
**원본:** `감감_gogo_부산한정_MySQL_통합설계_v3.2_테마필터.pdf`

이 문서는 저장소에서 팀이 함께 수정·참조하는 Markdown 정리본입니다. PDF와 충돌하면 **팀이 PDF v3.2를 확정한 뒤** 이 파일을 맞춥니다.

## 한 줄 요약

영구 테이블 **7개**만 둔다. 관광지·경계·태그는 **사전 적재**하고, 추천 요청 시 **DB만 조회**한다. 게임 중간 상태는 **세션**, 사용자가 **보관**을 누를 때만 `SAVED_RECOMMENDATION`에 저장한다.

| 테이블 | 역할 |
|--------|------|
| `APP_USER` | 회원 계정 |
| `USER_PREFERENCE` | 회원당 0~1행, 8테마 선호(0~2) + 선택 MBTI |
| `TOURISM_REGION` | 부산 구·군 + VWorld 경계 |
| `TOURISM_PLACE` | KTO 등 원본 보존 + 태그 상태 |
| `THEME` | 허용 8테마 사전 |
| `PLACE_THEME` | 장소당 검수된 1~3테마 |
| `SAVED_RECOMMENDATION` | 명시적 보관 스냅샷 |

## 관계 (책임)

```
APP_USER 1 ─ 0..1 USER_PREFERENCE
APP_USER 1 ─ N SAVED_RECOMMENDATION
TOURISM_REGION 1 ─ N TOURISM_PLACE
TOURISM_PLACE N ─ M THEME (via PLACE_THEME)
TOURISM_REGION 0..N ─ SAVED_RECOMMENDATION.PRIMARY_REGION_ID (NULL 허용)
```

**ERD에 넣지 않는 것:** 비회원 세션, 게임 중간 결과, 카드 매핑 규칙 테이블, 배치 실패 로그 테이블.

## 두 기존 문서에서 흡수한 것

- 간결한 부산 구·군 모델, 회원 MBTI NULL 허용, **공통 추천 API**, **70:30** 서버 점수(`REC-V1`)
- MySQL JSON, 정규화 태그, `TAG_STATUS`, 원본 분류 보존, 안전한 배치 upsert
- 타로 카드 → 공통 테마, 비회원 세션, `SAVE_KEY` 중복 방지, 출처·이미지 권리 필드

**의도적으로 생략:** 중간 게임 결과 테이블, 태그 규칙 테이블, 적재 운영 전용 테이블.

## 추천 후보 조건

`IS_ACTIVE=TRUE` + 지원 구·군 + `TAG_STATUS IN ('AUTO','MANUAL')` + `PLACE_THEME` 1개 이상.

게임에서 테마가 있으면(타로·MBTI) **`PLACE_THEME`에 1개 이상 일치**해야 후보에 남는다. 일치 0건이면 무관한 관광지를 섞지 않고 **「조건에 맞는 장소 없음」**.

## 점수 REC-V1

- **P** = Σ(장소 각 테마에 대한 선호 강도) / (2 × 장소 테마 수), 0..1
- **G** = 게임 테마 일치 비율(0..1) 또는 다트 지점 **거리 신호**(0..1). 타로·MBTI는 G=0인 장소는 **조회 단계에서 제외**
- **S** = G 있음 → `HALF_UP(70P + 30G)` / G 없음 → `HALF_UP(100P)`
- 선호 없이 G만 → 게임 기준 정렬, **「/100」 점수는 표시하지 않음**
- P·G 둘 다 없음 → 안정적 셔플 또는 `PLACE_ID` 순 **발견 추천**

화면 표기: **「추천 점수 83/100」** (적합 확률 %가 아님). 기간·예산·교통은 신뢰 데이터 전까지 점수 가산 없음.

## 공통 API

| 메서드 | 경로 | DB 반영 |
|--------|------|---------|
| POST | `/api/preferences` | 회원 → `USER_PREFERENCE` upsert. 비회원 → 세션 |
| POST | `/api/recommendations` | 조회만. MBTI 회원 완료 시 프로필 갱신 예외 |
| POST | `/api/saved-recommendations` | `resultToken` + `saveKey` → `SAVED_RECOMMENDATION` |
| GET | `/api/saved-recommendations` | 스냅샷 우선 표시 |

### POST `/api/recommendations` 게임별 계약

| gameType | 클라이언트 | 서버 |
|----------|------------|------|
| `DART` | `mode=DISTRICT\|POINT`, `regionId` 또는 `lat/lng/radiusKm` | 부산 경계 검증, 구·군 또는 반경 필터 |
| `ROULETTE` | 서버 발급 후보/당첨 `regionId` 토큰 | 재검증. 당첨 지역은 필터만 |
| `TAROT` | `cardId`, `regionId` optional | 카드 → 1~2 `THEME_CODE` |
| `MBTI` | 답변/결과 토큰, `regionId` optional | 서버 채점 → 1~2 테마, 회원 프로필 갱신 |

처리 순서: **검증 → 조건 결합 → 후보 조회 → Java 채점·정렬 → JSON 응답** (보관은 별도 POST).

## 배치 적재 (추천 요청 중 공공 API 호출 금지)

1. **지역:** KTO ldong 부산 구·군 + VWorld 경계 → `TOURISM_REGION`
2. **장소:** `areaBasedList2` 페이지 전체, 유형 12·14·28·39, upsert, 거부 사유 집계
3. **태그:** 자동 후보만, 미분류는 `UNTAGGED`, 임의 점수 금지
4. **재동기화:** 전 페이지 성공 시에만 누락 비활성화 검토. 부분 실패 시 기존 활성 유지

## 검증 메모 (PDF 그대로)

- 원본 PDF의 「MySQL 실행 검증」은 **원본 SQL·로그 미전달** → 이 저장소 DDL도 **팀 MySQL에서 별도 실행·테스트** 전제
- 미확정: 실제 부산 ldong 코드, VWorld 레이어/버전, 이미지 사용 조건, 카드/MBTI→테마 표(코드는 `docs/THEME_MAPPING_AND_TAGGING_MVP.md` 및 `src/main/resources/mapping/*.csv`)

## 관련 링크

- [한국관광공사 국문 관광정보 API](https://www.data.go.kr/data/15101578/openapi.do)
- [VWorld 행정구역 API](https://www.data.go.kr/data/15123903/openapi.do)
- MySQL: [Spatial](https://dev.mysql.com/doc/refman/8.0/en/spatial-type-overview.html) · [JSON](https://dev.mysql.com/doc/refman/8.0/en/json.html)

**DDL 초안:** [`../db/schema.sql`](../db/schema.sql) · **테마 시드:** [`../db/seed_themes.sql`](../db/seed_themes.sql)
