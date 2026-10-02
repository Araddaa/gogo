"""Fixed development questions, not a human quality score or a held-out benchmark."""
import argparse
import json
import urllib.request
from pathlib import Path
from urllib.parse import urlparse

CASES = [
    ('appearance', '감감아, 네 머리랑 가방을 소개해 줘.', ['민트', '새싹']),
    ('drag', '감감아, 너를 다른 자리로 들고 옮기려면 어떻게 해야 해?', ['마우스', '잡', '끌']),
    ('resting_drag', '쉬고 있는 감감을 옮기면 어떻게 돼?', ['쉬', '자리']),
    ('tarot_order', '타로 세 장을 어떤 순서로 읽어?', ['떠나는 마음', '여행의 모습', '만나게 될 곳']),
    ('save', '여행을 보관하려면 어디를 눌러?', ['로그인', '보관']),
]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--endpoint', default='http://127.0.0.1:8083/v1/mascot/chat')
    parser.add_argument('--output', required=True)
    parser.add_argument('--model', help='Local base model for direct model evaluation')
    parser.add_argument('--adapter', help='Local adapter for direct model evaluation')
    args = parser.parse_args()
    url = urlparse(args.endpoint)
    if url.scheme != 'http' or url.hostname not in ['127.0.0.1', 'localhost', '::1']:
        raise ValueError('Use a local inference endpoint')
    if bool(args.model) != bool(args.adapter):
        raise ValueError('Provide both --model and --adapter')
    engine = None
    if args.model:
        from server import Engine
        engine = Engine(args.model, args.adapter, threads=8)
    rows = []
    for name, question, keywords in CASES:
        payload = {'message': question, 'page': '게임 라운지', 'history': []}
        if engine:
            answer = engine.reply(payload, grounded=False)
        else:
            request = urllib.request.Request(args.endpoint, data=json.dumps(payload).encode(), headers={'Content-Type': 'application/json'})
            with urllib.request.urlopen(request, timeout=40) as response:
                answer = json.load(response)
        missing = [word for word in keywords if word not in answer['reply']]
        rows.append({'case': name, 'question': question, **answer, 'missingKeywords': missing})
        print(json.dumps({'case': name, 'modelVersion': answer['modelVersion'], 'elapsedMs': answer['elapsedMs'], 'literalCheckPassed': not missing}, ensure_ascii=False), flush=True)
    report = {'kind': 'development-question-probes', 'directModelEvaluation': bool(engine), 'humanReviewed': False, 'productionQualityEstablished': False,
              'notes': 'Literal checks are narrow and do not rate fluency, all factual claims, or overall quality.', 'cases': rows}
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')


if __name__ == '__main__':
    main()
