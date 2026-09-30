const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');

// 경로 종류가 일부 빠진 실제 화면 자료로 지도 전환을 실행한다. 외부 타일 요청은 하지 않는다.
function render(initial = 'both') {
    const active = new Set();
    const buttons = ['road', 'foot', 'both'].map(layer => ({
        dataset: { layer }, pressed: layer === initial, handlers: {},
        setAttribute(name, value) { if (name === 'aria-pressed') this.pressed = value === 'true'; },
        addEventListener(name, callback) { this.handlers[name] = callback; }
    }));
    const point = n => [35 + n * .001, 129];
    const geometry = n => ({ km: 1, min: 10, coords: [point(n), point(n + 1)] });
    const data = { days: [{ number: 1, color: '#ff8164', stops: [], legs: [
        { from: point(0), to: point(1), road: geometry(0) },
        { from: point(1), to: point(2), foot: geometry(1) },
        { from: point(2), to: point(3), overnight: true },
        { from: point(3), to: point(4), road: geometry(3), foot: geometry(3) }
    ] }] };
    const box = { addEventListener() {} };
    const map = { on() {}, fitBounds() {}, removeLayer(group) { active.delete(group); } };
    const L = {
        map: () => map,
        tileLayer: () => ({ addTo() {} }),
        layerGroup: () => ({
            items: [], addTo() { active.add(this); return this; }
        }),
        latLngBounds: () => ({ extend() {} }),
        polyline: (coords, options) => ({
            coords, options,
            bindTooltip(label) { this.label = label; return this; },
            addTo(group) { group.items.push(this); return this; }
        })
    };
    const document = {
        getElementById: id => id === 'rt-leaflet' ? box : { textContent: JSON.stringify(data) },
        querySelector: selector => {
            if (selector.includes('aria-pressed')) return buttons.find(b => b.pressed);
            return { setAttribute() {}, removeAttribute() {}, classList: { add() {} } };
        },
        querySelectorAll: selector => selector === '[data-layer]' ? buttons : []
    };
    vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/assets/js/route-map.js'), 'utf8'), { document, window: { L }, L });
    return {
        visible: () => [...active].flatMap(group => group.items),
        show(layer) { buttons.find(b => b.dataset.layer === layer).handlers.click(); },
        buttons
    };
}

test('walking mode connects legs even when only road geometry is available', () => {
    const map = render('foot');
    const paths = map.visible();
    assert.equal(paths.length, 4, '모든 구간이 실제 도보 또는 직선으로 연결되어야 한다');
    assert.equal(paths.filter(p => p.label.includes('도보 경로를 받지 못해')).length, 2);
    assert.equal(paths.filter(p => p.label.includes('다음 날 아침')).length, 1);
});

test('road and both modes use only the fallback needed for each missing leg', () => {
    const map = render('road');
    assert.equal(map.visible().length, 4);
    assert.equal(map.visible().filter(p => p.label.includes('도로 경로를 받지 못해')).length, 2);
    map.show('both');
    assert.equal(map.visible().length, 5, '양쪽 실제 경로 4개와 둘 다 없는 구간의 직선 1개');
    assert.equal(map.visible().filter(p => p.label.includes('직선')).length, 1, '실제 경로가 있는 구간에는 직선을 겹쳐 그리지 않는다');
    map.show('foot');
    map.show('road');
    assert.equal(map.visible().length, 4, '반복 전환해도 선이 누적되지 않는다');
    assert.deepEqual(map.buttons.map(b => b.pressed), [true, false, false]);
});
