# gamgam 원격 DB 테이블 명세

2026년 10월 7일 12:07 한국 시간에 조회한 원격 MySQL `gamgam` DB의 실제 구조다. 테이블 24개, 컬럼 154개, 외래키 30개가 있다. 테이블 역할은 프로젝트의 저장소 코드와 컬럼 구조를 기준으로 정리했다. 건수는 각 테이블에 `COUNT(*)`를 실행한 결과이며 조회 이후 바뀔 수 있다.

## DB 기본 정보

| 항목 | 값 |
| --- | --- |
| DB 이름 | `gamgam` |
| MySQL 버전 | `9.7.2` |
| 저장 엔진 | 전체 24개 테이블 InnoDB |
| 기본 문자셋 | `utf8mb4` |
| DB 기본 정렬 규칙 | `utf8mb4_0900_ai_ci` |
| 테이블 정렬 규칙 | `utf8mb4_unicode_ci`, `utf8mb4_0900_ai_ci` |
| 뷰 | 0개 |

실제 테이블 이름은 모두 소문자이며 컬럼 이름은 대문자다. 기존 `db/README.md`와 `db/schema.sql`의 7개 테이블은 초기 설계 범위이고, 현재 원격 DB에는 후기, 방문 기록, 공유 여행, 주의노트 등 추가 테이블이 존재한다.

## 기능별 테이블 목록

### 회원과 로그인

| 테이블 | 역할 | 기본키 | 행 수 |
| --- | --- | --- | ---: |
| `app_user` | 회원 계정, 권한, 활성 상태 | `USER_ID` | 7 |
| `user_preference` | 여행 테마 선호도, MBTI, 이동 방식 | `USER_ID` | 5 |
| `remember_login` | 자동 로그인 토큰 해시와 만료 시간 | `TOKEN_HASH` | 7 |

### 관광지와 테마

| 테이블 | 역할 | 기본키 | 행 수 |
| --- | --- | --- | ---: |
| `tourism_region` | 관광 지역과 중심 좌표, 행정 경계 | `REGION_ID` | 23 |
| `tourism_place` | 관광지 이름, 주소, 좌표, 이미지, 원본 데이터 식별자 | `PLACE_ID` | 31,343 |
| `theme` | 여행 테마 코드와 이름 | `THEME_CODE` | 8 |
| `place_theme` | 관광지와 테마의 다대다 연결 | `PLACE_ID, THEME_CODE` | 38,953 |
| `tourism_place_food_info` | 음식점 메뉴, 영업시간, 연락처 등 추가 정보 | `PLACE_ID` | 258 |

### 보관함과 방문 기록

| 테이블 | 역할 | 기본키 | 행 수 |
| --- | --- | --- | ---: |
| `saved_recommendation` | 게임 기반 추천 결과, 여행 조건, 보관 상태 | `SAVED_ID` | 38 |
| `user_visited_district` | 사용자가 방문 표시한 시군구 | `USER_ID, DISTRICT_CODE` | 13 |
| `user_visited_emd` | 사용자가 방문 표시한 읍면동 | `USER_ID, EMD_CODE` | 28 |

### 관광지 후기

| 테이블 | 역할 | 기본키 | 행 수 |
| --- | --- | --- | ---: |
| `place_review` | 회원별 관광지 평점과 후기 | `REVIEW_ID` | 9 |
| `place_review_photo` | 후기 사진의 바이너리 데이터 | `PHOTO_ID` | 3 |
| `place_review_report` | 후기 신고 사유와 신고자 | `REVIEW_ID, USER_ID` | 0 |
| `place_review_tip` | 후기별 방문일과 여행 팁 | `REVIEW_ID` | 1 |
| `place_review_tip_tag` | 후기 팁에 연결한 태그 코드 | `REVIEW_ID, TAG_CODE` | 2 |

### 여행 주의노트

| 테이블 | 역할 | 기본키 | 행 수 |
| --- | --- | --- | ---: |
| `travel_note` | 방문 당시의 주의사항, 해결 팁, 공개 및 관리자 처리 상태 | `POST_ID` | 1 |
| `travel_note_tag` | 주의사항 태그 코드와 이름 | `TAG_CODE` | 7 |
| `travel_note_post_tag` | 주의노트와 태그의 다대다 연결 | `POST_ID, TAG_CODE` | 1 |
| `travel_note_helpful` | 회원별 도움 됐어요 표시 | `POST_ID, USER_ID` | 1 |
| `travel_note_report` | 주의노트 신고와 관리자 처리 기록 | `REPORT_ID` | 0 |

