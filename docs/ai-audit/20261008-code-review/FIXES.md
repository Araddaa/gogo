# 감감이 검토 문제 수정 — 2026-10-08

검토에서 재현한 네 가지 문제를 수정했다.

| 상황 | 수정 후 동작 |
|---|---|
| 계단 회피 조건 설정 후 “그 조건으로 추천해줘” | 서버가 기억한 접근성 조건을 추천 완료 처리로 전달해, 접근성을 확인하지 못했다는 안내를 유지한다. 모델이 계단·휠체어 여부를 단정한 추천 이유는 DB 자료로 만든 문장으로 교체한다. |
| “여행 조건을 초기화하지 말아줘” | 초기화 요청과 유지 요청을 같은 판별 함수로 구분한다. 조건을 유지하며, 지웠다고 안내하지 않는다. 실제 초기화 요청은 계속 정상 처리한다. |
| 주의노트 신고 질문 → 보관한 여행 삭제 질문 | 현재 질문의 보관함 주제를 우선해 보관 취소를 안내한다. 다시 주의노트 질문을 하면 글 관리 안내로 전환된다. |
| 예산·교통 취소 | 해당 항목을 상태에서 제거한다. 지역 등 다른 조건을 유지하며, 다시 입력하면 새 값을 기억한다. “취소하지 마”는 유지한다. 접근성 조건 해제도 처리한다. |

## 변경 파일

- `ai/mascot/conversation_context.py`: 공통 초기화 의도 판별, 조건별 취소와 취소 금지 처리.
- `ai/mascot/verified_dialogue.py`: 공통 초기화 판별 사용, 현재 질문에 따른 안내 주제 갱신, 새 조건 필드 변경·취소의 요약 응답.
- `src/main/java/com/gogo/ai/MascotSlmService.java`: 추천 완료 단계에 서버의 최신 대화 상태 전달. 클라이언트의 임의 상태는 사용하지 않는다.
- `src/main/java/com/gogo/ai/MascotPlaceRecommendations.java`: 기억한 접근성 조건의 미확인 안내, 근거 없는 접근성 설명 교체.
- `ai/mascot/test_review_20261008.py`: 초기화 금지·정상 초기화, 주제 전환, 조건 취소·재설정·취소 금지 회귀 사례.
- `src/test/java/com/gogo/ai/MascotSlmServiceTest.java`: 기억한 접근성·해제한 접근성·클라이언트 상태 무시 검증.
- `src/test/java/com/gogo/ai/MascotPlaceRecommendationsTest.java`: 검증하지 않은 접근성 추천 이유 교체 검증.

기존 작업 트리에 있던 다른 수정은 유지했다. DB 스키마 변경과 모델 재학습은 필요하지 않다.

## 검증 결과

- Python `unittest discover -s ai/mascot -p 'test_*.py'`: **73개 통과**.
- Maven 오프라인 `-Dtest=MascotSlmServiceTest,MascotPlaceRecommendationsTest,MascotNoteSummaryTest test`: **51개 통과**, Java 컴파일 성공.
- 수정 전 검토의 Python 질문 9개를 다시 실행했다. [수정 전 기록](python-probes.json)과 [수정 후 기록](fixed-python-probes.json)을 비교할 수 있다.
- Java 추천 경로는 테스트용 여행지·모델 응답으로 검증했다. 저장된 접근성이 있으면 안내하며, 서버가 그 조건을 해제하면 안내도 해제한다.
- 실제 모델 API·브라우저 대화·운영 DB 검증은 실행하지 않았다. 서버는 새로 실행하지 않았다.

기존 실행 방식인 `run.bat`으로 다음에 서버를 시작하면 수정 코드가 반영된다. 외부 배포·Git push·커밋은 실행하지 않았다.
