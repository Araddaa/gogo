'use strict';
// Isolated motion review: unmodified production JS/CSS and PNGs, served by
// Playwright route fulfillment. No app server, DB, or model requests required.
const fs = require('node:fs');
const path = require('node:path');
const {createHash} = require('node:crypto');
const {chromium} = require('playwright');
const root = path.resolve('src/main/webapp');
const output = path.resolve(process.env.GOGO_MASCOT_MOTION_OUTPUT || 'output/mascot-motion-fixed-20261012');
const selected = new Set(process.argv.slice(2));
fs.mkdirSync(output, {recursive:true});
const report = {checkedAt:new Date().toISOString(),
  scope:'Edge, isolated page, unchanged production mascot assets; no page integration assertions',
  sourceHashes:Object.fromEntries(['assets/js/mascot.js','assets/css/mascot.css','assets/images/mascot/gamgam-frames.json'].map(p=>[p,createHash('sha256').update(fs.readFileSync(path.join(root,p))).digest('hex')])),
  checks:[]};
if(selected.size && fs.existsSync(path.join(output,'motion-audit.json'))) {
  const previous=JSON.parse(fs.readFileSync(path.join(output,'motion-audit.json'),'utf8'));
  if(JSON.stringify(previous.sourceHashes)===JSON.stringify(report.sourceHashes)) report.checks=previous.checks;
}
let browser;
async function session(name, options, action) {
  if(selected.size&&!selected.has(name))return;
  report.checks=report.checks.filter(c=>c.name!==name);
  const {failWalk, failMotion, random=.9, ...contextOptions}=options;
  const context = await browser.newContext({viewport:{width:960,height:540},...contextOptions});
  const page = await context.newPage(), errors=[];
  page.on('pageerror', e=>errors.push(e.message));
  await page.addInitScript(value=>{Math.random=()=>value;},random);
  await context.route('**/*',async route=>{
    const url=new URL(route.request().url());
    if(url.hostname!=='127.0.0.1')return route.abort();
    if(url.pathname==='/volley') return route.fulfill({contentType:'text/html',body:'<!doctype html><meta charset="utf-8"><style>body{margin:0;background:#e9f4ee;font:16px sans-serif}h1,p{margin:24px}</style><link rel="stylesheet" href="/assets/css/mascot.css"><body class="vb-body"><h1>감감 모션 격리 점검</h1><p>원본 JavaScript · CSS · PNG 사용</p><div id="toast" hidden></div><script src="/assets/js/mascot.js"></script>'});
    if(failWalk&&url.pathname.endsWith('/gamgam-walk-atlas.png'))return route.abort();
    if(failMotion&&url.pathname.endsWith('/gamgam-motion-atlas.png'))return route.abort();
    const relative=url.pathname.replace(/^\//,'');
    if(!/^assets\/(js\/mascot\.js|css\/mascot\.css|images\/mascot\/gamgam-[a-z.-]+)$/.test(relative))return route.abort();
    const file=path.join(root,relative), ext=path.extname(file);
    return route.fulfill({body:fs.readFileSync(file),contentType:({'.js':'text/javascript','.css':'text/css','.png':'image/png','.json':'application/json'})[ext]});
  });
  try {
    await page.goto('http://127.0.0.1:19091/volley');
    await page.locator('.gm-sprite').waitFor();
    const result=await action(page);
    report.checks.push({name,...result,errors});
    const {samples,resumed,second,look,turn,...summary}=result;
    console.log(JSON.stringify({name,...summary,sampleCount:samples?.length,resumedCount:resumed?.length,secondCount:second?.length,errors}));
  } finally {
    await context.close();
    fs.writeFileSync(path.join(output,'motion-audit.json'),JSON.stringify(report,null,2));
  }
}
async function capturePose(page,name) {
  const box=await page.locator('#gm-roamer').boundingBox();
  await page.screenshot({path:path.join(output,name+'.png'),clip:box});
}
async function record(page, duration) {
  return page.evaluate(duration=>new Promise(resolve=>{
    const result=[],start=performance.now();
    function sample(now){
      const e=document.querySelector('#gm-roamer'),s=e.querySelector('.gm-sprite'),r=e.getBoundingClientRect(),cs=getComputedStyle(s);
      result.push({t:Math.max(0,now-start),pose:e.dataset.pose,frame:e.dataset.frame,moving:e.dataset.moving,facing:e.dataset.facing,mirror:s.style.scale,x:r.x,y:r.y,backgroundSize:s.style.backgroundSize,animation:cs.animationName,transform:cs.transform,bodyAnimation:getComputedStyle(e.querySelector('.gm-body')).animationName,bodyTransform:getComputedStyle(e.querySelector('.gm-body')).transform,transitions:e.querySelectorAll('.gm-transition').length});
      if(now-start<duration)requestAnimationFrame(sample);else resolve(result);
    }
    requestAnimationFrame(sample);
  }),duration);
}
async function walk(page, name) {
  await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='walk',{},{timeout:20000});
  const samples=await record(page,2500);
  await page.screenshot({path:path.join(output,name+'.png')});
  const walking=samples.filter(s=>s.pose==='walk');
  const directionMatches=walking.every(s=>s.mirror.split(' ')[0]===(s.facing==='right'?'-1':'1'));
  const scaleCount=new Set(walking.map(s=>s.backgroundSize)).size;
  const yRange=Math.max(...walking.map(s=>s.y))-Math.min(...walking.map(s=>s.y));
  return {pass:walking.length>0&&directionMatches&&scaleCount===1&&yRange<.01,directionMatches,frames:[...new Set(walking.map(s=>s.frame))],directions:[...new Set(walking.map(s=>s.facing))],scaleCount,yRange,samples};
}
(async()=>{
  browser=await chromium.launch({channel:'msedge'});
  await session('desktop-walk',{},page=>walk(page,'desktop-walk'));
  await session('mobile-walk',{viewport:{width:390,height:844}},page=>walk(page,'mobile-walk'));
  await session('fallback-right-walk',{failWalk:true},page=>walk(page,'fallback-right-walk'));
  await session('fallback-left-walk',{failWalk:true,random:.2},page=>walk(page,'fallback-left-walk'));
  await session('classic-fallback-right-walk',{failWalk:true,failMotion:true},page=>walk(page,'classic-fallback-right-walk'));
  await session('wave-and-motion-interruption',{},async page=>{
    await page.locator('.gm-launch').click();
    const samples=await record(page,1200);
    await page.locator('.gm-launch').click();await page.mouse.move(800,20);
    await page.locator('.gm-launch').click();await page.waitForTimeout(160);
    await capturePose(page,'wave-raised');
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.frame==='motion:15');
    await capturePose(page,'wave-lowered');
    await page.evaluate(()=>{window.auditHidden=true;Object.defineProperty(document,'hidden',{configurable:true,get:()=>window.auditHidden});document.dispatchEvent(new Event('visibilitychange'));});
    await page.waitForTimeout(400);
    await page.evaluate(()=>{window.auditHidden=false;document.dispatchEvent(new Event('visibilitychange'));});
    const resumed=await record(page,1400);
    const waveFrames=samples.filter(s=>s.pose==='wave').map(s=>s.frame).filter((f,i,a)=>i===0||f!==a[i-1]);
    return {pass:resumed.every(s=>s.pose==='idle')&&waveFrames.filter(f=>f==='motion:15').length>=2,frames:waveFrames,resumedFrames:[...new Set(resumed.map(s=>s.frame))],samples,resumed};
  });
  await session('same-happy-reaction-retrigger',{},async page=>{
    await page.evaluate(()=>{const e=document.querySelector('#toast');e.textContent='여행을 저장했어요';e.hidden=false;});
    const first=await record(page,1750);
    await page.evaluate(()=>{const e=document.createElement('div');e.className='egg-toast';document.body.append(e);});
    const second=await record(page,900);
    const changed=a=>new Set(a.map(s=>s.transform)).size>1;
    return {pass:changed(first)&&changed(second),firstMoves:changed(first),secondMoves:changed(second),secondPoses:[...new Set(second.map(s=>s.pose))],samples:first,second};
  });
  await session('look-and-turn-gestures',{random:.8},async page=>{
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='look');
    const lookRecording=record(page,1000);
    await page.waitForTimeout(200);await capturePose(page,'look-tilted');
    const look=await lookRecording;
    await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.pose==='turn');
    const turnRecording=record(page,280);
    await page.waitForTimeout(100);await capturePose(page,'turning');
    const turn=await turnRecording;
    const lookMoves=new Set(look.filter(s=>s.pose==='look').map(s=>s.bodyTransform)).size>1;
    const turnMoves=new Set(turn.filter(s=>s.pose==='turn').map(s=>s.bodyTransform)).size>1;
    return {pass:lookMoves&&turnMoves,lookMoves,turnMoves,look,turn};
  });
  await session('reduced-motion-during-greeting',{},async page=>{
    await page.locator('.gm-launch').click();await page.waitForTimeout(150);
    await page.emulateMedia({reducedMotion:'reduce'});
    const samples=await record(page,500);
    return {pass:samples.every(s=>s.pose==='sleep'&&s.animation==='none'&&s.bodyAnimation==='none'&&s.bodyTransform==='none')&&new Set(samples.map(s=>s.frame)).size===1,samples};
  });
  await session('dialog-during-greeting',{},async page=>{
    await page.locator('.gm-launch').click();await page.waitForTimeout(150);
    await page.evaluate(()=>{const d=document.createElement('dialog');d.id='audit-modal';document.body.append(d);d.showModal();});
    await page.waitForTimeout(100);await page.evaluate(()=>document.querySelector('#audit-modal').close());
    const samples=await record(page,1200);
    return {pass:samples.every(s=>s.pose==='idle'),samples};
  });
  report.summary={checks:report.checks.length,passed:report.checks.filter(c=>c.pass).length,findings:report.checks.filter(c=>!c.pass).map(c=>c.name),pageErrors:report.checks.flatMap(c=>c.errors)};
  fs.writeFileSync(path.join(output,'motion-audit.json'),JSON.stringify(report,null,2));
  console.log(JSON.stringify(report.summary));
  if(report.summary.findings.length||report.summary.pageErrors.length)process.exitCode=1;
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(async()=>{await browser?.close();});
