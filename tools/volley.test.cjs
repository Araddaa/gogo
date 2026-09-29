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

test('assist widens the body a little and keeps a spike press made just before the jump', () => {
    const reach = V.BR + V.PR + 3;
    for (const [assist, hits] of [[0, false], [1, true], [2, true]]) {
        const p = V.newPlayer(-1, assist);
        assert.equal(V.hitPlayer({ x: p.x + reach, y: p.y, vx: 0, vy: 300, spin: 0 }, p, []), hits, `어시스트 ${assist}`);
    }
    const plain = V.newPlayer(-1, 0), helped = V.newPlayer(-1, 1);
    for (const p of [plain, helped]) { V.stepPlayer(p, { ...idle(), power: true }, dt); V.stepPlayer(p, { ...idle(), up: true }, dt); }
    assert.equal(plain.power, 0, '어시스트 없으면 땅에서 누른 파워는 사라진다');
    assert.ok(helped.power > .3, '어시스트면 뛰는 순간 스파이크 준비');
});

test('strong assist nudges toward the receiving spot only while no direction key is held', () => {
    const p = V.newPlayer(-1, 2), start = p.x;
    V.stepPlayer(p, { ...idle(), nudge: start + 50 }, dt);
    const moved = p.x - start;
    assert.ok(moved > 0 && moved < 230 * dt * .8, '달리기보다 느리게 끌려간다: ' + moved);
    const q = V.newPlayer(-1, 2);
    V.stepPlayer(q, { ...idle(), left: true, nudge: q.x + 50 }, dt);
    assert.ok(q.x < 64, '방향키를 누르면 사람 조작이 이긴다');
    const off = V.newPlayer(-1, 1);
    V.stepPlayer(off, { ...idle(), nudge: off.x + 50 }, dt);
    assert.equal(off.x, 64, '약하게는 끌어 주지 않는다');
});

test('strong assist aims a keyless spike away from the opponent', () => {
    for (const oppX of [250, 400]) {
        const game = V.newGame(15, -1, [2, 0]);
        const p = game.players[0], opp = game.players[1];
        opp.x = oppX; p.x = 180; p.y = V.STAND_Y - 100; p.ground = false; p.power = .3; p.keys = idle();
        const ball = { x: 188, y: p.y - 40, vx: 0, vy: 50, spin: 0 };
        const events = [];
        assert.ok(V.hitPlayer(ball, p, events, game));
        assert.ok(events[0].aimed, '방향키 없이 친 스파이크는 조준한다');
        let side = 0; for (let f = 0; f < 200 && !side; f++) side = V.moveBall(ball, dt);
        assert.equal(side, 1, '상대 코트에 떨어진다');
        assert.ok(Math.abs(ball.x - oppX) > 90, `상대(${oppX})에게서 먼 곳에 떨어진다: ${ball.x.toFixed(0)}`);
    }
});

test('spike brake slows a hard ball only when it enters an assisted player\'s court', () => {
    for (const [assist, cap] of [[0, Infinity], [2, 640]]) {
        const game = V.newGame(15, -1, [assist, 0]);
        game.players[0].x = 40; game.players[1].x = 400;
        game.ball = { x: V.NET_X + 12, y: 120, vx: -900, vy: 300, spin: 0, spike: true };
        for (let f = 0; f < 3; f++) V.step(game, [idle(), idle()], dt);
        const speed = Math.hypot(game.ball.vx, game.ball.vy);
        assert.ok(game.ball.x < V.NET_X);
        assert.ok(speed <= cap + 40, `어시스트 ${assist}: ${speed.toFixed(0)}`);
        if (!assist) assert.ok(speed > 900, '어시스트가 없으면 그대로');
    }
});

