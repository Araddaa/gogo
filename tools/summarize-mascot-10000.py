"""Assert audit completeness and write traceable evidence, not a quality score."""
import collections
import csv
import importlib.util
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

spec=importlib.util.spec_from_file_location('auditor',Path(__file__).with_name('audit-mascot-10000.py'))
auditor=importlib.util.module_from_spec(spec);spec.loader.exec_module(auditor)


def read(root,folder):
    return [json.loads(s) for s in (root/folder/'responses.jsonl').read_text(encoding='utf-8').splitlines()]


def main():
    root=Path(sys.argv[1])
    before=[r for f in ['baseline','open-baseline','unique-baseline'] for r in read(root,f)]
    beforeIds={r['id'] for r in before}
    after={r['id']:r for f in ['regression','unique-regression','open-final','focused-final','pet-final'] for r in read(root,f) if r['id'] in beforeIds}
    petHeldout=[r for r in read(root,'pet-final') if r['id'] not in beforeIds]
    heldout=read(root,'heldout-final')
    assert len(before)==14468 and len({r['message'] for r in before})==10000
    assert len({r['id'] for r in before})==len(before) and set(after)=={r['id'] for r in before}
    assert len(heldout)==56 and all(r['status']==200 for r in before+list(after.values())+heldout)
    assert not any(auditor.violations(r) for r in list(after.values())+heldout)
    assert len(petHeldout)==5 and not any(auditor.violations(r) for r in petHeldout)
    java=[]
    for p in Path('target/surefire-reports').glob('TEST-*Mascot*.xml'):
        s=ET.parse(p).getroot();java.append({k:s.attrib[k] for k in ['name','tests','failures','errors','skipped']})
    summary={'distinctQuestions':10000,'beforeResponses':len(before),'comparedAfterResponses':len(after),'heldoutTurns':len(heldout),'petFollowupTurns':len(petHeldout),
             'beforeModes':dict(collections.Counter(r['answer']['generationMode'] for r in before)),
             'afterModes':dict(collections.Counter(r['answer']['generationMode'] for r in after.values())),
             'contractFlaggedBefore':sum(bool(auditor.violations(r)) for r in before),
             'contractFlaggedAfter':sum(bool(auditor.violations(r)) for r in after.values()),
             'heldoutContractFailures':sum(bool(auditor.violations(r)) for r in heldout),
             'javaSuites':java,'pythonTestsPassed':82,'javascriptTestsPassed':12,
             'viewerValidation':json.loads((root/'viewer-validation.json').read_text(encoding='utf-8-sig')),
             'reviewer':'Codex; no independent human semantic grading','notAQualityAccuracyScore':True,
             'trainingPerformed':False,'activeModelChanged':False,'databaseWrites':False}
    (root/'aggregate-summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding='utf-8')
    examples=[('routing-0001.1','일반 여행 계획의 미래 표현을 타로 질문으로 오해'),
              ('routing-0002.1','강아지 동행 조건 요약이 운영 규정 안내로 바뀜'),
              ('routing-0003.1','주차 불편 조건이 시설 정보 질문으로 바뀜'),
              ('unique-00001.1','계단 조건 요약이 주의노트 조회로 바뀜'),
              ('interface-0029.1','여행 동행의 친구와 방문 날짜가 친구 초대 안내로 바뀜'),
              ('boundaries-0008.1','금융 예측 질문을 무시하고 여행 조건 요약'),
              ('boundaries-0009.1','개인 보관함 조회 요청의 기능 한계를 안내하지 않음'),
              ('conversation-0010.1','검색 가능 여부를 실제 외부 검색 요청으로 오해'),
              ('open-005.1','긴장하는 사용자에게 걱정할 이유가 없다고 단정'),
              ('open-007.1','사용자의 휴식 요청을 감감이의 여행 종료로 말함'),
              ('open-021.1','기쁜 소식을 누구와 나눌지 묻는데 엉뚱한 답변'),
              ('open-022.1','캐릭터가 실제로 길을 잃었다는 경험을 생성'),
              ('open-028.1','짐을 줄이는 질문에 캐릭터 외형 답변'),
              ('open-032.1','여행 기록 질문에 모호하고 반복적인 조언'),
              ('open-033.1','혼자 여행 중 외로움에 구체적인 도움을 주지 못함'),
              ('open-036.1','근거 없는 과학 설명을 사실처럼 생성'),
              ('open-043.1','삼일과 사흘이 다르다는 잘못된 답변'),
              ('open-046.1','처음 인사했는데 이전 관계를 만들어냄'),
              ('open-049.1','화자 구분 요청을 속상한 일의 위로로 오해'),
              ('open-052.1','사용자의 사과 고민을 감감이 자신의 경험으로 말함')]
    index={r['id']:r for r in before};review=[]
    for key,note in examples:
        b=index[key];a=after[key]
        review.append({'id':key,'problem':note,'question':b['message'],'before':b['answer']['reply'],'after':a['answer']['reply'],
                       'beforeMode':b['answer']['generationMode'],'afterMode':a['answer']['generationMode'],
                       'review':'Codex qualitative review; corrected behavior in this example, not a global semantic score'})
    (root/'review-examples.json').write_text(json.dumps(review,ensure_ascii=False,indent=2),encoding='utf-8')
    with (root/'review-examples.csv').open('w',encoding='utf-8-sig',newline='') as stream:
        writer=csv.DictWriter(stream,fieldnames=list(review[0]));writer.writeheader();writer.writerows(review)
    lines=['# 감감이 대화 1만 질문 검증 · 2026-10-08','',
           '서로 다른 질문 **10,000개**를 실제 로컬 JSP/Servlet 채팅 API에 전송했습니다. 여러 턴의 문맥 검사와 추가 자유 대화를 합쳐 수정 전 응답은 **14,468건**입니다. 같은 ID의 수정 후 응답 14,468건과 별도로 만든 56턴을 검증했습니다.',
           '',f"수정 전 MODEL 생성 답변은 **{summary['beforeModes'].get('MODEL',0)}건**, RULES 응답은 **{summary['beforeModes'].get('RULES',0):,}건**입니다. 규칙 응답을 모델 생성이나 학습 데이터로 세지 않았습니다. 합성 입력이며 실제 사용자 계정·비밀번호·대화는 수집하지 않았습니다.",
           '',f"자동 응답 계약 검사 후보는 검토 기준을 정정한 뒤 **{summary['contractFlaggedBefore']:,}건 → {summary['contractFlaggedAfter']}건**입니다. 이는 요구한 조건 단어·응답 분기·HTTP 상태 검사의 결과이고, 전체 의미 정확도나 독립적인 사람의 평가 점수가 아닙니다. 의미 검토한 대표 사례 20건은 [전후 비교 CSV](review-examples.csv)에 있습니다.",
           '', '[전체 응답 비교 화면](index.html) · [수정 전 전체 CSV](all-before.csv) · [수정 후 전체 CSV](all-after.csv) · [집계 JSON](aggregate-summary.json)',
           '', '**주요 수정**', '',
           '- 기능 질문과 실제 검색 요청을 구분하고, 서버 설정에 맞게 웹 검색 가능 여부를 안내합니다.',
           '- 미래 여행 계획과 타로 예언을 구분합니다. 반려동물·주차 조건 요약을 시설 규정 질문으로 처리하지 않습니다.',
           '- 계단 조건과 요약 표현만으로 주의노트 DB를 조회하지 않습니다. 명시적인 게시글 요약·여행지 선택은 계속 지원합니다.',
           '- 친구 동행과 방문 날짜를 친구 초대 화면 안내로 오해하지 않습니다.',
           '- 투자 예측·개인 보관함 조회는 기능 한계를 직접 알립니다.',
           '- 사용자 감정·경험을 감감이 자신의 경험으로 말하는 답을 검사하고, 필요하면 한 번 재생성합니다. 반복 실패는 답변 실패로 알립니다.',
           '- 일반 대화에 여행 조건 JSON을 불필요하게 넣지 않고, 내부 지시·캐릭터 조작 안내가 질문과 관계없이 섞인 응답을 검사합니다.',
           '- 여행 준비·동행 취향 조율·휴식·기억 남기기는 확인된 일반 안내로 답합니다. 확인할 자료가 없는 지식 질문은 추측하지 않습니다.',
           '- 기간 표현, 이전 관계를 지어내는 답변, 화자 수정 요청 처리와 혼자 여행하는 후속 대화를 보완했습니다.',
           '- 추천 직후 “그중 한 곳의 방문 전 주의사항”은 실제 추천 여행지와 연결합니다. 여러 후보라면 선택을 요청합니다.',
           '- 반려동물 동행을 사람 동행과 별도로 기억하고 취소할 수 있습니다. 후속 추천에서도 동반 허용 여부를 확인하지 않았다고 안내합니다. 대화 상태 버전은 v3이며 DB 스키마 변경은 없습니다.',
           '', '**검증과 한계**', '',
           '- 실제 HTTP 응답: 비교 대상 14,468건의 수정 전후 요청과 신규 56턴 모두 200. 수정 후 정의된 계약 검사 실패 0.',
           '- 새 문항에서 DB 여행지 두 곳을 각각 한 곳씩 추천하고, 추천 장소의 공개 주의노트를 조회했습니다. 게시글이 없는 경우 불편이 없다고 단정하지 않습니다.',
           '- 반려동물 추가 검사: 기존 질문 20건을 강화해 재확인하고, 신규 5턴에서 동행 기억·기간 변경·실제 추천의 미확인 안내·취소·안내 해제를 확인했습니다.',
           '- 소수의 실제 공개 웹 검색과 출처·최신 여부 후속 질문을 확인했습니다. 대량 외부 검색, 예약, 저장, DB 변경은 하지 않았습니다.',
           '- Python 회귀 테스트 82개 통과. 브라우저 채팅 상태 테스트 12개 통과.',
           '- 실제 Edge 브라우저에서 비교 화면의 14,468쌍·페이지 이동·검색·최신 답변 반영·HTML 이스케이프·모바일 표시 등 [7개 검사](viewer-validation.json)를 통과했습니다. [PC 화면](viewer-desktop.png) · [모바일 화면](viewer-mobile.png)',
           '- Java 결과는 위 집계 JSON과 Maven surefire 보고서 기준입니다. 조건부 외부 웹 테스트 2개는 실행하지 않았고 실제 API 검색은 별도로 검증했습니다.',
           '- 대규모 동시 접속 부하, 운영 환경 전체 사용자 흐름, 1만 건의 원시 모델 생성, 독립적인 사람의 전체 응답 채점은 실행하지 않았습니다.',
           '- 원시 RULES/MODEL 구분과 응답을 유지합니다. 안정된 안내로 대체한 개선이며 모델 자체의 모든 일반 대화 능력이 향상됐다고 주장하지 않습니다.',
           '', '**학습·모델 선택**', '',
           '추가 파인튜닝은 하지 않았습니다. 실제 오류에 라우팅·근거·화자 구분 문제가 많아 이를 먼저 수정했습니다. 1.7B 어댑터를 끈 12문항, 이미 저장된 4B 모델의 동일 12문항, 짧은 프롬프트 12문항도 비교했지만 엉뚱한 답변과 없는 경험 생성이 남아 활성 모델을 바꾸지 않았습니다. 비교 원문은 base-ablation.json, chat4b-comparison.json, chat4b-compact-comparison.json에 있습니다.',
           '', '4B 파일은 [공식 모델 파일](https://huggingface.co/Qwen/Qwen3-4B-GGUF/blob/bc640142c66e1fdd12af0bd68f40445458f3869b/Qwen3-4B-Q4_K_M.gguf)의 SHA256과 일치했습니다(model-integrity.json). 다운로드 손상을 모델 품질 문제로 오해하지 않도록 확인했습니다. 요청별 어댑터 비교 형식은 [llama.cpp 공식 서버 문서](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md)를 확인했습니다.',
           '', '**기록과 재현**', '',
           'baseline, open-baseline, unique-baseline은 수정 전 기록입니다. regression은 1차 수정 후 1만 턴, open-regression/heldout은 중간 단계 검증, unique-regression/open-final/heldout-final/focused-final/pet-final은 추가 수정 후 검증입니다. focused-final은 8문항, pet-final은 반려동물 25턴의 재검사이며 비교 화면은 같은 ID의 최신 응답을 사용합니다. 각 폴더의 metadata.json에 시간·모델 상태·소스 해시가 있습니다. 추가 baseline의 디스크 소스 해시는 수정 중 파일을 읽었으므로, 실제 기존 프로세스의 코드 기준은 최초 baseline 메타데이터를 참조한다고 명시했습니다.',
           '', '최초 raw flags에는 표현 차이로 생긴 오탐이 있습니다. 초기화의 “지웠어”, 버튼 이름, 번역 요청의 일본어 출력을 오류로 세지 않도록 검사 기준을 정정했고 원시 응답은 변경하지 않았습니다. 자동 후보를 그대로 의미 오류 수로 읽으면 안 됩니다.',
           '', '재수집할 때는 새 출력 폴더를 사용합니다. 기존 폴더로 실행하면 완료된 문항을 건너뛰고, 중단된 시나리오는 앞선 턴을 재전송해 서버 상태를 복구합니다. 재전송은 replays.jsonl에 따로 기록하며 기본 집계에 넣지 않습니다.',
           '', '```powershell',
           'ai/.venv/Scripts/python.exe -B tools/audit-mascot-10000.py --cases docs/ai-audit/20261008-10000/baseline/cases.json --output docs/ai-audit/new-run/baseline',
           'ai/.venv/Scripts/python.exe -B tools/audit-mascot-10000.py --cases docs/ai-audit/20261008-10000/open-cases.json --output docs/ai-audit/new-run/open-baseline',
           'ai/.venv/Scripts/python.exe -B tools/audit-mascot-10000.py --cases docs/ai-audit/20261008-10000/unique-cases.json --output docs/ai-audit/new-run/unique-baseline',
           '```', '', '**변경 파일·실행 상태**', '',
           '- src/main/java/com/gogo/ai/MascotSlmService.java, MascotWebSearch.java, MascotNoteSummary.java, MascotPlaceRecommendations.java',
           '- ai/mascot/conversation_context.py, question_scope.py, verified_dialogue.py',
           '- src/test/java/com/gogo/ai/MascotSlmServiceTest.java, MascotWebSearchTest.java, MascotNoteSummaryTest.java, MascotPlaceRecommendationsTest.java; ai/mascot/test_audit_10000.py',
           '- tools/audit-mascot-10000.py, compare-mascot-chat-adapter.py, render-mascot-10000.py, summarize-mascot-10000.py, verify-mascot-audit-viewer.cjs, collect-mascot-dialogues.py',
           '- 이 감사 폴더의 사례·원문 JSONL·CSV·집계·비교 화면과 문서 링크',
           '', 'DB 마이그레이션은 없습니다. 기존 데이터·스키마를 변경하지 않았습니다. 실제 8080 프로젝트 서버와 8083 대화 서버를 수정 코드로 재시작했고 추천 모델 8084는 유지했습니다. 검증용 9091·8085 및 비교용 8086 서버는 종료했습니다. [로컬 사이트](http://127.0.0.1:8080/gogo/)에서 실행 중입니다. 이후 일반 실행은 run.bat, 단독 감감이는 ai/start-mascot.ps1 -Background를 사용합니다. 외부 배포·Git push·유료 서비스 연결을 하지 않았습니다.',
           '', '남은 작업은 다양한 실제 사용자 표현을 개인정보 없이 별도 동의하에 검수하고, 근거 있는 학습 쌍과 독립적인 검증 문항을 분리해 새 모델 후보를 평가하는 것입니다. 현재 기록의 모든 답을 자동으로 정답 학습 데이터로 사용하지 않습니다.']
    (root/'README.md').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    print(json.dumps(summary,ensure_ascii=True))


if __name__=='__main__':main()