### 함께 여행과 배치 작업

| 테이블 | 역할 | 기본키 | 행 수 |
| --- | --- | --- | ---: |
| `shared_trip` | 공유 여행방, JSON 상태, 변경 버전 | `ROOM_ID` | 22 |
| `shared_trip_member` | 공유 여행방 참여자와 권한 | `ROOM_ID, USER_ID` | 8 |
| `job_lease` | 배치 작업 실행권 보유자와 만료 시간 | `JOB_NAME` | 0 |

## 주요 연결 구조

- 회원 `app_user`에 선호도, 자동 로그인, 보관함, 방문 기록, 후기, 주의노트, 공유 여행방이 연결된다.
- 지역 `tourism_region` 하나에 관광지 `tourism_place` 여러 개가 연결된다.
- 관광지와 테마는 `place_theme`으로 연결된다. 음식점 추가 정보는 관광지별 `tourism_place_food_info`에 저장된다.
- `place_review`에 사진, 신고, 팁이 연결되고 팁의 태그는 `place_review_tip_tag`에 저장된다.
- `travel_note`에 태그 연결, 도움 표시, 신고가 연결된다. 태그 기준값은 `travel_note_tag`에 저장된다.
- `shared_trip_member`는 회원과 공유 여행방을 연결한다.

## 저장 방식과 제약

- `saved_recommendation`은 게임 결과, 여행 조건, 선호도, 추천 결과를 JSON 컬럼에 저장한다. 공유 여행방의 상태는 `shared_trip.STATE_JSON`에 저장한다.
- 후기 사진은 `place_review_photo.IMAGE_DATA`의 `MEDIUMBLOB`에 저장한다.
- 지역 경계는 `tourism_region.BOUNDARY_GEOM`의 `MULTIPOLYGON`이며 실제 DDL의 SRID는 4326이다.
- 관광지 후기는 `(PLACE_ID, USER_ID)`가 유일하므로 같은 회원이 같은 관광지에 후기 여러 개를 저장할 수 없다.
- 보관함은 `(USER_ID, SAVE_KEY)`, 주의노트 신고는 `(POST_ID, USER_ID)` 조합에 유일 제약이 있다. 도움 표시의 기본키는 `(POST_ID, USER_ID)`다.
- 선호도 8개 값은 각각 0~2, 후기 평점은 1~5 범위로 제한된다.
- 실제 `saved_recommendation.GAME_TYPE` CHECK 허용값은 `DART`, `ROULETTE`, `MBTI`, `TAROT`, `SLOT`이다.
- `place_review_tip_tag.TAG_CODE`에는 태그 기준 테이블을 참조하는 외래키가 없다. `REVIEW_ID`만 `place_review_tip`을 참조한다.
- 실제 DB의 모든 외래키와 삭제 규칙은 아래 테이블별 명세에 포함되어 있다.

## 테이블별 컬럼과 키

NULL 허용 여부와 기본값은 실제 메타데이터 기준이다. 기본값 `없음`은 컬럼 기본값이 NULL이거나 명시된 기본값이 없다는 뜻이다. `자동 증가`는 AUTO_INCREMENT이며, 기본키와 외래키는 별도로 표시한다.

### app_user

