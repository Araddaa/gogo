"""Local code review probes; no running model, DB connection or API requests."""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'ai' / 'mascot'))
from conversation_context import conditions
from verified_dialogue import guide

cases = {
    'reset-negation': [
        '제주에서 부모님과 여행할 거야. 조건 정리해줘.',
        '여행 조건을 초기화하지 말아줘.',
        '현재 조건 정리해줘.',
    ],
    'notes-to-archive': [
        '주의노트에 신고하는 법 알려줘.',
        '보관한 여행을 삭제하려면 어떻게 해?',
    ],
    'cancel-budget-transport': [
        '제주에서 예산은 10만원이고 렌터카를 쓸 거야. 조건 정리해줘.',
        '예산 제한은 취소하고 렌터카도 취소할게. 조건 정리해줘.',
    ],
    'stored-accessibility': [
        '부산에서 계단은 피하고 싶어. 조건 정리해줘.',
        '그 조건으로 여행지 추천해줘.',
    ],
}
rows = []
for name, turns in cases.items():
    state, history = {}, []
    for number, message in enumerate(turns, 1):
        previous = state
        state = conditions(message, [], previous)
        reply = guide(message, history[-6:], state, previous)
        rows.append({'case': name, 'turn': number, 'question': message, 'reply': reply, 'state': dict(state)})
        history += [{'role': 'user', 'content': message}, {'role': 'assistant', 'content': reply or ''}]
destination = Path(__file__).with_name('python-probes.json')
destination.write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding='utf-8')
print(json.dumps(rows, ensure_ascii=True))
