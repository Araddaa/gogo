# gogo 프로젝트 문서

설계, 기능, API와 검증 기록을 `docs/`에서 함께 관리합니다.

## 실행과 API

| 문서 | 용도 |
|------|------|
| [프로젝트 README](../README.md) | 설치, 실행 설정과 프로젝트 구조 |
| [JSP_IMPLEMENTATION.md](JSP_IMPLEMENTATION.md) | JSP 구현, 실행 설정, API와 검증 범위 |
| [API_SPEC.md](API_SPEC.md) | 초기 Servlet JSON API 설계 |
| [GAME_API_SPEC.md](GAME_API_SPEC.md) | 현재 코드 기준 다트·룰렛·타로·MBTI 게임 API 명세 |
| [ERROR_PAGES.md](ERROR_PAGES.md) | 오류 페이지와 검증 방법 |
| [admin-console.md](admin-console.md) | 관리자 콘솔(`/admin`): 권한, 화면, 관리 작업, 기능 설정, 트래픽, DB 테이블 |

## 기능

| 문서 | 용도 |
|------|------|
| [GAME_ARCADE.md](GAME_ARCADE.md) | 게임 조작과 상태, 감귤 배구의 온라인·LAN 접속 |
| [ROUTE_PLANNER.md](ROUTE_PLANNER.md) | 여행 루트 규칙과 상세 지도 |
| [shared-trips.md](shared-trips.md) | 함께 여행하기 |
| [place-reviews.md](place-reviews.md) | 장소 후기 |
| [travel-notes.md](travel-notes.md) | 여행 기록 |
| [pinball.md](pinball.md) | 핀볼 게임 |
| [EASTER_EGGS.md](EASTER_EGGS.md) | 숨은 여행 수첩과 이스터에그 검증 (개발용 스포일러) |
| [MASCOT.md](MASCOT.md) | 감감 캐릭터의 반응, 설정과 검증 |
| [mascot-web-search.md](mascot-web-search.md) | 감감 웹 검색 |

## 설계와 데이터

| 문서 | 용도 |
|------|------|
| [MYSQL_INTEGRATED_DESIGN_v3.2.md](MYSQL_INTEGRATED_DESIGN_v3.2.md) | PDF v3.2 MySQL·추천·API 통합 설계 |
| [FUNCTIONAL_DESIGN_BUSAN_SCOPE.md](FUNCTIONAL_DESIGN_BUSAN_SCOPE.md) | 기능중심설계서 → 부산 MVP 적용 매트릭스 |
| [THEME_MAPPING_AND_TAGGING_MVP.md](THEME_MAPPING_AND_TAGGING_MVP.md) | 타로·MBTI·태깅·검수 규칙 (`TAG-V1`) |
| [TOURAPI_IMPORT.md](TOURAPI_IMPORT.md) | TourAPI 적재 방법과 테마 매핑 |
| [NATIONWIDE_IMPLEMENTATION.md](NATIONWIDE_IMPLEMENTATION.md) | 첫 전국 713곳의 출처와 전국 필터 |
| [remote-db-schema-20261007.md](remote-db-schema-20261007.md) | 2026-10-07 원격 DB 스키마 기록 |
| [remote-db-ddl-20261007.sql](remote-db-ddl-20261007.sql) | 해당 스키마의 DDL |
| [DB 스크립트](../db/) | 스키마, 테마 시드와 마이그레이션 |

원본 PDF (로컬):

- `감감_gogo_부산한정_MySQL_통합설계_v3.2_테마필터.pdf`
- `인터랙티브_여행지_추천_플랫폼_기능중심설계서.pdf`

## 타로 아트

| 문서·자료 | 용도 |
|-----------|------|
| [TAROT_ART.md](TAROT_ART.md) | 타로 카드 그림 제작과 가져오기 |
| [tarot-art-prompts.json](tarot-art-prompts.json) · [tarot-cute-prompts.json](tarot-cute-prompts.json) | 클래식·귀여운 스타일 생성 프롬프트 |
| [tarot-art-manifest.json](tarot-art-manifest.json) · [tarot-cute-manifest.json](tarot-cute-manifest.json) | 카드 이미지 파일 목록 |
| [tarot-art-edits.json](tarot-art-edits.json) · [tarot-cute-edits-sp.json](tarot-cute-edits-sp.json) · [tarot-cute-edits-wc.json](tarot-cute-edits-wc.json) | 이미지 수정 기록 |

## 구현과 검증 기록

| 문서 | 용도 |
|------|------|
| [IMPLEMENTATION_CHECKLIST.md](IMPLEMENTATION_CHECKLIST.md) | 2주 구현·QA 체크리스트 |
| [AI 감사 기록](ai-audit/) | 기존 AI 검증 자료 |
| [2026-10-09 시스템 QA](system-qa/20261009/README.md) | 사용자 흐름, 코드·통합 테스트와 오류 수정 결과 |