회원 계정, 권한, 활성 상태. 조회 당시 7행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `USER_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `LOGIN_ID` | `varchar(50)` | 아니오 | 없음 | — |
| `PASSWORD_HASH` | `varchar(255)` | 아니오 | 없음 | — |
| `NICKNAME` | `varchar(50)` | 아니오 | 없음 | — |
| `USER_ROLE` | `varchar(10)` | 아니오 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |
| `IS_ACTIVE` | `tinyint(1)` | 아니오 | `1` | — |
| `DEACTIVATED_AT` | `datetime` | 예 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `USER_ID` |
| `UQ_APP_USER_LOGIN_ID` | 유일 인덱스 | `LOGIN_ID` |

CHECK 제약:

- `CHK_APP_USER_ROLE`: ``(`USER_ROLE` in ('USER','ADMIN'))``

### user_preference

여행 테마 선호도, MBTI, 이동 방식. 조회 당시 5행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `NATURE` | `tinyint` | 아니오 | 없음 | — |
| `CITY` | `tinyint` | 아니오 | 없음 | — |
| `SEA` | `tinyint` | 아니오 | 없음 | — |
| `FOOD` | `tinyint` | 아니오 | 없음 | — |
| `CAFE` | `tinyint` | 아니오 | 없음 | — |
| `CULTURE` | `tinyint` | 아니오 | 없음 | — |
| `ACTIVITY` | `tinyint` | 아니오 | 없음 | — |
| `RELAX` | `tinyint` | 아니오 | 없음 | — |
| `TRAVEL_STYLE_CODE` | `varchar(20)` | 예 | 없음 | — |
| `TRANSPORT_CODE` | `varchar(20)` | 예 | 없음 | — |
| `MBTI_TYPE_CODE` | `char(4)` | 예 | 없음 | — |
| `SETUP_COMPLETED_AT` | `datetime` | 아니오 | 없음 | — |
| `UPDATED_AT` | `datetime` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `USER_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_USER_PREFERENCE_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_PREF_ACTIVITY`: ``(`ACTIVITY` between 0 and 2)``
- `CHK_PREF_CAFE`: ``(`CAFE` between 0 and 2)``
- `CHK_PREF_CITY`: ``(`CITY` between 0 and 2)``
- `CHK_PREF_CULTURE`: ``(`CULTURE` between 0 and 2)``
- `CHK_PREF_FOOD`: ``(`FOOD` between 0 and 2)``
- `CHK_PREF_NATURE`: ``(`NATURE` between 0 and 2)``
- `CHK_PREF_RELAX`: ``(`RELAX` between 0 and 2)``
- `CHK_PREF_SEA`: ``(`SEA` between 0 and 2)``

### remember_login

자동 로그인 토큰 해시와 만료 시간. 조회 당시 7행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `TOKEN_HASH` | `char(64)` | 아니오 | 없음 | — |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `PASSWORD_HASH_AT_ISSUE` | `varchar(255)` | 아니오 | 없음 | — |
| `EXPIRES_AT` | `bigint` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `IDX_REMEMBER_EXPIRY` | 일반 인덱스 | `EXPIRES_AT` |
| `IDX_REMEMBER_USER` | 일반 인덱스 | `USER_ID` |
| `PRIMARY` | 기본키 | `TOKEN_HASH` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_REMEMBER_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### tourism_region

관광 지역과 중심 좌표, 행정 경계. 조회 당시 23행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `REGION_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `KTO_LDONG_REGN_CD` | `varchar(20)` | 아니오 | 없음 | — |
| `KTO_LDONG_SIGNGU_CD` | `varchar(20)` | 아니오 | 없음 | — |
| `REGION_NAME` | `varchar(100)` | 아니오 | 없음 | — |
| `CENTER_LAT` | `decimal(10,7)` | 예 | 없음 | — |
| `CENTER_LNG` | `decimal(10,7)` | 예 | 없음 | — |
| `VWORLD_BOUNDARY_CODE` | `varchar(100)` | 예 | 없음 | — |
| `BOUNDARY_VERSION` | `varchar(30)` | 예 | 없음 | — |
| `BOUNDARY_GEOM` | `multipolygon` | 예 | 없음 | — |
| `IS_SUPPORTED` | `tinyint(1)` | 아니오 | `0` | — |
| `IS_ACTIVE` | `tinyint(1)` | 아니오 | `1` | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `REGION_ID` |
| `UQ_TOURISM_REGION_KTO` | 유일 인덱스 | `KTO_LDONG_REGN_CD`, `KTO_LDONG_SIGNGU_CD` |

### tourism_place

