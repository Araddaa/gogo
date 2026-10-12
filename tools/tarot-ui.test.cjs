const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { runInNewContext } = require('node:vm');
const source = readFileSync(require.resolve('../src/main/webapp/assets/js/tarot.js'), 'utf8');

// 브라우저 시간·통신을 직접 제어해, 연출이 끝나기 전의 중복 제출과 취소를 검증한다.
const tick = () => new Promise(resolve => setImmediate(resolve));
function harness({ reduced = false, failure = false, initialShuffle = false } = {}) {
    const events = {}, animations = [], mediaEvents = {};
    let requests = 0, focused = null;
    const classes = (...names) => {
        const values = new Set(names);
        return { add: name => values.add(name), remove: name => values.delete(name), contains: name => values.has(name) };
    };
    function button(disabled = false) {
        const result = { disabled, tagName: 'BUTTON', focus: () => { focused = result; } };
        return result;
    }
    function table(fresh, splitDisabled) {
        const buttons = [button(), button(splitDisabled), button()];
        const attributes = new Map();
        const status = { textContent: '섞기 완료' };
        const deck = {
            classList: classes(...(fresh ? ['shuffling'] : [])),
            animate() {},
            querySelectorAll: () => Array.from({ length: 4 }, () => ({
                animate() {
                    let finish, reject;
                    const finished = new Promise((yes, no) => { finish = yes; reject = no; });
                    const animation = { finished, finish, cancel: () => reject(new Error('cancelled')) };
                    animations.push(animation);
                    return animation;
                }
            }))
        };
        return {
            buttons, attributes, status, deck,
            dataset: { stage: 'SHUFFLE', fresh: fresh ? 'shuffle' : '' },
            setAttribute: (name, value) => attributes.set(name, value),
            removeAttribute: name => attributes.delete(name),
            getBoundingClientRect: () => ({ top: 0 }),
            replaceWith: next => { current = next; },
            querySelector(selector) {
                if (selector === '.tr-deck.shuffling') return deck.classList.contains('shuffling') ? deck : null;
                if (selector === '#tr-live') return status;
                if (selector === '.tr-actions button') return buttons[0];
                return null;
            },
            querySelectorAll: selector => selector === 'button:not(:disabled)' ? buttons.filter(b => !b.disabled) : []
        };
    }
    let current = table(initialShuffle, !initialShuffle);
    const original = current, next = table(true, false);
    const main = { querySelectorAll: () => [], addEventListener: (name, handler) => { events[name] = handler; } };
    const form = {
        action: '/tarot/shuffle', classList: classes(),
        closest: () => current, hasAttribute: () => false
    };
    runInNewContext(source, {
        document: {
            querySelector: () => main,
            getElementById: id => id === 'tr-table' ? current : current.status,
            createElement: () => ({ querySelector: () => next }),
            timeline: { currentTime: 0 }
        },
        window: {
            scrollBy() {},
            matchMedia: () => ({
                matches: reduced,
                addEventListener: (name, fn) => { mediaEvents[name] = fn; },
                removeEventListener: name => { delete mediaEvents[name]; }
            })
        },
        URLSearchParams,
        FormData: class { *[Symbol.iterator]() { yield ['_csrf', 'test-token']; } },
        // failure: true(서버가 알린 text/plain 실패) | 'html'(컨테이너 에러 페이지) | 'network'(연결 실패)
        fetch: async () => {
            requests++;
            if (failure === 'network') throw new TypeError('Failed to fetch');
            const html = failure === 'html', type = html ? 'text/html;charset=utf-8' : 'text/plain;charset=UTF-8';
            return {
                ok: !failure, status: html ? 500 : failure ? 409 : 200,
                headers: { get: name => name.toLowerCase() === 'content-type' ? type : null },
                text: async () => html ? '<!doctype html><html><body>ERROR 500 감감 안내소</body></html>' : failure ? '요청 실패' : '<table>'
            };
        }
    });
    return {
        original, next, animations,
        submit: () => events.submit({ target: form, submitter: current.buttons[0], preventDefault() {} }),
        reduce: () => mediaEvents.change({ matches: true }),
        get requests() { return requests; },
        get focused() { return focused; }
    };
}

test('shuffle locks all actions until the last card settles and ignores repeated submits', async () => {
    const h = harness();
    h.submit();
    h.submit();
    assert.equal(h.requests, 1);
    assert.ok(h.original.buttons.every(b => b.disabled));
    await tick();
    assert.ok(h.next.buttons.every(b => b.disabled));
    h.submit();
    assert.equal(h.requests, 1);
    h.animations.slice(0, -1).forEach(a => a.finish());
    await tick();
    assert.equal(h.next.attributes.get('aria-busy'), 'true');
    h.animations.at(-1).finish();
    await tick();
    assert.ok(h.next.buttons.every(b => !b.disabled));
    assert.equal(h.next.attributes.has('aria-busy'), false);
    assert.equal(h.focused, h.next.buttons[0]);
});

test('a failed request restores controls but keeps the initially unavailable split disabled', async () => {
    const h = harness({ failure: true });
    h.submit();
    await tick();
    assert.deepEqual(h.original.buttons.map(b => b.disabled), [false, true, false]);
    assert.equal(h.original.status.textContent, '요청 실패');
    h.submit();
    await tick();
    assert.equal(h.requests, 2, 'failure does not leave the request lock set');
});

test('an HTML error page is never dumped into the status line', async () => {
    const h = harness({ failure: 'html' });
    h.submit();
    await tick();
    assert.equal(h.original.status.textContent, '잠시 문제가 생겼어요. 잠시 후 다시 시도해 주세요.');
    assert.deepEqual(h.original.buttons.map(b => b.disabled), [false, true, false]);
});

test('a network failure shows a readable message instead of the browser error', async () => {
    const h = harness({ failure: 'network' });
    h.submit();
    await tick();
    assert.equal(h.original.status.textContent, '서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.');
    h.submit();
    await tick();
    assert.equal(h.requests, 2, 'failure does not leave the request lock set');
});

test('reduced motion skips animation while still applying the server result', async () => {
    const h = harness({ reduced: true });
    h.submit();
    await tick();
    assert.equal(h.animations.length, 0);
    assert.ok(h.next.buttons.every(b => !b.disabled));
    assert.equal(h.next.deck.classList.contains('shuffling'), false);
    assert.equal(h.next.status.textContent, '섞기 완료');
});

test('enabling reduced motion during a shuffle cancels motion and unlocks the table', async () => {
    const h = harness();
    h.submit();
    await tick();
    h.reduce();
    await tick();
    assert.ok(h.next.buttons.every(b => !b.disabled));
    assert.equal(h.next.deck.classList.contains('is-shuffling'), false);
    assert.equal(h.next.status.textContent, '섞기 완료');
});

test('a freshly loaded shuffled deck blocks submission until its animation finishes', async () => {
    const h = harness({ initialShuffle: true });
    h.submit();
    assert.equal(h.requests, 0);
    h.animations.forEach(a => a.finish());
    await tick();
    assert.ok(h.original.buttons.every(b => !b.disabled));
    h.submit();
    await tick();
    assert.equal(h.requests, 1);
    h.animations.forEach(a => a.finish());
    await tick();
});
