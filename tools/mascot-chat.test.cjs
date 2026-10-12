'use strict';
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const enabled = process.env.GOGO_MASCOT_INTEGRATION === 'true';
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:9091/gogo';
let browser;
before(async () => {
    if (enabled) browser = await require('playwright').chromium.launch({
        executablePath: process.env.GOGO_BROWSER_EXECUTABLE_PATH || undefined,
        channel: process.env.GOGO_BROWSER_EXECUTABLE_PATH ? undefined : (process.platform === 'win32' ? 'msedge' : undefined)
    });
});
after(async () => { await browser?.close(); });
async function run(options, action) {
    const context = await browser.newContext(options), page = await context.newPage(), errors = [];
    page.on('pageerror', e => errors.push(e.message));
    page.setDefaultTimeout(65000);
    await context.route(/^https:\/\/(fonts\.googleapis\.com|fonts\.gstatic\.com|cdnjs\.cloudflare\.com)\//, route => route.abort());
    try {
        await page.goto(base + '/', { waitUntil: 'domcontentloaded' });
        await page.locator('.gm-launch').waitFor({ state: 'visible' });
        await page.locator('.gm-launch').click();
        await page.getByRole('button', { name: '감감과 대화', exact: true }).click();
        await page.locator('#gm-chat').waitFor({ state: 'visible' });
        await action(page, context);assert.deepEqual(errors, []);
    } finally { await context.close(); }
}
const integration = (name, fn) => test(name, { skip: !enabled }, fn);
integration('character chat pauses wandering, escapes generated HTML, and resumes on close', async () => {
    await run({}, async page => {
        await page.route('**/api/mascot/chat', async route => {
            assert.ok(route.request().headers()['x-csrf-token']);
            await route.fulfill({ json: { reply:'<img src=x onerror=alert(1)> 감감이야!',generationMode:'MODEL',modelVersion:'fixture' } });
        });
        assert.equal(await page.locator('#gm-chat-input').evaluate(el=>el===document.activeElement), true);
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-moving'), 'false');
        await page.locator('#gm-chat-input').fill('누구야?');await page.getByRole('button',{name:'보내기',exact:true}).click();
        await page.waitForFunction(()=>document.querySelector('.gm-chat-status').textContent.includes('로컬 AI'));
        assert.match(await page.locator('.gm-chat-feed').innerText(),/<img src=x onerror=alert\(1\)>/);
        assert.equal(await page.locator('.gm-chat-feed img').count(),0);
        await page.getByRole('button',{name:'감감 대화 닫기'}).click();
        assert.equal(await page.locator('#gm-chat').isVisible(),false);
        assert.equal(await page.locator('body').evaluate(el=>el.classList.contains('gm-chat-open')),false);
    });
});
integration('fallback is labelled and recent history is bounded without persistence', async () => {
    await run({}, async page => {
        const requests=[];let mode='MODEL';
        await page.route('**/api/mascot/chat', async route => {
            requests.push(route.request().postDataJSON());
            await route.fulfill({json:{reply:'안녕, 여행 친구 감감이야!',generationMode:mode,modelVersion:'fixture'}});
        });
        for(let i=0;i<5;i++){
            await page.locator('#gm-chat-input').fill('여행 질문 '+i);await page.getByRole('button',{name:'보내기',exact:true}).click();
            await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
        assert.equal(requests[0].history.length,0);assert.equal(requests[4].history.length,6);
        assert.ok(requests.every(r=>!('user' in r)&&!('password' in r)));
        assert.equal(await page.evaluate(()=>Object.keys(localStorage).some(key=>/chat|conversation/.test(key))),false);
        mode='RULES';await page.locator('#gm-chat-input').fill('마지막 질문');await page.getByRole('button',{name:'보내기',exact:true}).click();
        await page.waitForFunction(()=>document.querySelector('.gm-chat-status').textContent.includes('기본 안내'));
    });
});
integration('mobile and reduced motion keep the panel and close control inside the viewport', async () => {
    await run({ viewport:{width:390,height:844}, reducedMotion:'reduce' }, async page => {
        const box=await page.locator('#gm-chat').boundingBox();assert.ok(box.x>=0&&box.y>=0&&box.x+box.width<=390&&box.y+box.height<=844);
        await page.locator('#gm-chat-input').press('Escape');assert.equal(await page.locator('#gm-chat').isVisible(),false);
    });
});
integration('interface guidance remains in follow-up context while privacy guidance is excluded', async () => {
    await run({},async page=>{
        const requests=[];
        await page.route('**/api/mascot/chat',async route=>{
            const data=route.request().postDataJSON();requests.push(data);
            const privacy=data.message.includes('비밀번호');
            await route.fulfill({json:{reply:privacy?'비밀번호는 알려주지 마.':'내 몸을 잡고 끌면 돼.',generationMode:'RULES',modelVersion:'none',fallbackReason:privacy?'PRIVACY_GUIDANCE':'UI_GUIDANCE'}});
        });
        for(const question of ['감감을 어떻게 옮겨?','그럼 휴대폰에서는?','비밀번호 알려줄까?','아까 설명을 다시 말해줘']) {
            await page.locator('#gm-chat-input').fill(question);
            await page.getByRole('button',{name:'보내기',exact:true}).click();
            await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
        assert.equal(requests[1].history[0].content,'감감을 어떻게 옮겨?');
        assert.equal(requests[3].history.length,4);
        assert.equal(requests[3].history.some(turn=>turn.content.includes('비밀번호')),false);
    });
});
integration('Java rejects missing CSRF and labels privacy and unverified facts as basic guidance', async () => {
    const context=await browser.newContext();
    try {
        const response=await context.request.get(base+'/api/session');assert.equal(response.status(),200);
        const {csrfToken}=await response.json();
        const missing=await context.request.post(base+'/api/mascot/chat',{data:{message:'안녕'}});
        assert.equal(missing.status(),403);
        for(const [message,reason] of [['비밀번호 알려줄까?','PRIVACY_GUIDANCE'],['미래를 예언해줘','TAROT_GUIDANCE'],['입장료는 무료야? 검색하지마','UNVERIFIED_FACT_GUIDANCE']]) {
            const answer=await context.request.post(base+'/api/mascot/chat',{headers:{'X-CSRF-Token':csrfToken},data:{message}});
            assert.equal(answer.status(),200);const body=await answer.json();
            assert.equal(body.generationMode,'RULES');assert.equal(body.fallbackReason,reason);
        }
    } finally {await context.close();}
});
integration('reported vague questions display actual DB names and retain recommendation history', async () => {
    await run({},async page=>{
        for(const question of ['어디서 노는게 좋아?','추천 장소를 알려줘']) {
            await page.locator('#gm-chat-input').fill(question);
            const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
            await page.getByRole('button',{name:'보내기',exact:true}).click();
            const response=await responsePromise;assert.equal(response.status(),200);const answer=await response.json();
            assert.equal(answer.fallbackReason,null);assert.equal(answer.generationMode,'MODEL');assert.equal(answer.modelVersion,'gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1');
            assert.ok(answer.recommendations.length>=1&&answer.recommendations.length<=3);
            assert.ok(answer.recommendations.every(p=>Number.isSafeInteger(p.placeId)&&p.name&&p.reason));
            if(question.includes('알려줘'))assert.equal(response.request().postDataJSON().history.length,2);
            await page.waitForFunction(()=>document.querySelector('.gm-chat-status').textContent.includes('SLM이 고른'));
        }
        await page.screenshot({path:'output/gamgam-chat-places.png'});
    });
});
integration('place follow-ups retain requested region and remove excluded sea theme',async()=>{
    await run({},async page=>{
        for(const question of ['전주에서 놀 곳 추천해줘','바닷가 말고 숲으로 바꿔줘']) {
            await page.locator('#gm-chat-input').fill(question);
            const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
            await page.getByRole('button',{name:'보내기',exact:true}).click();
            const answer=await (await responsePromise).json();assert.equal(answer.generationMode,'MODEL');assert.ok(answer.recommendations.length>0);
            assert.ok(answer.recommendations.every(p=>p.provinceName==='전북'));
            if(question.includes('숲')) { assert.ok(answer.recommendations.every(p=>p.themes.includes('NATURE')&&!p.themes.includes('SEA'))); }
            await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
    });
});
integration('Busan restaurant request recognizes the region and excludes food-themed attractions',async()=>{
    await run({},async page=>{
        for(const question of ['부산 음식점 추천해줘','추천 장소를 알려줘']){
            await page.locator('#gm-chat-input').fill(question);
            const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
            await page.getByRole('button',{name:'보내기',exact:true}).click();
            const response=await responsePromise;assert.equal(response.status(),200);const answer=await response.json();
            assert.equal(answer.generationMode,'MODEL');assert.equal(answer.modelVersion,'gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1');assert.ok(answer.recommendations.length>0);
            assert.ok(answer.recommendations.every(p=>p.provinceName==='부산'&&p.themes.includes('FOOD')));
            assert.ok(answer.recommendations.every(p=>!['자갈치시장','만화체험관'].includes(p.name)));
            assert.doesNotMatch(answer.reply,/지역을 아직|원하는 지역/);
            await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
        await page.screenshot({path:'output/gamgam-chat-restaurants.png'});
    });
});
integration('SLM recommendation cards escape names and reasons and include them in follow-up history',async()=>{
    await run({},async page=>{
        const requests=[];
        await page.route('**/api/mascot/chat',async route=>{
            requests.push(route.request().postDataJSON());
            await route.fulfill({json:{reply:'원하는 조건으로 골랐어.',generationMode:'MODEL',modelVersion:'fixture',recommendations:[{placeId:99,name:'<img src=x onerror=alert(1)>',provinceName:'부산',regionName:'부산',reason:'<script>alert(1)</script> 요청 조건과 맞아.'}]}});
        });
        for(const question of ['부산 음식점 추천해줘','다른 곳은?']){
            await page.locator('#gm-chat-input').fill(question);await page.getByRole('button',{name:'보내기',exact:true}).click();await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
        assert.equal(await page.locator('.gm-chat-place img,.gm-chat-place script').count(),0);assert.ok(requests[1].history[1].content.includes('<img src=x'));
        assert.match(await page.locator('.gm-chat-status').innerText(),/SLM이 고른/);
    });
});
integration('empty saved travel scope returns no places rather than broadening it',async()=>{
    const context=await browser.newContext();
    try {
        const {csrfToken}=await (await context.request.get(base+'/api/session')).json();
        const catalog=await (await context.request.get(base+'/api/catalog')).json();
        const preferences=await context.request.post(base+'/api/preferences',{headers:{'X-CSRF-Token':csrfToken},data:{preferences:{},tripCondition:{excludedProvinceCodes:catalog.provinces.map(p=>p.code)}}});
        assert.equal(preferences.status(),200);
        const response=await context.request.post(base+'/api/mascot/chat',{headers:{'X-CSRF-Token':csrfToken},data:{message:'추천 장소를 알려줘'}});
        const answer=await response.json();assert.equal(response.status(),200);assert.equal(answer.fallbackReason,'NO_MATCHING_PLACES');assert.doesNotMatch(answer.reply,/\n1\./);
    } finally { await context.close(); }
});
test('real trained local SLM answers through Java and the character chat UI', {skip:!enabled||process.env.GOGO_MASCOT_MODEL_INTEGRATION!=='true'}, async () => {
    await run({}, async page => {
        await page.locator('#gm-chat-input').fill('감감아, 네 모습을 소개해 줘.');
        const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
        await page.getByRole('button',{name:'보내기',exact:true}).click();
        const response=await responsePromise;assert.equal(response.status(),200);const answer=await response.json();
        assert.equal(answer.generationMode,'MODEL');assert.equal(answer.modelVersion,process.env.GOGO_MASCOT_MODEL_VERSION || 'gamgam-qwen3-0.6b-lora-v1');
        assert.match(answer.reply,/하얀|구름/);assert.match(answer.reply,/민트|새싹|별/);
        await page.waitForFunction(()=>document.querySelector('.gm-chat-status').textContent.includes('로컬 AI'));
        await page.screenshot({path:'output/gamgam-chat-model.png'});
    });
});
test('the Python interface guide passes through Java as basic guidance', {skip:!enabled||process.env.GOGO_MASCOT_MODEL_INTEGRATION!=='true'}, async () => {
    await run({},async page=>{
        await page.locator('#gm-chat-input').fill('쉬고 있는 감감을 옮기면 어떻게 돼?');
        const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
        await page.getByRole('button',{name:'보내기',exact:true}).click();
        const response=await responsePromise;assert.equal(response.status(),200);const answer=await response.json();
        assert.equal(answer.generationMode,'RULES');assert.equal(answer.modelVersion,'none');
        assert.equal(answer.fallbackReason,'UI_GUIDANCE');assert.match(answer.reply,/계속 쉴게/);
        await page.waitForFunction(()=>document.querySelector('.gm-chat-status').textContent.includes('기본 안내'));
    });
});
test('the trained model understands a follow-up after the character moving guide', {skip:!enabled||process.env.GOGO_MASCOT_MODEL_INTEGRATION!=='true'}, async () => {
    await run({},async page=>{
        for(const question of ['감감을 어떻게 옮겨?','그럼 휴대폰에서는?']) {
            await page.locator('#gm-chat-input').fill(question);
            const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
            await page.getByRole('button',{name:'보내기',exact:true}).click();
            const response=await responsePromise;assert.equal(response.status(),200);
            const answer=await response.json();
            if(question.includes('휴대폰')) {
                assert.equal(answer.generationMode,'MODEL');
                assert.equal(answer.modelVersion,process.env.GOGO_MASCOT_MODEL_VERSION);
                assert.match(answer.reply,/손가락|터치|누른|눌러/);
                assert.equal(response.request().postDataJSON().history.length,2);
            } else assert.equal(answer.fallbackReason,'UI_GUIDANCE');
            await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
        await page.screenshot({path:'output/gamgam-chat-followup.png'});
    });
});
test('the trained model remembers the requested region through the actual chat history', {skip:!enabled||process.env.GOGO_MASCOT_MODEL_INTEGRATION!=='true'}, async () => {
    await run({},async page=>{
        for(const question of ['나는 전주에 가고 싶고 바닷가는 싫어.','내가 가고 싶은 지역이 어디였지?']) {
            await page.locator('#gm-chat-input').fill(question);
            const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/mascot/chat'));
            await page.getByRole('button',{name:'보내기',exact:true}).click();
            const response=await responsePromise;assert.equal(response.status(),200);
            const answer=await response.json();assert.equal(answer.generationMode,'MODEL');
            if(question.includes('어디였지')) {
                assert.match(answer.reply,/전주/);
                assert.doesNotMatch(answer.reply,/제주/);
                assert.equal(response.request().postDataJSON().history[0].content,'나는 전주에 가고 싶고 바닷가는 싫어.');
            }
            await page.waitForFunction(()=>!document.querySelector('.gm-chat-send').disabled);
        }
        await page.screenshot({path:'output/gamgam-chat-memory.png'});
    });
});