관광지 이름, 주소, 좌표, 이미지, 원본 데이터 식별자. 조회 당시 31,343행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `PLACE_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `REGION_ID` | `bigint` | 아니오 | 없음 | — |
| `SOURCE_CODE` | `varchar(30)` | 아니오 | 없음 | — |
| `EXTERNAL_ID` | `varchar(100)` | 아니오 | 없음 | — |
| `PLACE_NAME` | `varchar(200)` | 아니오 | 없음 | — |
| `ADDRESS` | `text` | 예 | 없음 | — |
| `CONTENT_TYPE_ID` | `varchar(20)` | 예 | 없음 | — |
| `LCLS1` | `varchar(30)` | 예 | 없음 | — |
| `LCLS2` | `varchar(30)` | 예 | 없음 | — |
| `LCLS3` | `varchar(30)` | 예 | 없음 | — |
| `LATITUDE` | `decimal(10,7)` | 예 | 없음 | — |
| `LONGITUDE` | `decimal(10,7)` | 예 | 없음 | — |
| `IMAGE_URL` | `text` | 예 | 없음 | — |
| `IMAGE_COPYRIGHT_CODE` | `varchar(20)` | 예 | 없음 | — |
| `TAG_STATUS` | `varchar(10)` | 아니오 | `UNTAGGED` | — |
| `TAG_MAPPING_VERSION` | `varchar(30)` | 예 | 없음 | — |
| `SOURCE_UPDATED_AT` | `datetime` | 예 | 없음 | — |
| `LAST_SYNCED_AT` | `datetime` | 아니오 | 없음 | — |
| `IS_ACTIVE` | `tinyint(1)` | 아니오 | `1` | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `IDX_PLACE_REGION_ACTIVE_TAG` | 일반 인덱스 | `REGION_ID`, `IS_ACTIVE`, `TAG_STATUS` |
| `PRIMARY` | 기본키 | `PLACE_ID` |
| `UQ_TOURISM_PLACE_SOURCE` | 유일 인덱스 | `SOURCE_CODE`, `EXTERNAL_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_TOURISM_PLACE_REGION` | `REGION_ID` | `tourism_region.REGION_ID` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_PLACE_TAG_STATUS`: ``(`TAG_STATUS` in ('UNTAGGED','AUTO','MANUAL','EXCLUDED'))``

### theme

여행 테마 코드와 이름. 조회 당시 8행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `THEME_CODE` | `varchar(20)` | 아니오 | 없음 | — |
| `THEME_NAME` | `varchar(30)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `THEME_CODE` |

### place_theme

관광지와 테마의 다대다 연결. 조회 당시 38,953행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `PLACE_ID` | `bigint` | 아니오 | 없음 | — |
| `THEME_CODE` | `varchar(20)` | 아니오 | 없음 | — |
| `TAG_SOURCE` | `varchar(10)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `IDX_PLACE_THEME_CODE` | 일반 인덱스 | `THEME_CODE`, `PLACE_ID` |
| `PRIMARY` | 기본키 | `PLACE_ID`, `THEME_CODE` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_PLACE_THEME_PLACE` | `PLACE_ID` | `tourism_place.PLACE_ID` | CASCADE | NO ACTION |
| `FK_PLACE_THEME_THEME` | `THEME_CODE` | `theme.THEME_CODE` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_PLACE_THEME_SOURCE`: ``(`TAG_SOURCE` in ('AUTO','MANUAL'))``

### tourism_place_food_info

음식점 메뉴, 영업시간, 연락처 등 추가 정보. 조회 당시 258행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `PLACE_ID` | `bigint` | 아니오 | 없음 | — |
| `FIRST_MENU` | `varchar(500)` | 예 | 없음 | — |
| `TREAT_MENU` | `varchar(1000)` | 예 | 없음 | — |
| `OPEN_TIME` | `varchar(500)` | 예 | 없음 | — |
| `REST_DATE` | `varchar(300)` | 예 | 없음 | — |
| `PHONE` | `varchar(100)` | 예 | 없음 | — |
| `PACKING` | `varchar(200)` | 예 | 없음 | — |
| `PARKING` | `varchar(300)` | 예 | 없음 | — |
| `RESERVATION` | `varchar(300)` | 예 | 없음 | — |
| `FETCHED_AT` | `datetime` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `PLACE_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_FOOD_INFO_PLACE` | `PLACE_ID` | `tourism_place.PLACE_ID` | NO ACTION | NO ACTION |

### saved_recommendation

