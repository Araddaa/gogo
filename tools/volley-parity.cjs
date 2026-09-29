'use strict';
// 서버(Java VolleyPhysics)와 브라우저(GogoVolley) 물리가 같은지 확인하는 기록을 만든다.
// 컴퓨터끼리 경기를 시키며 매 프레임 입력과 15프레임마다의 상태를 남기고, Java 테스트(VolleyPhysicsTest)가 같은 입력으로 재생해 비교한다.
//   node tools/volley-parity.cjs          기록 다시 만들기 (src/test/resources/volley-parity.json)
//   node tools/volley-parity.cjs --check  지금 JS 물리로 만든 기록이 저장된 것과 같은지 확인 (volley.test.cjs에서 사용)
const fs = require('node:fs');
const path = require('node:path');
const V = require('../src/main/webapp/assets/js/volley.js');

const FILE = path.join(__dirname, '..', 'src', 'test', 'resources', 'volley-parity.json');
const dt = 1 / 60, FRAMES = 1800, EVERY = 15;
const SCENARIOS = [['hard', 'normal', 11], ['master', 'hard', 23], ['normal', 'master', 37]];

function seeded(seed) { return () => ((seed = (seed * 1664525 + 1013904223) >>> 0) / 4294967296); }
const bits = k => (k.left ? 1 : 0) | (k.right ? 2 : 0) | (k.up ? 4 : 0) | (k.down ? 8 : 0) | (k.power ? 16 : 0);
const unbits = n => ({ left: !!(n & 1), right: !!(n & 2), up: !!(n & 4), down: !!(n & 8), power: !!(n & 16) });
function snapshot(s) {
    const p = s.players.map(q => [q.x, q.y, q.vx, q.vy, q.ground ? 1 : 0, q.dive, q.lying, q.power, q.cool, q.run]);
    return { players: p, ball: [s.ball.x, s.ball.y, s.ball.vx, s.ball.vy, s.ball.spin], score: [...s.score], phase: s.phase };
}

function build() {
    return SCENARIOS.map(([a, b, seed]) => {
        const game = V.newGame(15), random = seeded(seed), memos = [{}, {}], inputs = [], checkpoints = [];
        for (let f = 1; f <= FRAMES; f++) {
            const keys = [V.ai(game, 0, a, memos[0], dt, random), V.ai(game, 1, b, memos[1], dt, random)].map(k => unbits(bits(k)));
            inputs.push([bits(keys[0]), bits(keys[1])]);
            V.step(game, keys, dt);
            if (f % EVERY === 0) checkpoints.push({ frame: f, ...snapshot(game) });
        }
        return { levels: [a, b], seed, inputs, checkpoints };
    });
}

if (require.main === module) {
    const data = { dt, every: EVERY, scenarios: build() };
    if (process.argv.includes('--check')) {
        const saved = JSON.parse(fs.readFileSync(FILE, 'utf8'));
        const same = JSON.stringify(saved) === JSON.stringify(data);
        console.log(same ? 'volley-parity.json is up to date' : 'volley-parity.json is stale: run node tools/volley-parity.cjs');
        process.exit(same ? 0 : 1);
    }
    fs.mkdirSync(path.dirname(FILE), { recursive: true });
    fs.writeFileSync(FILE, JSON.stringify(data));
    const points = data.scenarios.map(s => s.checkpoints.at(-1).score.join(':'));
    console.log('wrote', FILE, 'scores', points.join(' '));
}
module.exports = { build, FILE, unbits };
