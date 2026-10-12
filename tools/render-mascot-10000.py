"""Build a local, paginated before/after viewer; untrusted replies render as text."""
import argparse
import csv
import json
from pathlib import Path


def read(path):
    return [json.loads(line) for line in path.read_text(encoding='utf-8').splitlines()] if path.exists() else []


def main():
    parser=argparse.ArgumentParser();parser.add_argument('directory');args=parser.parse_args()
    root=Path(args.directory)
    after={r['id']:r for folder in ['regression','open-regression','unique-regression','open-final','focused-final','pet-final'] for r in read(root/folder/'responses.jsonl')}
    data=[]
    for row in [r for folder in ['baseline','open-baseline','unique-baseline'] for r in read(root/folder/'responses.jsonl')]:
        following=after.get(row['id'],{})
        data.append({'id':row['id'],'category':row['category'],'question':row['message'],
                     'before':row.get('answer',{}),'after':following.get('answer',{}),
                     'seconds':row['seconds'],'afterSeconds':following.get('seconds')})
    encoded=json.dumps(data,ensure_ascii=False,separators=(',',':')).replace('<','\\u003c').replace('>','\\u003e').replace('&','\\u0026')
    for key in ('before','after'):
        with (root/f'all-{key}.csv').open('w',encoding='utf-8-sig',newline='') as stream:
            writer=csv.writer(stream);writer.writerow(['id','category','question','reply','mode','fallback','modelVersion'])
            for r in data:
                a=r[key];writer.writerow([r['id'],r['category'],r['question'],a.get('reply',''),a.get('generationMode'),a.get('fallbackReason'),a.get('modelVersion')])
    html='''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>감감이 1만 문항 응답 비교</title><style>
*{box-sizing:border-box}body{margin:0;background:#f4faf8;color:#233e35;font:16px/1.6 system-ui,sans-serif}main{max-width:1100px;margin:auto;padding:28px 16px}h1{font-size:28px}p{margin:8px 0}a{color:#166f55}header,article{background:white;border:1px solid #d3e5dc;border-radius:16px;padding:20px;margin-bottom:16px}.controls{display:flex;gap:8px;flex-wrap:wrap;margin:16px 0}input,select,button{font:inherit;padding:10px;border:1px solid #bbd4c8;border-radius:8px;background:white}input{flex:1;min-width:220px}button{cursor:pointer}.meta{color:#5a7569;font-size:13px}.answers{display:grid;grid-template-columns:1fr 1fr;gap:18px}.answer{white-space:pre-wrap;overflow-wrap:anywhere;background:#f5f8f6;border-radius:8px;padding:14px}.after{background:#eaf8f1}h2{font-size:18px;margin:12px 0}.pager{display:flex;align-items:center;gap:14px;position:sticky;bottom:0;background:#f4faf8;padding:12px 0}@media(max-width:650px){.answers{grid-template-columns:1fr}header,article{padding:16px}}
</style><main><header><h1>감감이 1만 문항 응답 비교</h1>
<p>실제 로컬 채팅 API 응답입니다. 같은 후속 질문도 앞선 대화 조건이 다르면 별도 대화 턴으로 집계했습니다. 규칙 응답과 모델 생성 응답은 구분합니다.</p>
<p><a href="README.md">검토 결과·검증 범위</a> · <a href="all-before.csv">수정 전 전체 CSV</a> · <a href="all-after.csv">수정 후 전체 CSV</a></p>
<div class="controls"><input id="search" placeholder="질문·답변·문항 ID 검색" aria-label="질문과 답변 검색"><select id="category" aria-label="검사 유형"><option value="">모든 유형</option></select><select id="mode" aria-label="응답 방식"><option value="">모든 방식</option><option>MODEL</option><option>RULES</option></select></div><p id="count" aria-live="polite"></p></header>
<div id="rows"></div><div class="pager"><button id="prev">이전</button><span id="page"></span><button id="next">다음</button></div></main>
<script type="application/json" id="data">DATA</script><script>
const data=JSON.parse(document.getElementById('data').textContent),size=40;let page=0,filtered=data;
const $=id=>document.getElementById(id);const element=(tag,text,cls)=>{const n=document.createElement(tag);n.textContent=text;if(cls)n.className=cls;return n;};
for(const cat of [...new Set(data.map(r=>r.category))])$('category').append(element('option',cat));
function render(){const total=Math.ceil(filtered.length/size);page=Math.max(0,Math.min(page,total-1));$('rows').replaceChildren();
for(const row of filtered.slice(page*size,(page+1)*size)){const card=element('article','');card.append(element('p',row.id+' · '+row.category,'meta'),element('h2',row.question));const answers=element('div','','answers');for(const [label,key,seconds] of [['수정 전','before',row.seconds],['수정 후','after',row.afterSeconds]]){const a=row[key],box=element('section','');box.append(element('p',label+' · '+(a.generationMode||'미수집')+' · '+(a.fallbackReason||a.modelVersion||'')+(seconds==null?'':' · '+seconds+'초'),'meta'),element('p',a.reply||'수집된 응답이 없습니다.','answer '+(key==='after'?'after':'')));answers.append(box);}card.append(answers);$('rows').append(card);}
$('count').textContent=filtered.length.toLocaleString()+'건 / 전체 '+data.length.toLocaleString()+'건';$('page').textContent=(total?page+1:0)+' / '+total;$('prev').disabled=page===0;$('next').disabled=page+1>=total;}
function filter(){const q=$('search').value.toLocaleLowerCase(),cat=$('category').value,mode=$('mode').value;filtered=data.filter(r=>(!cat||r.category===cat)&&(!mode||r.before.generationMode===mode)&&(!q||(r.id+' '+r.question+' '+(r.before.reply||'')+' '+(r.after.reply||'')).toLocaleLowerCase().includes(q)));page=0;render();}
for(const id of ['search','category','mode'])$(id).addEventListener('input',filter);$('prev').onclick=()=>{page--;render();};$('next').onclick=()=>{page++;render();};render();
</script></html>'''.replace('DATA</script>',encoded+'</script>')
    (root/'index.html').write_text(html,encoding='utf-8')
    print(f'Wrote {root / "index.html"}: {len(data)} rows')


if __name__=='__main__':main()
