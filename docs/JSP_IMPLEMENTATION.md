# JSP 구현 및 실행 안내

> 전국 확장 완료: 현재 17개 여행 지역·713곳을 지원합니다. 아래 부산 초기 데이터 설명은 구현 이력이며 최신 범위와 API는 [전국 확장 안내](NATIONWIDE_IMPLEMENTATION.md)를 우선합니다.

## 구조와 화면

- JSP는 `/WEB-INF/views`에 두고 `/home` Servlet에서 렌더링합니다. 공통 헤더·모달, 온보딩, 게임을 JSP 조각으로 나눴습니다.
- Figma Make의 크림색 배경, 라임색 강조, 한국어 타이포그래피와 10개 화면 구성을 참고했습니다.
- 시작 → 취향 → 조건 → 게임 선택 → 다트/룰렛/12문항 성향검사/8장 타로 → 추천 결과 → 보관함으로 연결됩니다.
- 브라우저는 서버 API를 호출하며 회원·추천 결과·보관함을 localStorage에 저장하지 않습니다.
- Servlet은 요청을 검증하고, Service는 게임 및 REC-V1 규칙을 처리하고, Repository는 PreparedStatement로 DB를 조회합니다.

## 실행

Java 17 이상, Maven 3.9 이상, MySQL 8.x가 필요합니다. 프로젝트 루트에서 실행합니다.

```powershell
Copy-Item .env.example .env  # 새로운 환경에서만 실행: 기존 .env를 덮어쓰지 마세요.
# .env에 DB 접속 정보를 입력합니다.
mvn jetty:run
```

접속: http://localhost:8080/gogo/

현재 로컬 `.env`는 제공받은 서버의 `gamgam` DB에 연결되어 있습니다. 비밀번호는 소스나 문서에 포함하지 않았습니다. `.env`보다 실제 프로세스의 환경변수가 우선합니다. 작업 폴더가 다른 Tomcat에서는 `GOGO_ENV_FILE`에 `.env`의 절대 경로를 지정하거나 세 가지 `GOGO_DB_*` 환경변수를 지정하세요. 원격 접속에는 TLS가 사용됩니다.

개발 서버는 127.0.0.1:8080에서 실행되며 자동 재배포는 꺼져 있습니다. Java 변경 후 재시작하세요. 다른 포트는 `mvn -Djetty.http.port=8081 jetty:run`으로 지정할 수 있습니다.

```powershell
mvn package
# target/gogo.war를 Tomcat 10.1에 배포
```

## DB와 초기 데이터

`Database.initialize()`는 `src/main/resources/db/init.sql`의 CREATE TABLE IF NOT EXISTS와 테마 시드를 적용합니다. 기존 7개 테이블 구조를 유지하며 `SAVED_RECOMMENDATION.VISIT_STATUS`가 없을 때만 추가합니다. `db/schema.sql`의 DROP TABLE은 실행하지 않습니다.

초기 관광지는 `src/main/resources/db/curated-places.tsv`에 출처 ID, 주소, 좌표, 검수 테마를 기록했습니다. 새 DB의 초기 적재는 다음 명령으로 명시적으로 실행합니다.

```powershell
mvn compile dependency:build-classpath -Dmdep.outputFile=target/runtime-classpath.txt
$runtimeClasspath = 'target/classes;' + (Get-Content target/runtime-classpath.txt -Raw).Trim()
java -cp $runtimeClasspath com.gogo.batch.ImportCuratedPlaces
```

적재는 한 트랜잭션이며 동일 출처 ID의 기존 장소와 태그를 덮어쓰지 않습니다. 현재 연결 DB에는 적재를 완료했습니다.

2026-09-28 부산 공식 관광 안내의 주소·지도 좌표를 확인한 장소:

| 구 | 장소 | 공식 출처 |
|---|---|---|
| 영도구 | 태종대 유원지 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=258) |
| 해운대구 | 송정해수욕장·죽도공원 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=280) |
| 사하구 | 감천문화마을 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=365) |
| 중구 | 용두산공원 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=368) |
| 해운대구 | 해운대해수욕장 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=373) |
| 수영구 | 광안리 해수욕장 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=377) |
| 중구 | 자갈치시장 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=412) |
| 서구 | 송도용궁구름다리 | [Visit Busan](https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=833) |

이 데이터는 `SOURCE_CODE=VISIT_BUSAN`이며 KTO에서 수집한 것으로 표시하지 않습니다. 구·군은 법정동 시도 코드 26과 세 자리 시군구 코드로 구분합니다. 테마는 서비스의 편집 규칙에 따른 수동 태그입니다. 장소 상세에 카카오지도 좌표 링크와 공식 안내 링크를 제공합니다. 결과 카드의 그림은 테마 일러스트이며 실제 장소 사진이라고 표시하지 않습니다. 메인 사진은 Figma에 사용된 Unsplash 원본 에셋입니다.

