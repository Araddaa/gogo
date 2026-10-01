'use strict';
// GOGO_MASCOT_INTEGRATION=true node --test tools/mascot-ui.test.cjs (서버와 Playwright 필요)
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const enabled = process.env.GOGO_MASCOT_INTEGRATION === 'true';
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:8080/gogo';
let browser;
before(async () => {
    if (enabled) browser = await require('playwright').chromium.launch({
        executablePath: process.env.GOGO_BROWSER_EXECUTABLE_PATH || undefined,
        channel: process.env.GOGO_BROWSER_EXECUTABLE_PATH ? undefined : (process.env.GOGO_BROWSER_CHANNEL || (process.platform === 'win32' ? 'msedge' : undefined))
    });
});
after(async () => { await browser?.close(); });
async function session(options, run) {
    const context = await browser.newContext(options), page = await context.newPage(), errors = [];
    // 외부 폰트·지도 CDN 지연은 캐릭터 검증과 무관하다.
    await context.route(/^https:\/\/(fonts\.googleapis\.com|fonts\.gstatic\.com|cdnjs\.cloudflare\.com)\//, route => route.abort());
    page.on('pageerror', error => errors.push(error.message));
    page.setDefaultTimeout(20000);
    try { await run(page); assert.deepEqual(errors, []); }
    finally { await context.close(); }
}
async function visit(page, route = '/') {
    await page.goto(base + route, { waitUntil: 'domcontentloaded' });
    try { await page.locator('#gm-roamer').waitFor({ state: 'visible' }); }
    catch (error) { throw new Error(`Mascot did not become visible at ${route}`, { cause: error }); }
}
const integration = (name, run) => test(name, { skip: !enabled }, run);

integration('mascot atlas loads on every full page and game hover triggers the matching reaction', async () => {
    await session({}, async page => {
        for (const route of ['/#games', '/tarot', '/dart', '/route', '/volley', '/a-missing-mascot-road']) {
            await visit(page, route);
            assert.equal(await page.locator('#gm-roamer').count(), 1);
            assert.equal(await page.locator('.gm-launch').count(), 1);
            assert.match(await page.locator('.gm-sprite').evaluate(el => getComputedStyle(el).backgroundImage), /gamgam-(motion-|walk-)?atlas\.png/);
        }
        await visit(page, '/#games');
        await page.locator('.tarot-card').hover();
        assert.match(await page.locator('.gm-bubble-message').innerText(), /별 친구/);
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'), 'happy');
        await page.locator('.mbti-card').hover();
        assert.match(await page.locator('.gm-bubble-message').innerText(), /여행 이야기/);
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'), 'curious');
        await page.screenshot({ path: 'output/mascot-reactions.png' });
    });
});

integration('walking changes position, stays within the viewport, and does not intercept clicks', async () => {
    await session({ viewport: { width: 1280, height: 900 } }, async page => {
        await page.addInitScript(() => { Math.random = () => .9; });
        await visit(page);
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.moving === 'true');
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.pose === 'walk');
        const first = await page.locator('#gm-roamer').boundingBox();
        const used = new Set();
        const scales = new Set(), baseline = first.y;
        for (let i = 0; i < 16; i++) {
            used.add(await page.locator('#gm-roamer').getAttribute('data-frame'));
            const snapshot = await page.locator('#gm-roamer').evaluate(el => ({
                y: el.getBoundingClientRect().y,
                scale: el.querySelector('.gm-sprite').style.backgroundSize,
                facing: el.dataset.facing,
                mirror: el.querySelector('.gm-sprite').style.scale
            }));
            assert.ok(Math.abs(snapshot.y - baseline) < .01, 'walking keeps a consistent ground baseline');
            assert.equal(snapshot.mirror, snapshot.facing === 'right' ? '-1 1' : '1 1');
            scales.add(snapshot.scale);
            await page.waitForTimeout(110);
        }
        assert.ok(used.size >= 6, 'walk uses the expanded frame cycle');
        assert.ok([...used].every(frame => frame.startsWith('walk:')), 'uses distinct planted and passing foot artwork');
        assert.equal(scales.size, 1, 'character does not stretch between walking frames');
        const next = await page.locator('#gm-roamer').boundingBox();
        assert.ok(Math.hypot(next.x - first.x, next.y - first.y) > 10, 'mascot walks across the page');
        assert.ok(next.x >= 0 && next.y >= 0 && next.x + next.width <= 1280 && next.y + next.height <= 900);
        assert.equal(await page.locator('.gm-body').evaluate(el => getComputedStyle(el).pointerEvents), 'none');
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.pose === 'settle');
        assert.equal(await page.locator('.gm-sprite').evaluate(el => el.style.scale), '-1 1', 'settling keeps the walking direction');
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.pose === 'idle');
        await page.waitForTimeout(220);
        assert.equal(await page.locator('.gm-transition').count(), 0, 'pose transition leaves no duplicate character');
        await page.emulateMedia({ reducedMotion: 'reduce' });
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.moving === 'false');
        const stopped = await page.locator('#gm-roamer').boundingBox();
        await page.waitForTimeout(400);
        assert.deepEqual(await page.locator('#gm-roamer').boundingBox(), stopped);
        assert.equal(await page.locator('.gm-sprite').evaluate(el => getComputedStyle(el).animationName), 'none');
        const reducedFrame = await page.locator('#gm-roamer').getAttribute('data-frame');
        await page.waitForTimeout(300);
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-frame'), reducedFrame);
    });
});

