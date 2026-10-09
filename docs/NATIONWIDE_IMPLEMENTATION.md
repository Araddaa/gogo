# 전국 여행 추천 확장

2026-09-28 기존 부산 전용 JSP 서비스의 추천·게임·조건·보관함을 전국으로 확장했습니다. 기존 부산 설계 문서의 지역 제한은 이 문서로 대체하며, REC-V1 점수 규칙과 회원별 보관 권한은 유지합니다.

## 범위

- 서울·부산·대구·인천·광주·대전·울산·세종·경기·강원·충북·충남·전북·전남·경북·경남·제주의 17개 **여행 지역**을 지원합니다.
- 이 문서의 공공데이터 적재로 실제 관광지 **713곳**이 되었습니다. 기존 부산 8곳을 보존하고 705곳을 추가했습니다. 2026-09-29 한국관광공사 TourAPI 30,630곳을 더해 현재 31,343곳입니다([`TOURAPI_IMPORT.md`](TOURAPI_IMPORT.md)).
- 여행 지역 이름은 사용자가 고르기 익숙한 여행 권역입니다. 현행 행정구역 개수를 주장하는 목록이 아닙니다. 공공데이터의 과거 주소 표기와 통합 명칭을 수용하고 원문 주소는 보존합니다.
- 새 지역은 기존 `TOURISM_REGION`의 시도 코드 + 하위 코드 `000`으로 표현합니다. `000`은 서비스의 지역 전체 묶음이며 실제 시군구 코드가 아닙니다. 기존 부산 구·군의 ID는 변경하지 않습니다.

## 데이터 출처와 검증

