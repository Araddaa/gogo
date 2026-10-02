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

신고는 DB 접수만 지원합니다. 관리자 처리 화면·자동 숨김·방문 인증·추천 점수 반영은 아직 없습니다. 사용자 별점과 추천 점수는 서로 다른 지표입니다.

## 확인

`mvn test`, `node tools/place-reviews.test.cjs`, `node tools/route-detail.test.cjs`.
실제 DB에서는 두 계정으로 작성/수정/삭제, 타인 삭제 차단, 중복 작성 방지, 신고, 평균 갱신, 비회원 작성 차단을 추가 확인하세요.
