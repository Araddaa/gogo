const { test } = require('node:test');
const assert = require('node:assert/strict');
const { wheelTarget, mod, shuffle } = require('../src/main/webapp/assets/js/games.js');
// 다트 여행 지도의 판정·규칙은 서버(Java)에 있으며 src/test/java/com/gogo/service/DartBoardTest.java 에서 검증한다.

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