test('guest prediction follows the host physics exactly but never awards a point', () => {
    const host = V.newGame(15, 1), guest = JSON.parse(JSON.stringify(host));
    // 귤은 서브 아래에서 받아 올리고, 감은 움직이며 뛴다 (50프레임 동안 공이 땅에 닿지 않는다).
    const inputs = f => [{ ...idle(), right: f < 20, up: f === 30 }, { ...idle(), left: f > 36 && f < 44 }];
    let touched = false;
    for (let f = 0; f < 50; f++) { if (V.step(host, inputs(f), dt).some(e => e.type === 'hit')) touched = true; V.predictStep(guest, inputs(f), dt); }
    assert.ok(touched && host.phase === 'play', '받아 올린 공이 아직 날고 있다');
    for (const key of ['x', 'y', 'vx', 'vy']) assert.ok(Math.abs(host.ball[key] - guest.ball[key]) < 1e-9, '공 ' + key);
    for (let i = 0; i < 2; i++) assert.ok(Math.abs(host.players[i].x - guest.players[i].x) < 1e-9, '선수 ' + i);
    guest.players[1].x = 400;
    guest.ball = { x: 300, y: 200, vx: 0, vy: 400, spin: 0 };
    for (let f = 0; f < 60; f++) V.predictStep(guest, [idle(), idle()], dt);
    assert.deepEqual(guest.score, [0, 0], '점수는 방장만 정한다');
    assert.equal(guest.phase, 'play');
    assert.ok(guest.ball.resting && guest.ball.y === V.SAND - V.BR, '떨어진 공은 방장 판정을 기다린다');
});

test('the server physics fixture is up to date with the browser physics', () => {
    // 서버(Java) 물리는 이 기록을 재생해 브라우저와 같은지 확인한다(VolleyPhysicsTest). 물리를 바꿨으면 node tools/volley-parity.cjs로 다시 만든다.
    const fs = require('node:fs');
    const parity = require('./volley-parity.cjs');
    const saved = JSON.parse(fs.readFileSync(parity.FILE, 'utf8'));
    assert.equal(JSON.stringify(saved.scenarios), JSON.stringify(parity.build()), 'volley-parity.json이 지금 물리와 다르다: node tools/volley-parity.cjs');
});

function play(levels, target, seed) {
    const game = V.newGame(target), random = seeded(seed), memos = [{}, {}];
    let frames = 0;
    while (game.phase !== 'over' && frames < 60 * 60 * 20) {
        V.step(game, [V.ai(game, 0, levels[0], memos[0], dt, random), V.ai(game, 1, levels[1], memos[1], dt, random)], dt);
        frames++;
    }
    return game;
}

test('the planning computer plays exactly what it imagined and puts the serve away', () => {
    // 귤(오른쪽) 머리 위로 서브가 떨어진다. 고수는 굴려 본 대로 움직여, 공을 상대 코트에 떨어뜨린다.
    const game = V.newGame(15, 1), memo = {};
    game.players[0].x = 40; // 감은 멀리 물러나 있다
    let touched = false, landedOn = 0;
    for (let f = 0; f < 60 * 4 && game.phase === 'play'; f++) {
        const events = V.step(game, [{ left: false, right: false, up: false, down: false, power: false }, V.ai(game, 1, 'master', memo, dt, seeded(9))], dt);
        if (events.some(e => (e.type === 'hit' || e.type === 'spike') && e.side === 1)) touched = true;
        const point = events.find(e => e.type === 'point');
        if (point) landedOn = point.scorer;
    }
    assert.ok(touched, '서브를 받는다');
    assert.equal(landedOn, 1, '가만히 있는 상대 코트에 떨어뜨려 귤이 득점한다');
});

test('stronger computers beat weaker ones', () => {
    for (const [strong, weak] of [['master', 'easy'], ['hard', 'easy'], ['master', 'normal']]) {
        let wins = 0;
        for (const seed of [1, 2, 3]) {
            const game = play(seed % 2 ? [strong, weak] : [weak, strong], 7, seed);
            assert.equal(game.phase, 'over');
            if (game.winner === (seed % 2 ? 0 : 1)) wins++;
        }
        assert.ok(wins >= 2, `${strong}가 ${weak}를 3판 중 ${wins}판 이김`);
    }
});

test('two computer players finish a full match without getting stuck', () => {
    for (const level of ['easy', 'hard', 'master']) {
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
