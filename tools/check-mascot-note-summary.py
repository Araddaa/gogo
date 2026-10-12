"""Read-only smoke test against local gogo. Never seeds or modifies the configured DB."""
import argparse
import datetime
import importlib.util
import json
from pathlib import Path
import urllib.request

parser=argparse.ArgumentParser();parser.add_argument('--output',required=True);args=parser.parse_args()
spec=importlib.util.spec_from_file_location('collect',Path(__file__).with_name('collect-mascot-dialogues.py'))
collect=importlib.util.module_from_spec(spec);spec.loader.exec_module(collect)
base='http://127.0.0.1:8080/gogo';opener,token=collect.session(base);records=[];history=[]

def ask(message,**extra):
    global history
    payload={'message':message,'history':history,**extra}
    request=urllib.request.Request(base+'/api/mascot/chat',data=json.dumps(payload).encode('utf-8'),headers={'Content-Type':'application/json','X-CSRF-Token':token})
    with opener.open(request,timeout=65) as response:
        answer=json.load(response);assert response.status==200
    records.append({'request':payload,'answer':answer});history=collect.next_history(history,message,answer);return answer

choice=ask('경복궁 방문 전 주의사항 알려줘')
if choice.get('notePlaces'):
    selected=next(p for p in choice['notePlaces'] if p['name']=='경복궁' and '서울' in p['region'])
    result=ask('경복궁 방문 전 주의사항 알려줘',action='NOTE_SUMMARY',placeId=selected['placeId'])
else:result=choice
assert result['fallbackReason']=='VERIFIED_NOTE_SUMMARY'
summary=result['noteSummary'];assert summary['sampledPosts']==len(summary['sources'])<=5
assert summary['placeName']=='경복궁'
for source in summary['sources']:
    with opener.open(base+'/travel-notes/view?id='+str(source['postId']),timeout=15) as page:assert page.status==200
if not summary['sources']:assert '불편이 없다는 뜻은 아니야' in result['reply']
assert ask('이거 최신 사실이야?')['fallbackReason']=='NOTE_EVIDENCE_GUIDANCE'
assert ask('원문 출처 보여줘')['noteSummary']['placeId']==summary['placeId']
assert ask('무조건 안전하다는 뜻이야?')['fallbackReason']=='NOTE_EVIDENCE_GUIDANCE'
request=urllib.request.Request(base+'/api/mascot/chat',data=json.dumps({'message':'주의사항','action':'NOTE_SUMMARY','placeId':summary['placeId']}).encode(),headers={'Content-Type':'application/json'})
try:opener.open(request);raise AssertionError('Missing CSRF accepted')
except urllib.error.HTTPError as error:assert error.code==403
output=Path(args.output);output.parent.mkdir(parents=True,exist_ok=True)
output.write_text(json.dumps({'checkedAt':datetime.datetime.now().astimezone().isoformat(),'readOnly':True,'csrfWithoutToken':403,'sampledPosts':summary['sampledPosts'],'records':records},ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps({'requests':len(records),'sampledPosts':summary['sampledPosts'],'csrf':403,'passed':True}))