integration('opening controls and resizing interrupt a walk without leaving sliding frames', async () => {
    await session({ viewport: { width: 1280, height: 900 } }, async page => {
        await page.addInitScript(() => { Math.random = () => .9; });
        await visit(page, '/#games');
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.pose === 'walk');
        await page.locator('.gm-launch').click();
        const stopped = await page.locator('#gm-roamer').boundingBox();
        await page.waitForTimeout(400);
        assert.deepEqual(await page.locator('#gm-roamer').boundingBox(), stopped);
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-moving'), 'false');
        await page.keyboard.press('Escape');
        await page.locator('.gm-launch').blur();
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.pose === 'walk');
        await page.setViewportSize({ width: 1100, height: 820 });
        await page.waitForFunction(() => document.getElementById('gm-roamer').dataset.pose === 'idle');
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-moving'), 'false');
    });
});

integration('pause and hide persist across JSP navigation, and the launcher can bring the mascot back', async () => {
    await session({}, async page => {
        await visit(page);
        await page.locator('.gm-launch').click();
        await page.getByRole('button', { name: '쉬게 하기', exact: true }).click();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'), 'sleep');
        await visit(page, '/tarot');
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'), 'sleep');
        await page.locator('.gm-launch').click();
        await page.getByRole('button', { name: '숨기기', exact: true }).click();
        assert.equal(await page.locator('#gm-roamer').isVisible(), false);
        await page.reload();
        await page.getByRole('button', { name: '숨긴 감감 친구 다시 부르기' }).click();
        assert.equal(await page.locator('#gm-roamer').isVisible(), true);
        await page.getByRole('button', { name: '산책하기', exact: true }).click();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'), 'idle');
    });
});

integration('login dialogs hide mascot controls and restore them after dismissal', async () => {
    await session({}, async page => {
        await visit(page);
        await page.locator('#start-login').click();
        assert.equal(await page.locator('.gm-launch').isVisible(), false);
        assert.equal(await page.locator('#gm-roamer').isVisible(), false);
        await page.keyboard.press('Escape');
        assert.equal(await page.locator('.gm-launch').isVisible(), true);
        assert.equal(await page.locator('#gm-roamer').isVisible(), true);
    });
});

integration('mobile menus fit the screen and reduced motion keeps the mascot still', async () => {
    await session({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, reducedMotion: 'reduce' }, async page => {
        await visit(page, '/#games');
        await page.locator('.gm-launch').click();
        const bounds = await page.locator('.gm-bubble').boundingBox();
        assert.ok(bounds.x >= 0 && bounds.x + bounds.width <= 390 && bounds.y >= 0 && bounds.y + bounds.height <= 844);
        assert.equal(await page.locator('.gm-sprite').evaluate(el => getComputedStyle(el).animationName), 'none');
        await page.screenshot({ path: 'output/mascot-mobile.png' });
        if (await page.locator('#gm-roamer').getAttribute('data-pass-through') === 'true')
            assert.equal(await page.locator('.gm-body').evaluate(el => getComputedStyle(el).pointerEvents), 'none');
        await page.getByRole('button', { name: '숨기기', exact: true }).click();
        await page.locator('.gm-launch').click();
        assert.equal(await page.locator('#gm-roamer').isVisible(), true);
    });
});

