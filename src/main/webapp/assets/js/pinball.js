'use strict';

// Both the visible race and the winner use this fixed-step simulation.
const GogoMarbleRace = (() => {
    const width = 640, finish = 7040, radius = 11, dt = 1 / 120;
    const clamp = (n, lo, hi) => Math.max(lo, Math.min(hi, n));
    function viewport(cssWidth, cssHeight, dpr = 1) {
        const pixelWidth = Math.max(1, Math.round(cssWidth * dpr)), pixelHeight = Math.max(1, Math.round(cssHeight * dpr));
        return {pixelWidth, pixelHeight, scale: pixelWidth / width, height: pixelHeight / (pixelWidth / width)};
    }
    function cameraTarget(focus, height, previous, reduced = false) {
        const limit = Math.max(0, finish + 210 - height);
        // Keep small bounces inside a quiet band, without snapping to pages.
        const top = reduced ? .24 : .36, bottom = reduced ? .64 : .46;
        return clamp(clamp(previous, focus - height * bottom, focus - height * top), 0, limit);
    }
    function followCamera(camera, target, seconds, height, speed = 1, reduced = false) {
        const limit = Math.max(0, finish + 210 - height);
        target = clamp(target, 0, limit);
        if (seconds <= 0) return {position:clamp(camera.position,0,limit), velocity:camera.velocity};
        // A critically damped spring preserves velocity when the tracked racer changes.
        // Adapt the lag at high race speeds so the leading marble stays in view.
        const response = Math.min(reduced ? .28 : .18, height / (540 * speed * 3.4));
        const omega = 2 / response, decay = Math.exp(-omega * seconds);
        const error = camera.position - target, momentum = camera.velocity + omega * error;
        const raw = target + (error + momentum * seconds) * decay;
        const maxSpeed = Math.max(height * (reduced ? 1 : 2), 600 * speed);
        const position = clamp(camera.position + clamp(raw - camera.position,-maxSpeed*seconds,maxSpeed*seconds),0,limit);
        const velocity = position === 0 || position === limit ? 0 : clamp((camera.velocity - omega * momentum * seconds) * decay,-maxSpeed,maxSpeed);
        return {position,velocity};
    }
    function shuffle(items, random = Math.random) {
        const result = [...items];
        for (let i = result.length - 1; i > 0; i--) {
            const j = Math.floor(random() * (i + 1));
            [result[i], result[j]] = [result[j], result[i]];
        }
        return result;
    }
    function course(map) {
        const pins = [], rails = [], rotors = [];
        for (let row = 0; row < 5; row++) for (let col = 0; col < 7; col++) {
            pins.push({x: 78 + col * 76 + (row % 2 ? 30 : 0), y: 320 + row * 75, r: map === 'cascade' ? 12 : 17});
        }
        rotors.push({x: 215, y: 850, length: 115, speed: .9, phase: .25}, {x: 440, y: 990, length: 112, speed: -1.1, phase: 1.5});
        rails.push({ax: 28, ay: 1160, bx: 422, by: 1300, r: 8}, {ax: 612, ay: 1410, bx: 214, by: 1550, r: 8});
        if (map === 'cascade') {
            for (let i = 0; i < 3; i++) rails.push({ax: i % 2 ? 612 : 28, ay: 1660 + i * 135, bx: i % 2 ? 220 : 420, by: 1755 + i * 135, r: 8});
        } else {
            rotors.push({x: 320, y: 1780, length: 180, speed: .75, phase: .6});
            for (let i = 0; i < 6; i++) pins.push({x: 105 + i * 86, y: 2010 + (i % 2) * 45, r: 22});
        }
        // Additional courses, not empty distance: winding chutes, alternating rotors and final pins.
        for (let section = 0; section < 3; section++) {
            const y = 2280 + section * 1420;
            for (let row = 0; row < 3; row++) for (let col = 0; col < 6; col++) {
                pins.push({x: 105 + col * 82 + (row % 2 ? 28 : 0), y: y + row * 80, r: 14 + section * 2});
            }
            rotors.push({x: section % 2 ? 420 : 220, y: y + 420, length: 128, speed: section % 2 ? -1 : .8, phase: section + .4});
            rails.push({ax:28, ay:y+620, bx:440, by:y+760, r:8}, {ax:612, ay:y+910, bx:195, by:y+1050, r:8});
            if(map==='orbit')rotors.push({x:360,y:y+1220,length:135,speed:-.7,phase:section});
            else rails.push({ax:28,ay:y+1150,bx:390,by:y+1270,r:8});
        }
        for(let col=0;col<7;col++)pins.push({x:80+col*80,y:6760+(col%2)*85,r:19});
        return {pins, rails, rotors};
    }
    function create(names, map = 'orbit', random = Math.random) {
        if (names.length < 1 || names.length > 64) throw new Error('Invalid marble count');
        const order = shuffle(names.map((entry, id) => typeof entry==='string'?{name:entry,id}:{...entry,id}), random);
        const balls = order.map((entry, i) => ({...entry, x: 80 + (i % 10) * 53, y: 50 + Math.floor((names.length - 1) / 10) * 40 - Math.floor(i / 10) * 40, vx: (random() - .5) * 65, vy: 0, done: false, time: null}));
        return {balls, course: course(map), time: 0, arrivals: [], done: false, timedOut: false, contacts: 0};
    }
    function segments(race, time = race.time) {
        return [...race.course.rails, ...race.course.rotors.map(r => {
            const a = r.phase + time * r.speed, dx = Math.cos(a) * r.length, dy = Math.sin(a) * r.length;
            return {ax: r.x - dx, ay: r.y - dy, bx: r.x + dx, by: r.y + dy, r: 9, rotor: r};
        })];
    }
    function hit(ball, x, y, r, surfaceX = 0, surfaceY = 0) {
        const dx = ball.x - x, dy = ball.y - y, distance = Math.hypot(dx, dy), limit = radius + r;
        if (distance >= limit) return false;
        const nx = distance > .00001 ? dx / distance : 0, ny = distance > .00001 ? dy / distance : -1;
        ball.x = x + nx * (limit + .01); ball.y = y + ny * (limit + .01);
        const velocity = (ball.vx - surfaceX) * nx + (ball.vy - surfaceY) * ny;
        if (velocity < 0) {ball.vx -= 1.48 * velocity * nx; ball.vy -= 1.48 * velocity * ny;}
        return true;
    }
    function step(race) {
        if (race.done) return race;
        race.time += dt;
        const walls = segments(race), crossed = [];
        for (const ball of race.balls) {
            if (ball.done) continue;
            const before = ball.y;
            ball.vy = Math.min(ball.vy + 650 * dt, 540); ball.vx *= .999;
            ball.x += ball.vx * dt; ball.y += ball.vy * dt;
            for (const p of race.course.pins) if (Math.abs(ball.y - p.y) < 50 && hit(ball, p.x, p.y, p.r)) race.contacts++;
            for (const s of walls) {
                const dx = s.bx - s.ax, dy = s.by - s.ay;
                const t = clamp(((ball.x - s.ax) * dx + (ball.y - s.ay) * dy) / (dx * dx + dy * dy), 0, 1);
                const x = s.ax + t * dx, y = s.ay + t * dy;
                const sx = s.rotor ? -(y - s.rotor.y) * s.rotor.speed : 0, sy = s.rotor ? (x - s.rotor.x) * s.rotor.speed : 0;
                if (hit(ball, x, y, s.r, sx, sy)) race.contacts++;
            }
            ball.vx = clamp(ball.vx, -550, 550); ball.vy = clamp(ball.vy, -550, 540);
            if (ball.x < 28 + radius) {ball.x = 28 + radius; ball.vx = Math.abs(ball.vx) * .65;}
            if (ball.x > width - 28 - radius) {ball.x = width - 28 - radius; ball.vx = -Math.abs(ball.vx) * .65;}
            if (ball.y < -80) {ball.y = -80; ball.vy = Math.abs(ball.vy);}
            if (ball.y >= finish) {
                ball.done = true; ball.time = race.time - dt + dt * clamp((finish - before) / (ball.y - before || 1), 0, 1);
                ball.y = finish; crossed.push(ball);
            }
        }
        // Equal-mass pair impulses. IDs stay unique even when names repeat.
        for (let i = 0; i < race.balls.length; i++) for (let j = i + 1; j < race.balls.length; j++) {
            const a = race.balls[i], b = race.balls[j];
            if (a.done || b.done || Math.abs(a.y - b.y) > radius * 2) continue;
            const dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy);
            if (d >= radius * 2) continue;
            const nx = d > .00001 ? dx / d : 1, ny = d > .00001 ? dy / d : 0, overlap = (radius * 2 - d) / 2;
            a.x -= nx * overlap; a.y -= ny * overlap; b.x += nx * overlap; b.y += ny * overlap;
            const v = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
            if (v < 0) {const impulse = -.8 * v; a.vx -= impulse * nx; a.vy -= impulse * ny; b.vx += impulse * nx; b.vy += impulse * ny;}
            race.contacts++;
        }
        for (const ball of race.balls) ball.x = clamp(ball.x, 28 + radius, width - 28 - radius);
        crossed.sort((a, b) => a.time - b.time || a.id - b.id);
        race.arrivals.push(...crossed);
        if (race.arrivals.length === race.balls.length) race.done = true;
        if (race.time >= 180 && !race.done) {race.done = true; race.timedOut = true;}
        return race;
    }
    function winner(race, rule) {return rule === 'last' ? (race.done && !race.timedOut ? race.arrivals.at(-1) : null) : race.arrivals[0] || null;}
    return {width, finish, radius, dt, viewport, cameraTarget, followCamera, shuffle, create, step, segments, winner};
})();
if (typeof module !== 'undefined' && module.exports) module.exports = GogoMarbleRace;

