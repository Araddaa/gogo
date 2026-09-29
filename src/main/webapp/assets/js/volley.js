'use strict';
// 감귤 배구: 1997년 프리웨어 "피카츄 배구"의 규칙과 손맛을 따라 새로 만든 숨은 게임.
// 물리·판정·컴퓨터 상대(GogoVolley)는 화면과 떨어진 순수 함수라 Node 테스트(tools/volley.test.cjs)에서도 돈다.
// 좌표는 원작과 같은 432×304 경기장, 시간 단위는 초.
const GogoVolley = (() => {
    const W = 432, H = 304, SAND = 260, NET_X = 216, NET_HALF = 4, NET_TOP = 176;
    const BR = 17, PR = 26, STAND_Y = SAND - 30;
    const SPEED = 230, JUMP = 640, GRAVITY_P = 1750, GRAVITY_B = 1000, MAX_V = 1100;
    const POINT_PAUSE = 1.4;
    const LEVELS = {
        easy: { reaction: .22, noise: 22, spike: .25, dive: .15 },
        normal: { reaction: .13, noise: 11, spike: .6, dive: .45 },
        hard: { reaction: .06, noise: 4, spike: .92, dive: .8 },
    };
    const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
    const idle = () => ({ left: false, right: false, up: false, down: false, power: false });

    /** side: -1 왼쪽(감), +1 오른쪽(귤). */
    function newPlayer(side) {
        return { side, x: side < 0 ? 64 : 368, y: STAND_Y, vx: 0, vy: 0, ground: true, dive: 0, diveDir: 0, lying: 0, power: 0, cool: 0, run: 0, keys: idle() };
    }
    function serveBall(side) { return { x: side < 0 ? 64 : 368, y: 40, vx: 0, vy: 0, spin: 0, spike: false }; }
    function newGame(target = 15, serve = -1) {
        return { players: [newPlayer(-1), newPlayer(1)], ball: serveBall(serve), score: [0, 0], target, phase: 'play', timer: 0, winner: -1, lastScorer: -1 };
    }
    function bounds(p) { return p.side < 0 ? [PR, NET_X - NET_HALF - PR] : [NET_X + NET_HALF + PR, W - PR]; }

    /** 선수 한 명. input.power는 "이번 프레임에 눌렀다"는 뜻이다. 공중에서 누르면 스파이크 준비, 땅에서 방향키와 누르면 다이빙. */
    function stepPlayer(p, input, dt) {
        p.keys = input; p.cool = Math.max(0, p.cool - dt); p.power = Math.max(0, p.power - dt);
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
            if (!p.ground) p.power = .28;
            else if (dir !== 0) { p.dive = .3; p.diveDir = dir; p.vx = dir * 420; return; }
        }
        if (p.ground && input.up) { p.vy = -JUMP; p.ground = false; }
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
        const speed = Math.hypot(b.vx, b.vy);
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
        const dx = b.x - cx, dy = b.y - cy, d = Math.hypot(dx, dy);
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

    /** 선수 몸(원)에 공이 닿으면: 스파이크 준비 중이면 강타, 아니면 받아 올린다. */
    function hitPlayer(b, p, events) {
        if (p.cool > 0) return false;
        const py = p.y + (p.dive > 0 || p.lying > 0 ? 14 : 0);
        const dx = b.x - p.x, dy = b.y - py, d = Math.hypot(dx, dy);
        if (d >= BR + PR) return false;
        p.cool = .15;
        const toward = -p.side;
        const forward = p.side < 0 ? p.keys.right : p.keys.left, back = p.side < 0 ? p.keys.left : p.keys.right;
        if (p.power > 0 && !p.ground) {
            b.vx = toward * (back ? 440 : forward ? 900 : 820);
            b.vy = p.keys.down ? 560 : p.keys.up ? -520 : 140;
            b.spike = true; p.power = 0;
            events?.push({ type: 'spike', x: b.x, y: b.y, side: p.side });
        } else {
            b.vx = clamp(dx * 11 + p.vx * .25, -480, 480);
            b.vy = -Math.max(440, Math.abs(b.vy) * .45 + 270);
            b.spike = false;
            events?.push({ type: 'hit', x: b.x, y: b.y, side: p.side });
        }
        const n = d || 1;
        b.x = p.x + (d ? dx / n : 0) * (BR + PR); b.y = py + (d ? dy / n : -1) * (BR + PR);
        return true;
    }

    /** 한 프레임. inputs[0]은 왼쪽, inputs[1]은 오른쪽 선수 입력. events에 소리·연출용 사건을 쌓는다. */
    function step(s, inputs, dt, events = []) {
        if (s.phase === 'over') return events;
        if (s.phase === 'point') {
            s.timer -= dt;
            s.players.forEach((p, i) => stepPlayer(p, idle(), dt));
            if (s.timer <= 0) {
                const serve = s.lastScorer === 0 ? -1 : 1;
                s.players = [newPlayer(-1), newPlayer(1)]; s.ball = serveBall(serve); s.phase = 'play';
            }
            return events;
        }
        s.players.forEach((p, i) => stepPlayer(p, inputs[i] || idle(), dt));
        const landed = moveBall(s.ball, dt, events);
        s.players.forEach(p => hitPlayer(s.ball, p, events));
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

    /** 컴퓨터 선수. memo는 선수마다 따로 두는 기억(다음 판단 시각, 목표 위치, 이번 공에 쓸 기술). */
    function ai(s, index, level = 'normal', memo = {}, dt = 1 / 60, random = Math.random) {
        const input = idle(), p = s.players[index], b = s.ball, cfg = LEVELS[level] || LEVELS.normal;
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

    return { W, H, SAND, NET_X, NET_HALF, NET_TOP, BR, PR, STAND_Y, LEVELS, newGame, newPlayer, serveBall, step, stepPlayer, moveBall, hitPlayer, predict, ai };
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
    let memo = {}, effects = [], trail = [], shake = 0, clouds = [[40, 38, 1], [190, 62, .7], [330, 30, 1.2]], time = 0;
    const held = new Set(), pressed = new Set();
    let audio = null;
    let socket = null, onlineRole = '', roomCode = '', opponent = '', remoteHeld = null, remotePower = false;
    let localReady = false, peerReady = false, stateClock = 0, inputClock = 0;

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
        localReady = false; peerReady = false; remoteHeld = null; remotePower = false;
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
            case 'rooms': renderRooms(message.rooms); break;
            case 'created':
                onlineRole = 'host'; roomCode = message.code; target = message.target;
                canvas.setAttribute('aria-label', '온라인 감귤 배구 경기장. 왼쪽 감을 방향키 또는 WASD와 Space로 조작해요.');
                onlineStatus('방이 열렸어요. 친구를 기다리는 중이에요.'); onlineWaiting(); break;
            case 'joined':
                onlineRole = 'guest'; roomCode = message.code; target = message.target; opponent = message.opponent || '상대';
                canvas.setAttribute('aria-label', '온라인 감귤 배구 경기장. 오른쪽 귤을 방향키 또는 WASD와 Space로 조작해요.');
                game = V.newGame(target); paused = true; localReady = false; peerReady = false;
                $('#vb-menu').hidden = true; $('#vb-over').hidden = true;
                $('#vb-network-status').hidden = false; $('#vb-network-status').textContent = `귤 · ${opponent}님과 연결 중`;
                break;
            case 'peer-joined':
                if (onlineRole !== 'host') break;
                opponent = message.opponent || '상대'; onlineStatus(`${opponent}님이 참가했어요.`); start(); break;
            case 'peer-left':
                if (onlineRole === 'host') {
                    game = null; paused = true; remoteHeld = null; remotePower = false;
                    localReady = false; peerReady = false; onlineWaiting();
                    onlineStatus(message.reason || '상대가 나갔어요. 다른 참가자를 기다려요.');
                } else if (onlineRole === 'guest') leaveOnline(message.reason || '방장이 나갔어요.');
                break;
            case 'input':
                if (onlineRole === 'host') {
                    remoteHeld = { left: !!message.left, right: !!message.right, up: !!message.up, down: !!message.down };
                    remotePower ||= !!message.power;
                }
                break;
            case 'state':
                if (onlineRole !== 'guest' || !validSnapshot(message.game)) break;
                const wasOver = game?.phase === 'over';
                game = message.game; paused = !!message.paused;
                $('#vb-network-status').textContent = `귤 · ${opponent}님과 대전 중 · ${roomCode}`;
                if (Array.isArray(message.events)) play(message.events.filter(e => e && ['hit', 'spike', 'net', 'wall', 'point', 'over'].includes(e.type) && (!('x' in e) || Number.isFinite(e.x)) && (!('y' in e) || Number.isFinite(e.y))));
                trail.push([game.ball.x, game.ball.y]); if (trail.length > 7) trail.shift();
                if (game.phase === 'over') { if (!wasOver) showOver(); }
                else {
                    $('#vb-pause').hidden = !paused;
                    if (!paused) { localReady = false; peerReady = false; $('#vb-over').hidden = true; }
                }
                break;
            case 'ready':
                if (game?.phase !== 'over') break;
                peerReady = true;
                if (onlineRole === 'host' && localReady) start();
                else if (onlineRole === 'guest') $('#vb-over-note').textContent = '상대가 다시 하기를 선택했어요.';
                break;
            case 'pause': if (onlineRole === 'host' && game?.phase !== 'over') togglePause(); break;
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
        sendName(); if (!sendOnline('join', { code: cleaned })) onlineStatus('서버 연결을 확인해 주세요.');
    }
    function sendState(events = []) {
        if (onlineRole === 'host' && game) sendOnline('state', { game, paused, events });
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
        if (mode === 'online') {
            const remote = { left: false, right: false, up: false, down: false, ...remoteHeld, power: remotePower };
            remotePower = false;
            return [inputFor(BOTH_KEYS, touch), remote];
        }
        // 혼자 할 때는 방향키·WASD 어느 쪽이든, Space·Enter·F·Z로 파워
        return [inputFor(BOTH_KEYS, touch), V.ai(game, 1, level, memo, 1 / 60)];
    }
    addEventListener('keydown', event => {
        if (event.target.closest('input, select, textarea, button, a') && !GAME_CODES.has(event.code)) return;
        if (event.code === 'Escape' || event.code === 'KeyP') { if (game && game.phase !== 'over') togglePause(); return; }
        if (!GAME_CODES.has(event.code) || paused) return;
        event.preventDefault();
        if (!event.repeat) pressed.add(event.code);
        held.add(event.code);
    });
    addEventListener('keyup', event => held.delete(event.code));
    addEventListener('blur', () => {
        held.clear(); pressed.clear();
        if (mode === 'online' && onlineRole === 'guest') sendOnline('input', { left: false, right: false, up: false, down: false, power: false });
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
    function render(dt) {
        ctx.setTransform(SCALE, 0, 0, SCALE, 0, 0);
        if (shake > 0) { ctx.translate((Math.random() - .5) * shake, (Math.random() - .5) * shake); shake = Math.max(0, shake - dt * 30); }
        drawSky(); drawNet();
        if (!game) return;
        for (const p of game.players) shadow(p.x, p.y + 20, 22);
        shadow(game.ball.x, game.ball.y, 14);
        drawFruit(game.players[0], 'gam'); drawFruit(game.players[1], 'gyul');
        drawBall(game.ball); drawEffects(dt); drawScore();
    }

    // ---------- 진행 ----------
    const FIXED = 1 / 60;
    let last = 0, acc = 0;
    function frame(now) {
        const dt = Math.min(.1, (now - (last || now)) / 1000); last = now; time += dt;
        if (mode === 'online' && onlineRole === 'guest') {
            if (game && !paused && game.phase !== 'over') {
                inputClock += dt;
                if (inputClock >= 1 / 30 || pressed.size || touchPower) {
                    sendOnline('input', inputFor(BOTH_KEYS, touchInput()));
                    pressed.clear(); inputClock = 0;
                }
            }
        } else if (game && !paused) {
            acc += dt;
            while (acc >= FIXED) {
                const events = V.step(game, inputs(), FIXED);
                pressed.clear();
                if (events.length) play(events);
                trail.push([game.ball.x, game.ball.y]); if (trail.length > 7) trail.shift();
                if (events.length && onlineRole === 'host') sendState(events);
                if (game.phase === 'over') { showOver(); break; }
                acc -= FIXED;
            }
            if (onlineRole === 'host' && !paused) {
                stateClock += dt;
                if (stateClock >= .05) { sendState(); stateClock = 0; }
            }
        }
        render(dt);
        requestAnimationFrame(frame);
    }

    function start() {
        if (mode === 'online' && onlineRole !== 'host') return;
        game = V.newGame(target, -1); memo = {}; effects = []; trail = []; acc = 0; held.clear(); pressed.clear();
        remoteHeld = null; remotePower = false; localReady = false; peerReady = false; stateClock = 0;
        $('#vb-menu').hidden = true; $('#vb-over').hidden = true; $('#vb-pause').hidden = true; paused = false;
        document.body.classList.toggle('vb-two', mode === '2p');
        $('#vb-network-status').hidden = mode !== 'online';
        if (mode === 'online') { $('#vb-network-status').textContent = `감 · ${opponent}님과 대전 중 · ${roomCode}`; sendState(); }
        canvas.focus({ preventScroll: true });
        beep(440, .08); setTimeout(() => beep(660, .1), 90);
    }
    function togglePause() {
        if (mode === 'online' && onlineRole === 'guest') { sendOnline('pause'); return; }
        paused = !paused; held.clear(); $('#vb-pause').hidden = !paused;
        if (mode === 'online' && paused) { remoteHeld = null; remotePower = false; }
        if (onlineRole === 'host') sendState();
        if (paused) $('#vb-resume').focus();
        else canvas.focus({ preventScroll: true });
    }
    function showOver() {
        paused = true;
        const win = game.winner, you = mode === '1p';
        $('#vb-over-title').textContent = mode === 'online' ? (win === (onlineRole === 'host' ? 0 : 1) ? '승리! 🎉' : '아쉬운 패배…') : you ? (win === 0 ? '감 승리! 🎉' : '귤(COM) 승리…') : (win === 0 ? '감 승리!' : '귤 승리!');
        $('#vb-over-score').textContent = `${game.score[0]} : ${game.score[1]}`;
        if (you && win === 0) {
            try { const k = 'gogo-volley-wins-' + level; localStorage.setItem(k, String(Number(localStorage.getItem(k) || 0) + 1)); } catch { /* 저장 못 해도 괜찮다 */ }
        }
        $('#vb-over-note').textContent = you ? record() : mode === 'online' ? '둘 다 준비하면 다음 경기가 시작돼요.' : '한 판 더?';
        $('#vb-again').disabled = false; $('#vb-again').textContent = mode === 'online' ? '다시 하기 준비 ↻' : '한 판 더 ↻';
        $('#vb-over').hidden = false; $('#vb-again').focus();
    }
    function record() {
        try { const n = Number(localStorage.getItem('gogo-volley-wins-' + level) || 0); return `이 기기에서 COM(${ {easy:'쉬움',normal:'보통',hard:'어려움'}[level] })을 ${n}번 이겼어요.`; }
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
        $('#vb-levels').hidden = mode !== '1p'; $('#vb-online').hidden = mode !== 'online';
        $('#vb-start').hidden = mode === 'online'; $('#vb-online-keys').hidden = mode !== 'online';
        document.body.classList.toggle('vb-online-mode', mode === 'online');
        if (mode === 'online') { onlineLobby(); connectOnline(); }
    }));
    document.querySelectorAll('[data-level]').forEach(b => b.addEventListener('click', () => { level = b.dataset.level; pick('level', level); }));
    document.querySelectorAll('[data-target]').forEach(b => b.addEventListener('click', () => { target = Number(b.dataset.target); pick('target', b.dataset.target); }));
    $('#vb-start').addEventListener('click', start);
    $('#vb-again').addEventListener('click', () => {
        if (mode !== 'online') { start(); return; }
        localReady = true; $('#vb-again').disabled = true; $('#vb-over-note').textContent = '상대가 다시 하기를 선택할 때까지 기다려요.';
        sendOnline('ready'); if (onlineRole === 'host' && peerReady) start();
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
    $('#vb-create').addEventListener('click', () => { sendName(); if (!sendOnline('create', { target })) onlineStatus('서버 연결을 확인해 주세요.'); });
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