게임 기반 추천 결과, 여행 조건, 보관 상태. 조회 당시 38행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `SAVED_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `PRIMARY_REGION_ID` | `bigint` | 예 | 없음 | — |
| `GAME_TYPE` | `varchar(20)` | 아니오 | 없음 | — |
| `GAME_RESULT_SUMMARY` | `json` | 아니오 | 없음 | — |
| `TRIP_CONDITION` | `json` | 아니오 | 없음 | — |
| `APPLIED_PREFERENCE` | `json` | 아니오 | 없음 | — |
| `RESULT_SNAPSHOT` | `json` | 아니오 | 없음 | — |
| `ALGORITHM_VERSION` | `varchar(30)` | 아니오 | 없음 | — |
| `SAVE_KEY` | `varchar(64)` | 아니오 | 없음 | — |
| `SAVED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |
| `VISIT_STATUS` | `varchar(10)` | 아니오 | `WISH` | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `FK_SAVED_REGION` | 일반 인덱스 | `PRIMARY_REGION_ID` |
| `IDX_SAVED_USER_AT` | 일반 인덱스 | `USER_ID`, `SAVED_AT` |
| `PRIMARY` | 기본키 | `SAVED_ID` |
| `UQ_SAVED_USER_KEY` | 유일 인덱스 | `USER_ID`, `SAVE_KEY` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_SAVED_REGION` | `PRIMARY_REGION_ID` | `tourism_region.REGION_ID` | NO ACTION | NO ACTION |
| `FK_SAVED_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_SAVED_GAME_TYPE`: ``(`GAME_TYPE` in ('DART','ROULETTE','MBTI','TAROT','SLOT'))``

### user_visited_district

사용자가 방문 표시한 시군구. 조회 당시 13행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `DISTRICT_CODE` | `varchar(10)` | 아니오 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `USER_ID`, `DISTRICT_CODE` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_VISITED_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### user_visited_emd

사용자가 방문 표시한 읍면동. 조회 당시 28행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `EMD_CODE` | `varchar(12)` | 아니오 | 없음 | — |
| `SGG_CODE` | `varchar(10)` | 아니오 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `USER_ID`, `EMD_CODE` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_VISITED_EMD_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### place_review

회원별 관광지 평점과 후기. 조회 당시 9행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `REVIEW_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `PLACE_ID` | `bigint` | 아니오 | 없음 | — |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `RATING` | `tinyint` | 아니오 | 없음 | — |
| `TITLE` | `varchar(80)` | 아니오 | 없음 | — |
| `CONTENT` | `varchar(1000)` | 아니오 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |
| `UPDATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `FK_REVIEW_USER` | 일반 인덱스 | `USER_ID` |
| `IDX_PLACE_REVIEW_DATE` | 일반 인덱스 | `PLACE_ID`, `UPDATED_AT`, `REVIEW_ID` |
| `PRIMARY` | 기본키 | `REVIEW_ID` |
| `UQ_PLACE_REVIEW_USER` | 유일 인덱스 | `PLACE_ID`, `USER_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_REVIEW_PLACE` | `PLACE_ID` | `tourism_place.PLACE_ID` | NO ACTION | NO ACTION |
| `FK_REVIEW_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_REVIEW_RATING`: ``(`RATING` between 1 and 5)``

### place_review_photo

후기 사진의 바이너리 데이터. 조회 당시 3행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `PHOTO_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `REVIEW_ID` | `bigint` | 아니오 | 없음 | — |
| `IMAGE_DATA` | `mediumblob` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `IDX_REVIEW_PHOTO` | 일반 인덱스 | `REVIEW_ID`, `PHOTO_ID` |
| `PRIMARY` | 기본키 | `PHOTO_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_PHOTO_REVIEW` | `REVIEW_ID` | `place_review.REVIEW_ID` | CASCADE | NO ACTION |

### place_review_report

후기 신고 사유와 신고자. 조회 당시 0행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `REVIEW_ID` | `bigint` | 아니오 | 없음 | — |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `REASON` | `varchar(300)` | 아니오 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `FK_REPORT_USER` | 일반 인덱스 | `USER_ID` |
| `PRIMARY` | 기본키 | `REVIEW_ID`, `USER_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_REPORT_REVIEW` | `REVIEW_ID` | `place_review.REVIEW_ID` | CASCADE | NO ACTION |
| `FK_REPORT_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### place_review_tip

후기별 방문일과 여행 팁. 조회 당시 1행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `REVIEW_ID` | `bigint` | 아니오 | 없음 | — |
| `VISIT_DATE` | `date` | 예 | 없음 | — |
| `TIP_CONTENT` | `varchar(2000)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `REVIEW_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_REVIEW_TIP` | `REVIEW_ID` | `place_review.REVIEW_ID` | CASCADE | NO ACTION |

### place_review_tip_tag

