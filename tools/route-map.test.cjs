const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');

// 경로 종류가 일부 빠진 실제 화면 자료로 지도 전환을 실행한다. 외부 타일 요청은 하지 않는다.
function render(initial = 'both', paused = null) {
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
            items: [], addTo() { active.add(this); return this; }, clearLayers() { this.items.length = 0; }
        }),
        latLngBounds: () => ({ extend() {} }),
        polyline: (coords, options) => ({
            coords, options,
            bindTooltip(label) { this.label = label; return this; },
            addTo(group) { group.items.push(this); return this; }
        })
    };
    const document = {
        hidden: false,
        getElementById: id => id === 'rt-leaflet' ? box : id === 'rt-route-status' && paused ? paused.status : { textContent: JSON.stringify(paused?.initial || data) },
        querySelector: selector => {
            if (selector.includes('aria-pressed')) return buttons.find(b => b.pressed);
            return { setAttribute() {}, removeAttribute() {}, classList: { add() {} } };
        },
        querySelectorAll: selector => selector === '[data-layer]' ? buttons : []
    };
    const timers = [];
    const window = { L, setTimeout: (fn, ms) => timers.push({ fn, ms }) };
    const fetch = async () => ({ ok: true, text: async () => `<script type="application/json" id="rt-map-data">${JSON.stringify(data)}</script>` });
    vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../src/main/webapp/assets/js/route-map.js'), 'utf8'),
        { document, window, L, fetch, location: { href: 'http://localhost/gogo/route' } });
    return {
        timers,
        visible: () => [...active].flatMap(group => group.items),
        show(layer) { buttons.find(b => b.dataset.layer === layer).handlers.click(); },
        buttons
    };
}

test('walking mode never invents straight walking paths for missing geometry', () => {
    const map = render('foot');
    const paths = map.visible();
    assert.equal(paths.length, 2, '확인된 도보 경로 두 구간만 표시한다');
    assert.equal(paths.filter(p => p.label.includes('직선')).length, 0);
    assert.equal(paths.filter(p => p.label.includes('다음 날 아침')).length, 0);
});

test('road and both modes draw only fetched routes, never straight connectors', () => {
    const map = render('road');
    assert.equal(map.visible().length, 2, '확인된 도로 경로 두 구간만 표시한다');
    assert.equal(map.visible().filter(p => p.label.includes('직선')).length, 0);
    map.show('both');
    assert.equal(map.visible().length, 4, '양쪽 실제 경로 4개만 표시하고 경로 없는 구간은 비운다');
    assert.equal(map.visible().filter(p => p.label.includes('직선')).length, 0);
    map.show('foot');
    map.show('road');
    assert.equal(map.visible().length, 2, '반복 전환해도 선이 누적되지 않는다');
    assert.deepEqual(map.buttons.map(b => b.pressed), [true, false, false]);
});

test('a page drawn while routing was paused picks up road routes without reloading', async () => {
    const pausedDays = { days: [{ number: 1, color: '#ff8164', stops: [], legs: [
        { from: [35, 129], to: [35.001, 129] }, { from: [35.001, 129], to: [35.002, 129] }
    ] }] };
    const status = { dataset: { routingRetry: '1' }, textContent: '길찾기 서버 응답이 지연되고 있어요.' };
    const map = render('road', { initial: pausedDays, status });
    assert.equal(map.visible().length, 0, '쉬는 동안에는 지도에 선이 없다');
    assert.equal(map.timers.length, 1);
    assert.equal(map.timers[0].ms, 30000, '30초 뒤 다시 확인한다');
    await map.timers[0].fn();
    assert.equal(map.visible().length, 2, '다시 받은 도로 경로 두 구간을 바로 그린다');
    assert.match(status.textContent, /도로 2구간/);
    assert.equal(status.dataset.routingRetry, undefined, '받은 뒤에는 더 확인하지 않는다');
    assert.equal(map.timers.length, 1);
});

test('a normal page does not poll the server', () => {
    assert.equal(render('road').timers.length, 0);
});
