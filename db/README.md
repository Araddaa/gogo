# 데이터베이스 스크립트

MySQL 통합 설계 v3.2 기준 **7개 영구 테이블** DDL과 테마 시드입니다.

| 파일 | 설명 |
|------|------|
| `schema.sql` | DROP + CREATE (개발 DB 초기화용). **운영 DB에는 그대로 실행하지 마세요.** |
| `seed_themes.sql` | `THEME` 8행 |

## 실행 순서 (로컬·개발)

```bash
mysql -u ... -p ... gogo_dev < db/schema.sql
mysql -u ... -p ... gogo_dev < db/seed_themes.sql
```

`TOURISM_REGION`(부산 구·군)과 KTO 배치 적재는 API 키·ldong 코드 확정 후 `batch` 모듈 또는 별도 SQL로 추가합니다.

## 검증 상태

PDF v3.2와 동일하게, **이 저장소의 SQL은 아직 팀 MySQL에서의 공식 실행 로그가 없습니다.** FK·CHECK·SRID 4326 `MULTIPOLYGON`은 버전별로 한 번씩 확인하세요.

설계 설명: [`../doce/MYSQL_INTEGRATED_DESIGN_v3.2.md`](../doce/MYSQL_INTEGRATED_DESIGN_v3.2.md)
