'use strict';
// 실행 중인 서버 + Playwright가 필요하다. GOGO_EASTER_INTEGRATION=true node --test tools/easter-ui.test.cjs
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const enabled = process.env.GOGO_EASTER_INTEGRATION === 'true';
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:8080/gogo';
const key = 'gogo.secret-passport.v1';
let browser;
before(async () => {
    if (!enabled) return;
    const { chromium } = require('playwright');
    browser = await chromium.launch({ channel: process.env.GOGO_BROWSER_CHANNEL || (process.platform === 'win32' ? 'msedge' : undefined) });
});
after(async () => { await browser?.close(); });

async function session(options, run) {
    const context = await browser.newContext(options);
    const page = await context.newPage(), errors = [];
    page.setDefaultTimeout(15000);
    page.on('pageerror', error => errors.push(error.message));
    try { await run(page, context); assert.deepEqual(errors, [], 'browser JavaScript errors'); }
    finally { await context.close(); }
}
async function discover(page, id) {
    const trigger = page.locator(`[data-egg="${id}"]:visible`).first();
    await trigger.click({ clickCount: 3 });
    await page.waitForFunction(({ key, id }) => JSON.parse(localStorage.getItem(key) || '[]').includes(id), { key, id });
}
async function collected(page) {
    return page.evaluate(key => JSON.parse(localStorage.getItem(key) || '[]'), key);
}
async function command(page, letters) {
    for (const letter of letters) await page.keyboard.press(letter);
}
const integration = (name, run) => test(name, { skip: !enabled }, run);

integration('all eleven secrets are reachable and complete the notebook across real JSP pages', async () => {
    await session({}, async page => {
        for (const [route, ids] of [
            ['/', ['star', 'night', 'post']], ['/#roulette', ['ticket']], ['/#mbti', ['story']],
            ['/#archive', ['archive']], ['/tarot', ['tarot']], ['/dart', ['dart']],
            ['/route', ['route']], ['/a-secret-that-does-not-exist', ['lost']]
        ]) {
            const response = await page.goto(base + route);
            if (response) assert.equal(response.status(), route.includes('does-not-exist') ? 404 : 200);
            for (const id of ids) await discover(page, id);
        }
        await command(page, ['p', 'i', 'k', 'a']);
        assert.equal((await collected(page)).length, 11);
        await page.locator('.egg-toast-open').click();
        assert.equal(await page.locator('.egg-entry').count(), 11);
        assert.match(await page.locator('.egg-progress').innerText(), /모든 비밀/);
        assert.equal(new URL(await page.locator('.egg-link').getAttribute('href'), base).href, base + '/volley');
        await page.screenshot({ path: 'output/easter-complete.png' });
        await page.keyboard.press('Escape');
        assert.equal(await page.locator('.egg-notebook').isVisible(), false);
        await page.reload();
        await page.locator('[data-egg-notebook]').click();
        assert.equal(await page.locator('.egg-entry').count(), 11);
        await page.locator('.egg-link').click();
        await page.waitForURL('**/volley');
        assert.equal(await page.locator('#vb-canvas').count(), 1);
    });
});

integration('a single logo click still navigates while five clicks reveal the secret without discarding the current page', async () => {
    await session({}, async page => {
        await page.goto(base + '/a-secret-that-does-not-exist');
        await page.locator('.topbar .brand-symbol').click();
        await page.waitForURL(base + '/');
        assert.deepEqual(await collected(page), []);
        await page.locator('.topbar .brand-symbol').click({ clickCount: 5 });
        await page.waitForFunction(key => JSON.parse(localStorage.getItem(key) || '[]').includes('volley'), key);
        assert.equal(page.url(), base + '/');
        await page.locator('.egg-toast-open').click();
        await page.keyboard.press('Escape');
        await page.locator('[data-egg-notebook]').click();
        assert.equal(await page.locator('.egg-entry').count(), 1);
    });
});