후기 팁에 연결한 태그 코드. 조회 당시 2행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `REVIEW_ID` | `bigint` | 아니오 | 없음 | — |
| `TAG_CODE` | `varchar(20)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `REVIEW_ID`, `TAG_CODE` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_REVIEW_TIP_TAG` | `REVIEW_ID` | `place_review_tip.REVIEW_ID` | CASCADE | NO ACTION |

### travel_note

방문 당시의 주의사항, 해결 팁, 공개 및 관리자 처리 상태. 조회 당시 1행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `POST_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `PLACE_ID` | `bigint` | 아니오 | 없음 | — |
| `PLACE_NAME` | `varchar(200)` | 아니오 | 없음 | — |
| `REGION_NAME` | `varchar(200)` | 아니오 | 없음 | — |
| `TITLE` | `varchar(100)` | 아니오 | 없음 | — |
| `VISIT_DATE` | `date` | 아니오 | 없음 | — |
| `WARNING_CONTENT` | `varchar(3000)` | 아니오 | 없음 | — |
| `SOLUTION_TIP` | `varchar(2000)` | 아니오 | 없음 | — |
| `IS_HIDDEN` | `tinyint(1)` | 아니오 | `0` | — |
| `MODERATED_BY` | `bigint` | 예 | 없음 | — |
| `MODERATION_NOTE` | `varchar(500)` | 아니오 | `''` | — |
| `MODERATED_AT` | `datetime` | 예 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |
| `UPDATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `FK_TRAVEL_NOTE_MODERATOR` | 일반 인덱스 | `MODERATED_BY` |
| `FK_TRAVEL_NOTE_USER` | 일반 인덱스 | `USER_ID` |
| `IDX_TRAVEL_NOTE_CREATED` | 일반 인덱스 | `IS_HIDDEN`, `CREATED_AT`, `POST_ID` |
| `IDX_TRAVEL_NOTE_PLACE` | 일반 인덱스 | `PLACE_ID`, `IS_HIDDEN`, `POST_ID` |
| `IDX_TRAVEL_NOTE_VISIT` | 일반 인덱스 | `IS_HIDDEN`, `VISIT_DATE`, `POST_ID` |
| `PRIMARY` | 기본키 | `POST_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_TRAVEL_NOTE_MODERATOR` | `MODERATED_BY` | `app_user.USER_ID` | NO ACTION | NO ACTION |
| `FK_TRAVEL_NOTE_PLACE` | `PLACE_ID` | `tourism_place.PLACE_ID` | NO ACTION | NO ACTION |
| `FK_TRAVEL_NOTE_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_TRAVEL_NOTE_HIDDEN`: ``(`IS_HIDDEN` in (0,1))``

### travel_note_tag

주의사항 태그 코드와 이름. 조회 당시 7행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `TAG_CODE` | `varchar(20)` | 아니오 | 없음 | — |
| `TAG_NAME` | `varchar(40)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `TAG_CODE` |

### travel_note_post_tag

주의노트와 태그의 다대다 연결. 조회 당시 1행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `POST_ID` | `bigint` | 아니오 | 없음 | — |
| `TAG_CODE` | `varchar(20)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `IDX_TRAVEL_NOTE_TAG_POST` | 일반 인덱스 | `TAG_CODE`, `POST_ID` |
| `PRIMARY` | 기본키 | `POST_ID`, `TAG_CODE` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_NOTE_TAG_CODE` | `TAG_CODE` | `travel_note_tag.TAG_CODE` | NO ACTION | NO ACTION |
| `FK_NOTE_TAG_POST` | `POST_ID` | `travel_note.POST_ID` | CASCADE | NO ACTION |

### travel_note_helpful

회원별 도움 됐어요 표시. 조회 당시 1행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `POST_ID` | `bigint` | 아니오 | 없음 | — |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `IDX_NOTE_HELPFUL_USER` | 일반 인덱스 | `USER_ID`, `POST_ID` |
| `PRIMARY` | 기본키 | `POST_ID`, `USER_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_NOTE_HELPFUL_POST` | `POST_ID` | `travel_note.POST_ID` | CASCADE | NO ACTION |
| `FK_NOTE_HELPFUL_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### travel_note_report

