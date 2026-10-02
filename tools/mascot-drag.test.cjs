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
const integration = (name, action) => test(name, {skip:!enabled}, action);
async function run(options, action) {
    const context=await browser.newContext({viewport:{width:1280,height:900}, ...options});
    const page=await context.newPage(), errors=[];
    page.on('pageerror', error=>errors.push(error.message));page.setDefaultTimeout(20000);
    await context.route(/^https:\/\/(fonts\.googleapis\.com|fonts\.gstatic\.com|cdnjs\.cloudflare\.com)\//, route=>route.abort());
    try {
        await page.goto(base+'/#games',{waitUntil:'domcontentloaded'});
        await page.locator('.gm-sprite').waitFor({state:'visible'});
        await action(page,context);assert.deepEqual(errors,[]);
    } finally {await context.close();}
}
async function center(page) {
    const box=await page.locator('.gm-sprite').boundingBox();
    return {x:box.x+box.width/2,y:box.y+box.height/2};
}
async function grab(page) {
    const point=await center(page);await page.mouse.move(point.x,point.y);await page.mouse.down();return point;
}
function closeTo(a,b) {assert.ok(Math.abs(a-b)<1,`${a} must match ${b}`);}
integration('mouse carries the character, keeps the drop position, and does not open a menu on release',async()=>{
    await run({reducedMotion:'reduce'},async page=>{
        const original=await page.locator('#gm-roamer').boundingBox(), point=await grab(page);
        await page.mouse.move(point.x+260,point.y-220,{steps:12});
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-dragging'),'true');
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-moving'),'false');
        await page.mouse.up();
        const moved=await page.locator('#gm-roamer').boundingBox();
        closeTo(moved.x,original.x+260);closeTo(moved.y,original.y-220);
        assert.equal(await page.locator('#gm-controls').isVisible(),false);
        await page.mouse.move(1200,50);await page.waitForTimeout(450);
        assert.deepEqual(await page.locator('#gm-roamer').boundingBox(),moved);
        const next=await center(page);await page.mouse.click(next.x,next.y);
        assert.equal(await page.locator('#gm-controls').isVisible(),true);
    });
});
integration('screen edges clamp dragging and a top-edge drop keeps the settings menu visible',async()=>{
    await run({reducedMotion:'reduce'},async page=>{
        await grab(page);await page.mouse.move(0,0,{steps:10});await page.mouse.up();
        let box=await page.locator('#gm-roamer').boundingBox();assert.ok(box.x>=0&&box.y>=0);
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-bubble-vertical'),'below');
        const point=await center(page);await page.mouse.click(point.x,point.y);
        const menu=await page.locator('.gm-bubble').boundingBox();assert.ok(menu.x>=0&&menu.y>=0&&menu.x+menu.width<=1280&&menu.y+menu.height<=900);
        await page.keyboard.press('Escape');
        await grab(page);await page.mouse.move(1279,899,{steps:10});await page.mouse.up();
        box=await page.locator('#gm-roamer').boundingBox();assert.ok(box.x+box.width<=1280&&box.y+box.height<=900);
        await page.screenshot({path:'output/gamgam-drag.png'});
    });
});
integration('Escape cancels a grab, swallows the release click, and permits another drag',async()=>{
    await run({reducedMotion:'reduce'},async page=>{
        const original=await page.locator('#gm-roamer').boundingBox(),point=await grab(page);
        await page.mouse.move(point.x+180,point.y-140,{steps:6});await page.keyboard.press('Escape');await page.mouse.up();
        assert.deepEqual(await page.locator('#gm-roamer').boundingBox(),original);
        assert.equal(await page.locator('#gm-controls').isVisible(),false);
        const again=await grab(page);await page.mouse.move(again.x+80,again.y-80,{steps:6});await page.mouse.up();
        const moved=await page.locator('#gm-roamer').boundingBox();closeTo(moved.x,original.x+80);closeTo(moved.y,original.y-80);
    });
});
integration('a walking character is grabbable and resumes from the dropped height',async()=>{
    await run({},async page=>{
        await page.addInitScript(()=>{Math.random=()=>.9;});
        await page.reload({waitUntil:'domcontentloaded'});
        await page.waitForFunction(()=>document.querySelector('#gm-roamer')?.dataset.moving==='true');
        const point=await grab(page);await page.mouse.move(640,350,{steps:10});await page.mouse.up();
        const dropped=await page.locator('#gm-roamer').boundingBox();
        await page.mouse.move(1200,60);
        await page.waitForFunction(()=>document.querySelector('#gm-roamer').dataset.moving==='true');
        closeTo((await page.locator('#gm-roamer').boundingBox()).y,dropped.y);
        assert.equal(await page.locator('#gm-controls').isVisible(),false);
    });
});
integration('touch drags without scrolling and touch cancellation restores the starting position',async()=>{
    await run({viewport:{width:390,height:844},hasTouch:true,isMobile:true,reducedMotion:'reduce'},async(page,context)=>{
        const client=await context.newCDPSession(page),point=await center(page);
        const original=await page.locator('#gm-roamer').boundingBox(),scroll=await page.evaluate(()=>scrollY);
        await client.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{...point,id:1}]});
        await client.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:point.x+80,y:point.y-200,id:1}]});
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-dragging'),'true');
        await client.send('Input.dispatchTouchEvent',{type:'touchCancel',touchPoints:[]});
        assert.deepEqual(await page.locator('#gm-roamer').boundingBox(),original);
        await client.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{...point,id:2}]});
        await client.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:point.x+100,y:point.y-250,id:2}]});
        await client.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
        const moved=await page.locator('#gm-roamer').boundingBox();closeTo(moved.x,original.x+100);closeTo(moved.y,original.y-250);
        assert.equal(await page.evaluate(()=>scrollY),scroll);
        assert.equal(await page.locator('#gm-controls').isVisible(),false);
    });
});
integration('dragging after a focused settings menu keeps the resting preference and releases focus',async()=>{
    await run({reducedMotion:'reduce'},async page=>{
        await page.locator('.gm-launch').click();
        await page.getByRole('button',{name:'쉬게 하기',exact:true}).click();
        assert.equal(await page.locator('.gm-body').evaluate(el=>el===document.activeElement),true);
        const point=await grab(page);await page.mouse.move(point.x+130,point.y-120,{steps:8});await page.mouse.up();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'),'sleep');
        assert.equal(await page.locator('.gm-body').evaluate(el=>el===document.activeElement),false);
        assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('gogo.mascot.v1')).paused),true);
        const dropped=await page.locator('#gm-roamer').boundingBox();
        await page.mouse.move(1200,50);await page.waitForTimeout(300);
        assert.deepEqual(await page.locator('#gm-roamer').boundingBox(),dropped);
    });
});
integration('resizing during a grab cancels pointer capture and prevents an accidental menu click',async()=>{
    await run({reducedMotion:'reduce'},async page=>{
        const point=await grab(page);await page.mouse.move(point.x+130,point.y-120,{steps:8});
        await page.setViewportSize({width:390,height:600});await page.mouse.up();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-dragging'),'false');
        const box=await page.locator('#gm-roamer').boundingBox();assert.ok(box.x>=0&&box.y>=0&&box.x+box.width<=390&&box.y+box.height<=600);
        assert.equal(await page.locator('#gm-controls').isVisible(),false);
    });
});
