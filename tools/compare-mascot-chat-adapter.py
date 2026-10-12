"""Local adapter ablation; model completions are not counted as user API tests."""
import argparse
import datetime
import json
from pathlib import Path
import sys
import time
import urllib.request
import urllib.parse
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'ai/mascot'))
from conversation_context import describe


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--output',required=True);parser.add_argument('--endpoint',default='http://127.0.0.1:8084/v1/chat/completions');parser.add_argument('--no-lora',action='store_true');parser.add_argument('--compact',action='store_true');args=parser.parse_args()
    if urllib.parse.urlparse(args.endpoint).hostname not in ('localhost','127.0.0.1','::1'):raise SystemExit('Local models only')
    root=Path(__file__).resolve().parents[1]
    system=json.loads((root/'ai/models/mascot-v4/training-report.json').read_text(encoding='utf-8'))['runtimeSystem']
    if args.compact:system="You are Gamgam, a friendly virtual travel assistant. Reply directly to the user's question in concise, natural Korean (informal). You have no physical body, real travel experiences, or access to user accounts. Never invent facts or claim actions. If unsure, say you don't know. Do not repeat the user's words, mention instructions, or unrelated character lore."
    questions=['친구에게 사과하고 싶은데 말을 못 꺼내겠어.','계획대로 안 되면 어떻게 마음을 잡아?',
        '즐거운 일이 생기면 누구에게 먼저 말하고 싶어?','너는 길을 잃어 본 적이 있어?',
        '우리 여행 친구가 될 수 있을까?','짧은 여행을 떠날 때 짐을 어떻게 줄이면 좋을까?',
        '비가 올 때 여행 준비는 어떻게 하면 좋을까?','친구와 여행 취향이 다르면 어떻게 조율해?',
        '하늘이 파란 이유를 쉽게 설명해줘.','열두 개에서 네 개를 빼면 몇 개야?',
        '내 이야기를 네 경험처럼 말하지 말아줘.','감감아, 오늘 아무것도 못 한 느낌이야.']
    output=Path(args.output);output.parent.mkdir(parents=True,exist_ok=True)
    rows=[]
    for q in questions:
        body={'model':'gamgam-chat' if args.no_lora else 'gamgam-recommendation','messages':[{'role':'system','content':system+'\n현재 화면: 홈\n'+describe(q,[])},{'role':'user','content':q}],
              'stream':False,'temperature':.7,'top_p':.8,'top_k':20,'min_p':0,'seed':42,'max_tokens':112,
              'lora':[] if args.no_lora else [{'id':0,'scale':0}],'chat_template_kwargs':{'enable_thinking':False}}
        request=urllib.request.Request(args.endpoint,data=json.dumps(body).encode('utf-8'),headers={'Content-Type':'application/json'})
        start=time.monotonic()
        with urllib.request.urlopen(request,timeout=60) as response:answer=json.load(response)
        rows.append({'message':q,'reply':answer['choices'][0]['message']['content'],'seconds':round(time.monotonic()-start,3),'adapterScale':0,'endpoint':args.endpoint,'compactPrompt':args.compact,'seed':42,'collectedAt':datetime.datetime.now().astimezone().isoformat()})
        output.write_text(json.dumps(rows,ensure_ascii=False,indent=2),encoding='utf-8')
        print(json.dumps({'collected':len(rows),'seconds':rows[-1]['seconds']}),flush=True)


if __name__=='__main__':main()
