'use strict';
// Read-only animation audit. Uses the running local app and synthetic UI events;
// only asset-failure cases intercept network responses. Never changes app source.
const fs = require('node:fs');
const path = require('node:path');
const {createHash} = require('node:crypto');
const {chromium} = require('playwright');
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:9091/gogo';
if (!['127.0.0.1', 'localhost'].includes(new URL(base).hostname)) throw Error('Local QA server required');
const output = path.resolve('output/mascot-animation-20261012');
fs.mkdirSync(output, {recursive: true});
const selected = new Set(process.argv.slice(2));
const report = {base, checks: [], limitations: ['Edge viewport emulation; not a physical phone', 'No exhaustive browser/OS matrix', 'Synthetic toast/hash events test UI reactions without saving user data']};
report.checkedAt = new Date().toISOString();
report.sourceHashes = Object.fromEntries(['assets/js/mascot.js','assets/css/mascot.css','assets/images/mascot/gamgam-frames.json'].map(p=>[p,createHash('sha256').update(fs.readFileSync(path.join('src/main/webapp',p))).digest('hex')]));
if (selected.size && fs.existsSync(path.join(output,'animation-audit.json'))) report.checks = JSON.parse(fs.readFileSync(path.join(output,'animation-audit.json'),'utf8')).checks;
let browser;
async function snapshot(page) {
  return page.evaluate(() => {
    const el = document.querySelector('#gm-roamer'), sprite = el?.querySelector('.gm-sprite'), bubble = el?.querySelector('.gm-bubble');
    const box = node => node?.getBoundingClientRect().toJSON();
    return {pose: el?.dataset.pose, frame: el?.dataset.frame, moving: el?.dataset.moving,
      hidden: el?.hidden, edge: el?.dataset.edge, vertical: el?.dataset.bubbleVertical,
      rect: box(el), bubble: box(bubble), menuOpen: el?.querySelector('#gm-controls')?.hidden === false,
      animation: sprite && getComputedStyle(sprite).animationName,
      mirror: sprite?.style.scale, facing: el?.dataset.facing,
      message: el?.querySelector('.gm-bubble-message')?.textContent,
      viewport: {width: innerWidth, height: innerHeight},
      paused: (() => {try{return JSON.parse(localStorage.getItem('gogo.mascot.v1'))?.paused;}catch{return null;}})()};
  });
}
async function visit(options = {}, setup, route = '/volley') {
  const context = await browser.newContext({viewport:{width:1280,height:900}, ...options});
  const page = await context.newPage(); const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  page.setDefaultTimeout(15000);
  await context.route(/^https?:\/\/(?!127\.0\.0\.1|localhost)/, r => r.abort());
  if (setup) await setup(page,context);
  await page.goto(base+route,{waitUntil:'domcontentloaded'});
  return {page,context,errors};
}
async function run(name, options, setup, action, route) {
  if (selected.size && !selected.has(name)) return;
  report.checks = report.checks.filter(c=>c.name!==name);
  const t = await visit(options,setup,route);
  try { const data = await action(t.page,t.context);report.checks.push({name,...data,errors:t.errors}); }
  catch (e) {report.checks.push({name,error:e.message,errors:t.errors});}
  finally {await t.context.close();}
  console.log(JSON.stringify(report.checks.at(-1)));
  fs.writeFileSync(path.join(output,'animation-audit.json'),JSON.stringify(report,null,2));
}
async function mounted(page) {await page.locator('.gm-sprite').waitFor({state:'visible'});}
async function dragTo(page,x,y) {
  const rect=await page.locator('#gm-roamer').boundingBox(), body=await page.locator('.gm-sprite').boundingBox();
  const cx=body.x+body.width/2, cy=body.y+body.height/2;
  await page.mouse.move(cx,cy);await page.mouse.down();
  await page.mouse.move(cx+x-rect.x,cy+y-rect.y,{steps:12});await page.mouse.up();
}
async function gallery() {
  const page=await browser.newPage({viewport:{width:1280,height:1080}});
  const root=path.resolve('src/main/webapp/assets/images/mascot');
  const frames=JSON.parse(fs.readFileSync(path.join(root,'gamgam-frames.json'),'utf8'));
  let html='<style>*{box-sizing:border-box}body{font:16px sans-serif;background:#e9f4ee;margin:24px}h2{margin:20px 0 10px}.grid{display:grid;grid-template-columns:repeat(8,1fr);gap:12px}.cell{height:190px;background:#fff;border:1px solid #a4bfb1;border-radius:10px;display:flex;align-items:center;justify-content:flex-end;flex-direction:column;padding:8px}.sprite{margin-bottom:6px;flex:none}</style><h1>감감 애니메이션 원본 30프레임</h1>';
  for(const [name,sheet] of Object.entries(frames)) {
    const url='data:image/png;base64,'+fs.readFileSync(path.join(root,sheet.file)).toString('base64');
    html+=`<h2>${name}</h2><div class="grid">`;
    for(const [i,[x,y,w,h]] of sheet.frames.entries()) {
      const scale=140/Math.max(...sheet.frames.map(f=>f[3]));
      html+=`<div class="cell"><div class="sprite" style="width:${w*scale}px;height:${h*scale}px;background-image:url('${url}');background-size:${sheet.width*scale}px ${sheet.height*scale}px;background-position:${-x*scale}px ${-y*scale}px"></div><span>${name}:${i}</span></div>`;
    }
    html+='</div>';
  }
  await page.setContent(html);await page.locator('.sprite').first().waitFor();
  await page.screenshot({path:path.join(output,'all-frames.png'),fullPage:true});
  fs.writeFileSync(path.join(output,'all-frames.html'),html);
  await page.close();
}
(async()=>{
  browser=await chromium.launch({channel:'msedge'});
  await gallery();
  for(const [name,random,expected] of [['blink',.2,[8,9,10]],['look',.8,[8,11]],['wave',.95,[12,13,14,15]]]) {
    await run('natural-idle-'+name,{},p=>p.addInitScript(value=>{Math.random=()=>value;},random),async page=>{
      await mounted(page);
      await page.evaluate(()=>{window.seen=[];new MutationObserver(()=>window.seen.push({pose:document.querySelector('#gm-roamer').dataset.pose,frame:document.querySelector('#gm-roamer').dataset.frame,time:performance.now()})).observe(document.querySelector('#gm-roamer'),{attributes:true,attributeFilter:['data-frame']});});
      await page.waitForFunction(wanted=>wanted.every(i=>window.seen.some(f=>f.frame==='motion:'+i)),expected);
      return {pass:true,frames:await page.evaluate(()=>window.seen),state:await snapshot(page)};
    });
  }
  await run('walking-turn-settle-both-directions',{},p=>p.addInitScript(()=>{Math.random=()=>.9;}),async page=>{
    await mounted(page);
    await page.evaluate(()=>{window.walkStates=[];window.walkTimer=setInterval(()=>{const e=document.querySelector('#gm-roamer');window.walkStates.push({pose:e.dataset.pose,frame:e.dataset.frame,x:e.getBoundingClientRect().x,y:e.getBoundingClientRect().y,facing:e.dataset.facing,mirror:e.querySelector('.gm-sprite').style.scale});},60);});
    await page.waitForTimeout(38000);
    await page.evaluate(()=>clearInterval(window.walkTimer));
    const samples=await page.evaluate(()=>window.walkStates);
    const directions=[...new Set(samples.filter(s=>s.pose==='walk').map(s=>s.facing))];
    return {pass:directions.length===2,directions,frames:[...new Set(samples.map(s=>s.frame))],poses:[...new Set(samples.map(s=>s.pose))],samples};
  },'/');
  await run('sleep-and-reduced-motion',{},null,async page=>{
    await mounted(page);await page.locator('.gm-launch').click();await page.getByRole('button',{name:'쉬게 하기',exact:true}).click();
    await page.mouse.move(1200,20);await page.waitForTimeout(250);
    const resting=await snapshot(page);
    await page.emulateMedia({reducedMotion:'reduce'});await page.waitForTimeout(200);const reduced=await snapshot(page);
    await page.waitForTimeout(400);const still=await snapshot(page);
    return {pass:resting.animation==='gm-breathe'&&reduced.animation==='none'&&reduced.frame===still.frame,resting,reduced,still};
  });
  await run('reactive-game-cards',{reducedMotion:'reduce'},null,async page=>{
    await mounted(page);const reactions=[];
    for(const selector of ['.dart-card','.roulette-card','.mbti-card','.tarot-card','.slot-card','.pinball-card']) {
      await page.mouse.move(1200,20);await page.locator(selector).hover();await page.waitForTimeout(60);
      reactions.push({selector,...await snapshot(page)});
    }
    await page.screenshot({path:path.join(output,'game-reactions.png'),fullPage:true});
    return {pass:reactions.every((r,i)=>i===0||r.message!==reactions[i-1].message),reactions};
  },'/#games');
  await run('save-and-easter-reactions',{},null,async page=>{
    await mounted(page);
    await page.evaluate(()=>{const e=document.querySelector('#toast');e.textContent='여행을 저장했어요';e.hidden=false;});
    await page.waitForTimeout(80);const saved=await snapshot(page);
    await page.evaluate(()=>{const e=document.createElement('div');e.className='egg-toast';e.textContent='QA 발견';document.body.append(e);});
    await page.waitForTimeout(80);const egg=await snapshot(page);
    return {pass:saved.pose==='happy'&&egg.pose==='happy',saved,egg};
  },'/');
  await run('short-viewport-menu-after-drop',{viewport:{width:568,height:320},reducedMotion:'reduce'},null,async page=>{
    await mounted(page);await dragTo(page,190,140);await page.locator('.gm-launch').click();
    const state=await snapshot(page);await page.screenshot({path:path.join(output,'short-viewport-menu.png')});
    return {pass:state.bubble.y>=0&&state.bubble.y+state.bubble.height<=state.viewport.height,state};
  },'/');
  await run('classic-image-failure-with-other-atlases-available',{},p=>p.route('**/gamgam-atlas.png',r=>r.abort()),async page=>{
    await page.waitForTimeout(1000);
    const visible=await page.locator('.gm-launch').count();
    return {pass:visible>0,visible,spriteCount:await page.locator('.gm-sprite').count(),loaded:await page.evaluate(()=>performance.getEntriesByType('resource').filter(r=>r.name.includes('gamgam-')).map(r=>({name:r.name,size:r.decodedBodySize})))};
  });
  await run('motion-image-failure-walk-fallback',{},p=>p.route('**/gamgam-motion-atlas.png',r=>r.abort()),async page=>{
    await mounted(page);await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    return {pass:(await snapshot(page)).frame.startsWith('walk:'),state:await snapshot(page)};
  },'/');
  await run('walk-image-failure-motion-fallback',{},p=>p.route('**/gamgam-walk-atlas.png',r=>r.abort()),async page=>{
    await mounted(page);await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    return {pass:(await snapshot(page)).frame.startsWith('motion:'),state:await snapshot(page)};
  },'/');
  await run('modal-and-chat-halt-then-resume',{},p=>p.addInitScript(()=>{Math.random=()=>.9;}),async page=>{
    await mounted(page);await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    await page.evaluate(()=>{const d=document.createElement('dialog');d.id='audit-dialog';document.body.append(d);d.showModal();});
    await page.waitForTimeout(120);const modal=await snapshot(page);
    await page.evaluate(()=>{document.querySelector('#audit-dialog').close();document.activeElement?.blur();});
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    await page.locator('.gm-launch').click();await page.getByRole('button',{name:'감감과 대화',exact:true}).click();
    await page.waitForTimeout(100);const chatting=await snapshot(page);
    await page.getByRole('button',{name:'감감 대화 닫기'}).click();await page.mouse.move(1200,20);await page.evaluate(()=>document.activeElement?.blur());
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    return {pass:modal.moving==='false'&&chatting.moving==='false',modal,chatting,resumed:await snapshot(page)};
  },'/');
  await run('transparent-sprite-corner-over-link',{reducedMotion:'reduce'},null,async page=>{
    await mounted(page);const card=page.locator('.roulette-card');await card.scrollIntoViewIfNeeded();
    const cardRect=await card.boundingBox();await dragTo(page,cardRect.x+20,cardRect.y+20);
    const s=await snapshot(page),sprite=await page.locator('.gm-sprite').boundingBox();
    const point={x:sprite.x+1,y:sprite.y+1};
    const hit=await page.evaluate(async point=>{
      const e=document.querySelector('.gm-sprite');const frame=document.querySelector('#gm-roamer').dataset.frame;
      const metadata=await (await fetch('assets/images/mascot/gamgam-frames.json')).json();
      const [name,index]=frame.split(':'),sheet=metadata[name],[x,y]=sheet.frames[Number(index)];
      const image=new Image();image.src='assets/images/mascot/'+sheet.file;await image.decode();
      const canvas=document.createElement('canvas');canvas.width=sheet.width;canvas.height=sheet.height;
      const ctx=canvas.getContext('2d');ctx.drawImage(image,0,0);
      const scale=parseFloat(e.style.backgroundSize)/sheet.width;
      return {alpha:ctx.getImageData(Math.floor(x-4+1/scale),Math.floor(y-4+1/scale),1,1).data[3],
        target:document.elementFromPoint(point.x,point.y)?.className,
        under:document.elementsFromPoint(point.x,point.y).map(n=>({className:n.className,href:n.getAttribute('href')}))};
    },point);
    await page.mouse.click(point.x,point.y);const after=await snapshot(page);
    await page.screenshot({path:path.join(output,'transparent-click.png')});
    return {pass:hit.alpha>0||!after.menuOpen,state:s,point,hit,after};
  },'/#games');
  await run('cheer-motion-and-reaction-reset',{},null,async page=>{
    await mounted(page);
    await page.evaluate(()=>{const e=document.querySelector('#toast');e.textContent='여행을 저장했어요';e.hidden=false;});
    await page.waitForTimeout(100);
    const started=await snapshot(page),transforms=[];
    for(let i=0;i<8;i++){transforms.push(await page.locator('.gm-sprite').evaluate(e=>getComputedStyle(e).transform));await page.waitForTimeout(90);}
    await page.waitForTimeout(3200);const ended=await snapshot(page);
    return {pass:started.animation==='gm-cheer'&&new Set(transforms).size>1&&ended.pose==='idle',started,transforms,ended};
  },'/');
  await run('both-new-atlases-fail-original-walking',{},async p=>{
    await p.route('**/gamgam-motion-atlas.png',r=>r.abort());await p.route('**/gamgam-walk-atlas.png',r=>r.abort());
  },async page=>{
    await mounted(page);await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    return {pass:(await snapshot(page)).frame.startsWith('classic:'),state:await snapshot(page)};
  },'/');
  let releaseWalk;
  await run('optional-walk-image-delays-all-mounting',{},p=>p.route('**/gamgam-walk-atlas.png',r=>{releaseWalk=()=>r.continue();}),async page=>{
    await page.waitForTimeout(2000);
    const before={launchers:await page.locator('.gm-launch').count(),loaded:await page.evaluate(()=>performance.getEntriesByType('resource').filter(r=>r.name.includes('gamgam-')).map(r=>r.name))};
    await releaseWalk();await mounted(page);const after=await snapshot(page);
    return {pass:before.launchers>0,before,after};
  },'/');
  await run('synthetic-hidden-tab-stop-and-resume',{},p=>p.addInitScript(()=>{Math.random=()=>.9;}),async page=>{
    await mounted(page);await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    await page.evaluate(()=>{window.auditHidden=true;Object.defineProperty(document,'hidden',{configurable:true,get:()=>window.auditHidden});document.dispatchEvent(new Event('visibilitychange'));});
    const stopped=await snapshot(page);await page.waitForTimeout(500);const still=await snapshot(page);
    await page.evaluate(()=>{window.auditHidden=false;document.dispatchEvent(new Event('visibilitychange'));});
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    return {pass:stopped.moving==='false'&&stopped.rect.x===still.rect.x,stopped,still,resumed:await snapshot(page)};
  },'/');
  await run('mouse-close-chat-auto-resume',{},p=>p.addInitScript(()=>{Math.random=()=>.9;}),async page=>{
    await mounted(page);await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    await page.locator('.gm-launch').click();await page.getByRole('button',{name:'감감과 대화',exact:true}).click();
    await page.getByRole('button',{name:'감감 대화 닫기'}).click();await page.mouse.move(1200,20);
    const closed=await snapshot(page);await page.waitForTimeout(11000);const after=await snapshot(page);
    const focused=await page.evaluate(()=>({className:document.activeElement.className,focusVisible:document.activeElement.matches(':focus-visible')}));
    await page.screenshot({path:path.join(output,'chat-close-stopped.png')});
    await page.evaluate(()=>document.activeElement?.blur());
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk');
    return {pass:after.moving==='true',closed,after,focused,resumesAfterFocusLeaves:await snapshot(page)};
  },'/');
  const summary={checks:report.checks.length,passed:report.checks.filter(c=>c.pass===true).length,
    failed:report.checks.filter(c=>c.pass===false||c.error||c.errors.length).map(c=>({name:c.name,error:c.error||null,pageErrors:c.errors}))};
  fs.writeFileSync(path.join(output,'summary.json'),JSON.stringify(summary,null,2));
  console.log(JSON.stringify(summary));
  if(summary.failed.length)process.exitCode=1;
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(async()=>{await browser?.close();});
