const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { runInNewContext } = require('node:vm');
const source = readFileSync(require.resolve('../src/main/webapp/assets/js/tarot.js'), 'utf8');
const helper = source.slice(source.indexOf('    function showPlayArea('), source.indexOf('\n    /** 다음에 누를 곳'));

function scrollsFor(rect, reduced = false) {
    const scrolls = [];
    runInNewContext(helper + '\nshowPlayArea(area);', {
        area: { getBoundingClientRect: () => rect },
        document: { querySelector: () => ({ getBoundingClientRect: () => ({ height: 70 }) }) },
        window: { innerHeight: 800, matchMedia: () => ({ matches: reduced }), scrollBy: value => scrolls.push(value) }
    });
    return scrolls;
}

test('keeps the fan stationary when all cards are already visible', () => {
    assert.equal(scrollsFor({ top: 150, bottom: 486, height: 336 }).length, 0);
});
test('centers a cut-off fan between the header and viewport bottom', () => {
    const [scroll] = scrollsFor({ top: 720, bottom: 1056, height: 336 });
    assert.equal(scroll.top, 455);
    assert.equal(scroll.behavior, 'smooth');
});
test('returns from the fan to cards above the viewport', () => {
    const [scroll] = scrollsFor({ top: -250, bottom: 250, height: 500 });
    assert.equal(scroll.top, -433);
});
test('aligns tall areas at the safe top and respects reduced motion', () => {
    const [scroll] = scrollsFor({ top: 300, bottom: 1200, height: 900 }, true);
    assert.equal(scroll.top, 206);
    assert.equal(scroll.behavior, 'instant');
});
