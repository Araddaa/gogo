# gogo 구현·검증 체크리스트

PDF v3.2 §「실행 순서와 완료 판정」+ 기능설계서 1순위 기능을 저장소 작업 단위로 풀었다.

## 0. 문서·환경

- [ ] 팀이 **부산 한정**·**REC-V1**·**8테마** 범위 합의
- [ ] Java 17, Tomcat 10.1 (`jakarta.servlet`), MySQL 8.x, `utf8mb4`
- [ ] API 키·DB 비밀번호는 `.env` / Tomcat context (Git 제외)

## 1. MySQL

- [ ] `db/schema.sql` 팀 DB에서 실행 (FK·UNIQUE·CHECK·인덱스)
- [ ] `db/seed_themes.sql` 실행 → 8행
- [ ] 부산 16구·군 `TOURISM_REGION` 시드 + VWorld 경계 적재 (코드는 API 시험 후 확정)
- [ ] 재실행·중복 insert·FK 위반 **거부** 수동 테스트

**완료 판정:** 7테이블 생성, 테마 8개, 최소 1개 구·군 + 테스트 장소 1건 insert 가능.

## 2. 시드·배치

- [ ] KTO `areaBasedList2` 부산 전 페이지 수집
- [ ] `(SOURCE_CODE, EXTERNAL_ID)` upsert
- [ ] 좌표·부산 범위·중복 contentid 거부 집계 (로그/CSV)
- [ ] 자동 태그 후보 → 검수 → `PLACE_THEME` + `TAG_STATUS`
- [ ] 구·군당 검수 8건+ / 총 128건+ 목표 또는 `IS_SUPPORTED=FALSE`

**완료 판정:** 추천 API가 **공공 API 없이** DB만으로 후보 반환.

## 3. 추천 서버 (`POST /api/recommendations`)

- [ ] 4 `gameType` 검증 분기
- [ ] 후보: 활성 + AUTO/MANUAL + PLACE_THEME + (타로/MBTI) EXISTS 테마
- [ ] REC-V1 Java 구현 + 동점 `PLACE_ID ASC`
- [ ] 빈 결과 시 무작위 대체 **금지**
- [ ] `resultToken` 세션 저장

**완료 판정:** 통합 테스트 4게임 × (부산 전체 / 특정 구·군) 시나리오.

## 4. 계정·보관

- [ ] 회원가입/로그인/세션
- [ ] `POST /api/preferences`
- [ ] MBTI 완료 → `USER_PREFERENCE.MBTI_TYPE_CODE` (보관과 독립)
- [ ] `POST /api/saved-recommendations` + `saveKey` 멱등
- [ ] `GET /api/saved-recommendations` 스냅샷 우선

## 5. 프런트 (JSP + JS)

- [ ] 공통 여행 조건
- [ ] 다트: Pointer Events, 서버 좌표 검증, 5→10km UX
- [ ] 룰렛: 서버 당첨 후 애니메이션 동기화
- [ ] MBTI 12문항 + 결과 카드
- [ ] 타로 8장 1장 뽑기
- [ ] 결과: 추천 이유, 점수 표기 규칙(REC-V1)
- [ ] 실행 중 버튼 잠금 (기능설계서 §5.5)

## 6. QA (v3.2 §5)

- [ ] 배치 부분 실패 후 기존 `IS_ACTIVE` 유지
- [ ] UNTAGGED·좌표 누락 장소 추천 제외
- [ ] 권리 미확인 이미지 미노출
- [ ] 잘못된 /100 점수·지역·이미지 없음

## 7. 역할별 PR 단위 (권장)

| 순서 | PR | 담당 영역 |
|------|-----|-----------|
| 1 | DDL + theme seed + DB config | 팀원 4 |
| 2 | Place repository + batch skeleton | 팀원 4 |
| 3 | Recommendation service + REC-V1 | 팀원 3 |
| 4 | Auth + preferences + saved | 팀원 1 |
| 5 | Dart + Roulette UI | 팀원 2 |
| 6 | MBTI + Tarot UI | 팀원 3 |
| 7 | Result JSP + map markers | 팀원 2·4 |

체크 완료 시 README 「첫 구현 순서」와 동기화한다.