integration('blocked browser storage does not prevent mascot controls', async () => {
    await session({}, async page => {
        await page.addInitScript(() => {
            Object.defineProperty(window, 'localStorage', { get() { throw new DOMException('Storage blocked', 'SecurityError'); } });
        });
        await visit(page, '/a-missing-mascot-road');
        await page.locator('.gm-launch').click();
        await page.getByRole('button', { name: '쉬게 하기', exact: true }).click();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-pose'), 'sleep');
        await page.locator('.gm-launch').click();
        await page.getByRole('button', { name: '숨기기', exact: true }).click();
        assert.equal(await page.locator('#gm-roamer').isVisible(), false);
    });
});

integration('idle blink and greeting use their own frame sequences', async () => {
    await session({}, async page => {
        await page.addInitScript(() => { Math.random = () => .2; });
        await visit(page, '/volley');
        await page.evaluate(() => {
            window.seenMascotFrames = [];
            new MutationObserver(() => window.seenMascotFrames.push(document.getElementById('gm-roamer').dataset.frame))
                .observe(document.getElementById('gm-roamer'), { attributes: true, attributeFilter: ['data-frame'] });
        });
        await page.waitForFunction(() => window.seenMascotFrames.includes('motion:10'));
        assert.ok((await page.evaluate(() => window.seenMascotFrames)).includes('motion:9'));
        await page.evaluate(() => { window.seenMascotFrames = []; });
        await page.locator('.gm-launch').click();
        await page.waitForFunction(() => window.seenMascotFrames.includes('motion:15'));
        const frames = await page.evaluate(() => window.seenMascotFrames);
        for (const index of [12, 13, 14, 15]) assert.ok(frames.includes(`motion:${index}`));
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-moving'), 'false');
    });
});

integration('unavailable motion artwork falls back to the original character', async () => {
    await session({}, async page => {
        await page.route('**/gamgam-motion-atlas.png', route => route.abort());
        await visit(page, '/volley');
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-frame'), 'classic:0');
        await page.locator('.gm-launch').click();
        assert.equal(await page.getByRole('button', { name: '쉬게 하기', exact: true }).isVisible(), true);
        await page.getByRole('button', { name: '쉬게 하기', exact: true }).click();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-frame'), 'classic:4');
    });
});

integration('each pose shows only its own silhouette with room around the feet', async () => {
    await session({ reducedMotion: 'reduce' }, async page => {
        await visit(page, '/#games');
        const atlas = await page.evaluate(async () => (await fetch('assets/images/mascot/gamgam-frames.json')).json());
        for (const sheet of Object.values(atlas)) for (const [index, [x, y, w, h]] of sheet.frames.entries()) {
            assert.ok(x >= 4 && y >= 4 && x + w + 4 <= sheet.width && y + h + 4 <= sheet.height);
            sheet.frames.forEach(([otherX, otherY, otherW, otherH], otherIndex) => {
                if (index !== otherIndex) assert.ok(!(x - 4 < otherX + otherW && x + w + 4 > otherX
                    && y - 4 < otherY + otherH && y + h + 4 > otherY), 'crop excludes neighboring character fragments');
            });
        }
        await page.locator('.tarot-card').hover();
        assert.equal(await page.locator('#gm-roamer').getAttribute('data-frame'), 'classic:3');
        const sprite = await page.locator('.gm-sprite').evaluate(el => ({
            width: parseFloat(el.style.width), height: parseFloat(el.style.height),
            left: parseFloat(el.style.left), top: parseFloat(el.style.top),
            position: getComputedStyle(el).position
        }));
        const [, , width, height] = atlas.classic.frames[3], scale = 116 * .88 / height;
        assert.equal(sprite.position, 'absolute');
        assert.ok(Math.abs(sprite.width - (width + 8) * scale) < .01);
        assert.ok(Math.abs(sprite.height - (height + 8) * scale) < .01);
        assert.ok(sprite.top >= 0 && sprite.top + sprite.height <= 116);
        assert.ok(sprite.left >= 0 && sprite.left + sprite.width <= 116);
        await page.screenshot({ path: 'output/mascot-feet-fixed.png' });
    });
});
