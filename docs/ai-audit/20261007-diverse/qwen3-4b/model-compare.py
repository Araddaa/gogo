"""Chat comparison through the service's own chat path (system text, hints, speaker/format retry), model only.
usage: model-compare.py OUT.jsonl NAME=ENDPOINT[:lora-id] ..."""
import json, sys, time, re
sys.path.insert(0, r'C:\Users\nano\IdeaProjects\gogo\ai\mascot')
import server, recommendation
from quality_cases import CASES, check

REPORT = json.load(open(r'C:\Users\nano\IdeaProjects\gogo\ai\models\mascot-v4\training-report.json', encoding='utf-8'))
CHITCHAT = ['감감아 반가워! 오늘 처음 와봤어.','너는 몇 살이야?','머리 위 새싹은 진짜 식물이야?','너는 어디 여행 가고 싶어?','좋아하는 음식 있어?','심심한데 재미있는 얘기 해줘.',
            '요즘 회사 일이 너무 많아서 지쳐.','어디 훌쩍 떠나고 싶다.','너 취미가 뭐야?','감감이는 뭘 할 때 제일 행복해?','오늘 너무 피곤하다','내일 소개팅인데 떨려',
            '요즘 너무 외로워','너는 친구 있어?','주말에 할 일이 없어서 심심해','너는 무서운 거 있어?','오늘 점심 맛있게 먹었어','감감이 좋아하는 계절은?','나 오늘 칭찬받았어','시험 공부하기 너무 힘들다',
            '비 오는 날 집에서 뭐 하면 좋을까?','강아지를 키우고 싶은데 고민돼','오늘 첫 출근했어!','부모님이랑 다퉜어','요즘 잠을 잘 못 자']
MULTI = [
    [('user','요즘 회사 일이 너무 많아서 지쳐.'),('assistant','일이 많아서 많이 지쳤겠다. 오늘 하루 정말 고생했어.'),('user','어디 훌쩍 떠나고 싶다.')],
    [('user','나 다음 주에 제주 가.'),('assistant','제주 여행을 앞두고 있구나! 설레겠다.'),('user','근데 혼자 가는 거라 좀 걱정돼.')],
    [('user','오늘 시험 끝났어.'),('assistant','시험 끝난 거 축하해! 그동안 정말 고생 많았어.'),('user','이제 뭐 하지?')],
]


def engine(endpoint, lora):
    e = object.__new__(server.Engine)
    e.system, e.persona_version, e.inject_examples = REPORT['runtimeSystem'], REPORT['personaVersion'], False
    e.chat_profile = {'endpoint': endpoint, 'modelVersion': 'compare', 'quantization': 'gguf'}
    e.model_version = 'compare'
    def llama_chat(messages, seed):
        while sum(len(r['content']) for r in messages) > server.CHAT_CONTEXT_CHARS and len(messages) > 2:
            del messages[1:min(3, len(messages)-1)]
        body = {'model': 'x', 'messages': messages, 'stream': False, 'temperature': .7, 'top_p': .8, 'top_k': 20, 'min_p': 0, 'seed': seed,
                'max_tokens': 112, 'lora': [] if lora is None else [{'id': lora, 'scale': 1}], 'chat_template_kwargs': {'enable_thinking': False}}
        result = recommendation.post_backend(endpoint, body, timeout=90)
        return server.clean_reply(server.first_sentences(result['choices'][0]['message']['content']))
    e.llama_chat = llama_chat
    return e


def ask(e, message, history):
    started = time.perf_counter()
    try:
        r = e._reply({'message': message, 'history': history, 'page': '홈', 'task': 'chat'}, grounded=False)
        reply, note = r['reply'], r.get('postprocessing', r.get('fallbackReason', ''))
    except ValueError as error:
        reply, note = '', 'REJECTED:' + str(error)
    return reply, note, round(time.perf_counter()-started, 2)


out = open(sys.argv[1], 'w', encoding='utf-8')
for spec in sys.argv[2:]:
    name, rest = spec.split('=', 1)
    endpoint, _, lora = rest.rpartition(':') if rest.count(':') > 2 else (rest, '', '')
    e = engine(endpoint, int(lora) if lora else None)
    rows = [('chat', q, []) for q in CHITCHAT] + [('multi', turns[-1][1], [{'role': r, 'content': c} for r, c in turns[:-1]]) for turns in MULTI]
    rows += [('quality:'+c['id'], c['message'], c['history']) for c in CASES]
    for kind, message, history in rows:
        reply, note, seconds = ask(e, message, history)
        row = {'model': name, 'kind': kind, 'message': message, 'reply': reply, 'note': note, 'seconds': seconds}
        if kind.startswith('quality:'):
            row['check'] = check(next(c for c in CASES if c['id'] == kind[8:]), reply)['passed']
        out.write(json.dumps(row, ensure_ascii=False) + '\n'); out.flush()
        print(name, kind, seconds, flush=True)