integration('form entry, open dialogs, and game keyboard controls do not unlock secrets', async () => {
    await session({}, async page => {
        await page.goto(base + '/');
        await page.locator('#start-login').click();
        await page.locator('#login-id').fill('pikagogo');
        await command(page, ['p', 'i', 'k', 'a', 'g', 'o', 'g', 'o']);
        assert.deepEqual(await collected(page), []);
        await page.keyboard.press('Escape');
        await page.locator('body').click({ position: { x: 5, y: 100 } });
        await command(page, ['g', 'o', 'g', 'o']);
        assert.deepEqual(await collected(page), ['night']);
        await page.goto(base + '/dart');
        await page.locator('#db-map').focus();
        await command(page, ['p', 'i', 'k', 'a']);
        assert.deepEqual(await collected(page), ['night']);
    });
});

integration('separated taps reset, repeated discovery is deduplicated, and tabs share discoveries', async () => {
    await session({}, async (page, context) => {
        await page.goto(base + '/');
        await page.locator('[data-egg="star"]').click();
        await page.waitForTimeout(1500);
        await page.locator('[data-egg="star"]').click({ clickCount: 2 });
        assert.deepEqual(await collected(page), []);
        await discover(page, 'star');
        await discover(page, 'star');
        assert.deepEqual(await collected(page), ['star']);
        const second = await context.newPage();
        await second.goto(base + '/tarot');
        await discover(second, 'tarot');
        await page.waitForFunction(() => document.querySelector('[data-egg-notebook]').getAttribute('aria-label').includes('2개'));
        await page.locator('[data-egg-notebook]').click();
        assert.equal(await page.locator('.egg-entry').count(), 2);
        await second.evaluate(key => localStorage.removeItem(key), key);
        await page.waitForFunction(() => document.querySelector('.egg-progress').textContent.includes('0 / 11'));
    });
});

integration('malformed and unrecognized stored values are ignored', async () => {
    await session({}, async page => {
        await page.goto(base + '/a-secret-that-does-not-exist');
        await page.evaluate(key => localStorage.setItem(key, 'broken json'), key);
        await page.reload();
        assert.equal(await page.locator('[data-egg-notebook]').isVisible(), false);
        await page.evaluate(key => localStorage.setItem(key, JSON.stringify(['star', 'star', '__proto__', 'unknown', null, 2])), key);
        await page.reload();
        await page.locator('[data-egg-notebook]').click();
        assert.equal(await page.locator('.egg-entry').count(), 1);
        assert.match(await page.locator('.egg-progress').innerText(), /1 \/ 11/);
    });
});

integration('blocked localStorage still allows discovery and notebook use during this visit', async () => {
    await session({}, async page => {
        await page.addInitScript(() => {
            Object.defineProperty(window, 'localStorage', { get() { throw new DOMException('Storage blocked', 'SecurityError'); } });
        });
        await page.goto(base + '/a-secret-that-does-not-exist');
        await page.locator('[data-egg="lost"]').click({ clickCount: 3 });
        await page.locator('.egg-toast-open').click();
        assert.match(await page.locator('.egg-progress').innerText(), /1 \/ 11/);
        await page.keyboard.press('Escape');
        await page.locator('[data-egg-notebook]').click();
        assert.equal(await page.locator('.egg-entry').count(), 1);
    });
});

integration('mobile users can find the roulette secret and read the notebook with reduced motion', async () => {
    await session({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, reducedMotion: 'reduce' }, async page => {
        await page.goto(base + '/#roulette');
        await discover(page, 'ticket');
        assert.equal(await page.locator('.egg-sky').isVisible(), false);
        await page.locator('.egg-toast-open').click();
        const bounds = await page.locator('.egg-notebook').boundingBox();
        assert.ok(bounds.x >= 0 && bounds.x + bounds.width <= 390);
        assert.ok(bounds.y >= 0 && bounds.y + bounds.height <= 844);
        await page.screenshot({ path: 'output/easter-mobile.png' });
        await page.locator('.egg-close').click();
        await page.locator('[data-egg-notebook]').click();
        assert.equal(await page.locator('.egg-entry').count(), 1);
    });
});
