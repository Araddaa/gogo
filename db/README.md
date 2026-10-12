# 데이터베이스 스크립트

현재 서버 스키마와 초기화 절차는 [데이터베이스 안내](../docs/데이터베이스.md)를 확인합니다.

| 경로 | 용도 |
|---|---|
| [src/main/resources/db/](../src/main/resources/db/) | 서버가 사용하는 기본 스키마·후기·방문·공유 여행 SQL과 장소 자료 |
| [migrations/20261006_travel_notes.sql](migrations/20261006_travel_notes.sql) | 별도로 적용하는 여행 주의노트 마이그레이션 |
| [schema.sql](schema.sql) | 초기 부산 설계의 DROP + CREATE. 현재 서버 초기화에는 사용하지 않으며 데이터가 있는 DB에 실행 금지 |
| [seed_themes.sql](seed_themes.sql) | 공통 테마 8종 시드 |

여행 주의노트 적용 순서는 [여행 팁 문서](../docs/여행-팁.md#db-적용-순서)를 따릅니다. 외부 장소 데이터 적재는 [TourAPI 안내](../docs/관광데이터-적재.md)에 있습니다.
