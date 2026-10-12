const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { runInNewContext } = require('node:vm');
const source = readFileSync(require.resolve('../src/main/webapp/assets/js/app.js'), 'utf8');

function harness() {
    const elements = new Map();
    const element = tag => ({ tag, children: [], hidden: false, textContent: '',
        set innerHTML(_) { throw new Error('Model text must not become HTML'); },
        replaceChildren(...children) { this.children = children; },
        append(...children) { this.children.push(...children); }
    });
    const $ = selector => { if (!elements.has(selector)) elements.set(selector, element('div')); return elements.get(selector); };
    const document = { createElement: element, createTextNode: text => ({ textContent: text, children: [] }) };
    const nodeStart = source.indexOf('    function node(');
    const nodeEnd = source.indexOf('\n    }', nodeStart) + 6;
    const renderStart = source.indexOf('    function renderResult(');
    const renderEnd = source.indexOf('    async function saveResult(', renderStart);
    const api = runInNewContext(source.slice(nodeStart, nodeEnd) + '\n' + source.slice(renderStart, renderEnd) + '\n({ renderResult });',
        { $, document, window: {}, placeLocation: () => '부산 해운대구', placeCard: place => element(place.name), updateAccount() {},
          catalog: { provinces: [] }, conditionFields: [], travelCharacters: {}, gameNames: { TAROT: '타로', DART: '다트' } });
    return { render: api.renderResult, $ };
}
const result = () => ({ gameType: 'TAROT', tripCondition: {}, candidates: [{ name: '숲길', score: null, reasons: ['테마에 맞는 여행'] }],
    gameSummary: { cardName: '바보', spread: [{ cardId: 'M00', name: '바보' }], slm: { overallReading: '<img src=x onerror=alert(1)>',
        cardReadings: [{ cardId: 'M00', position: '떠나는 마음', reversed: true, text: '<script>alert(1)</script>' }] } } });

test('tarot result uses literal model text and preserves card position and reversal', () => {
    const h = harness(); h.render(result());
    assert.equal(h.$('#result-tarot-reading').hidden, false);
    assert.equal(h.$('#result-tarot-overall').textContent, '<img src=x onerror=alert(1)>');
    const article = h.$('#result-tarot-cards').children[0];
    assert.equal(article.children[0].textContent, '떠나는 마음 · 바보 역방향');
    assert.equal(article.children[1].textContent, '<script>alert(1)</script>');
});

test('opening an older saved result clears the prior generated reading', () => {
    const h = harness(); h.render(result());
    const old = result(); delete old.gameSummary.slm; h.render(old);
    assert.equal(h.$('#result-tarot-reading').hidden, true);
    assert.equal(h.$('#result-tarot-overall').textContent, '');
    assert.equal(h.$('#result-tarot-cards').children.length, 0);
});
