'use strict';
// 감귤 배구(assets/js/volley.js) 물리·판정·컴퓨터 상대 테스트: node --test tools/volley.test.cjs
const test = require('node:test');
const assert = require('node:assert/strict');
const V = require('../src/main/webapp/assets/js/volley.js');

const idle = () => ({ left: false, right: false, up: false, down: false, power: false });
const dt = 1 / 60;
function seeded(seed) { return () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 4294967296); }

test('a ball landing on one side scores for the other side and the scorer serves', () => {
    const game = V.newGame(15);
    game.players[0].x = 30; // 공을 받지 않도록 비켜 선다
    game.ball = { x: 120, y: 200, vx: 0, vy: 300, spin: 0, spike: false };
    let events = [];
    for (let i = 0; i < 60 && game.phase === 'play'; i++) events = events.concat(V.step(game, [idle(), idle()], dt));
    assert.deepEqual(game.score, [0, 1]);
    assert.ok(events.some(e => e.type === 'point' && e.scorer === 1));
    for (let i = 0; i < 120; i++) V.step(game, [idle(), idle()], dt);
    assert.equal(game.phase, 'play');
    assert.equal(game.ball.x, 368, '득점한 귤 쪽에서 서브');
});

test('a normal touch lifts the ball; the side of the body decides its direction', () => {
    const p = V.newPlayer(-1);
    const left = { x: p.x - 10, y: p.y - 38, vx: 0, vy: 400, spin: 0 };
    assert.ok(V.hitPlayer(left, p, []));
    assert.ok(left.vy < -400 && left.vx < 0, '몸 왼쪽에 맞으면 왼쪽 위로');
    const q = V.newPlayer(-1);
    const right = { x: q.x + 10, y: q.y - 38, vx: 0, vy: 400, spin: 0 };
    V.hitPlayer(right, q, []);
    assert.ok(right.vy < -400 && right.vx > 0, '몸 오른쪽에 맞으면 오른쪽 위로');
});

test('a spike in the air drives the ball hard toward the opponent', () => {
    for (const side of [-1, 1]) {
        const p = V.newPlayer(side);
        p.ground = false; p.y = V.STAND_Y - 90;
        V.stepPlayer(p, { ...idle(), power: true, down: true }, dt);
        assert.ok(p.power > 0, '공중에서 파워 = 스파이크 준비');
        const ball = { x: p.x, y: p.y - 40, vx: 0, vy: 100, spin: 0 };
        const events = [];
        V.hitPlayer(ball, p, events);
        assert.equal(Math.sign(ball.vx), -side);
        assert.ok(Math.abs(ball.vx) >= 800 && ball.vy > 0 && ball.spike);
        assert.equal(events[0].type, 'spike');
    }
});

test('power on the ground with a direction is a dive, and players never cross the net', () => {
    const p = V.newPlayer(-1);
    V.stepPlayer(p, { ...idle(), right: true, power: true }, dt);
    assert.ok(p.dive > 0 && p.diveDir === 1);
    for (let i = 0; i < 600; i++) V.stepPlayer(p, { ...idle(), right: true }, dt);
    assert.ok(p.x <= V.NET_X - V.NET_HALF - V.PR);
    const q = V.newPlayer(1);
    for (let i = 0; i < 600; i++) V.stepPlayer(q, { ...idle(), left: true }, dt);
    assert.ok(q.x >= V.NET_X + V.NET_HALF + V.PR);
});

test('the net stops a low ball and the top of the net deflects it', () => {
    const low = { x: V.NET_X - 40, y: V.SAND - 40, vx: 500, vy: 0, spin: 0 };
    for (let i = 0; i < 20; i++) V.moveBall(low, dt, []);
    assert.ok(low.x < V.NET_X, '그물을 뚫지 못한다');
    const top = { x: V.NET_X - 6, y: V.NET_TOP - 40, vx: 0, vy: 400, spin: 0 };
    const events = [];
    for (let i = 0; i < 12; i++) V.moveBall(top, dt, events);
    assert.ok(events.some(e => e.type === 'net'));
});

test('prediction matches where the ball really comes down', () => {
    const ball = { x: 100, y: 120, vx: 260, vy: -300, spin: 0 };
    const line = 200, guess = V.predict(ball, line);
    const b = { ...ball };
    let t = 0;
    while (!(b.vy > 0 && b.y >= line) && t < 3) { V.moveBall(b, dt); t += dt; }
    assert.ok(Math.abs(guess.x - b.x) < 1e-6);
    assert.ok(guess.x > V.NET_X, '그물을 넘어 오른쪽에 떨어진다');
});

test('two computer players finish a full match without getting stuck', () => {
    for (const level of ['easy', 'hard']) {
        const game = V.newGame(7), random = seeded(level.length), memos = [{}, {}];
        let frames = 0, rallies = 0;
        while (game.phase !== 'over' && frames < 60 * 60 * 20) {
            const events = V.step(game, [V.ai(game, 0, level, memos[0], dt, random), V.ai(game, 1, level, memos[1], dt, random)], dt);
            rallies += events.filter(e => e.type === 'hit' || e.type === 'spike').length;
            frames++;
            assert.ok(Number.isFinite(game.ball.x) && Number.isFinite(game.ball.y));
        }
        assert.equal(game.phase, 'over', level + ' 경기가 끝난다');
        assert.equal(Math.max(...game.score), 7);
        assert.ok(rallies > 14, level + ' 컴퓨터가 공을 받아 넘긴다: ' + rallies);
    }
});
