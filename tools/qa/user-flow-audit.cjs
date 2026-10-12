'use strict';
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const output = path.resolve('output/qa');
fs.mkdirSync(output, {recursive: true});
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:8080/gogo';
(async()=>{
  assert.ok(['127.0.0.1','localhost'].includes(new URL(base).hostname));
  const browser=await chromium.launch({channel:'msedge'});
  try { for(const width of [1440,390]) {
    const context=await browser.newContext({viewport:{width,height:1000},reducedMotion:'reduce'});
    const page=await context.newPage();const errors=[];page.on('pageerror',e=>errors.push(e.message));page.setDefaultTimeout(20000);
    const loginId='flow_'+randomUUID().replaceAll('-','').slice(0,24),password='QA-'+randomUUID();let registered=false;
    try {
      await page.goto(base+'/');
      await page.locator('#start-guest').click();
      for(const theme of ['NATURE','SEA','CULTURE']) await page.locator(`input[name="preference"][value="${theme}"]`).locator('..').click();
      await page.locator('#preferences-next').click();
      await page.locator('input[name="provinceCode"][value="11"]').locator('..').click();
      await page.locator('input[name="periodCode"][value="DAY_TRIP"]').locator('..').click();
      await page.locator('input[name="transportCode"][value="CAR"]').locator('..').click();
      await page.locator('#conditions-next').click();
      await page.locator('.roulette-card').click();
      await page.waitForFunction(()=>!document.querySelector('#spin-wheel').disabled);
      await page.locator('#spin-wheel').click();
      await page.waitForFunction(()=>document.querySelector('#spin-wheel').textContent.includes('STOP'));
      await page.locator('#spin-wheel').click();
      await page.locator('#game-reveal-go').click();
      try {await page.locator('#screen-result').waitFor({state:'visible'});}
      catch(error) {console.log(JSON.stringify({width,feedback:await page.locator('#roulette-feedback').innerText(),errors}));await page.screenshot({path:path.join(output,`user-flow-failure-${width}.png`)});throw error;}
      assert.ok((await page.locator('#result-places').innerText()).includes('서울 QA'));
      await page.screenshot({path:path.join(output,`user-result-${width}.png`),fullPage:false});
      if(width===1440) {
        await page.locator('#save-result').click();
        await page.locator('#auth-toggle').click();
        await page.locator('#login-id').fill(loginId);await page.locator('#password').fill(password);await page.locator('#nickname').fill('QA 사용자');
        const saved=page.waitForResponse(r=>r.url().endsWith('/api/saved-recommendations')&&r.request().method()==='POST');
        await page.locator('#login-submit').click();assert.equal((await saved).status(),200);registered=true;
        await page.locator('#save-result').click();
        await page.waitForFunction(()=>document.querySelector('#archive-count').textContent==='1');
        await page.locator('#profile-button').click();await page.locator('#account-mypage').click();
        await page.locator('#screen-mypage').waitFor({state:'visible'});
        await page.goto(base+'/#result');await page.locator('#result-route').click();
        await page.locator('#rt-map-data').waitFor({state:'attached'});
        await page.screenshot({path:path.join(output,'user-saved-route.png')});
      }
      assert.deepEqual(errors,[]);
      console.log(JSON.stringify({width,passed:true,flow:width===1440?'guest preferences → conditions → roulette → result → signup → save → archive → mypage → saved route':'mobile guest preferences → conditions → roulette → result',pageErrors:errors}));
    } finally {
      if(registered) {
        const {csrfToken}=await(await context.request.get(base+'/api/session')).json();
        const cleanup=await context.request.post(base+'/api/auth/deactivate-account',{headers:{'X-CSRF-Token':csrfToken},data:{currentPassword:password,confirmation:'탈퇴'}});assert.equal(cleanup.status(),200);
      }
      await context.close();
    }
  }} finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