1. [전국관광지정보표준데이터](https://www.data.go.kr/data/15021141/standard.do)의 공개 JSON 내려받기에서 897건을 확보했습니다. 이름·주소·위도·경도·데이터 기준일을 사용합니다.
2. 주소로 여행 지역을 분류하고, 숫자가 아닌 좌표·국내 범위를 벗어난 좌표·빈 이름/주소를 거부합니다. 정규화한 이름·시군구·지역을 기준으로 중복 32건을 제외했습니다.
3. 이름과 관광지 소개의 명시적인 키워드를 점수화해 최대 3개 테마를 부여합니다(`TAG-KR-V1`, `AUTO`). 이름의 일치가 소개 문장의 일치보다 우선합니다. 근거가 없는 154건은 임의의 테마를 붙이지 않고 제외했습니다. 운영시간·입장료·반려동물 가능 여부 등은 추정하지 않습니다.
4. 원본에 없는 세종은 [한국관광공사 국립세종수목원](https://access.visitkorea.or.kr/ms/detail.do?cotId=a1bda4c2-5a7c-480a-96cd-c002dc49989f)의 공개 상세 주소와 길안내 좌표로 보완했습니다.
5. 배포 번들에는 712건이 있으며 DB 적재 시 기존 장소/인접 중복 7건을 건너뛰어 705건을 추가했습니다. 데이터는 `src/main/resources/db/national-places.json`에 포함됩니다.

태그는 서비스의 자동 분류이며 정부가 제공한 관광 취향 등급이 아닙니다. 기존 `MANUAL` 장소와 태그를 덮어쓰지 않습니다. 장소 소개 문장·사진·전화번호는 새 번들에 재배포하지 않습니다. 각 상세 화면에서 원본 공공데이터 또는 관광공사 안내로 이동할 수 있습니다.

공공데이터는 수집 시점의 스냅샷이며 실시간 영업 상태를 보장하지 않습니다. 새로운 웹 요청이 들어올 때마다 외부 관광 API를 호출하지 않고 MySQL에 적재한 자료를 사용합니다.

## 게임과 필터

- 지도 다트: 전국 지도에서 지역을 직접 선택하거나 조건에 맞는 지역을 서버에서 무작위 선택합니다.
- 지역 룰렛: 제외 지역·여행 지역·테마를 통과한 장소가 존재하는 지역만 추첨합니다. 지역별로 동일한 추첨 확률을 부여하고 서버 토큰으로 결과 위조를 막습니다. 표시된 회전 결과와 추천 지역이 일치합니다.
- 타로/성향 검사: 기존 테마 매핑에 전국 지역 필터를 함께 적용합니다.
- 조건 화면: 전국 또는 특정 여행 지역을 고르고, 제외 지역을 최대 17개 지정합니다. 모든 지역을 제외하면 빈 결과를 안내합니다.
- 보관함: 전국 지역명과 실제 주소를 표시합니다. 확장 전에 저장한 부산 스냅샷도 계속 열 수 있습니다.

전국 지도 윤곽은 [Natural Earth 공개 지도](https://github.com/nvkelso/natural-earth-vector/blob/master/geojson/ne_50m_admin_0_countries.geojson)에서 대한민국만 추출했습니다. 지역 이름의 위치는 읽기 쉽게 조정한 선택용 표시이며 세부 행정 경계가 아닙니다. 좌표 반경 API는 실제 행정경계가 없는 지점에서 여전히 요청을 거부합니다.

## API 추가 필드

GET `/api/catalog`의 `provinces`에 `{code, name, mapX, mapY, placeCount}`를 반환합니다. 기존 `regions`도 유지합니다.

```json
{
  "gameType": "DART",
  "gamePayload": {"mode": "PROVINCE", "provinceCode": "50"},
  "tripCondition": {"provinceCode": "", "excludedProvinceCodes": ["11", "26"]}
}
```

전국 룰렛은 POST `/api/roulette`에 `spinScope: "PROVINCE"`를 보냅니다. 응답의 `provinceCode`, `candidateProvinceCodes`, `rouletteToken`을 사용합니다. 이전 구·군 룰렛 요청과 DART `DISTRICT` 요청도 호환합니다.

추천 장소에는 `provinceCode`와 `provinceName`이 추가됩니다. 이전 보관 스냅샷은 기존 주소와 출처로 지역명을 표시합니다.

## 데이터 갱신 및 실행

번들만으로 새 환경에 적재할 수 있습니다. 기존처럼 `.env`에 DB 접속 정보를 설정합니다.

```powershell
mvn compile dependency:build-classpath -Dmdep.outputFile=target/runtime-classpath.txt
$runtimeClasspath = 'target/classes;' + (Get-Content target/runtime-classpath.txt -Raw).Trim()
java -cp $runtimeClasspath com.gogo.batch.ImportCuratedPlaces
java -cp $runtimeClasspath com.gogo.batch.ImportNationalPlaces
mvn jetty:run
```

`ImportNationalPlaces`는 입력 전체를 검증한 후 한 트랜잭션으로 적재하며 실패하면 롤백합니다. 출처 ID가 같거나 이름이 일치하는 인접 장소는 건너뜁니다. 회원·보관함·기존 장소를 삭제하거나 수정하지 않습니다.

공공데이터를 다시 받을 때는 Node.js 22 이상과 PowerShell에서 아래를 실행합니다. 이 단계는 자료 번들만 만들며 DB에 쓰지 않습니다. 변경된 태그와 자료를 검토하고 버전/확인일을 갱신한 후 명시적으로 적재하세요. 현재 importer는 추가 전용이며 기존 자료 갱신/폐업 반영은 별도 검토가 필요합니다.

```powershell
./tools/download-national-data.ps1
```

## 검증

총 11개 테스트 통과: 기존 7개와 전국 데이터/입력 검증 3개, 전국 실제 HTTP 통합 테스트 1개.

통합 검증은 17개 지역을 하나씩 다트로 선택해 후보가 있고 같은 지역에 속하는지 확인합니다. 제주만 남긴 룰렛, 타로/성향의 제주 한정 결과, 17개 모두 제외, 잘못된 지역 코드, 새로고침 조건 복원, 기존 회원가입·로그인·소유자 보관함 접근 제한을 포함합니다.

브라우저에서는 데스크톱 전국 지도 → 제주 추천, 모바일 조건 설정 → 새로고침 → 서울 룰렛 추천을 확인했습니다. 배포 파일은 `target/gogo.war`입니다.