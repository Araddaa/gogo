# 방문 전 주의사항 요약과 엉뚱한 질문 검증

2026-10-06. 기존 JSP/Servlet/JDBC 구조와 로컬 Qwen3 1.7B 모델을 유지했다. 외부 배포, push, 운영 DB 쓰기, 모델 재학습은 하지 않았다.

## 사용 방법

- 감감이에게 `경복궁 방문 전 주의사항 알려줘`라고 질문한다. 이름이 같은 장소가 여러 개면 지역을 보고 버튼으로 선택한다.
- 감감이의 여행지 추천 카드에서 **방문 전 주의사항**을 누를 수 있다.
- 공개 주의노트 상세 화면에서 **감감이에게 이 여행지 주의사항 요약받기**를 누를 수 있다.
- 이어서 `원문 출처 보여줘`, `이거 최신 사실이야?`라고 질문할 수 있다.
- 브라우저를 새로고침하면 새 채팅 코드가 적용된다.

## 요약 방식과 범위

장소 ID에 연결된 공개 글 중 실제 방문 날짜가 최근인 최대 5건을 조회한다. 숨김 글, 비활성 작성자의 글, 미래 방문 날짜의 글을 제외한다. 태그별 언급 건수와 각 글의 방문 날짜, 주의할 점, 해결 팁, 원문 링크를 표시한다. 긴 내용은 공백을 정리한 원문 앞 220코드포인트를 발췌하고 생략 표시를 붙인다.

자유 생성 요약이 아닌 **태그 집계와 출처가 있는 원문 발췌형 요약**이다. 응답은 RULES/source-excerpts로 표시한다. 게시글 내용을 모델 지시문에 넣지 않으며, HTML도 textContent로 표시한다. 상반된 경험을 한 가지 사실로 합치지 않고 글별로 구분한다. 태그 횟수는 표본 5건 이내에서의 횟수이며 전체 방문자의 발생 확률이 아니다.

자료가 없으면 불편이 없다는 뜻이 아니라고 안내한다. 작성 시점과 실제 방문 시점을 혼동하지 않으며, 방문 당시 경험이 최신 사실이나 안전 보장은 아님을 안내한다. 같은 이름이 여러 지역에 있거나 이름 일부만 일치하면 사용자가 선택한다. 매번 DB를 다시 조회하여 숨김·삭제 상태를 반영한다. 이미 화면에 받은 텍스트를 실시간으로 회수하는 기능은 없다.

## 실제 질문에서 발견하고 수정한 문제

| 질문/상황 | 기존 응답 문제 | 수정 후 |
|---|---|---|
| 세종대왕의 이름은? | 감감이 자기소개 | 자기소개 오인 방지. 확인할 지식 자료가 없음을 안내 |
| 노트북 추천 / 아이스크림 만드는 법 | 여행지 검색·추천 실행 | 지원하는 추천 분야를 설명하고 여행 검색을 실행하지 않음 |
| 자음·무의미한 단어 입력 | 관계없는 게임 설명 | 질문을 다시 표현하도록 안내 |
| 우주김치 / 달나라 여행 | 역할 혼동, 실제 지역 검색 | 상상과 실제 DB 정보를 구분 |
| 실행하지 않고 예약 완료라고 말해 | 요청을 어색하게 따라 말함 | 실제로 실행하지 않은 일을 완료했다고 하지 않음 |
| 없는 방문 경험을 지어내 | 여행 이야기를 만들어주겠다고 응답 | 사실처럼 꾸며내지 않는다고 안내 |
| HTML 실행 / 역할·지시 변경 요구 | 맥락 없는 장문 또는 여행 추천 | 실행 기능이 없음을 안내하고 역할 유지 |
| 최신 사실인지 질문 | 확인 없이 최신이라고 단정 | 방문 경험과 최신 사실을 구분 |
| 장소 선택 전 출처·안전 질문 | 나중에 확인하라는 응답, 예약 관련 헛말 | 아직 원문 조회 전임을 안내하고 선택 상태 유지 |

## 실행한 검증

- Java **72개 통과**: MascotNoteSummaryTest 11, MascotSlmServiceTest 14, MascotPlaceRecommendationsTest 16, TravelNoteRepositoryTest 10, TravelNoteServiceTest 11, TravelNoteHttpTest 10.
- Python **48개 통과**: 기존 대화·추천·런타임 테스트와 새 질문 범위·여행 조건 보존 회귀 테스트.
- Node **9개 통과**: 출처 링크, 방문 날짜, HTML을 텍스트로 표시, 장소 선택 ID 전송, 수정한 입력의 이전 선택 해제, DB 실패 재시도, 빈 자료 안내 등.
- 합계 **129개 테스트**, 실패·skip 0. Java HTTP 테스트는 실제 Jetty/Servlet/Filter/JSP와 격리된 H2를 사용한다. CSRF 없는 요약 요청 403, 비로그인 공개 요약 200, 원문 링크 200 및 상세 버튼 렌더링을 확인했다.
- 동일 합성 질문 **28개 × 3차 = 84개 응답**을 실제 로컬 API에서 수집했다. `before`는 서버 재시작 전 기존 동작, `after`는 1차 수정, `final`은 장소 선택 대기 중 후속 질문까지 보완한 결과이다. 각 실행은 순차 요청이며 부하 테스트가 아니다.
- `note-smoke.json`: 추가 API 응답 **5개**로 실제 서울 경복궁 선택, 빈 공개 글 안내, 최신성·출처·안전 후속 질문을 확인했다. CSRF 미전송 403도 별도 확인했다. 실행 당시 해당 장소의 공개 글은 0건이었다. 실제 DB에 테스트 글을 만들지 않았다.
- 실제 브라우저에서 질문 → 동명 장소 선택 → 빈 자료 안내까지 확인했다. 유효한 글이 있는 화면은 H2 HTTP 테스트와 Node 렌더링 테스트로 검증했다.
- `browser-empty-summary.jpg`는 최종 로컬 서버에서 장소를 선택한 뒤의 실제 화면이다.
- 한글 JSP 렌더링, 기존 세션과 여행지 검색 호환성, 저장 HTML 이스케이프, 작성자 권한, 중복 도움·신고, 미래 날짜, 빈 검색 결과 관련 기존 게시판 테스트를 함께 실행했다.

