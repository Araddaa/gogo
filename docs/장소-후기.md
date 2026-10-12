# 여행지 후기

추천 결과·보관함·동선 상세 모달에서 공통으로 사용합니다. 관광지와 가게 모두 TOURISM_PLACE.PLACE_ID로 연결됩니다.

## DB / 실행

서버를 재시작한 뒤 DB 초기화를 수행하는 API 첫 호출 시 Database.initialize()가 `db/reviews.sql`을 실행합니다. 기존 테이블 데이터는 변경하지 않고 PLACE_REVIEW, PLACE_REVIEW_REPORT만 생성합니다. DB 계정에 CREATE 권한이 필요합니다. 이미 실행 중인 서버는 새 Java 코드를 재시작해야 합니다.

한 회원은 장소별로 후기 하나만 작성할 수 있습니다(유니크 키). 다시 저장하면 기존 후기가 수정됩니다. 탈퇴한 회원의 후기는 목록·평균에서 제외되고 DB에는 남습니다. 본인이 삭제한 후기는 실제 삭제되며 해당 신고도 함께 삭제됩니다.

## API

- GET `/api/place-reviews?placeId=1&sort=latest&page=0`: 로그인 없이 조회. sort는 latest/high/low, page는 0부터, 페이지당 5개.
- 응답: `{count, average, items, mine, hasMore, page, pageSize, totalPages}`. 후기 없으면 average는 null. items: `{reviewId, nickname, rating, title, content, updatedAt, mine}`. 회원의 로그인 아이디·사용자 ID는 노출하지 않습니다. 화면은 목록 뒤에 접힌 작성란을 배치하며 별점과 후기만 입력하고 title은 후기 첫 줄로 만듭니다.
- POST `/api/place-reviews`: 로그인 + 세션 `X-CSRF-Token` + JSON 필요.
- 작성/수정: `{action:"SAVE", placeId:1, rating:5, title:"한 줄 요약", content:"후기"}`. title 1~80자, content 1~1,000자. 별점 정수 1~5.
- 삭제: `{action:"DELETE", placeId:1, reviewId:10}`. 서버에서 본인 소유 여부 확인.
- 신고: `{action:"REPORT", placeId:1, reviewId:10, reason:"신고 사유"}`. 사유 1~300자. 본인 신고 불가, 회원별 후기 신고 한 건, 재신고는 사유 갱신.
- POST 성공: `{ok:true}`. 오류는 `{message}`와 HTTP 400/401/403/404/503.

신고는 DB 접수만 지원합니다. 관리자 콘솔 **신고 관리 → 후기 신고**(`/admin/reports?tab=review`)에서 후기별로 묶은 접수 내역(신고 수, 최근 사유)을 볼 수 있지만, 처리 상태 기록·숨김·자동 숨김·방문 인증·추천 점수 반영은 아직 없습니다. 사용자 별점과 추천 점수는 서로 다른 지표입니다.

## 후기 사진

- 후기당 최대 3장, 파일당 2MB 이하 JPG/PNG, 1,200만 화소 이하. 저장 전 미리보기와 개별 삭제 지원.
- 사진 첨부 SAVE는 multipart/form-data로 전송: `body` 필드에 기존 SAVE JSON + `keepPhotoIds: [기존 사진 ID]`, `photos` 필드에 새 파일들을 반복 첨부. `X-CSRF-Token`은 동일하게 필요합니다.
- JSON SAVE는 기존 사진을 그대로 유지합니다. multipart SAVE는 keepPhotoIds에 없는 기존 사진을 삭제합니다. 서버에서 소유권과 총 장수를 검사하며 후기와 사진 변경을 같은 트랜잭션에서 처리합니다.
- 응답 후기 객체에 `photoIds` 배열 추가. 사진 조회는 GET `/review-photos/{photoId}`. 비활성 회원·여행지와 삭제된 사진은 노출하지 않습니다.
- 서버가 실제 이미지 형식·해상도를 검사하고 최대 긴 변 1600px JPEG로 재인코딩하므로 원본 메타데이터는 저장되지 않습니다. 사진 데이터는 `PLACE_REVIEW_PHOTO`에 저장하고 후기 삭제 시 함께 삭제합니다.
- 서버 재시작 후 DB 초기화 시 새 테이블이 생성됩니다(CREATE 권한 필요). 원본이 아닌 리사이즈된 사진이므로 중요한 원본은 별도로 보관하세요.

## 확인 방법

`mvn test`, `node tools/place-reviews.test.cjs`, `node tools/route-detail.test.cjs`.
실제 DB에서는 두 계정으로 작성/수정/삭제, 타인 삭제 차단, 중복 작성 방지, 신고, 평균 갱신, 비회원 작성 차단을 추가 확인하세요.
