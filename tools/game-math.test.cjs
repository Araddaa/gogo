const { test } = require('node:test');
const assert = require('node:assert/strict');
const { wheelTarget, mod, shuffle } = require('../src/main/webapp/assets/js/games.js');
const dartAim = require('../src/main/webapp/assets/js/dart-board.js');
// 다트 여행 지도의 판정·규칙은 서버(Java)에 있으며 src/test/java/com/gogo/service/DartBoardTest.java 에서 검증한다.
// 여기서는 브라우저의 당겨서 조준하기 계산만 본다.

test('pulling the dart back aims the opposite way, farther with a longer pull', () => {
    const straight = dartAim.aim(0, 145, 30, 260);
    assert.equal(straight.angle, 0);
    assert.ok(Math.abs(straight.power - .5) < 1e-9);
    assert.ok(dartAim.aim(80, 150, 30, 260).angle < 0, 'pull right → throw left');
    assert.ok(dartAim.aim(-80, 150, 30, 260).angle > 0, 'pull left → throw right');
    assert.equal(dartAim.aim(0, 20, 30, 260).valid, false, 'a short tap does not throw');
    assert.equal(dartAim.aim(0, -120, 30, 260).valid, false, 'pulling toward the map does not throw');
    assert.equal(dartAim.aim(0, 9999, 30, 260).power, 1);
    assert.equal(Math.abs(dartAim.aim(9999, 40, 30, 260).angle), dartAim.MAX_ANGLE);
});

test('the aim point stays on the map and full power reaches the far north', () => {
    const W = 1000, H = 1613, home = { x: 500, y: H + 185 }, near = 190, far = Math.hypot(W / 2, home.y) * .99;
    const weakest = dartAim.target(home, dartAim.aim(0, 30, 30, 260), near, far, W, H);
    assert.ok(weakest.y < H && weakest.y > H - 20, 'the weakest throw lands just past the throwing line');
    const strongest = dartAim.target(home, dartAim.aim(0, 260, 30, 260), near, far, W, H);
    assert.equal(strongest.y, 4, 'clamped at the top edge');
    for (const [dx, dy] of [[-9999, 9999], [9999, 9999], [300, 40], [-300, 40]]) {
        const t = dartAim.target(home, dartAim.aim(dx, dy, 30, 260), near, far, W, H);
        assert.ok(t.x >= 4 && t.x <= W - 4 && t.y >= 4 && t.y <= H - 4, JSON.stringify(t));
    }
});

test('every wheel size and sector lands under the top pointer after at least four revolutions', () => {
    for (let size = 1; size <= 17; size++) for (let index = 0; index < size; index++) {
        for (const rotation of [-791.51, 0, .25, 180, 359.999, 9763.8]) {
            const end = wheelTarget(rotation, index, size);
            assert.ok(end - rotation >= 1440 - 1e-8);
            assert.ok(end - rotation < 1800 + 1e-8);
            assert.equal(Math.floor(mod(-end) / 360 * size), index);
        }
    }
    assert.throws(() => wheelTarget(0, 0, 0), RangeError);
    assert.throws(() => wheelTarget(0, 17, 17), RangeError);
});

test('shuffling keeps every card exactly once without changing the source deck', () => {
    const cards = ['A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'];
    const original = [...cards];
    for (const random of [() => 0, () => .5, () => .999999, Math.random]) {
        const shuffled = shuffle(cards, random);
        assert.deepEqual([...shuffled].sort(), original);
        assert.equal(new Set(shuffled).size, 8);
        assert.deepEqual(cards, original);
    }
    assert.notDeepEqual(shuffle(cards, () => 0), original);
});