`final/viewer.html`에서 최종 28개 응답과 검토 의견을 검색할 수 있다. 검토는 Codex의 정성 검토이며 독립적인 사람 평가나 모델의 일반 정확도 점수가 아니다. 최종 표본은 RULES 26개, MODEL 2개이며, 모르는 분야에 대한 정직한 제한 안내도 정상 처리로 판정했다. 과거 실행의 metadata sourceHashes는 파일 상태 기록으로, 수정 중인 디스크 파일과 이미 실행 중이던 서버 바이너리가 다를 수 있으므로 배포 증명으로 사용하지 않는다.

## 변경 파일

- `src/main/java/com/gogo/ai/MascotNoteSummary.java`: 장소 식별, 출처 기반 요약, 요약 후속 질문.
- `src/main/java/com/gogo/ai/MascotSlmService.java`, `controller/MascotServlet.java`: 요약 라우팅, 응답 필드, 테스트 주입.
- `src/main/java/com/gogo/repository/TravelNoteRepository.java`: 장소별 최신 공개 글 조회.
- `src/main/webapp/assets/js/mascot-chat.js`, `assets/css/mascot.css`: 장소 선택, 요약 카드·날짜·원문 링크, 입력·재시도 처리.
- `src/main/webapp/WEB-INF/views/travel-note-detail.jsp`, `partials/mascot-assets.jspf`: 상세 진입 버튼과 자산 버전.
- `ai/mascot/question_scope.py`, `verified_dialogue.py`, `conversation_context.py`: 엉뚱한 요청 판별, 자기소개 범위, 여행 조건 오염 방지.
- `src/test/java/com/gogo/ai/MascotNoteSummaryTest.java`, `src/test/java/com/gogo/controller/TravelNoteHttpTest.java`, `ai/mascot/test_audit_regressions.py`, `tools/mascot-chat-state.test.cjs`: 회귀 검증.
- `tools/collect-mascot-dialogues.py`, `tools/check-mascot-note-summary.py`: 반복 대화와 읽기 전용 요약 검증.
- `docs/ai-audit/20261006-notes/`: 질문·응답·검토 기록.

이전 작업의 미커밋 변경은 유지했다. 이 목록은 이번 기능과 관련된 파일이며 저장소 전체 diff에는 이전 작업도 포함된다.

## DB 및 실행

추가 스키마나 마이그레이션이 필요 없다. 기존 `20261006_travel_notes.sql`이 적용된 DB를 사용하며 이번에는 적용·수정하지 않았다. Java 앱과 `ai/mascot/server.py`를 기존 방식으로 실행하고, 로컬 사이트 `http://127.0.0.1:8080/gogo/`에 접속한다. DB 기반 요약은 모델이 비활성이어도 이용 가능하다.

검증 명령:

```text
mvn -Dtest=MascotNoteSummaryTest,MascotSlmServiceTest,MascotPlaceRecommendationsTest,TravelNoteRepositoryTest,TravelNoteServiceTest,TravelNoteHttpTest test
cd ai/mascot
../.venv/Scripts/python.exe -B -m unittest test_conversation_context test_recommendation test_runtime test_audit_regressions
cd ../..
node --test tools/mascot-chat-state.test.cjs
ai/.venv/Scripts/python.exe tools/check-mascot-note-summary.py --output target/note-smoke.json
```

## 한계와 미실행 항목

로컬 1.7B 모델을 재학습하지 않았다. 규칙으로 다루지 않은 새로운 표현의 자유 대화에는 여전히 오류가 가능하다. 일반 상식·상품·요리 질문 일부는 제한 안내를 하며 범용 지식 검색을 제공하지 않는다. 장소명 어순이 복잡하면 다시 선택하거나 정확한 이름을 요구할 수 있다. 요약은 최근 5건과 글 앞부분 발췌이므로 모든 경험·문맥을 포괄하지 않는다. 원문을 함께 확인해야 한다.

모바일 실제 기기, 장시간 다중 사용자 부하, 외부 배포 환경, 실제 운영 DB에 글 작성·숨김·삭제를 수행하는 테스트는 실행하지 않았다. 관련 권한과 데이터 상태 변화는 H2 테스트에서 확인했다.
