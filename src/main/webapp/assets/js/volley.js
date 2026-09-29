'use strict';
// 감귤 배구: 1997년 프리웨어 "피카츄 배구"의 규칙과 손맛을 따라 새로 만든 숨은 게임.
// 물리·판정·컴퓨터 상대(GogoVolley)는 화면과 떨어진 순수 함수라 Node 테스트(tools/volley.test.cjs)에서도 돈다.
// 좌표는 원작과 같은 432×304 경기장, 시간 단위는 초.
const GogoVolley = (() => {
    const W = 432, H = 304, SAND = 260, NET_X = 216, NET_HALF = 4, NET_TOP = 176;
    const BR = 17, PR = 26, STAND_Y = SAND - 30;
    const SPEED = 230, JUMP = 640, GRAVITY_P = 1750, GRAVITY_B = 1000, MAX_V = 1100;
    const POINT_PAUSE = 1.4;
    // 스파이크 방향 조합: fwd 앞(상대 쪽)으로, back 뒤쪽 키(짧게), down 내려찍기, up 띄우기.
    const SPIKES_BASIC = [{ spike: false }, { spike: true, fwd: true, down: true }, { spike: true, fwd: true }];
    const SPIKES_ALL = [...SPIKES_BASIC, { spike: true, down: true }, { spike: true, back: true, down: true }, { spike: true, back: true }, { spike: true, fwd: true, up: true }];
    /**
     * easy: 예전 방식(떨어질 곳 예측 + 확률로 스파이크·다이빙).
     * normal·hard·master: 수 읽기. reaction은 공 궤적이 바뀐 뒤 다시 생각하기까지 걸리는 시간, blur는 수를 고를 때 섞는 판단 오차(점수),
     * aim은 서는 자리 오차(px), spikes는 머릿속에서 따져 보는 스파이크 종류, dive는 다이빙까지 고려하는지.
     */
    const LEVELS = {
        easy: { reaction: .22, noise: 22, spike: .25, dive: .15 },
        normal: { planner: true, reaction: .17, blur: 140, aim: 9, spikes: SPIKES_BASIC, dive: false, jumps: 4 },
        hard: { planner: true, reaction: .09, blur: 45, aim: 3, spikes: SPIKES_ALL, dive: true, jumps: 5 },
        master: { planner: true, reaction: .04, blur: 0, aim: 0, spikes: SPIKES_ALL, dive: true, jumps: 7 },
    };
    const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
    const idle = () => ({ left: false, right: false, up: false, down: false, power: false });

    /**
     * 사람 선수 어시스트 (혼자 하기에서 사람에게만). 0 끄기, 1 약하게, 2 강하게.
     * reach: 몸에 맞는 판정 반경 추가(px), window: 스파이크 입력 유지 시간(초), buffer: 점프 직전에 누른 파워를 기억하는 시간,
     * lift: 받아 올린 공을 상대 쪽으로 더 보내는 속도, nudge: 방향키를 안 누를 때 받기 좋은 자리로 끌어 주는 속도 비율,
     * aim: 방향 없이 스파이크하면 빈 곳을 골라 치는지, brake: 상대 공이 내 코트로 넘어올 때 속도 상한(px/초, 0이면 없음).
     */
    const ASSISTS = [
        { reach: 0, window: .28, buffer: 0, lift: 0, nudge: 0, aim: false, brake: 0 },
        { reach: 7, window: .4, buffer: .18, lift: 60, nudge: 0, aim: false, brake: 900 },
        { reach: 12, window: .5, buffer: .25, lift: 100, nudge: .65, aim: true, brake: 640 },
    ];

    /** side: -1 왼쪽(감), +1 오른쪽(귤). assist는 ASSISTS의 번호. */
    function newPlayer(side, assist = 0) {
        return { side, x: side < 0 ? 64 : 368, y: STAND_Y, vx: 0, vy: 0, ground: true, dive: 0, diveDir: 0, lying: 0, power: 0, cool: 0, run: 0, buffer: 0, assist, keys: idle() };
    }
    function serveBall(side) { return { x: side < 0 ? 64 : 368, y: 40, vx: 0, vy: 0, spin: 0, spike: false }; }
    /** assists: [왼쪽, 오른쪽] 선수의 어시스트 단계. 점수가 날 때마다 선수를 새로 세워도 유지된다. */
    function newGame(target = 15, serve = -1, assists = [0, 0]) {
        return { players: [newPlayer(-1, assists[0]), newPlayer(1, assists[1])], ball: serveBall(serve), score: [0, 0], target, phase: 'play', timer: 0, winner: -1, lastScorer: -1, assists: [...assists] };
    }
    function bounds(p) { return p.side < 0 ? [PR, NET_X - NET_HALF - PR] : [NET_X + NET_HALF + PR, W - PR]; }

    /** 선수 한 명. input.power는 "이번 프레임에 눌렀다"는 뜻이다. 공중에서 누르면 스파이크 준비, 땅에서 방향키와 누르면 다이빙. */
    function stepPlayer(p, input, dt) {
        const help = ASSISTS[p.assist] || ASSISTS[0];
        p.keys = input; p.cool = Math.max(0, p.cool - dt); p.power = Math.max(0, p.power - dt); p.buffer = Math.max(0, (p.buffer || 0) - dt);
        const [minX, maxX] = bounds(p);
        if (p.lying > 0) { p.lying -= dt; p.vx = 0; return; }
        if (p.dive > 0) {
            p.dive -= dt; p.vx = p.diveDir * 420; p.x = clamp(p.x + p.vx * dt, minX, maxX);
            if (p.dive <= 0) p.lying = .35;
            return;
        }
        const dir = (input.right ? 1 : 0) - (input.left ? 1 : 0);
        p.vx = dir * SPEED;
        if (input.power) {
            if (!p.ground) p.power = help.window;
            else if (dir !== 0) { p.dive = .3; p.diveDir = dir; p.vx = dir * 420; return; }
            else p.buffer = help.buffer; // 어시스트: 점프 직전에 누른 파워를 잠깐 기억했다가 뛰면 스파이크 준비
        }
        if (p.ground && input.up) { p.vy = -JUMP; p.ground = false; if (p.buffer > 0) { p.power = help.window; p.buffer = 0; } }
        // 어시스트(강하게): 방향키를 안 누르면 받기 좋은 자리(input.nudge)로 천천히 끌어 준다. 누르면 바로 사람 조작이 이긴다.
        if (dir === 0 && p.ground && help.nudge && Number.isFinite(input.nudge) && Math.abs(input.nudge - p.x) > 3) p.vx = Math.sign(input.nudge - p.x) * Math.min(SPEED * help.nudge, Math.abs(input.nudge - p.x) / dt);
        p.x = clamp(p.x + p.vx * dt, minX, maxX);
        if (!p.ground) {
            p.vy += GRAVITY_P * dt; p.y += p.vy * dt;
            if (p.y >= STAND_Y) { p.y = STAND_Y; p.vy = 0; p.ground = true; }
        }
        p.run = dir !== 0 && p.ground ? p.run + dt * 14 : 0;
    }

    /** 그물·벽·천장. 공이 모래에 닿으면 떨어진 쪽(-1/+1)을 돌려준다. */
    function moveBall(b, dt, events) {
        b.vy += GRAVITY_B * dt;
        const speed = Math.sqrt(b.vx * b.vx + b.vy * b.vy); // hypot 대신 sqrt: 서버(Java)와 결과가 비트 단위로 같도록
        if (speed > MAX_V) { b.vx *= MAX_V / speed; b.vy *= MAX_V / speed; }
        b.x += b.vx * dt; b.y += b.vy * dt; b.spin += b.vx * dt / BR;
        if (b.x < BR) { b.x = BR; b.vx = Math.abs(b.vx) * .9; events?.push({ type: 'wall', x: b.x, y: b.y }); }
        if (b.x > W - BR) { b.x = W - BR; b.vx = -Math.abs(b.vx) * .9; events?.push({ type: 'wall', x: b.x, y: b.y }); }
        if (b.y < BR) { b.y = BR; b.vy = Math.abs(b.vy) * .7; }
        hitNet(b, events);
        if (b.y + BR >= SAND) { b.y = SAND - BR; return b.x < NET_X ? -1 : 1; }
        return 0;
    }
    function hitNet(b, events) {
        const cx = clamp(b.x, NET_X - NET_HALF, NET_X + NET_HALF), cy = clamp(b.y, NET_TOP, SAND);
        const dx = b.x - cx, dy = b.y - cy, d = Math.sqrt(dx * dx + dy * dy);
        if (d >= BR) return;
        if (b.y < NET_TOP && d > 0) { // 그물 꼭대기에 걸쳐 튕긴다
            const nx = dx / d, ny = dy / d, dot = b.vx * nx + b.vy * ny;
            if (dot < 0) { b.vx -= 1.8 * dot * nx; b.vy -= 1.8 * dot * ny; }
            b.x = cx + nx * BR; b.y = cy + ny * BR;
        } else { // 옆면
            const s = b.x < NET_X ? -1 : 1;
            b.x = NET_X + s * (NET_HALF + BR);
            if (Math.sign(b.vx) !== s) b.vx = -b.vx * .7;
        }
        events?.push({ type: 'net', x: b.x, y: b.y });
    }

    /** 스파이크 방향키 조합 → 공 속도. */
    function spikeVelocity(side, keys) {
        const toward = -side;
        return { vx: toward * (keys.back ? 440 : keys.fwd ? 900 : 820), vy: keys.down ? 560 : keys.up ? -520 : 140 };
    }
    const AIM_CHOICES = [{ fwd: true, down: true }, { fwd: true }, { down: true }, { back: true, down: true }, { back: true }, { fwd: true, up: true }, {}];

    /** 어시스트(강하게): 방향 없이 스파이크하면, 컴퓨터가 쓰는 평가로 상대가 못 닿을 방향을 고른다. */
    function aimSpike(b, p, s) {
        const index = s.players.indexOf(p);
        let best = {}, bestScore = -Infinity;
        for (const keys of AIM_CHOICES) {
            const v = spikeVelocity(p.side, keys), ball = { ...b, vx: v.vx, vy: v.vy };
            let side = 0, t = 0;
            for (let f = 1; f < 200 && !side; f++) { side = moveBall(ball, 1 / 60); t = f / 60; }
            const score = evaluate({ contact: true, landSide: side, landX: ball.x, landT: t, speed: Math.hypot(v.vx, v.vy) }, s, index);
            if (score > bestScore) { bestScore = score; best = keys; }
        }
        return best;
    }

    /** 선수 몸(원)에 공이 닿으면: 스파이크 준비 중이면 강타, 아니면 받아 올린다. s(경기 상태)가 있으면 어시스트 스파이크 조준을 쓴다. */
    function hitPlayer(b, p, events, s) {
        if (p.cool > 0) return false;
        const help = ASSISTS[p.assist] || ASSISTS[0];
        const py = p.y + (p.dive > 0 || p.lying > 0 ? 14 : 0);
        const dx = b.x - p.x, dy = b.y - py, d = Math.sqrt(dx * dx + dy * dy);
        if (d >= BR + PR + help.reach) return false;
        p.cool = .15;
        const toward = -p.side;
        const keys = { fwd: p.side < 0 ? p.keys.right : p.keys.left, back: p.side < 0 ? p.keys.left : p.keys.right, down: p.keys.down, up: p.keys.up };
        if (p.power > 0 && !p.ground) {
            const aimed = help.aim && s && !keys.fwd && !keys.back && !keys.down && !keys.up;
            const v = spikeVelocity(p.side, aimed ? aimSpike(b, p, s) : keys);
            b.vx = v.vx; b.vy = v.vy;
            b.spike = true; p.power = 0;
            events?.push({ type: 'spike', x: b.x, y: b.y, side: p.side, aimed });
        } else {
            b.vx = clamp(dx * 11 + p.vx * .25 + toward * help.lift, -480, 480);
            b.vy = -Math.max(440, Math.abs(b.vy) * .45 + 270);
            b.spike = false;
            events?.push({ type: 'hit', x: b.x, y: b.y, side: p.side });
        }
        const n = d || 1;
        b.x = p.x + (d ? dx / n : 0) * (BR + PR); b.y = py + (d ? dy / n : -1) * (BR + PR);
        return true;
    }

    /**
     * 온라인 참가자 화면용 예측 한 프레임. 규칙은 step과 같지만 득점·사건은 만들지 않는다(점수는 방장만 정한다).
     * 공이 모래에 닿으면 그 자리에 세워 두고 방장의 판정(다음 상태)을 기다린다.
     */
    function predictStep(s, inputs, dt) {
        if (s.phase !== 'play') return;
        s.players.forEach((p, i) => stepPlayer(p, inputs[i] || idle(), dt));
        const b = s.ball;
        if (b.resting) return;
        const landed = moveBall(b, dt);
        s.players.forEach(p => hitPlayer(b, p, undefined, s));
        if (landed) { b.vx = 0; b.vy = 0; b.resting = true; }
    }

    /** 한 프레임. inputs[0]은 왼쪽, inputs[1]은 오른쪽 선수 입력. events에 소리·연출용 사건을 쌓는다. */
    function step(s, inputs, dt, events = []) {
        if (s.phase === 'over') return events;
        if (s.phase === 'point') {
            s.timer -= dt;
            s.players.forEach((p, i) => stepPlayer(p, idle(), dt));
            if (s.timer <= 0) {
                const serve = s.lastScorer === 0 ? -1 : 1;
                s.players = [newPlayer(-1, s.assists?.[0] ?? 0), newPlayer(1, s.assists?.[1] ?? 0)]; s.ball = serveBall(serve); s.phase = 'play';
            }
            return events;
        }
        s.players.forEach((p, i) => stepPlayer(p, inputs[i] || idle(), dt));
        const wasLeft = s.ball.x < NET_X;
        const landed = moveBall(s.ball, dt, events);
        // 어시스트 스파이크 브레이크: 공이 그물을 넘어 어시스트 선수 쪽으로 들어오는 순간, 너무 빠르면 속도를 줄인다.
        if (wasLeft !== s.ball.x < NET_X) {
            const receiver = s.players.find(p => (p.side < 0) === (s.ball.x < NET_X)), cap = (ASSISTS[receiver?.assist] || ASSISTS[0]).brake;
            const speed = Math.sqrt(s.ball.vx * s.ball.vx + s.ball.vy * s.ball.vy);
            if (cap && speed > cap) { s.ball.vx *= cap / speed; s.ball.vy *= cap / speed; }
        }
        s.players.forEach(p => hitPlayer(s.ball, p, events, s));
        if (landed) {
            const scorer = landed < 0 ? 1 : 0;
            s.score[scorer]++; s.lastScorer = scorer; s.phase = 'point'; s.timer = POINT_PAUSE;
            events.push({ type: 'point', scorer, x: s.ball.x, spike: s.ball.spike });
            if (s.score[scorer] >= s.target) { s.phase = 'over'; s.winner = scorer; events.push({ type: 'over', winner: scorer }); }
        }
        return events;
    }

    /** 공이 y = line 높이까지 내려올 때의 위치와 걸리는 시간 (그물·벽 반영, 선수는 무시). */
    function predict(ball, line = STAND_Y - PR - BR + 8, horizon = 3) {
        const b = { ...ball }, dt = 1 / 60;
        for (let t = 0; t < horizon; t += dt) {
            const landed = moveBall(b, dt);
            if ((b.vy > 0 && b.y >= line) || landed) return { x: b.x, t };
        }
        return { x: b.x, t: horizon };
    }

    /** 컴퓨터 선수. memo는 선수마다 따로 두는 기억. 난이도에 따라 예전 방식(easy) 또는 수 읽기(나머지)를 쓴다. */
    function ai(s, index, level = 'normal', memo = {}, dt = 1 / 60, random = Math.random) {
        const cfg = LEVELS[level] || LEVELS.normal;
        return cfg.planner ? plannerAi(s, index, cfg, memo, dt, random) : simpleAi(s, index, cfg, memo, dt, random);
    }

    // ---------- 수 읽기 컴퓨터 ----------
    // 물리가 결정적이라, 같은 규칙으로 "이 자리에 서서 / 이때 뛰어 / 이렇게 치면" 공이 어디 떨어질지 미리 굴려 볼 수 있다.
    // 후보 수를 모두 굴려 보고, 상대가 떨어질 곳까지 제때 못 가는 수(=득점)를 고른다.
    const FRAME = 1 / 60, SPIKE_TRIGGER = 64;

    /** 계획(plan)을 따르는 한 프레임 입력. 실제 경기와 머릿속 굴려 보기가 같은 함수를 써서 둘이 어긋나지 않는다. */
    function planInput(p, b, plan, t, run) {
        const input = idle(), fwd = p.side < 0 ? 'right' : 'left', back = p.side < 0 ? 'left' : 'right';
        const spikeKeys = () => { if (plan.fwd) input[fwd] = true; if (plan.back) input[back] = true; input.down = !!plan.down; input.up = !!plan.up; };
        if (run.spiking) { if (!p.ground) spikeKeys(); return input; }
        const gap = plan.x - p.x;
        if (Math.abs(gap) > 3) { input.left = gap < 0; input.right = gap > 0; }
        if (plan.jump != null && p.ground && !run.jumped && t >= plan.jump) { input.up = true; run.jumped = true; }
        if (plan.dive && p.ground && !run.dived && t >= plan.diveAt) { input.power = true; input.left = plan.dive < 0; input.right = plan.dive > 0; run.dived = true; }
        if (plan.spike && !p.ground && p.power <= 0 && Math.hypot(b.x - p.x, b.y - p.y) < SPIKE_TRIGGER) {
            input.power = true; input.left = input.right = false; spikeKeys(); run.spiking = true;
        }
        return input;
    }

    /** 계획대로 움직였을 때: 공에 닿는지, 닿았다면 공이 어느 쪽 어디에 몇 초 뒤 떨어지는지. */
    function rollout(s, index, plan) {
        const p = { ...s.players[index], keys: { ...s.players[index].keys } }, b = { ...s.ball }, run = { jumped: !p.ground, spiking: false, dived: false };
        for (let f = 0; f < 150; f++) {
            stepPlayer(p, planInput(p, b, plan, f * FRAME, run), FRAME);
            const landed = moveBall(b, FRAME);
            if (hitPlayer(b, p)) {
                const speed = Math.hypot(b.vx, b.vy), spike = b.spike;
                for (let g = 1; g < 200; g++) {
                    const side = moveBall(b, FRAME);
                    if (side) return { contact: true, t: f * FRAME, landSide: side, landX: b.x, landT: g * FRAME, speed, spike };
                }
                return { contact: true, t: f * FRAME, landSide: 0, landX: b.x, landT: 3.3, speed, spike };
            }
            if (landed) return { contact: false, t: f * FRAME, landSide: landed };
        }
        return { contact: false, t: 2.5, landSide: 0 };
    }

    /** 상대가 떨어질 곳까지 가는 데 걸리는 시간(다이빙 포함 대략)보다 공이 먼저 떨어지면 좋은 수. */
    function evaluate(result, s, index) {
        const me = s.players[index], opponent = s.players[1 - index];
        if (!result.contact) return result.landSide === me.side ? -1000 + result.t * 60 : -600;
        if (result.landSide !== -me.side) return -350 + result.landT * 40; // 우리 코트에 다시 떨어지거나 그물에 걸림
        const reach = Math.max(0, Math.abs(result.landX - opponent.x) - (PR + BR) * .8);
        const airborne = opponent.ground ? 0 : Math.max(0, (STAND_Y - opponent.y) / 400);
        const opponentTime = airborne + (reach < 130 ? reach / 380 : .34 + (reach - 130) / SPEED);
        let score = (opponentTime - result.landT) * 320 + result.speed * .04;
        if (opponentTime > result.landT) score += 260;
        return score;
    }

    /** 이번 공에 따져 볼 수들: 서서 받기(자리 7곳), 뛰어서 치기(점프 시각 × 자리 × 스파이크 종류), 다이빙. */
    function candidates(s, index, cfg) {
        const p = s.players[index], b = s.ball, [minX, maxX] = bounds(p), side = p.side, plans = [];
        const at = x => clamp(x, minX, maxX);
        const contact = predict(b);
        const mine = side < 0 ? contact.x < NET_X : contact.x > NET_X;
        if (!mine) return plans;
        for (const o of [-8, 0, 6, 12, 18, 24, 32]) plans.push({ x: at(contact.x + side * o) });
        const reachHigh = predict(b, STAND_Y - 118);
        // 점프 꼭대기(약 0.37초 뒤, 117px 위)에서 공을 만나도록, 공이 그 높이로 내려오기 전의 여러 시각에 뛰어 본다.
        const jumps = p.ground ? Array.from({ length: cfg.jumps }, (_, i) => Math.max(0, reachHigh.t - .22) * i / Math.max(1, cfg.jumps - 1)) : [null];
        for (const jump of jumps) for (const o of [-4, 8, 20]) for (const kind of cfg.spikes) plans.push({ x: at(reachHigh.x + side * o), jump, ...kind });
        if (cfg.dive && p.ground && Math.abs(contact.x - p.x) > 30) for (const diveAt of [0, .06, .12, .2]) plans.push({ x: at(contact.x), dive: Math.sign(contact.x - p.x), diveAt });
        return plans;
    }

    /** 상대 코트에 공이 있을 때 서 있을 자리: 상대가 그물 가까이 있으면 스파이크에 대비해 뒤로. */
    function guardX(s, index) {
        const p = s.players[index], opponent = s.players[1 - index], [minX, maxX] = bounds(p);
        const threat = Math.abs(opponent.x - NET_X) < 90 ? 150 : 115;
        return clamp(NET_X + p.side * threat, minX, maxX);
    }

    function plannerAi(s, index, cfg, memo, dt, random) {
        const p = s.players[index], b = s.ball;
        if (s.phase !== 'play') { memo.plan = null; return idle(); }
        memo.clock = (memo.clock ?? 0) + dt;
        // 공 궤적이 바뀌면(누가 쳤거나 튕김) 반응 시간 뒤에 다시 생각한다. 그 사이엔 하던 대로 움직인다.
        const expectVy = (memo.vy ?? b.vy) + GRAVITY_B * dt;
        const changed = memo.vx === undefined || Math.abs(b.vx - memo.vx) > 1 || Math.abs(b.vy - expectVy) > 8;
        memo.vx = b.vx; memo.vy = b.vy;
        if (changed) memo.thinkAt = Math.min(memo.thinkAt ?? Infinity, memo.clock + cfg.reaction);
        const busy = memo.run?.spiking && !p.ground; // 스파이크를 휘두르는 중에는 계획을 바꾸지 않는다
        if (!busy && (memo.clock >= (memo.thinkAt ?? 0) || !memo.plan && memo.clock >= (memo.idleAt ?? 0))) {
            memo.thinkAt = memo.clock + .3; memo.idleAt = memo.clock + .15;
            let best = null, bestScore = -Infinity;
            for (const plan of candidates(s, index, cfg)) {
                const score = evaluate(rollout(s, index, plan), s, index) + (random() - .5) * 2 * cfg.blur;
                if (score > bestScore) { bestScore = score; best = plan; }
            }
            if (best && cfg.aim) best = { ...best, x: best.x + (random() - .5) * 2 * cfg.aim };
            memo.plan = best; memo.start = memo.clock; memo.run = { jumped: !p.ground, spiking: false, dived: false };
        }
        if (!memo.plan) {
            const input = idle(), gap = guardX(s, index) - p.x;
            if (Math.abs(gap) > 6 && p.ground) { input.left = gap < 0; input.right = gap > 0; }
            return input;
        }
        return planInput(p, b, memo.plan, memo.clock - memo.start, memo.run);
    }

    /** 예전 방식(쉬움): 떨어질 곳을 예측해 공 바깥쪽에 서고, 정해 둔 확률로 스파이크·다이빙. */
    function simpleAi(s, index, cfg, memo, dt, random) {
        const input = idle(), p = s.players[index], b = s.ball;
        if (s.phase !== 'play') return input;
        memo.wait = (memo.wait ?? 0) - dt;
        if (memo.wait <= 0) {
            memo.wait = cfg.reaction;
            const pred = predict(b);
            const mine = p.side < 0 ? pred.x < NET_X : pred.x > NET_X;
            const noise = (random() - .5) * 2 * cfg.noise;
            // 공 바깥쪽(그물 반대편)에 서야 받은 공이 그물 쪽으로 날아간다.
            memo.target = mine ? pred.x + p.side * (11 + Math.abs(noise) * .4) + noise * .5 : (p.side < 0 ? 72 : 360);
            memo.mine = mine; memo.pred = pred;
            if (memo.ballId !== s.score.join() + (b.vx > 0)) { memo.ballId = s.score.join() + (b.vx > 0); memo.spike = random() < cfg.spike; memo.dive = random() < cfg.dive; memo.down = random() < .65; }
        }
        const gap = memo.target - p.x;
        if (Math.abs(gap) > 5) { input.left = gap < 0; input.right = gap > 0; }
        const near = Math.hypot(b.x - p.x, b.y - p.y);
        // 그물 가까이 높이 뜬 공이면 뛰어올라 스파이크
        if (memo.mine && memo.spike && p.ground && Math.abs(b.x - NET_X) < 110 && Math.abs(b.x - p.x) < 40 && b.vy > -150 && b.y < STAND_Y - 70 && b.y > STAND_Y - 190) input.up = true;
        if (!p.ground && memo.spike && near < 62 && p.power <= 0) { input.power = true; input.down = memo.down; input[p.side < 0 ? 'right' : 'left'] = true; }
        // 못 닿겠으면 몸을 던진다
        if (memo.mine && memo.dive && p.ground && memo.pred && memo.pred.t < .3 && Math.abs(memo.pred.x - p.x) > 44 && Math.abs(memo.pred.x - p.x) < 150) {
            input.power = true; input.left = memo.pred.x < p.x; input.right = memo.pred.x > p.x;
        }
        return input;
    }

    /** 어시스트(강하게)가 끌어 줄 자리: 공이 내 코트로 오면 공 바깥쪽(받으면 그물 쪽으로 가는 자리). 올 공이 없으면 null. */
    function assistSpot(s, index) {
        const p = s.players[index], pred = predict(s.ball);
        const mine = p.side < 0 ? pred.x < NET_X : pred.x > NET_X;
        if (!mine) return null;
        const [minX, maxX] = bounds(p);
        return clamp(pred.x + p.side * 12, minX, maxX);
    }

    return { W, H, SAND, NET_X, NET_HALF, NET_TOP, BR, PR, STAND_Y, LEVELS, ASSISTS, newGame, newPlayer, serveBall, step, predictStep, stepPlayer, moveBall, hitPlayer, spikeVelocity, predict, assistSpot, ai };
})();
if (typeof module !== 'undefined' && module.exports) module.exports = GogoVolley;

