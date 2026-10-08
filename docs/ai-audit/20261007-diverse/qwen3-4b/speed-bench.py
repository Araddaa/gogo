"""Token speed of one llama-server with the real chat prompt. usage: speed-bench.py NAME ENDPOINT [lora-id]"""
import json, sys, time, statistics, urllib.request
sys.path.insert(0, r'C:\Users\nano\IdeaProjects\gogo\ai\mascot')
import server

REPORT = json.load(open(r'C:\Users\nano\IdeaProjects\gogo\ai\models\mascot-v4\training-report.json', encoding='utf-8'))
e = object.__new__(server.Engine)
e.system, e.persona_version, e.inject_examples = REPORT['runtimeSystem'], REPORT['personaVersion'], False
name, endpoint = sys.argv[1], sys.argv[2]
lora = [{'id': int(sys.argv[3]), 'scale': 1}] if len(sys.argv) > 3 else []
Q = ['요즘 회사 일이 너무 많아서 지쳐.', '내일 소개팅인데 떨려', '시험 공부하기 너무 힘들다', '비 오는 날 집에서 뭐 하면 좋을까?', '오늘 첫 출근했어!',
     '부산에서 혼자 당일치기 할 거야. 바다 말고 조용한 숲을 좋아해. 어떤 여행으로 준비할까?', '주말에 할 일이 없어서 심심해', '요즘 잠을 잘 못 자']
rows = []
for i, q in enumerate([Q[0]] + Q):  # the first request warms the server and is not counted
    messages = e.chat_messages({'message': q, 'history': [], 'page': '홈'}, q)
    body = {'model': 'x', 'messages': messages, 'stream': False, 'temperature': .7, 'top_p': .8, 'top_k': 20, 'min_p': 0, 'seed': 42,
            'max_tokens': 112, 'lora': lora, 'chat_template_kwargs': {'enable_thinking': False}, 'cache_prompt': False}
    t = time.perf_counter()
    r = json.loads(urllib.request.urlopen(urllib.request.Request(endpoint, json.dumps(body, ensure_ascii=False).encode(), {'Content-Type': 'application/json'}), timeout=120).read())
    wall = time.perf_counter() - t
    if i: rows.append({'wall': wall, **{k: r['timings'][k] for k in ('prompt_n', 'prompt_per_second', 'predicted_n', 'predicted_per_second')}})
med = lambda k: round(statistics.median(x[k] for x in rows), 1)
print(json.dumps({'name': name, 'requests': len(rows), 'promptTokens': med('prompt_n'), 'promptTokPerSec': med('prompt_per_second'),
                  'genTokens': med('predicted_n'), 'genTokPerSec': med('predicted_per_second'), 'medianSeconds': round(statistics.median(x['wall'] for x in rows), 2),
                  'maxSeconds': round(max(x['wall'] for x in rows), 2)}, ensure_ascii=False))