주의노트 신고와 관리자 처리 기록. 조회 당시 0행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `REPORT_ID` | `bigint` | 아니오 | 없음 | 자동 증가 |
| `POST_ID` | `bigint` | 아니오 | 없음 | — |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `REASON_CODE` | `varchar(20)` | 아니오 | 없음 | — |
| `DETAIL` | `varchar(500)` | 아니오 | `''` | — |
| `STATUS` | `varchar(12)` | 아니오 | `OPEN` | — |
| `HANDLED_BY` | `bigint` | 예 | 없음 | — |
| `HANDLER_NOTE` | `varchar(500)` | 아니오 | `''` | — |
| `CREATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 |
| `HANDLED_AT` | `datetime` | 예 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `FK_NOTE_REPORT_HANDLER` | 일반 인덱스 | `HANDLED_BY` |
| `FK_NOTE_REPORT_USER` | 일반 인덱스 | `USER_ID` |
| `IDX_TRAVEL_NOTE_REPORT_STATUS` | 일반 인덱스 | `STATUS`, `CREATED_AT`, `REPORT_ID` |
| `PRIMARY` | 기본키 | `REPORT_ID` |
| `UQ_TRAVEL_NOTE_REPORT_USER` | 유일 인덱스 | `POST_ID`, `USER_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `FK_NOTE_REPORT_HANDLER` | `HANDLED_BY` | `app_user.USER_ID` | NO ACTION | NO ACTION |
| `FK_NOTE_REPORT_POST` | `POST_ID` | `travel_note.POST_ID` | CASCADE | NO ACTION |
| `FK_NOTE_REPORT_USER` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

CHECK 제약:

- `CHK_NOTE_REPORT_REASON`: ``(`REASON_CODE` in ('FALSE_INFO','AD','ABUSE','PRIVACY','OTHER'))``
- `CHK_NOTE_REPORT_STATUS`: ``(`STATUS` in ('OPEN','RESOLVED','DISMISSED'))``

### shared_trip

공유 여행방, JSON 상태, 변경 버전. 조회 당시 22행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `ROOM_ID` | `char(36)` | 아니오 | 없음 | — |
| `OWNER_ID` | `bigint` | 아니오 | 없음 | — |
| `EDIT_TOKEN` | `char(36)` | 아니오 | 없음 | — |
| `STATE_JSON` | `json` | 아니오 | 없음 | — |
| `REVISION` | `bigint` | 아니오 | `0` | — |
| `UPDATED_AT` | `datetime` | 아니오 | `CURRENT_TIMESTAMP` | 기본값 표현식 변경 시 현재 시각 |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `OWNER_ID` | 일반 인덱스 | `OWNER_ID` |
| `PRIMARY` | 기본키 | `ROOM_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `shared_trip_ibfk_1` | `OWNER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### shared_trip_member

공유 여행방 참여자와 권한. 조회 당시 8행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `ROOM_ID` | `char(36)` | 아니오 | 없음 | — |
| `USER_ID` | `bigint` | 아니오 | 없음 | — |
| `ROLE_CODE` | `varchar(10)` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `ROOM_ID`, `USER_ID` |
| `USER_ID` | 일반 인덱스 | `USER_ID` |

| 외래키 | 컬럼 | 참조 | 삭제 규칙 | 변경 규칙 |
| --- | --- | --- | --- | --- |
| `shared_trip_member_ibfk_1` | `ROOM_ID` | `shared_trip.ROOM_ID` | CASCADE | NO ACTION |
| `shared_trip_member_ibfk_2` | `USER_ID` | `app_user.USER_ID` | NO ACTION | NO ACTION |

### job_lease

배치 작업 실행권 보유자와 만료 시간. 조회 당시 0행.

| 컬럼 | 자료형 | NULL 허용 | 기본값 | 추가 속성 |
| --- | --- | --- | --- | --- |
| `JOB_NAME` | `varchar(50)` | 아니오 | 없음 | — |
| `HOLDER` | `varchar(100)` | 아니오 | 없음 | — |
| `EXPIRES_AT` | `datetime` | 아니오 | 없음 | — |

| 키 및 인덱스 | 종류 | 컬럼 |
| --- | --- | --- |
| `PRIMARY` | 기본키 | `JOB_NAME` |

## 원본 DDL

[원격 DB에서 조회한 테이블 생성문](remote-db-ddl-20261007.sql)에 24개 테이블의 `SHOW CREATE TABLE` 결과를 보관한다. 구조 참고용이며 데이터 INSERT나 계정 비밀번호는 포함하지 않는다.
