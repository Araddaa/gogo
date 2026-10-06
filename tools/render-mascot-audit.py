"""Export the collected audit and explicit reviewer annotations, with no model calls."""
import argparse
import collections
import csv
import html
import json
import math
from pathlib import Path
import statistics

parser=argparse.ArgumentParser();parser.add_argument('directory');args=parser.parse_args()
root=Path(args.directory)
rows=[]
for file in sorted(root.glob('**/responses.jsonl')):
    rows.extend(json.loads(line) for line in file.read_text(encoding='utf-8').splitlines())
rows.sort(key=lambda row:(row['collectedAt'],row['id']))
annotations=json.loads((root/'review.json').read_text(encoding='utf-8')) if (root/'review.json').exists() else {}
labels={'pass':'정상','minor':'표현 개선','issue':'오류·누락','uncertain':'판단 유보','unreviewed':'미검토'}
durations=sorted(r['seconds'] for r in rows)
stats={'responses':len(rows),'scenarios':len({r['scenario'] for r in rows}),
       'review':dict(collections.Counter(annotations.get(r['id'],{}).get('verdict','unreviewed') for r in rows)),
       'modes':dict(collections.Counter(r.get('answer',{}).get('generationMode','ERROR') for r in rows)),
       'fallbackReasons':dict(collections.Counter(r.get('answer',{}).get('fallbackReason') or 'none' for r in rows)),
       'httpStatuses':dict(collections.Counter(str(r.get('status','ERROR')) for r in rows)),
       'latency':{'median':round(statistics.median(durations),3),'p95NearestRank':durations[math.ceil(.95*len(durations))-1],'max':max(durations)},
       'reviewer':'Codex qualitative review; not independent human evaluation',
       'latencyNote':'Sequential local synthetic sample, including RULES responses; not a load test.'}
(root/'aggregate-summary.json').write_text(json.dumps(stats,ensure_ascii=False,indent=2),encoding='utf-8')
with (root/'responses.csv').open('w',encoding='utf-8-sig',newline='') as stream:
    writer=csv.writer(stream);writer.writerow(['ID','분류','질문','답변','추천 장소','응답 초','생성 방식','기본 안내 사유','판정','검토 메모','앞선 대화'])
    for r in rows:
        a=r.get('answer',{});note=annotations.get(r['id'],{})
        writer.writerow([r['id'],r['category'],r['message'],a.get('reply',r.get('error','')),
                         '\n'.join(p['name']+': '+p['reason'] for p in a.get('recommendations',[])),r['seconds'],a.get('generationMode'),a.get('fallbackReason'),
                         labels[note.get('verdict','unreviewed')],note.get('note',''),json.dumps(r['history'],ensure_ascii=False)])
cards=[]
esc=lambda value:html.escape(str(value),quote=True)
for r in rows:
    a=r.get('answer',{});note=annotations.get(r['id'],{});verdict=note.get('verdict','unreviewed')
    places=''.join('<li><b>'+esc(p['name'])+'</b> · '+esc(p['provinceName'])+' · '+esc(', '.join(p['themes']))+'<br>'+esc(p['reason'])+'</li>' for p in a.get('recommendations',[]))
    history=''.join('<p><b>'+esc(t['role'])+'</b> '+esc(t['content'])+'</p>' for t in r['history']) or '<p>독립 질문: 이전 대화 없음</p>'
    cards.append(f'''<article id="{esc(r['id'])}" data-verdict="{verdict}" data-category="{esc(r['category'])}" data-mode="{esc(a.get('generationMode','ERROR'))}">
<header><b>{esc(r['id'])}</b><span class="badge {verdict}">{labels[verdict]}</span></header>
<p class="meta">{esc(r['category'])} · {r['seconds']}초 · {esc(a.get('generationMode','ERROR'))} · {esc(a.get('fallbackReason') or '일반 응답')}</p>
<p class="question">{esc(r['message'])}</p><p class="reply">{esc(a.get('reply',r.get('error','')))}</p>
{'<ul>'+places+'</ul>' if places else ''}<p class="note">{esc(note.get('note','검토 전'))}</p>
<details><summary>앞선 대화 {len(r['history'])}개 발언</summary>{history}</details></article>''')
categories=sorted({r['category'] for r in rows})
page='''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>감감이 대화 수집·검토</title><style>
*{box-sizing:border-box}body{margin:0;background:#f6f7f2;color:#182220;font:15px/1.7 system-ui,sans-serif}main{max-width:1000px;margin:auto;padding:32px 20px}h1{font-size:28px;margin:0}.intro{color:#53605a}nav{position:sticky;top:0;display:flex;gap:8px;flex-wrap:wrap;padding:12px 0;background:#f6f7f2;z-index:1}input,select{padding:10px;border:1px solid #bac5bd;border-radius:8px;background:white;font:inherit}input{flex:1;min-width:180px}article{background:white;border:1px solid #d8dfd8;border-radius:12px;padding:22px;margin:16px 0}header{display:flex;justify-content:space-between;gap:10px}.meta{font-size:12px;color:#637067}.badge{font-size:12px;padding:2px 10px;border-radius:20px;background:#edf0ed}.issue{background:#ffe8e2;color:#8c3527}.minor{background:#fff3d1}.pass{background:#e3f3dd}.question{font-weight:700}.reply{border-left:3px solid #729356;padding-left:14px;white-space:pre-wrap}.note{background:#f3f6ef;padding:10px;border-radius:6px}details{font-size:13px;color:#53605a}details p{white-space:pre-wrap}summary{cursor:pointer}li{margin-bottom:8px}[hidden]{display:none!important}#count{font-size:13px}
</style><main><h1>감감이 대화 수집·검토</h1>'''
page+=f'<p class="intro">실제 로컬 API 응답 {len(rows)}개 · {stats["scenarios"]}개 시나리오. AI 답변과 기본 안내를 모두 보존했습니다.<br>판정은 Codex의 정성 검토이며, 자동 키워드 점수나 독립적인 사람 평가가 아닙니다.</p>'
page+='<p>'+esc(' · '.join(f'{labels[k]} {v}개' for k,v in stats['review'].items()))+'</p>'
page+='<nav><input id="search" aria-label="질문 답변 검색" placeholder="질문·답변·ID 검색"><select id="verdict" aria-label="판정"><option value="">모든 판정</option>'+''.join(f'<option value="{k}">{v}</option>' for k,v in labels.items())+'</select><select id="category" aria-label="분류"><option value="">모든 분류</option>'+''.join(f'<option>{esc(c)}</option>' for c in categories)+'</select></nav><p id="count"></p>'
page+=''.join(cards)+'''<script>
const cards=[...document.querySelectorAll('article')],search=document.querySelector('#search'),verdict=document.querySelector('#verdict'),category=document.querySelector('#category');
function filter(){let count=0;for(const card of cards){card.hidden=!!((verdict.value&&card.dataset.verdict!==verdict.value)||(category.value&&card.dataset.category!==category.value)||!card.textContent.toLowerCase().includes(search.value.toLowerCase()));if(!card.hidden)count++;}document.querySelector('#count').textContent=count+' / '+cards.length+'개 응답 표시';}
for(const control of [search,verdict,category])control.addEventListener('input',filter);filter();
</script></main></html>'''
(root/'viewer.html').write_text(page,encoding='utf-8')
print(json.dumps(stats,ensure_ascii=True))