if (typeof window !== 'undefined') window.addEventListener('DOMContentLoaded', () => {
    const V = GogoVolley;
    const $ = s => document.querySelector(s);
    const canvas = $('#vb-canvas'), ctx = canvas.getContext('2d');
    const SCALE = 2;
    canvas.width = V.W * SCALE; canvas.height = V.H * SCALE;
    const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
    let game = null, mode = '1p', level = 'normal', target = 15, paused = true, sound = false;
    // 사람 선수 어시스트 (혼자 하기에서만): 0 끄기, 1 약하게, 2 강하게. 이 기기에 기억한다.
    let assist = 1;
    try { const saved = Number(localStorage.getItem('gogo-volley-assist')); if ([0, 1, 2].includes(saved) && localStorage.getItem('gogo-volley-assist') !== null) assist = saved; } catch { /* 기본값 사용 */ }
    let memo = {}, effects = [], trail = [], shake = 0, clouds = [[40, 38, 1], [190, 62, .7], [330, 30, 1.2]], time = 0;
    const held = new Set(), pressed = new Set();
    let audio = null;
    let socket = null, onlineRole = '', roomCode = '', opponent = '';
    let localReady = false, peerReady = false;
    // 온라인 대전(서버 호스팅): 경기는 서버(VolleyMatch)가 돌리고 초당 30번 상태를 보낸다. 두 사람 모두 입력이 바뀌면 바로 보낸다.
    // 화면은 같은 물리로 60fps 예측하고, 상태가 오면 왕복 지연의 절반만큼 앞으로 굴려 맞춘 뒤 남은 차이를 부드럽게 줄인다.
    const SERVER_SEND_EVERY = 2, INPUT_REFRESH = .1, SNAP_DISTANCE = 80;
    let lastTick = -1, rtt = .1, pingClock = 0, lastInputKey = '', inputAge = 0;
    const mySide = () => onlineRole === 'guest' ? 1 : 0; // 방장 = 감(왼쪽), 참가자 = 귤(오른쪽)
    // 서버 메시지 형식 버전(VolleyEndpoint.PROTOCOL). 예전 서버가 켜져 있으면 방은 만들어져도 경기가 시작되지 않으므로 미리 알린다.
    const PROTOCOL = 2, OUTDATED = '서버가 예전 버전으로 실행 중이에요. 서버를 껐다가 다시 켠 뒤 이 페이지를 새로고침해 주세요.';
    let serverOutdated = false, stateWatchdog = 0;
    const offsets = [[0, 0], [0, 0], [0, 0]]; // 화면에만 더하는 보정: 감, 귤, 공
    // 주소에 ?vbdebug가 있을 때만: 화면에 그린 공 위치를 밖에서 읽어 끊김을 잴 수 있게 한다(자동 검증용).
    const debugView = new URLSearchParams(location.search).has('vbdebug') ? (window.__vbDebug = {}) : null;

    // ---------- 소리 (Web Audio로 짧게 만든다) ----------
    function beep(freq, length = .06, type = 'square', volume = .05, slide = 0) {
        if (!sound) return;
        try {
            audio ||= new (window.AudioContext || window.webkitAudioContext)();
            const osc = audio.createOscillator(), gain = audio.createGain(), now = audio.currentTime;
            osc.type = type; osc.frequency.setValueAtTime(freq, now);
            if (slide) osc.frequency.exponentialRampToValueAtTime(Math.max(40, freq + slide), now + length);
            gain.gain.setValueAtTime(volume, now); gain.gain.exponentialRampToValueAtTime(.0001, now + length);
            osc.connect(gain); gain.connect(audio.destination); osc.start(now); osc.stop(now + length);
        } catch { /* 소리는 없어도 된다 */ }
    }
    function play(events) {
        for (const e of events) {
            if (e.type === 'hit') beep(520, .05);
            if (e.type === 'spike') { beep(900, .09, 'sawtooth', .06, -600); addEffect('ring', e.x, e.y); shake = calm ? 0 : 5; }
            if (e.type === 'net' || e.type === 'wall') beep(260, .03, 'triangle', .04);
            if (e.type === 'point') { beep(660, .1, 'square', .05); setTimeout(() => beep(880, .14, 'square', .05), 110); addEffect('dust', e.x, V.SAND); if (e.spike) shake = calm ? 0 : 7; }
            if (e.type === 'over') [523, 659, 784, 1046].forEach((f, i) => setTimeout(() => beep(f, .16, 'square', .05), 180 * i + 300));
        }
    }
    function addEffect(kind, x, y) { effects.push({ kind, x, y, t: 0 }); }

    // ---------- 온라인 방과 경기 동기화 ----------
    function onlineStatus(message) { $('#vb-online-status').textContent = message; }
    function sendOnline(type, values = {}) {
        if (!socket || socket.readyState !== WebSocket.OPEN) return false;
        socket.send(JSON.stringify({ type, ...values })); return true;
    }
    function sendName() {
        const name = $('#vb-name').value.trim();
        if (name && /^[\p{L}\p{N}][\p{L}\p{N} _-]{0,11}$/u.test(name)) sendOnline('hello', { name });
        else if (name) onlineStatus('별명은 글자·숫자로 시작하는 12자 이내로 적어 주세요.');
    }
    function onlineLobby() {
        $('#vb-online-lobby').hidden = false; $('#vb-online-wait').hidden = true;
        $('#vb-network-status').hidden = true;
    }
    function onlineWaiting() {
        $('#vb-online-lobby').hidden = true; $('#vb-online-wait').hidden = false;
        $('#vb-room-code').textContent = roomCode;
        $('#vb-menu').hidden = false; $('#vb-over').hidden = true; $('#vb-pause').hidden = true;
        $('#vb-network-status').hidden = true;
    }
    function leaveOnline(message = '온라인 대전에서 나왔어요.') {
        if (onlineRole) sendOnline('leave');
        onlineRole = ''; roomCode = ''; opponent = ''; game = null; paused = true;
        localReady = false; peerReady = false;
        held.clear(); pressed.clear();
        $('#vb-menu').hidden = false; $('#vb-over').hidden = true; $('#vb-pause').hidden = true;
        onlineLobby(); onlineStatus(message);
        if (mode === 'online') sendOnline('list');
    }
    function renderRooms(rooms) {
        const list = $('#vb-rooms'); list.replaceChildren();
        if (!Array.isArray(rooms) || !rooms.length) { const item = document.createElement('li'); item.textContent = '지금은 열린 방이 없어요.'; list.append(item); return; }
        for (const room of rooms) {
            if (!/^[A-HJ-NP-Z2-9]{4}$/.test(room.code || '')) continue;
            const item = document.createElement('li'), label = document.createElement('span'), button = document.createElement('button');
            label.textContent = `${room.host || '여행자'} · ${room.target}점 · ${room.code}`;
            button.type = 'button'; button.textContent = '참가';
            button.addEventListener('click', () => joinRoom(room.code));
            item.append(label, button); list.append(item);
        }
    }
    function validSnapshot(snapshot) {
        return snapshot && Array.isArray(snapshot.players) && snapshot.players.length === 2
            && snapshot.players.every(p => p && ['x', 'y', 'vx', 'vy', 'dive', 'diveDir', 'lying', 'power', 'cool', 'run'].every(key => Number.isFinite(p[key])) && typeof p.ground === 'boolean' && p.keys && typeof p.keys === 'object')
            && snapshot.ball && ['x', 'y', 'vx', 'vy', 'spin'].every(key => Number.isFinite(snapshot.ball[key]))
            && Array.isArray(snapshot.score) && snapshot.score.length === 2
            && snapshot.score.every(n => Number.isInteger(n) && n >= 0 && n <= 15)
            && [7, 15].includes(snapshot.target) && ['play', 'point', 'over'].includes(snapshot.phase);
    }
    function handleOnline(message) {
        switch (message.type) {
            case 'rooms':
                serverOutdated = message.protocol !== PROTOCOL;
                if (serverOutdated) onlineStatus(OUTDATED);
                renderRooms(message.rooms); break;
            case 'created':
                onlineRole = 'host'; roomCode = message.code; target = message.target;
                canvas.setAttribute('aria-label', '온라인 감귤 배구 경기장. 왼쪽 감을 방향키 또는 WASD와 Space로 조작해요.');
                onlineStatus('방이 열렸어요. 친구를 기다리는 중이에요.'); onlineWaiting(); break;
            case 'joined':
                onlineRole = 'guest'; roomCode = message.code; target = message.target;
                beginOnlineMatch(message.opponent);
                break;
            case 'peer-joined':
                if (onlineRole !== 'host') break;
                onlineStatus(`${message.opponent || '상대'}님이 참가했어요.`);
                beginOnlineMatch(message.opponent);
                break;
            case 'peer-left':
                if (onlineRole === 'host') {
                    game = null; paused = true; localReady = false; peerReady = false; onlineWaiting();
                    onlineStatus(message.reason || '상대가 나갔어요. 다른 참가자를 기다려요.');
                } else if (onlineRole === 'guest') leaveOnline(message.reason || '방장이 나갔어요.');
                break;
            case 'state':
                if (!onlineRole || !validSnapshot(message.game)) break;
                if (Number.isInteger(message.tick)) { if (message.tick <= lastTick && message.tick > lastTick - 1000) break; lastTick = message.tick; }
                const wasOver = game?.phase === 'over';
                applySnapshot(message.game, !!message.paused);
                if (debugView) debugView.states = (debugView.states || 0) + 1;
                $('#vb-network-status').textContent = `${mySide() === 0 ? '감' : '귤'} · ${opponent}님과 대전 중 · ${roomCode} · 지연 ${Math.round(rtt * 1000)}ms`;
                if (Array.isArray(message.events)) play(message.events.filter(e => e && ['hit', 'spike', 'net', 'wall', 'point', 'over'].includes(e.type) && (!('x' in e) || Number.isFinite(e.x)) && (!('y' in e) || Number.isFinite(e.y))));
                if (game.phase === 'over') { if (!wasOver) showOver(); }
                else {
                    $('#vb-pause').hidden = !paused;
                    if (!paused) { localReady = false; peerReady = false; $('#vb-over').hidden = true; }
                }
                break;
            case 'ready': // 상대가 다시 하기를 골랐다. 둘 다 고르면 서버가 새 경기를 시작한다
                if (game?.phase !== 'over') break;
                peerReady = true;
                $('#vb-over-note').textContent = localReady ? '곧 다음 경기가 시작돼요.' : '상대가 다시 하기를 선택했어요.';
                break;
            case 'pong':
                if (Number.isFinite(message.t)) { const sample = (performance.now() - message.t) / 1000; if (sample >= 0 && sample < 5) rtt = rtt * .8 + sample * .2; }
                break;
            case 'error': onlineStatus(message.message || '온라인 요청을 처리하지 못했어요.'); break;
        }
    }
    function connectOnline() {
        if (socket && (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING)) return;
        if (!('WebSocket' in window)) { onlineStatus('이 브라우저는 온라인 대전을 지원하지 않아요.'); return; }
        onlineStatus('온라인 서버에 연결 중이에요…'); $('#vb-reconnect').hidden = true;
        const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:';
        try { socket = new WebSocket(`${scheme}//${location.host}${document.body.dataset.context}/ws/volley`); }
        catch { onlineStatus('서버에 연결할 수 없어요. 다시 연결을 눌러주세요.'); $('#vb-reconnect').hidden = false; return; }
        const connection = socket;
        // 서버는 90초 동안 아무 메시지도 없는 연결을 끊는다. 로비에서 기다리는 동안에도 연결을 유지한다.
        let keepAlive = 0;
        socket.addEventListener('open', () => {
            sendName(); sendOnline('list'); onlineStatus('연결됐어요. 방을 만들거나 참가해 보세요.');
            keepAlive = setInterval(() => { if (connection.readyState === WebSocket.OPEN) connection.send('{"type":"ping"}'); }, 25000);
        });
        socket.addEventListener('message', event => { try { handleOnline(JSON.parse(event.data)); } catch { onlineStatus('서버 메시지를 확인할 수 없어요.'); } });
        socket.addEventListener('close', () => {
            clearInterval(keepAlive);
            if (socket !== connection) return;
            socket = null;
            if (mode !== 'online') return;
            leaveOnline('서버 연결이 끊겼어요. 다시 연결해 주세요.'); $('#vb-reconnect').hidden = false;
        });
        socket.addEventListener('error', () => onlineStatus('서버에 연결하지 못했어요.'));
    }
    function joinRoom(code) {
        const cleaned = String(code).trim().toUpperCase();
        if (!/^[A-HJ-NP-Z2-9]{4}$/.test(cleaned)) { onlineStatus('방 코드 네 글자를 확인해 주세요.'); return; }
        if (serverOutdated) { onlineStatus(OUTDATED); return; }
        sendName(); if (!sendOnline('join', { code: cleaned })) onlineStatus('서버 연결을 확인해 주세요.');
    }
    /** 두 사람이 모였다: 메뉴를 닫고 서버가 보낼 첫 상태를 기다린다. 경기는 서버가 시작한다. */
    function beginOnlineMatch(name) {
        opponent = name || '상대';
        lastTick = -1; lastInputKey = ''; inputAge = 0; acc = 0; effects = []; trail = [];
        offsets.forEach(o => { o[0] = 0; o[1] = 0; });
        held.clear(); pressed.clear();
        sendOnline('ping', { t: performance.now() }); // 첫 지연을 바로 잰다
        const me = mySide() === 0 ? '왼쪽 감' : '오른쪽 귤';
        canvas.setAttribute('aria-label', `온라인 감귤 배구 경기장. ${me}을 방향키 또는 WASD와 Space로 조작해요.`);
        game = V.newGame(target); paused = true; localReady = false; peerReady = false;
        $('#vb-menu').hidden = true; $('#vb-over').hidden = true; $('#vb-pause').hidden = true;
        $('#vb-network-status').hidden = false; $('#vb-network-status').textContent = `${mySide() === 0 ? '감' : '귤'} · ${opponent}님과 연결 중`;
        canvas.focus({ preventScroll: true });
        // 3초가 지나도 서버에서 경기 상태가 오지 않으면 원인을 알려 준다(대개 예전 서버가 켜져 있을 때).
        clearTimeout(stateWatchdog);
        const expected = lastTick;
        stateWatchdog = setTimeout(() => {
            if (onlineRole && lastTick === expected) $('#vb-network-status').textContent = '경기 상태를 받지 못하고 있어요. ' + OUTDATED;
        }, 3000);
    }

    // ---------- 온라인 화면 예측과 보정 ----------
    const entities = s => [s.players[0], s.players[1], s.ball];
    /** 서버 상태를 받아 들이고, 네트워크를 건너오는 동안 흐른 시간만큼 앞으로 굴린다. 화면 위치는 순간이동하지 않게 보정값으로 이어 붙인다. */
    function applySnapshot(snapshot, isPaused) {
        const shown = game && game.phase === 'play' ? entities(game).map((e, i) => [e.x + offsets[i][0], e.y + offsets[i][1]]) : null;
        for (const p of snapshot.players) p.keys = { left: !!p.keys.left, right: !!p.keys.right, up: !!p.keys.up, down: !!p.keys.down, power: false };
        game = snapshot; paused = isPaused;
        if (game.phase === 'play' && !paused) {
            const ahead = Math.min(12, Math.round((rtt / 2 + SERVER_SEND_EVERY * FIXED / 2) / FIXED));
            for (let i = 0; i < ahead; i++) V.predictStep(game, withMine(currentMyKeys()), FIXED);
        }
        entities(game).forEach((e, i) => {
            const dx = shown ? shown[i][0] - e.x : 0, dy = shown ? shown[i][1] - e.y : 0;
            offsets[i] = Math.hypot(dx, dy) > SNAP_DISTANCE ? [0, 0] : [dx, dy]; // 득점 뒤 재배치처럼 크게 바뀌면 바로 맞춘다
        });
    }
    /** 예측 입력: 내 자리에는 지금 내 키, 상대 자리에는 서버가 알려준 상대 키. */
    function withMine(mine) { const both = [game.players[0].keys, game.players[1].keys]; both[mySide()] = mine; return both; }
    function currentMyKeys() { const k = inputFor(BOTH_KEYS, touchHeld); return { left: k.left, right: k.right, up: k.up, down: k.down, power: false }; }
    /** 입력이 바뀌었거나 파워를 눌렀으면 바로, 아니면 0.1초마다 서버에 보낸다. */
    function sendMyInput(input) {
        const key = [input.left, input.right, input.up, input.down].map(Number).join('');
        inputAge += FIXED;
        if (input.power || key !== lastInputKey || inputAge >= INPUT_REFRESH) {
            sendOnline('input', { left: input.left, right: input.right, up: input.up, down: input.down, power: input.power });
            lastInputKey = key; inputAge = 0;
        }
    }

    // ---------- 입력 ----------
    const KEYS = {
        p1: { left: ['KeyA'], right: ['KeyD'], up: ['KeyW'], down: ['KeyS'], power: ['KeyF', 'KeyZ'] },
        p2: { left: ['ArrowLeft'], right: ['ArrowRight'], up: ['ArrowUp'], down: ['ArrowDown'], power: ['Enter', 'NumpadEnter'] },
    };
    const BOTH_KEYS = { left: [...KEYS.p1.left, ...KEYS.p2.left], right: [...KEYS.p1.right, ...KEYS.p2.right], up: [...KEYS.p1.up, ...KEYS.p2.up], down: [...KEYS.p1.down, ...KEYS.p2.down], power: [...KEYS.p1.power, ...KEYS.p2.power, 'Space'] };
    const GAME_CODES = new Set(['Space', ...Object.values(KEYS.p1).flat(), ...Object.values(KEYS.p2).flat()]);
    function inputFor(map, extra) {
        const has = codes => codes.some(c => held.has(c));
        const hit = codes => codes.some(c => pressed.has(c));
        const input = { left: has(map.left), right: has(map.right), up: has(map.up), down: has(map.down), power: hit(map.power) };
        if (extra) for (const k of Object.keys(input)) input[k] = input[k] || extra[k];
        return input;
    }
    function inputs() {
        const touch = touchInput();
        if (mode === '2p') return [inputFor(KEYS.p1), inputFor(KEYS.p2)];
        // 혼자 할 때는 방향키·WASD 어느 쪽이든, Space·Enter·F·Z로 파워
        const me = inputFor(BOTH_KEYS, touch);
        if (V.ASSISTS[assist]?.nudge) me.nudge = V.assistSpot(game, 0); // 강하게: 받기 좋은 자리로 살짝 끌어 준다
        return [me, V.ai(game, 1, level, memo, 1 / 60)];
    }
    addEventListener('keydown', event => {
        const inField = event.target instanceof Element && event.target.closest('input, select, textarea, button, a');
        if (inField && !GAME_CODES.has(event.code)) return;
        if (event.target instanceof Element && event.target.closest('input, textarea')) return; // 별명·방 코드 입력 중에는 게임 키로 쓰지 않는다
        if (event.code === 'Escape' || event.code === 'KeyP') { if (game && game.phase !== 'over') togglePause(); return; }
        if (!GAME_CODES.has(event.code) || paused) return;
        event.preventDefault();
        if (!event.repeat) pressed.add(event.code);
        held.add(event.code);
    });
    addEventListener('keyup', event => held.delete(event.code));
    addEventListener('blur', () => {
        held.clear(); pressed.clear();
        // 온라인은 창을 벗어나도 경기가 서버에서 계속된다: 멈추지 않고 키만 모두 뗀 것으로 알린다.
        if (mode === 'online' && onlineRole) { sendOnline('input', { left: false, right: false, up: false, down: false, power: false }); lastInputKey = '0000'; }
        else if (game && game.phase !== 'over' && !paused) togglePause();
    });

    const touchHeld = { left: false, right: false, up: false, down: false, power: false };
    let touchPower = false;
    document.querySelectorAll('[data-touch]').forEach(button => {
        const key = button.dataset.touch;
        const on = e => { e.preventDefault(); button.setPointerCapture?.(e.pointerId); touchHeld[key] = true; if (key === 'power') touchPower = true; };
        const off = () => { touchHeld[key] = false; };
        button.addEventListener('pointerdown', on); button.addEventListener('pointerup', off); button.addEventListener('pointercancel', off); button.addEventListener('lostpointercapture', off);
    });
    function touchInput() { const t = { ...touchHeld, power: touchPower }; touchPower = false; return t; }

    // ---------- 그리기 ----------
    function drawSky() {
        const g = ctx.createLinearGradient(0, 0, 0, V.SAND);
        g.addColorStop(0, '#7ccaf5'); g.addColorStop(1, '#d9f1ff');
        ctx.fillStyle = g; ctx.fillRect(0, 0, V.W, V.SAND);
        ctx.fillStyle = '#ffe98a'; ctx.beginPath(); ctx.arc(300, 46, 20, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = '#fff';
        for (const c of clouds) {
            const x = ((c[0] + time * 8 * c[2]) % (V.W + 120)) - 60;
            ctx.beginPath(); ctx.ellipse(x, c[1], 26 * c[2], 9 * c[2], 0, 0, Math.PI * 2); ctx.ellipse(x + 16 * c[2], c[1] - 6 * c[2], 16 * c[2], 9 * c[2], 0, 0, Math.PI * 2); ctx.fill();
        }
        ctx.fillStyle = '#3b9fd6'; ctx.fillRect(0, 196, V.W, 30);
        ctx.fillStyle = '#6cc0ea'; for (let x = (time * 20) % 24 - 24; x < V.W; x += 24) ctx.fillRect(x, 204 + Math.sin((x + time * 40) / 30) * 2, 12, 2);
        ctx.fillStyle = '#f3d78e'; ctx.fillRect(0, 226, V.W, V.H - 226);
        ctx.fillStyle = '#e6c46e'; for (let i = 0; i < 70; i++) ctx.fillRect((i * 97) % V.W, 232 + (i * 53) % 70, 2, 2);
        ctx.strokeStyle = '#ffffffaa'; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(0, V.SAND + 2); ctx.lineTo(V.W, V.SAND + 2); ctx.stroke();
    }
    function drawNet() {
        const x = V.NET_X;
        ctx.fillStyle = '#6b4a2b'; ctx.fillRect(x - 3, V.NET_TOP - 4, 6, V.SAND - V.NET_TOP + 8);
        ctx.fillStyle = '#ffffff'; ctx.fillRect(x - V.NET_HALF, V.NET_TOP, V.NET_HALF * 2, 10);
        ctx.strokeStyle = '#ffffffcc'; ctx.lineWidth = 1;
        for (let y = V.NET_TOP + 14; y < V.SAND; y += 8) { ctx.beginPath(); ctx.moveTo(x - V.NET_HALF, y); ctx.lineTo(x + V.NET_HALF, y); ctx.stroke(); }
        ctx.fillStyle = '#e8453c'; ctx.beginPath(); ctx.arc(x, V.NET_TOP - 5, 5, 0, Math.PI * 2); ctx.fill();
    }
    function shadow(x, y, size) {
        const h = Math.max(0, V.SAND - y), k = Math.max(.35, 1 - h / 260);
        ctx.fillStyle = `rgba(120,80,30,${.28 * k})`; ctx.beginPath(); ctx.ellipse(x, V.SAND + 3, size * k, 5 * k, 0, 0, Math.PI * 2); ctx.fill();
    }
    /** 선수: 왼쪽은 감(납작한 몸, 네 잎 꼭지), 오른쪽은 귤(둥근 몸, 잎 하나). 볼의 빨간 볼터치는 원작에 보내는 인사. */
    function drawFruit(p, kind) {
        const face = p.side < 0 ? 1 : -1, lying = p.dive > 0 || p.lying > 0;
        ctx.save();
        ctx.translate(p.x, p.y + (p.ground && !lying ? Math.abs(Math.sin(p.run)) * -3 : 0));
        if (lying) { ctx.translate(0, 14); ctx.rotate(p.diveDir * Math.PI / 2.4); }
        const stretch = p.ground ? 1 : 1 + Math.min(.12, Math.abs(p.vy) / 5000);
        ctx.scale(face / stretch, stretch);
        const step = Math.sin(p.run) * 5;
        ctx.fillStyle = '#7a3f17';
        ctx.beginPath(); ctx.ellipse(-10 + step, 26, 8, 4.5, 0, 0, Math.PI * 2); ctx.ellipse(10 - step, 26, 8, 4.5, 0, 0, Math.PI * 2); ctx.fill();
        const gam = kind === 'gam';
        const body = ctx.createRadialGradient(-9, -10, 4, 0, 0, 30);
        body.addColorStop(0, gam ? '#ffb15e' : '#ffd36b'); body.addColorStop(1, gam ? '#e8661c' : '#f59a1b');
        ctx.fillStyle = body; ctx.strokeStyle = '#6b2e0d'; ctx.lineWidth = 2;
        ctx.beginPath(); ctx.ellipse(0, 0, 27, gam ? 23 : 25, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        if (!gam) { ctx.fillStyle = '#e88a17'; for (const [dx, dy] of [[-14, 8], [-6, 14], [12, 12], [-16, -4], [18, 2]]) ctx.fillRect(dx, dy, 2, 2); }
        ctx.fillStyle = '#3f8a3a'; ctx.strokeStyle = '#1f4d1d'; ctx.lineWidth = 1.5;
        if (gam) for (const a of [-1.1, -.4, .4, 1.1]) { ctx.save(); ctx.translate(0, -22); ctx.rotate(a); ctx.beginPath(); ctx.ellipse(0, -6, 4.5, 8, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke(); ctx.restore(); }
        else { ctx.save(); ctx.translate(4, -26); ctx.rotate(.6); ctx.beginPath(); ctx.ellipse(6, 0, 9, 4.5, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke(); ctx.restore(); }
        ctx.fillStyle = '#5a3a1a'; ctx.fillRect(-1.5, gam ? -30 : -31, 3, 6);
        ctx.fillStyle = '#1b1b1b';
        ctx.beginPath(); ctx.ellipse(4, -4, 3.2, 4.2, 0, 0, Math.PI * 2); ctx.ellipse(16, -4, 3.2, 4.2, 0, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = '#fff'; ctx.fillRect(4.5, -7, 1.6, 1.6); ctx.fillRect(16.5, -7, 1.6, 1.6);
        ctx.fillStyle = 'rgba(255,60,60,.85)'; ctx.beginPath(); ctx.arc(-3, 6, 4.6, 0, Math.PI * 2); ctx.arc(22, 6, 4.2, 0, Math.PI * 2); ctx.fill();
        ctx.strokeStyle = '#1b1b1b'; ctx.lineWidth = 1.4; ctx.beginPath(); ctx.moveTo(7, 5); ctx.quadraticCurveTo(9, 8, 10, 5); ctx.quadraticCurveTo(11, 8, 13, 5); ctx.stroke();
        if (p.power > 0) { // 스파이크 팔
            ctx.strokeStyle = '#6b2e0d'; ctx.lineWidth = 3; ctx.beginPath(); ctx.moveTo(18, -12); ctx.lineTo(30, -26); ctx.stroke();
            ctx.fillStyle = gam ? '#ffb15e' : '#ffd36b'; ctx.beginPath(); ctx.arc(31, -27, 4, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        }
        ctx.restore();
    }
    function drawBall(b) {
        if (b.spike) for (let i = 0; i < trail.length; i++) { const t = trail[i]; ctx.fillStyle = `rgba(255,120,40,${(i + 1) / trail.length * .35})`; ctx.beginPath(); ctx.arc(t[0], t[1], V.BR * (i + 1) / trail.length, 0, Math.PI * 2); ctx.fill(); }
        ctx.save(); ctx.translate(b.x, b.y); ctx.rotate(b.spin);
        ctx.fillStyle = '#fffdf6'; ctx.strokeStyle = '#2d2d2d'; ctx.lineWidth = 1.8;
        ctx.beginPath(); ctx.arc(0, 0, V.BR, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
        ctx.strokeStyle = '#3a78c9'; ctx.lineWidth = 2;
        for (const a of [0, 2.1, 4.2]) { ctx.beginPath(); ctx.arc(Math.cos(a) * 20, Math.sin(a) * 20, 16, a + 2.3, a + 3.9); ctx.stroke(); }
        ctx.restore();
    }
    function drawEffects(dt) {
        effects = effects.filter(e => (e.t += dt) < .5);
        for (const e of effects) {
            const k = e.t / .5;
            if (e.kind === 'ring') { ctx.strokeStyle = `rgba(255,214,64,${1 - k})`; ctx.lineWidth = 4; ctx.beginPath(); ctx.arc(e.x, e.y, 10 + k * 40, 0, Math.PI * 2); ctx.stroke(); }
            if (e.kind === 'dust') { ctx.fillStyle = `rgba(230,196,110,${1 - k})`; for (let i = -3; i <= 3; i++) { ctx.beginPath(); ctx.arc(e.x + i * 9 * (1 + k), e.y - 6 - k * 18 * (1 - Math.abs(i) / 4), 5 * (1 - k * .5), 0, Math.PI * 2); ctx.fill(); } }
        }
    }
    function drawScore() {
        ctx.font = '800 30px "Noto Sans KR", sans-serif'; ctx.textBaseline = 'top'; ctx.lineWidth = 5; ctx.strokeStyle = '#243746'; ctx.fillStyle = '#fff';
        ctx.textAlign = 'left'; ctx.strokeText(game.score[0], 18, 10); ctx.fillText(game.score[0], 18, 10);
        ctx.textAlign = 'right'; ctx.strokeText(game.score[1], V.W - 18, 10); ctx.fillText(game.score[1], V.W - 18, 10);
        ctx.font = '700 10px "Noto Sans KR", sans-serif'; ctx.lineWidth = 3;
        ctx.textAlign = 'left'; ctx.strokeText('감', 20, 44); ctx.fillText('감', 20, 44);
        ctx.textAlign = 'right'; const right = mode === '1p' ? '귤 · COM' : '귤'; ctx.strokeText(right, V.W - 20, 44); ctx.fillText(right, V.W - 20, 44);
        if (game.phase === 'point') {
            ctx.textAlign = 'center'; ctx.font = '800 22px "Noto Sans KR", sans-serif'; ctx.lineWidth = 5;
            const text = (game.lastScorer === 0 ? '감' : '귤') + ' 득점!';
            ctx.strokeText(text, V.W / 2, 92); ctx.fillStyle = '#ffe14d'; ctx.fillText(text, V.W / 2, 92);
        }
    }
    /** 어시스트: 공이 내 코트(왼쪽)에 떨어질 자리를 모래 위에 깜빡이는 표시로 보여준다. */
    function drawLandingMark() {
        if (mode !== '1p' || !game.assists?.[0] || game.phase !== 'play') return;
        const land = V.predict(game.ball, V.SAND - V.BR);
        if (land.x >= V.NET_X || land.t > 2.4) return;
        const urgent = land.t < .45, pulse = calm ? 1 : .75 + Math.sin(time * 12) * .25;
        ctx.save();
        ctx.strokeStyle = urgent ? `rgba(232,69,60,${pulse})` : `rgba(255,255,255,${.85 * pulse})`; ctx.lineWidth = 2;
        ctx.setLineDash([4, 3]);
        ctx.beginPath(); ctx.ellipse(land.x, V.SAND + 3, 15, 5, 0, 0, Math.PI * 2); ctx.stroke();
        ctx.setLineDash([]);
        ctx.beginPath(); ctx.moveTo(land.x - 4, V.SAND - 10); ctx.lineTo(land.x, V.SAND - 4); ctx.lineTo(land.x + 4, V.SAND - 10); ctx.stroke();
        ctx.restore();
    }
    function render(dt) {
        ctx.setTransform(SCALE, 0, 0, SCALE, 0, 0);
        if (shake > 0) { ctx.translate((Math.random() - .5) * shake, (Math.random() - .5) * shake); shake = Math.max(0, shake - dt * 30); }
        drawSky(); drawNet();
        if (!game) return;
        // 참가자 화면: 방장 상태로 맞추며 생긴 차이를 짧게(약 40ms 반감) 줄여 가며 그린다.
        const decay = Math.exp(-dt * 18);
        const shift = (e, i) => { if (onlineRole !== 'guest') return e; offsets[i][0] *= decay; offsets[i][1] *= decay; return { ...e, x: e.x + offsets[i][0], y: e.y + offsets[i][1] }; };
        const [gam, gyul, ball] = entities(game).map(shift);
        for (const p of [gam, gyul]) shadow(p.x, p.y + 20, 22);
        shadow(ball.x, ball.y, 14);
        drawFruit(gam, 'gam'); drawFruit(gyul, 'gyul');
        drawLandingMark(); // 발에 가리지 않게 선수 위에 그린다
        drawBall(ball); drawEffects(dt); drawScore();
        if (debugView) { debugView.ball = [ball.x, ball.y]; debugView.phase = game.phase; debugView.role = onlineRole; debugView.rtt = rtt; debugView.paused = paused; }
    }

    // ---------- 진행 ----------
    const FIXED = 1 / 60;
    let last = 0, acc = 0;
    function frame(now) {
        const dt = Math.min(.1, (now - (last || now)) / 1000); last = now; time += dt;
        if (mode === 'online' && onlineRole) {
            // 온라인: 경기는 서버가 돌린다. 내 입력은 바로 보내고, 다음 서버 상태가 올 때까지 같은 물리로 화면을 이어서 굴린다.
            if (game && !paused && game.phase === 'play') {
                acc += dt;
                while (acc >= FIXED) {
                    const mine = inputFor(BOTH_KEYS, touchInput());
                    sendMyInput(mine); pressed.clear();
                    V.predictStep(game, withMine(mine), FIXED);
                    trail.push([game.ball.x, game.ball.y]); if (trail.length > 7) trail.shift();
                    acc -= FIXED;
                }
            } else acc = 0;
            pingClock += dt;
            if (pingClock >= 1) { pingClock = 0; sendOnline('ping', { t: performance.now() }); }
        } else if (game && !paused && mode !== 'online') {
            acc += dt;
            while (acc >= FIXED) {
                const events = V.step(game, inputs(), FIXED);
                pressed.clear();
                if (events.length) play(events);
                trail.push([game.ball.x, game.ball.y]); if (trail.length > 7) trail.shift();
                if (game.phase === 'over') { showOver(); break; }
                acc -= FIXED;
            }
        }
        render(dt);
        requestAnimationFrame(frame);
    }

    /** 혼자 하기·한 기기 둘이 하기 시작. 온라인 경기는 서버가 시작한다. */
    function start() {
        if (mode === 'online') return;
        game = V.newGame(target, -1, [mode === '1p' ? assist : 0, 0]); memo = {}; effects = []; trail = []; acc = 0; held.clear(); pressed.clear();
        localReady = false; peerReady = false;
        $('#vb-menu').hidden = true; $('#vb-over').hidden = true; $('#vb-pause').hidden = true; paused = false;
        document.body.classList.toggle('vb-two', mode === '2p');
        $('#vb-network-status').hidden = true;
        canvas.focus({ preventScroll: true });
        beep(440, .08); setTimeout(() => beep(660, .1), 90);
    }
    function togglePause() {
        if (mode === 'online') { if (onlineRole) sendOnline('pause'); return; } // 온라인은 서버가 멈추고 이어간다(누구든)
        paused = !paused; held.clear(); $('#vb-pause').hidden = !paused;
        if (paused) $('#vb-resume').focus();
        else canvas.focus({ preventScroll: true });
    }
    function showOver() {
        paused = true;
        const win = game.winner, you = mode === '1p';
        $('#vb-over-title').textContent = mode === 'online' ? (win === mySide() ? '승리! 🎉' : '아쉬운 패배…') : you ? (win === 0 ? '감 승리! 🎉' : '귤(COM) 승리…') : (win === 0 ? '감 승리!' : '귤 승리!');
        $('#vb-over-score').textContent = `${game.score[0]} : ${game.score[1]}`;
        if (you && win === 0) {
            try { const k = 'gogo-volley-wins-' + level; localStorage.setItem(k, String(Number(localStorage.getItem(k) || 0) + 1)); } catch { /* 저장 못 해도 괜찮다 */ }
        }
        $('#vb-over-note').textContent = you ? record() : mode === 'online' ? '둘 다 준비하면 다음 경기가 시작돼요.' : '한 판 더?';
        $('#vb-again').disabled = false; $('#vb-again').textContent = mode === 'online' ? '다시 하기 준비 ↻' : '한 판 더 ↻';
        $('#vb-over').hidden = false; $('#vb-again').focus();
    }
    function record() {
        try { const n = Number(localStorage.getItem('gogo-volley-wins-' + level) || 0); return `이 기기에서 COM(${ {easy:'쉬움',normal:'보통',hard:'어려움',master:'고수'}[level] })을 ${n}번 이겼어요.`; }
        catch { return ''; }
    }
    function pick(group, value) {
        document.querySelectorAll(`[data-${group}]`).forEach(b => b.setAttribute('aria-pressed', b.dataset[group] === value));
    }
    document.querySelectorAll('[data-mode]').forEach(b => b.addEventListener('click', () => {
        if (mode === 'online' && b.dataset.mode !== 'online') leaveOnline();
        mode = b.dataset.mode; pick('mode', mode);
        if (mode === '1p') canvas.setAttribute('aria-label', '감귤 배구 경기장. 왼쪽 감을 방향키 또는 WASD와 Space로 조작해요.');
        if (mode === '2p') canvas.setAttribute('aria-label', '감귤 배구 경기장. 왼쪽 감은 WASD와 F, 오른쪽 귤은 방향키와 Enter로 조작해요.');
        $('#vb-levels').hidden = mode !== '1p'; $('#vb-assist').hidden = mode !== '1p'; $('#vb-online').hidden = mode !== 'online';
        $('#vb-start').hidden = mode === 'online'; $('#vb-online-keys').hidden = mode !== 'online';
        document.body.classList.toggle('vb-online-mode', mode === 'online');
        if (mode === 'online') { onlineLobby(); connectOnline(); }
    }));
    document.querySelectorAll('[data-level]').forEach(b => b.addEventListener('click', () => { level = b.dataset.level; pick('level', level); }));
    document.querySelectorAll('[data-assist]').forEach(b => b.addEventListener('click', () => {
        assist = Number(b.dataset.assist); pick('assist', b.dataset.assist);
        try { localStorage.setItem('gogo-volley-assist', String(assist)); } catch { /* 저장 못 해도 이번 판에는 적용 */ }
    }));
    pick('assist', String(assist));
    document.querySelectorAll('[data-target]').forEach(b => b.addEventListener('click', () => { target = Number(b.dataset.target); pick('target', b.dataset.target); }));
    $('#vb-start').addEventListener('click', start);
    $('#vb-again').addEventListener('click', () => {
        if (mode !== 'online') { start(); return; }
        localReady = true; $('#vb-again').disabled = true;
        $('#vb-over-note').textContent = peerReady ? '곧 다음 경기가 시작돼요.' : '상대가 다시 하기를 선택할 때까지 기다려요.';
        sendOnline('ready'); // 둘 다 준비하면 서버가 새 경기를 시작하고 상태를 보낸다
    });
    $('#vb-menu-back').addEventListener('click', () => {
        if (mode === 'online') leaveOnline();
        else { $('#vb-over').hidden = true; $('#vb-menu').hidden = false; game = null; $('#vb-start').focus(); }
    });
    $('#vb-resume').addEventListener('click', togglePause);
    $('#vb-quit').addEventListener('click', () => {
        if (mode === 'online') leaveOnline();
        else { $('#vb-pause').hidden = true; $('#vb-menu').hidden = false; game = null; paused = true; $('#vb-start').focus(); }
    });
    $('#vb-create').addEventListener('click', () => {
        if (serverOutdated) { onlineStatus(OUTDATED); return; }
        sendName(); if (!sendOnline('create', { target })) onlineStatus('서버 연결을 확인해 주세요.');
    });
    $('#vb-reconnect').addEventListener('click', connectOnline);
    $('#vb-join').addEventListener('click', () => joinRoom($('#vb-code').value));
    $('#vb-code').addEventListener('keydown', event => { if (event.key === 'Enter') { event.preventDefault(); joinRoom(event.currentTarget.value); } });
    $('#vb-refresh').addEventListener('click', () => { if (!sendOnline('list')) onlineStatus('서버 연결을 확인해 주세요.'); });
    $('#vb-leave-room').addEventListener('click', () => leaveOnline());
    $('#vb-copy-code').addEventListener('click', async () => {
        try { await navigator.clipboard.writeText(roomCode); onlineStatus('방 코드를 복사했어요.'); }
        catch { onlineStatus(`방 코드: ${roomCode}`); }
    });
    $('#vb-name').addEventListener('change', sendName);
    $('#vb-sound').addEventListener('click', event => { sound = !sound; event.currentTarget.setAttribute('aria-pressed', sound); event.currentTarget.textContent = sound ? '소리 ON' : '소리 OFF'; });
    $('#vb-pause-button').addEventListener('click', () => { if (game && game.phase !== 'over') togglePause(); });
    requestAnimationFrame(frame);
});