if (typeof window !== 'undefined') window.createGogoPinball = function (bridge) {
    const $ = selector => document.querySelector(selector), engine = GogoMarbleRace;
    const canvas = $('#pb-board'), ctx = canvas.getContext('2d'), start = $('#pb-launch'), pause = $('#pb-pause');
    const colors = ['#f8c36b','#82dbba','#a8bcff','#ff9d99','#dec0ff','#f1df82','#7fd2e9','#ffb7db'];
    let race = null, active = false, phase = 'idle', frame = 0, last = 0, accumulator = 0, camera = {position:0,velocity:0}, cameraGoal = 0, speed = 1, rule = 'first', count = -1;
    let previous = [], renderAlpha = 1;
    let reduced = matchMedia('(prefers-reduced-motion: reduce)').matches;
    let ticket = null, conditionKey = '', generation = 0, connecting = false, view = engine.viewport(640,720);
    function label(ball) {return ball.name + ' · #' + (ball.id + 1);}
    function random() {const values = new Uint32Array(1); crypto.getRandomValues(values); return values[0] / 4294967296;}
    function controls() {
        const locked = phase === 'running' || phase === 'paused', loading = phase === 'loading';
        for (const id of ['#pb-map', '#pb-rule', '#pb-shuffle']) $(id).disabled = locked || loading || connecting;
        start.disabled = locked || loading || !race || connecting; start.textContent = phase === 'finished' ? '한 번 더 경주하기 ↗' : '경주 시작 ↗';
        $('#pb-reload').disabled = loading || connecting;
        $('#pb-recommend').disabled = connecting;
        $('#pb-reset').disabled = connecting;
        pause.disabled = !locked; pause.textContent = phase === 'paused' ? '계속하기 ▶' : '일시정지 Ⅱ';
        $('#pb-phase').textContent = {idle:'READY TO ROLL',loading:'APPLYING YOUR TRIP',running:'RACE IN PROGRESS',paused:'PAUSED',finished:'FINISH LINE'}[phase];
    }
    function board(seconds = 0) {
        if (!race) return;
        const w = engine.width, h = view.height;
        ctx.setTransform(view.scale,0,0,view.scale,0,0);
        ctx.clearRect(0, 0, w, h); ctx.fillStyle = '#142c2b'; ctx.fillRect(0, 0, w, h);
        // Interpolate only the drawing between physics steps; rankings use actual crossings.
        const visibleBalls = race.balls.map((b,i) => b.done ? b : {...b,
            x:previous[i].x + (b.x-previous[i].x)*renderAlpha,
            y:previous[i].y + (b.y-previous[i].y)*renderAlpha});
        const unfinished = visibleBalls.filter(b => !b.done);
        const lead = unfinished.length ? Math.max(...unfinished.map(b => b.y)) : engine.finish;
        cameraGoal = race.done && !race.timedOut ? Math.max(0,engine.finish+210-h) : engine.cameraTarget(lead,h,cameraGoal,reduced);
        camera = engine.followCamera(camera,cameraGoal,seconds,h,speed,reduced);
        ctx.save(); ctx.translate(0, -camera.position);
        ctx.fillStyle = '#264442';
        for (let y = Math.floor(camera.position / 40) * 40; y < camera.position + h; y += 40) for (let x = 40; x < w; x += 40) {ctx.beginPath(); ctx.arc(x, y, 1.5, 0, Math.PI * 2); ctx.fill();}
        ctx.strokeStyle = '#67938b'; ctx.lineWidth = 4;
        ctx.beginPath(); ctx.moveTo(28, -60); ctx.lineTo(28, engine.finish + 70); ctx.moveTo(w - 28, -60); ctx.lineTo(w - 28, engine.finish + 70); ctx.stroke();
        ctx.font = 'bold 13px sans-serif'; ctx.textAlign = 'left'; ctx.fillStyle = '#b5d0c7';
        for (const [text, y] of [['01 / THE DROP',220],['02 / SPIN & BOUNCE',740],['03 / SWITCHBACK',1120],['04 / THE GARDEN',1640],['05 / WINDING VALLEY',2230],['06 / TURNING TIDES',3650],['07 / LONG WAY HOME',5070],['08 / THE FINAL TURN',6640]]) ctx.fillText(text, 52, y);
        for (const p of race.course.pins) {ctx.beginPath(); ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2); ctx.fillStyle = '#8bb8a7'; ctx.fill(); ctx.strokeStyle = '#c8e3cd'; ctx.lineWidth = 2; ctx.stroke();}
        ctx.lineCap = 'round';
        for (const s of engine.segments(race, Math.max(0,race.time-engine.dt*(1-renderAlpha)))) {
            ctx.beginPath(); ctx.moveTo(s.ax, s.ay); ctx.lineTo(s.bx, s.by); ctx.strokeStyle = s.rotor ? '#edb47e' : '#7caaa0'; ctx.lineWidth = s.r * 2; ctx.stroke();
            if (s.rotor) {ctx.fillStyle = '#f9e7c0'; ctx.beginPath(); ctx.arc(s.rotor.x, s.rotor.y, 7, 0, Math.PI * 2); ctx.fill();}
        }
        for (let i = 0; i < 24; i++) for (let row = 0; row < 2; row++) {ctx.fillStyle = (i + row) % 2 ? '#183b35' : '#e4f0d2'; ctx.fillRect(32 + i * 24, engine.finish + row * 12, 24, 12);}
        ctx.fillStyle = '#e1efbd'; ctx.textAlign = 'center'; ctx.font = 'bold 24px sans-serif'; ctx.fillText('FINISH', 320, engine.finish - 24);
        for (const marble of visibleBalls) {
            const rank = marble.done ? race.arrivals.indexOf(marble) : -1;
            const b = marble.done ? {...marble, x: 80 + rank % 10 * 53, y: engine.finish + 58 + Math.floor(rank / 10) * 32} : marble;
            ctx.shadowColor = '#0005'; ctx.shadowBlur = 7; ctx.shadowOffsetY = 4;
            ctx.beginPath(); ctx.arc(b.x, b.y, engine.radius, 0, Math.PI * 2); ctx.fillStyle = colors[b.id % colors.length]; ctx.fill();
            ctx.shadowBlur = 0; ctx.shadowOffsetY = 0; ctx.strokeStyle = '#fff9'; ctx.lineWidth = 1.5; ctx.stroke();
            ctx.fillStyle = '#ffffffbb'; ctx.beginPath(); ctx.arc(b.x - 3, b.y - 4, 3, 0, Math.PI * 2); ctx.fill();
            {
                const shortName = [...b.name].length > 6 ? [...b.name].slice(0, 5).join('') + '…' : b.name;
                const caption = shortName + ' #' + (b.id + 1);
                ctx.font = 'bold 11px sans-serif'; ctx.textAlign = 'center'; ctx.lineWidth = 4; ctx.strokeStyle = '#142c2b';
                ctx.strokeText(caption, b.x, b.y - 19); ctx.fillStyle = '#f4f4df'; ctx.fillText(caption, b.x, b.y - 19);
            }
        }
        ctx.restore();
        // All racers remain visible on the minimap, including those behind the camera.
        {
            ctx.fillStyle = '#091e1de6'; ctx.fillRect(554, 16, 68, 230);
            ctx.strokeStyle = '#668b7b'; ctx.lineWidth = 1; ctx.strokeRect(560, 24, 56, 210);
            ctx.strokeStyle = '#d8e8b1'; ctx.strokeRect(560, 24 + camera.position / engine.finish * 210, 56, Math.min(h, engine.finish - camera.position) / engine.finish * 210);
            for (const b of unfinished) {ctx.fillStyle = colors[b.id % colors.length]; ctx.beginPath(); ctx.arc(562 + b.x / w * 52, 24 + Math.max(0, b.y) / engine.finish * 210, 2.5, 0, Math.PI * 2); ctx.fill();}
        }
    }
    function standings() {
        $('#pb-progress').textContent = race.arrivals.length + ' / ' + race.balls.length + ' 도착';
        if (count === race.arrivals.length) return;
        count = race.arrivals.length;
        const list = $('#pb-ranks'); list.replaceChildren();
        for (const [i, ball] of race.arrivals.entries()) {
            const item = document.createElement('li'), name = document.createElement('span'), time = document.createElement('small');
            name.textContent = (i + 1) + '. ' + label(ball); time.textContent = ball.time.toFixed(2) + '초'; item.append(name, time); list.append(item);
        }
        const winning = engine.winner(race, rule);
        if (winning) {
            $('#pb-result').hidden = false; $('#pb-winner').textContent = label(winning);
            $('#pb-result-note').textContent = rule === 'first' ? '가장 먼저 결승선을 통과했어요.' : '마지막으로 결승선을 통과했어요.';
            $('#pb-status').textContent = winning.name + ' 당첨! ' + (race.done ? '경주가 끝났어요.' : '나머지 구슬도 계속 달려요.');
            $('#pb-recommend').hidden = !race.done;
        }
    }
    function tick(now) {
        if (!active || !['running','finished'].includes(phase)) return;
        const seconds = last ? Math.max(0,Math.min((now-last)/1000,.05)) : 1/60; last = now;
        if (phase === 'running') {
            accumulator += seconds * speed;
            while (accumulator >= engine.dt && !race.done) {
                race.balls.forEach((b,i)=>{previous[i].x=b.x;previous[i].y=b.y;});
                engine.step(race); accumulator -= engine.dt;
            }
            renderAlpha = race.done ? 1 : Math.min(1,accumulator/engine.dt);
        }
        board(seconds); standings(); $('#pb-timer').textContent = race.time.toFixed(1) + 's';
        if (race.done && phase !== 'finished') {
            phase = 'finished'; controls(); count = -1; standings();
            if (race.timedOut) $('#pb-status').textContent = '180초 제한에 도달했어요. 미완주 구슬은 순위에서 제외하며, 마지막 도착자 추첨은 다시 경주해 주세요.';
        }
        if (phase === 'finished' && Math.abs(camera.position-cameraGoal)<.25 && Math.abs(camera.velocity)<.5) return;
        frame = requestAnimationFrame(tick);
    }
    function prepare() {
        if (!ticket) return;
        race = engine.create(ticket.entrants, $('#pb-map').value, random); camera = {position:0,velocity:0}; cameraGoal=0; count = -1;
        previous=race.balls.map(b=>({x:b.x,y:b.y}));renderAlpha=1;
        $('#pb-entries').textContent = ticket.entrants.length + '개 지역'; $('#pb-result').hidden = true; $('#pb-recommend').hidden = true; $('#pb-timer').textContent = '0.0s';
        $('#pb-error').textContent = ''; board(); standings();
    }
    function clearRace() {
        cancelAnimationFrame(frame); race = null; ticket = null; last = 0; accumulator = 0;
        ctx.clearRect(0,0,canvas.width,canvas.height); $('#pb-ranks').replaceChildren(); $('#pb-entrants').replaceChildren();
        $('#pb-result').hidden = true; $('#pb-recommend').hidden = true; $('#pb-progress').textContent = '후보 확인 중'; $('#pb-entries').textContent = '불러오는 중';
    }
    async function load() {
        const version = ++generation; clearRace(); connecting = false;
        conditionKey = bridge.marbleKey(); $('#pb-error').textContent = '';
        $('#pb-conditions').replaceChildren(...bridge.marbleConditionSummary().map(text => {const item=document.createElement('li');item.textContent=text;return item;}));
        if (!bridge.isReady()) {phase='idle'; $('#pb-status').textContent='여행 조건을 불러오고 있어요. 연결 오류가 있으면 상단에서 다시 연결해 주세요.'; controls(); return false;}
        phase='loading'; controls(); $('#pb-status').textContent='여행 조건에 맞는 참가 지역을 확인하고 있어요…';
        try {
            const response = await bridge.marbleRace();
            if(version!==generation || !active)return false;
            if(bridge.marbleKey()!==conditionKey){void load();return false;}
            if(!response.marbleToken || !Array.isArray(response.entrants) || !response.entrants.length || response.entrants.length>64)throw new Error('참가 지역을 확인하지 못했어요. 조건을 다시 적용해 주세요.');
            ticket=response; phase='idle'; rule=$('#pb-rule').value; prepare();
            $('#pb-entrants').replaceChildren(...ticket.entrants.map(entry=>{const item=document.createElement('li');item.textContent=entry.name;return item;}));
            $('#pb-status').textContent=ticket.entrants.length===1?'조건에 맞는 지역이 한 곳이에요. 이 지역으로 경주 후 추천을 확인할 수 있어요.':ticket.entrants.length+'개 지역이 준비됐어요. 여행 조건이 자동 적용되었습니다.';
            return true;
        } catch(error) {
            if(version!==generation)return false;
            phase='idle'; $('#pb-error').textContent=error.message||'참가 지역을 불러오지 못했어요.'; $('#pb-status').textContent='조건을 바꾸거나 다시 적용해 주세요.';
            $('#pb-progress').textContent='참가 지역 없음'; $('#pb-entries').textContent='0개 지역'; return false;
        } finally {if(version===generation)controls();}
    }
    function reset() {
        if(phase==='finished' || !ticket){void load();return;}
        cancelAnimationFrame(frame); phase = 'idle'; last = 0; accumulator = 0; rule = $('#pb-rule').value;
        $('#pb-status').textContent = '여행 조건에 맞춘 구슬이 준비됐어요. 실제 도착 순서로 당첨 지역을 정해요.';
        prepare(); controls();
    }
    start.addEventListener('click', async () => {
        if (!active || connecting || ['running','paused','loading'].includes(phase)) return;
        if(phase==='finished' || !ticket || Date.now()>=ticket.expiresAt || bridge.marbleKey()!==conditionKey){if(!await load())return;}
        rule = $('#pb-rule').value;
        if(!race)return;
        phase = 'running'; last = 0; accumulator = 0; controls(); $('#pb-status').textContent = '출발! ' + (rule === 'first' ? '첫 번째' : '마지막') + ' 도착자가 당첨돼요.'; frame = requestAnimationFrame(tick);
        $('.pb-stage').scrollIntoView({behavior: reduced ? 'instant' : 'smooth', block: 'start'});
    });
    pause.addEventListener('click', () => {
        if (phase === 'running') {phase = 'paused'; cancelAnimationFrame(frame); $('#pb-status').textContent = '경주를 잠시 멈췄어요.';}
        else if (phase === 'paused') {phase = 'running'; last = 0; $('#pb-status').textContent = '경주를 이어갑니다.'; frame = requestAnimationFrame(tick);}
        controls();
    });
    $('#pb-reset').addEventListener('click', reset);
    $('#pb-shuffle').addEventListener('click', () => {reset(); if (race) $('#pb-status').textContent = '출발 배치를 섞었어요. 이 배치로 경주를 시작해요.';});
    $('#pb-reload').addEventListener('click',()=>void load());
    $('#pb-recommend').addEventListener('click',async()=>{
        if(connecting || !ticket || !race?.done)return;
        if(bridge.marbleKey()!==conditionKey){void load();return;}
        const winning=engine.winner(race,rule);if(!winning)return;
        const version=generation;connecting=true;controls();$('#pb-error').textContent='';$('#pb-status').textContent=winning.name+'의 여행지를 추천하고 있어요…';
        try {
            const result=await bridge.recommend('ROULETTE',{marbleToken:ticket.marbleToken,winnerCode:winning.code});
            if(version!==generation || !active)return;
            if(!result.candidates?.length)throw new Error(result.emptyReason||'추천 장소가 없어요. 여행 조건을 변경해 주세요.');
            $('#pb-status').textContent=winning.name+'의 추천 여행지가 준비됐어요.';
            bridge.onResult(result);bridge.go('result');
        }catch(error){if(version===generation){$('#pb-error').textContent=error.message;$('#pb-status').textContent='같은 당첨 지역으로 추천을 다시 요청할 수 있어요.';}}
        finally{if(version===generation){connecting=false;controls();}}
    });
    $('#pb-map').addEventListener('change', reset); $('#pb-rule').addEventListener('change', reset);
    $('#pb-speed').addEventListener('change', () => {speed = Number($('#pb-speed').value);});
    $('#pb-calm').checked = reduced;
    $('#pb-calm').addEventListener('change', () => {reduced = $('#pb-calm').checked; board();});
    document.addEventListener('visibilitychange', () => {if (document.hidden && phase === 'running') {phase = 'paused'; cancelAnimationFrame(frame); controls(); $('#pb-status').textContent = '다른 화면으로 이동하여 일시정지했어요. 계속하기를 눌러 주세요.';}});
    window.addEventListener('pagehide', () => {cancelAnimationFrame(frame); if (phase === 'running') phase = 'paused'; controls();});
    function resize() {
        const bounds=canvas.getBoundingClientRect();if(!bounds.width||!bounds.height)return;
        view=engine.viewport(bounds.width,bounds.height,Math.min(window.devicePixelRatio||1,2));
        canvas.width=view.pixelWidth;canvas.height=view.pixelHeight;board();
    }
    new ResizeObserver(resize).observe(canvas);
    return {refresh() {if(active && bridge.isReady() && (bridge.marbleKey()!==conditionKey || (!ticket && phase!=='loading' && !$('#pb-error').textContent)))void load();}, reset,
        enter(value) {
            if(active===value)return;active=value;
            if(active){resize();if(!ticket||bridge.marbleKey()!==conditionKey||Date.now()>=ticket.expiresAt)void load();else {controls();board();if(phase==='finished'){last=0;frame=requestAnimationFrame(tick);}}}
            else {generation++;connecting=false;cancelAnimationFrame(frame);if(phase==='running')phase='paused';if(phase==='loading')phase='idle';controls();}
        }};
};
