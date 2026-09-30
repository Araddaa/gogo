'use strict';
// Local-only visual review; serves artwork and this contact sheet, never repository files.
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '..');
const { cards } = JSON.parse(fs.readFileSync(path.join(root, 'doce/tarot-art-prompts.json'), 'utf8'));
const esc = value => value.replace(/[&<>"']/g, ch => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[ch]));
const html = `<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>감감 타로 · 78장 미리보기</title>
<style>body{margin:0;padding:24px;background:#1f2536;color:#f3ead2;font:14px system-ui}h1{margin:0 0 8px;font-size:26px}nav{display:flex;gap:10px;margin:20px 0;flex-wrap:wrap}button{padding:10px 22px;border:1px solid #dcc288;border-radius:24px;background:transparent;color:inherit;cursor:pointer}button[aria-pressed=true]{background:#dcc288;color:#1f2536}main{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:16px}figure{margin:0;min-width:0}img{display:block;width:100%;height:auto;aspect-ratio:3/5;object-fit:contain;border-radius:10px}figcaption{margin-top:8px;text-align:center;font-size:12px}a{color:inherit}figure[hidden]{display:none}@media(max-width:800px){main{grid-template-columns:repeat(3,minmax(0,1fr))}}</style>
<h1>감감 여행 타로</h1><p>78장의 카드 · 두 가지 그림 · 그림을 누르면 크게 볼 수 있어요.</p><nav aria-label="그림 스타일"><button data-style="classic" aria-pressed="true">클래식</button><button data-style="cute" aria-pressed="false">귀여운</button></nav><nav aria-label="카드 종류">${[['M','메이저'],['W','완드'],['C','컵'],['S','소드'],['P','펜타클']].map(([id,name])=>`<button data-suit="${id}" aria-pressed="${id==='M'}">${name}</button>`).join('')}</nav><main>${cards.map(c=>`<figure data-suit="${c.id[0]}" data-id="${c.id}"${c.id[0]==='M'?'':' hidden'}><a href="/${c.id}.jpg"><img src="/${c.id}.jpg" alt="${esc(c.name)}" width="600" height="1000"></a><figcaption>${c.id} · ${esc(c.name)}</figcaption></figure>`).join('')}</main>
<script>document.addEventListener('click',e=>{const b=e.target.closest('nav button');if(!b)return;b.closest('nav').querySelectorAll('button').forEach(x=>x.setAttribute('aria-pressed',x===b));if(b.dataset.suit){document.querySelectorAll('figure').forEach(x=>x.hidden=x.dataset.suit!==b.dataset.suit)}else{const prefix=b.dataset.style==='cute'?'/cute/':'/';document.querySelectorAll('figure').forEach(x=>{const src=prefix+x.dataset.id+'.jpg';x.querySelector('img').src=src;x.querySelector('a').href=src})}});</script></html>`;
http.createServer((req,res)=>{
  const url = new URL(req.url, 'http://127.0.0.1');
  if(url.pathname==='/'){res.writeHead(200,{'Content-Type':'text/html; charset=utf-8'});res.end(html);return;}
  if(/^\/(cute\/)?[MWCSP]\d{2}\.jpg$/.test(url.pathname)){
    const file = path.join(root,'src/main/webapp/assets/images/tarot',url.pathname.slice(1));
    if(fs.existsSync(file)){res.writeHead(200,{'Content-Type':'image/jpeg'});fs.createReadStream(file).pipe(res);return;}
  }
  res.writeHead(404);res.end('Not found');
}).listen(8091,'127.0.0.1',()=>console.log('Tarot review: http://127.0.0.1:8091/'));