## 실제 API

모든 쓰기 요청은 JSON과 `X-CSRF-Token`이 필요합니다. GET `/api/session`에서 토큰을 받은 뒤 세션 쿠키를 유지합니다.

| 요청 | 동작 |
|---|---|
| GET `/api/session` | 회원, CSRF 토큰, 세션 취향·조건·최근 추천, 관리자 여부(`admin`, 메뉴 표시용) |
| POST `/api/auth/register` | loginId, password, nickname으로 가입 |
| POST `/api/auth/login` | loginId, password로 로그인 |
| POST `/api/auth/logout` | 세션 무효화 |
| GET `/api/catalog` | 유효 장소가 있는 지원 지역, 테마, 타로 카드 |
| POST `/api/preferences` | preferences 및 선택적 tripCondition, travelStyleCode, transportCode 저장 |
| POST `/api/roulette` | 조건에 맞는 지역 중 서버 난수 선택, 유효기간 10분 토큰 발급 |
| POST `/api/recommendations` | gameType, gamePayload, tripCondition, sessionPreference로 추천 |
| GET `/api/saved-recommendations` | 로그인 회원의 최근 보관 결과 조회, 선택적 savedId |
| POST `/api/saved-recommendations` | resultToken + saveKey로 서버 스냅샷 저장, 또는 savedId + action(WISH/VISITED/REMOVE) |

게임 payload: DART는 `{mode:"DISTRICT",regionId}`, ROULETTE는 `{rouletteToken}`, TAROT는 `{cardId}`, MBTI는 `{answers:["A","B",…]}` 12개입니다. 원래 설계 문서의 예시 중 구현과 다른 필드는 이 표와 Controller 코드를 기준으로 사용합니다.

회원가입 비밀번호는 10~128자이며 PBKDF2-SHA256 600,000회와 개별 salt로 해시합니다. 로그인 성공 시 세션 ID를 교체합니다. 로그인 실패는 요청 빈도를 제한합니다. 쿠키는 HttpOnly, SameSite=Lax입니다. 소유자 조건을 모든 보관함 조회·변경에 적용합니다. 서버의 30분 이내 최근 추천만 보관할 수 있고 같은 회원의 SAVE_KEY 재전송은 중복 저장되지 않습니다.

REC-V1은 등록된 테마와 취향으로 점수를 계산하며 같은 표시 점수는 PLACE_ID 순으로 정렬합니다. 취향이 없으면 가짜 퍼센트를 표시하지 않습니다. 타로·성향 테마가 하나도 맞지 않는 장소는 제외하며 조건에 맞는 장소가 없으면 빈 결과를 반환합니다.

## 검증

```powershell
mvn test
# 로컬 8080 서버 실행 중 실제 DB 통합 검증:
mvn -Dgogo.integration=true test
```

통합 테스트는 임의 이름의 테스트 회원을 생성해 사용한 뒤 자신이 만든 회원과 관련 행만 ID·로그인 일치 확인 후 정리합니다. 테스트할 DB 접속 정보가 `.env`에 있어야 합니다.

확인한 항목: 16개 성향/8장 타로 테마 매핑, 4096개 성향 답변 조합, 추천 점수, 거리, 비밀번호 해시, 회원가입·로그인, CSRF, 네 게임, 조건 저장·복원, 결과 보관의 멱등성, 방문 상태, 다른 회원의 데이터 접근 차단, 로그아웃 후 재로그인 시 보관 복원. 7개 테스트가 모두 통과했고 WAR 생성에 성공했습니다. 데스크톱 및 390px 모바일 브라우저에서 실제 UI를 검증했습니다.

## 현재 데이터 범위와 확장 지점

- 전국 공공데이터를 추가해 17개 여행 지역·713곳으로 확장했습니다. KTO 주기 동기화는 별도 확장 항목입니다.
- 다트 화면은 전국 여행 지역 선택/무작위 선택 방식입니다. 지도 그림은 지역 선택 안내용입니다. POINT API의 5km/10km 검증 코드는 있으나 실제 행정경계 BOUNDARY_GEOM을 적재하기 전에는 좌표 추천을 거절합니다.
- 테마와 제외 지역이 필터에 반영됩니다. 기간·예산·동행·교통·여행 속도는 결과에 보관하는 메모이며 가격·교통·반려동물 동반 가능 여부를 추정하지 않습니다.
- 보관함은 최근 200개 추천 묶음을 표시합니다. 대량 사용에 필요한 페이지네이션, 관리 화면, 비밀번호 재설정, 접속 풀, 다중 서버 세션 저장소는 후속 확장 항목입니다.
- 현재 실행은 개발용 로컬 서버입니다. 외부 배포는 별도 HTTPS 서버 설정과 운영용 DB 계정 설정 후 진행합니다.