// Exercise the delivered local report in a real browser, including hostile input text.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const { chromium } = require('playwright');

(async () => {
  if (!process.argv[2]) throw new Error('Usage: node tools/verify-mascot-audit-viewer.cjs <historical-report-directory>');
  const root = path.resolve(process.argv[2]);
  const browser = await chromium.launch({ headless: true, executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' });
  try {
    const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
    const errors = []; page.on('pageerror', error => errors.push(error.message));
    await page.goto(pathToFileURL(path.join(root, 'index.html')).href);
    assert.equal(await page.locator('#rows article').count(), 40);
    assert.match(await page.locator('#count').textContent(), /14,468/);
    await page.locator('#next').click();
    assert.equal(await page.locator('#page').textContent(), '2 / 362');
    await page.locator('#search').fill('unique-00001.1');
    assert.equal(await page.locator('#rows article').count(), 1);
    assert.match(await page.locator('.after').textContent(), /계단 피하기/);
    await page.screenshot({ path: path.join(root, 'viewer-desktop.png'), fullPage: true });
    await page.locator('#search').fill('routing-0002.1');
    assert.match(await page.locator('.after').textContent(), /반려동물 동행: 강아지/);
    await page.locator('#search').fill('script');
    assert.match(await page.locator('#rows').textContent(), /<script>alert\(1\)<\/script>/);
    assert.equal(await page.locator('#rows script, #rows img, #rows iframe').count(), 0);
    await page.setViewportSize({ width: 390, height: 844 });
    await page.locator('#search').fill('open-049.1');
    assert.match(await page.locator('.after').textContent(), /직접 겪은 것처럼 말하지 않을게/);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    await page.screenshot({ path: path.join(root, 'viewer-mobile.png'), fullPage: true });
    assert.deepEqual(errors, []);
    const result = { passed: 7, checks: ['14468 response pairs', '40 rows per page', 'pagination', 'before/after search', 'pet summary overlay', 'HTML rendered as text', 'mobile layout and no script errors'] };
    fs.writeFileSync(path.join(root, 'viewer-validation.json'), JSON.stringify(result, null, 2));
    console.log(JSON.stringify(result));
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
