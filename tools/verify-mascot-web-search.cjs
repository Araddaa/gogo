'use strict';
// Explicit opt-in live verification: public searches and read-only mascot/session requests only.
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const {chromium,request}=require('playwright');
const base=process.env.GOGO_BASE_URL||'http://127.0.0.1:8080/gogo';
const output=process.env.GOGO_WEB_VERIFY_OUTPUT||'docs/ai-audit/20261008-web-search-live';
if(process.env.GOGO_WEB_SEARCH_LIVE!=='true')throw new Error('Set GOGO_WEB_SEARCH_LIVE=true to send live public searches.');
fs.mkdirSync(output,{recursive:true});
const report={checkedAt:new Date().toISOString(),base,readOnly:true,api:[],browser:[],failures:[],limitations:[
  'Home catalog API is deliberately blocked during browser checks because its GET runs DB initialization. Chat and session responses are real, without mocks.',
  'Timeout and CAPTCHA branches are tested with isolated browser routing; live provider failure is not induced.',
  'No login credentials, DB writes, or account mutations are used.'
]};
let browser;
async function client(){const c=await request.newContext();const response=await c.get(base+'/api/session');assert.equal(response.status(),200);const {csrfToken}=await response.json();return {c,csrfToken};}
async function ask(client,message,expected,extra={}){
  const start=Date.now();const r=await client.c.post(base+'/api/mascot/chat',{headers:{'X-CSRF-Token':client.csrfToken},data:{message,...extra},timeout:65000});
  const body=await r.json();report.api.push({message,status:r.status(),elapsedMs:Date.now()-start,answer:body});
  assert.equal(r.status(),200,message);if(expected)assert.equal(body.fallbackReason,expected,message);return body;
}
async function check(name,fn){try{const detail=await fn();report.browser.push({name,passed:true,...detail});console.log('PASS '+name);}catch(e){report.failures.push({name,error:e.message});console.log('FAIL '+name+': '+e.message);}}
async function openChat(options={}){
  const context=await browser.newContext(options);const page=await context.newPage();page.setDefaultTimeout(65000);
  const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await context.route('**/api/**',route=>{
    const name=new URL(route.request().url()).pathname;
    return name===new URL(base).pathname+'/api/session'||name===new URL(base).pathname+'/api/mascot/chat'?route.continue():route.abort();
  });
  await context.route(/^https:\/\/(fonts\.googleapis\.com|fonts\.gstatic\.com|cdnjs\.cloudflare\.com)\//,route=>route.abort());
  await page.goto(base+'/',{waitUntil:'domcontentloaded'});
  await page.locator('.gm-launch').click();
  await page.getByRole('button',{name:'감감과 대화',exact:true}).click();
  await page.locator('#gm-chat').waitFor({state:'visible'});return {context,page,errors};
}
async function send(page,message){
  await page.locator('#gm-chat-input').fill(message);
  const response=page.waitForResponse(r=>r.url().endsWith('/api/mascot/chat'));
  await page.getByRole('button',{name:'보내기',exact:true}).click();
  const r=await response;const body=await r.json();await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
  return body;
}
(async()=>{
  try{
    const s=await client();
    try{
      await check('live API search, relevant sources and cache',async()=>{
        const first=await ask(s,'성심당 본점 영업시간 검색해줘','WEB_SEARCH_RESULTS');assert.ok(first.webSearch.sources.length>0&&first.webSearch.sources.length<=3);
        assert.ok(first.webSearch.sources.every(x=>/^https?:\/\//.test(x.url)&&/성심당/.test(x.title+' '+x.excerpt)));
        const second=await ask(s,'출처는?','WEB_SEARCH_RESULTS');assert.equal(second.webSearch.cached,true);assert.equal(second.webSearch.searchedAt,first.webSearch.searchedAt);
        await ask(s,'확실해?','WEB_SEARCH_EVIDENCE');return {sourceCount:first.webSearch.sources.length};
      });
      await check('follow-up question resolves previous business',async()=>{
        const r=await ask(s,'그 가게 주차 괜찮아?','WEB_SEARCH_RESULTS');assert.match(r.webSearch.query,/성심당/);return {query:r.webSearch.query};
      });
      await check('automatic business lookup without explicit search instruction',async()=>{
        const r=await ask(s,'대전 성심당 본점 주소 알려줘','WEB_SEARCH_RESULTS');return {sourceCount:r.webSearch.sources.length};
      });
      await check('nonexistent business stays empty without invented facts',async()=>{
        const r=await ask(s,'대전 감감없는가게zz830741 검색해줘','WEB_SEARCH_EMPTY');assert.equal(r.webSearch.sources.length,0);assert.match(r.webSearch.searchUrl,/search\.naver\.com/);
      });
      await check('sensitive input and declined search stay local',async()=>{
        const r=await ask(s,'private@example.invalid 인터넷 검색해줘','WEB_SEARCH_PRIVATE');assert.equal(r.webSearch,null);
        await ask(s,'성심당 영업시간 알려줘 검색하지마','UNVERIFIED_FACT_GUIDANCE');
      });
      await check('real HTTP CSRF and input validation',async()=>{
        const denied=await s.c.post(base+'/api/mascot/chat',{data:{message:'성심당 검색해줘'}});assert.equal(denied.status(),403);report.api.push({message:'CSRF header omitted',status:denied.status()});
        const invalid=await s.c.post(base+'/api/mascot/chat',{headers:{'X-CSRF-Token':s.csrfToken},data:{message:'가'.repeat(241)}});assert.equal(invalid.status(),400);report.api.push({message:'241 characters',status:invalid.status()});
        const fresh=await client();try{await ask(fresh,'그곳 영업시간 검색해줘','WEB_SEARCH_NEEDS_PLACE');}finally{await fresh.c.dispose();}
      });
      await check('local model and real DB recommendation still work',async()=>{
        const r=await ask(s,'부산 박물관 한 곳 추천해줘',null);assert.equal(r.generationMode,'MODEL');assert.equal(r.recommendations.length,1);assert.ok(r.recommendations[0].placeId>0);return {place:r.recommendations[0].name};
      });
      await check('missing DB menu information continues into real public search',async()=>{
        const r=await ask(s,'부산 초밥 추천해줘','WEB_SEARCH_RESULTS');assert.ok(r.webSearch.sources.length>0);return {sourceCount:r.webSearch.sources.length};
      });
      await check('concurrent actual requests reject duplicate search for the same session',async()=>{
        const start=Date.now();const message='서울 국립중앙박물관 운영시간 검색해줘';
        const replies=await Promise.all([0,1].map(()=>s.c.post(base+'/api/mascot/chat',{headers:{'X-CSRF-Token':s.csrfToken},data:{message},timeout:65000})));
        const values=await Promise.all(replies.map(async r=>({status:r.status(),answer:await r.json()})));
        for(const value of values)report.api.push({message,status:value.status,elapsedMs:Date.now()-start,answer:value.answer});
        assert.ok(values.every(v=>v.status===200));assert.deepEqual(values.map(v=>v.answer.fallbackReason).sort(),['WEB_SEARCH_BUSY','WEB_SEARCH_RESULTS'].sort());
      });
    }finally{await s.c.dispose();}
    browser=await chromium.launch({executablePath:process.env.GOGO_BROWSER_EXECUTABLE_PATH||'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',headless:true});
    for(const [label,viewport] of [['desktop',{width:1440,height:1000}],['mobile',{width:390,height:844}]]){
      await check(label+' real chat rendering, sources and follow-up',async()=>{
        const {context,page,errors}=await openChat({viewport,reducedMotion:'reduce'});
        try{
          const answer=await send(page,'성심당 본점 영업시간 검색해줘');assert.equal(answer.fallbackReason,'WEB_SEARCH_RESULTS');
          const turn=page.locator('.gm-chat-assistant').last();assert.equal(await turn.locator('.gm-chat-web-source').count(),answer.webSearch.sources.length);
          assert.match(await turn.innerText(),/검색 시점/);assert.match(await turn.innerText(),/한국 시간/);
          const links=await turn.locator('.gm-chat-web-source a').evaluateAll(els=>els.map(e=>({href:e.href,target:e.target,rel:e.rel})));
          assert.ok(links.every(e=>/^https?:/.test(e.href)&&e.target==='_blank'&&e.rel.includes('noopener')));
          assert.ok(answer.webSearch.sources.every(e=>!/^새\s*창\s*열림$/.test(e.title)&&!e.excerpt.includes('네이버 메이트')));
          assert.ok(answer.webSearch.sources.some(e=>e.url.includes('map.naver.com')&&e.excerpt.includes('영업시간')));
          assert.equal(await page.locator('#gm-chat-input').inputValue(),'');
          const box=await page.locator('#gm-chat').boundingBox();assert.ok(box.x>=0&&box.y>=0&&box.x+box.width<=viewport.width&&box.y+box.height<=viewport.height);
          assert.equal(await page.locator('.gm-chat-feed').evaluate(e=>e.scrollWidth>e.clientWidth),false);
          await page.locator('#gm-chat').screenshot({path:path.join(output,label+'.png')});
          assert.equal((await send(page,'출처는?')).webSearch.cached,true);assert.deepEqual(errors,[]);return {sourceCount:links.length,viewport};
        }finally{await context.close();}
      });
    }
    await check('real nonexistent-result UI preserves retry draft and search fallback',async()=>{
      const {context,page,errors}=await openChat();try{
        const message='대전 감감없는가게zz830741 검색해줘';assert.equal((await send(page,message)).fallbackReason,'WEB_SEARCH_EMPTY');
        assert.equal(await page.locator('#gm-chat-input').inputValue(),message);assert.equal(await page.locator('.gm-chat-assistant').last().locator('.gm-chat-web-source').count(),0);
        assert.match(await page.locator('.gm-chat-assistant').last().locator('.gm-chat-web-link').getAttribute('href'),/search\.naver\.com/);assert.deepEqual(errors,[]);
      }finally{await context.close();}
    });
    await check('isolated hostile HTML and provider failure UI',async()=>{
      const {context,page,errors}=await openChat();try{
        let failure=false;
        await page.route('**/api/mascot/chat',route=>route.fulfill({json:{reply:failure?'검색이 차단됐어.':'원문 발췌',generationMode:'RULES',fallbackReason:failure?'WEB_SEARCH_BLOCKED':'WEB_SEARCH_RESULTS',webSearch:{provider:'검증용 응답',searchedAt:new Date().toISOString(),cached:false,searchUrl:'https://search.naver.com/search.naver?query=test',sources:failure?[]:[{title:'<img src=x onerror=alert(1)>',excerpt:'<script>window.__injected=true</script>',url:'https://example.org/source'},{title:'unsafe',excerpt:'unsafe',url:'javascript:alert(1)'}]}}}));
        await send(page,'격리 검증 질문');assert.equal(await page.locator('.gm-chat-web-source').count(),1);assert.equal(await page.locator('.gm-chat-feed img,.gm-chat-feed script').count(),0);assert.equal(await page.evaluate(()=>window.__injected),undefined);
        failure=true;await send(page,'차단 검증 질문');assert.equal(await page.locator('#gm-chat-input').inputValue(),'차단 검증 질문');assert.match(await page.locator('.gm-chat-status').innerText(),/차단/);assert.deepEqual(errors,[]);
      }finally{await context.close();}
    });
  }catch(e){report.failures.push({name:'verification setup',error:e.message});}
  finally{await browser?.close();report.passed=report.failures.length===0;fs.writeFileSync(path.join(output,'results.json'),JSON.stringify(report,null,2));console.log(JSON.stringify({passed:report.passed,checks:report.browser.length,apiRequests:report.api.length,failures:report.failures,output}));if(!report.passed)process.exitCode=1;}
})();
