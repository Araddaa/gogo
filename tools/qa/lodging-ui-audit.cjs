'use strict';
// Requires the disposable QA deployment described in docs/테스트와-미해결-문제.md and NODE_PATH for Playwright.
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const output = path.resolve('output/qa');
fs.mkdirSync(output, {recursive: true});
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:8080/gogo';
(async () => {
  assert.ok(['127.0.0.1','localhost'].includes(new URL(base).hostname));
  const browser = await chromium.launch({channel:'msedge'});
  const context = await browser.newContext({viewport:{width:1440,height:1000}, reducedMotion:'reduce'});
  const page = await context.newPage(); const failures = [], errors = [];
  page.on('pageerror', error => errors.push(error.message));
  try {
    const {csrfToken} = await (await context.request.get(base+'/api/session')).json();
    const result = await context.request.post(base+'/api/recommendations', {headers:{'X-CSRF-Token':csrfToken}, data:{gameType:'DART',gamePayload:{mode:'PROVINCE',provinceCode:'11'},tripCondition:{periodCode:'ONE_NIGHT',travelStyleCode:'BUSY',transportCode:'CAR'}}});
    assert.equal(result.status(),200);
    await page.goto(base+'/route');
    const trigger = page.locator('[data-lodging-night]').first();
    assert.ok(await trigger.count());
    let release;
    await page.route('**/api/lodgings?*', async route => {
      await new Promise(resolve => {release=resolve;});
      await route.fulfill({json:{items:[{contentId:'qa-stale',name:'지연된 근처 숙소',address:'QA address',lat:37.55,lng:126.98}]}});
    });
    const nearbyRequest=page.waitForRequest('**/api/lodgings?*');
    await trigger.click();
    await nearbyRequest;
    await page.locator('[data-lodging-tab="search"]').click();
    assert.equal(await page.locator('#rt-lodging-results li').count(),0);
    release();
    await page.waitForFunction(()=>document.querySelector('#rt-lodging-status').textContent.includes('곳을 찾았어요'));
    const names = await page.locator('#rt-lodging-results').innerText();
    if(names.includes('지연된 근처 숙소')) failures.push({id:'LODGING-UI-01',problem:'Switching to search leaves a nearby request active; its late result populates the search tab.',actual:names});
    await page.screenshot({path:path.join(output,'lodging-stale-tab.png')});
    await page.locator('[data-lodging-close]').click();
    await page.unroute('**/api/lodgings?*');
    await page.route('**/api/lodgings?*', async route => {
      await route.fulfill({json:{items:[{contentId:'qa-card',name:'이전 검색 숙소',address:'QA address',lat:37.55,lng:126.98}]}});
    });
    await trigger.click();
    await page.locator('#rt-lodging-results li').waitFor();
    await page.locator('[data-lodging-tab="search"]').click();
    await page.locator('#rt-lodging-query').fill('서울호텔');
    await page.locator('#rt-lodging-search button').click();
    await page.locator('#rt-lodging-results li').waitFor();
    await page.locator('#rt-lodging-query').fill('x');
    await page.locator('#rt-lodging-search button').click();
    const count = await page.locator('#rt-lodging-results li').count();
    if(count) failures.push({id:'LODGING-UI-02',problem:'An invalid short search displays an error but keeps the previous selectable results.',cards:count});
    assert.deepEqual(errors,[]);
    console.log(JSON.stringify({checks:2,failures},null,2));
  } finally {await context.close();await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
