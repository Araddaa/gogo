'use strict';

// 다트 여행 지도의 당겨서 던지기 조작과 비행 연출만 맡는다. 손 떨림·판정·티켓·여권은 서버(DartServlet)가 정하고 JSP 조각으로 돌려준다.
// JavaScript가 없어도 '운에 맡기고 한 발' 폼과 티켓 고르기 폼으로 게임이 진행된다.
const GogoDartAim = (() => {
    const MAX_ANGLE = 60 * Math.PI / 180;
    /**
     * 새총처럼 당긴 만큼(dx, dy: 다트를 잡은 곳에서 끌어간 거리) 반대 방향으로 조준한다.
     * 아래로 길게 당길수록 멀리, 오른쪽으로 당기면 왼쪽으로 날아간다. 좌우는 ±60°까지.
     */
    function aim(dx, dy, minPull, maxPull) {
        const length = Math.hypot(dx, dy), k = length > maxPull ? maxPull / length : 1;
        const pullX = dx * k, pullY = dy * k;
        const angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, Math.atan2(-pullX || 0, Math.max(pullY, 1e-9))));
        const power = Math.max(0, Math.min(1, (Math.hypot(pullX, pullY) - minPull) / (maxPull - minPull)));
        return { pullX, pullY, angle, power, valid: length >= minPull && pullY > minPull / 2 };
    }
    /** 발사대(home)에서 angle 방향으로 near~far 사이 거리만큼. 지도 밖으로 나가지 않게 가장자리에서 멈춘다. */
    function target(home, shot, near, far, width, height) {
        const distance = near + (far - near) * shot.power;
        return {
            x: Math.max(4, Math.min(width - 4, home.x + Math.sin(shot.angle) * distance)),
            y: Math.max(4, Math.min(height - 4, home.y - Math.cos(shot.angle) * distance))
        };
    }
    return { MAX_ANGLE, aim, target };
})();
if (typeof module !== 'undefined' && module.exports) module.exports = GogoDartAim;

if (typeof document !== 'undefined') (() => {
    const page = document.querySelector('[data-dart-board]');
    if (!page) return;
    const $ = (selector, root = document) => root.querySelector(selector);
    const context = document.body.dataset.context || '';
    const svg = $('#db-map'), launch = $('#db-launch'), ready = $('#db-ready'), flying = $('#db-flying');
    const aimGroup = $('#db-aim'), aimLine = $('#db-aim-line'), aimDot = $('#db-aim-dot'), aimCross = $('#db-aim-cross');
    const power = $('#db-power'), bandL = $('#db-band-l'), bandR = $('#db-band-r'), hint = $('#db-launch-hint'), live = $('#db-live');
    const W = parseFloat(page.dataset.width), H = parseFloat(page.dataset.height), csrf = page.dataset.csrf;
    // 고른 시·도를 지도 칸에 확대한 변환. 화면 좌표와 서버가 판정하는 원래 지도 좌표를 오간다.
    const zoom = page.dataset.zoom ? { s: +page.dataset.zoom, ox: +page.dataset.zoomOx, oy: +page.dataset.zoomOy, tx: +page.dataset.zoomTx, ty: +page.dataset.zoomTy } : null;
    const zoomPoint = p => zoom ? { x: zoom.tx + zoom.s * (p.x - zoom.ox), y: zoom.ty + zoom.s * (p.y - zoom.oy) } : p;
    const unzoomPoint = p => zoom ? { x: zoom.ox + (p.x - zoom.tx) / zoom.s, y: zoom.oy + (p.y - zoom.ty) / zoom.s } : p;
    const home = { x: parseFloat(page.dataset.homeX), y: parseFloat(page.dataset.homeY) };
    const MIN_PULL = 30, MAX_PULL = 260;                         // 지도 단위 (화면에서 약 12~110px)
    const NEAR = 190, FAR = Math.hypot(W / 2, home.y) * .99;     // 가장 약하게: 발사대 바로 위, 가장 세게: 지도 위쪽 모서리
    const VISUAL = 110;                                          // 당길 때 다트가 실제로 뒤로 물러나는 최대 거리
    const calm = matchMedia('(prefers-reduced-motion: reduce)');
    let dartsLeft = Number(page.dataset.dartsLeft), drag = null, keyShot = null, busy = false, lastTick = -1;
    // 눈가리개 모드: 던지기 전마다 지도를 PEEK초 보여주고 가린다. 판정은 그대로 서버가 한다.
    const blindButton = $('#db-blind'), BLIND_KEY = 'gogoDartBlind', PEEK = 2;
    let blind = false, peeking = false, peekTimer = null;
    // 지도 돌리기 모드: 지도가 계속 빙글빙글 돈다. 다트가 날아가는 동안에도 돌아서, 꽂힐 때의 각도로 원래 지도 좌표를 계산해 서버에 보낸다.
    const spinButton = $('#db-spin'), world = $('#db-world'), spinLayer = $('#db-spin-layer'), spinSvg = $('#db-spin-svg'), SPIN_KEY = 'gogoDartSpin';
    const SPIN_SPEED = 30;     // 초당 회전 각도 (12초에 한 바퀴)
    const SPIN_SCALE = .8;     // 돌 때 지도 모서리가 덜 잘리게 살짝 줄인다
    const SPIN_PAD = 320;      // 도는 층을 지도 네모 틀보다 이만큼 넓게 잡아, 돌려도 북한·일본 땅이 모서리에서 잘려 보이지 않게
    const LATENCY = 120;       // 서버에 다녀오는 데 걸린다고 보는 시간(ms). 꽂히는 순간의 각도를 예상할 때 쓴다.
    let spin = false, spinStart = 0, spinFrame = 0;

    function toMap(event) {
        const point = svg.createSVGPoint(); point.x = event.clientX; point.y = event.clientY;
        return point.matrixTransform(svg.getScreenCTM().inverse());
    }
    function placeReady(shot) {
        const k = shot ? VISUAL / MAX_PULL : 0, x = home.x + (shot ? shot.pullX * k : 0), y = home.y + (shot ? shot.pullY * k : 0);
        const angle = shot ? shot.angle * 180 / Math.PI : 0, rad = shot ? shot.angle : 0;
        ready.setAttribute('transform', `translate(${x} ${y}) rotate(${angle})`);
        // 고무줄은 양쪽 기둥에서 다트 꼬리(다트 중심에서 뒤로 88)까지 잇는다.
        const tailX = x - Math.sin(rad) * 88, tailY = y + Math.cos(rad) * 88;
        for (const band of [bandL, bandR]) { band.setAttribute('x2', tailX); band.setAttribute('y2', tailY); }
        power.style.strokeDasharray = `${shot && shot.valid ? Math.round(shot.power * 100) : 0} 100`;
        power.classList.toggle('strong', !!shot && shot.power > .75);
        if (!shot || !shot.valid || (blind && !peeking)) { aimGroup.classList.remove('on'); return; }
        const t = GogoDartAim.target(home, shot, NEAR, FAR, W, H);
        aimGroup.classList.add('on');
        aimLine.setAttribute('x1', x + Math.sin(rad) * 92); aimLine.setAttribute('y1', y - Math.cos(rad) * 92); // 다트 촉에서 시작
        aimLine.setAttribute('x2', t.x); aimLine.setAttribute('y2', t.y);
        aimDot.setAttribute('cx', t.x); aimDot.setAttribute('cy', t.y);
        aimCross.setAttribute('transform', `translate(${t.x} ${t.y})`);
        return t;
    }
    function status(text) { live.textContent = text; }
    function canThrow() { return dartsLeft > 0 && !busy && !peeking; }
    function syncReady() {
        ready.classList.toggle('spent', dartsLeft <= 0);
        launch.classList.toggle('done', dartsLeft <= 0);
        // 안내는 발사대 왼쪽, 남은 다트 수는 오른쪽에 나눠 둬서 가운데 발사대에 가려지지 않게 한다.
        hint.textContent = dartsLeft <= 0 ? '세 발을 모두 던졌어요' : peeking ? '지도를 외우는 중…' : '↓ 다트를 잡아 당겼다 놓기';
        const count = $('#db-launch-count'); if (count) count.textContent = dartsLeft <= 0 ? '티켓을 골라주세요 →' : `남은 다트 ${dartsLeft}`;
        const lucky = $('.db-lucky'); if (lucky) lucky.disabled = dartsLeft <= 0 || busy || peeking;
    }

    // ------------------------------------------------------------------ blindfold: 3초 보여주고 가리기

    function stopPeek() { clearInterval(peekTimer); clearTimeout(peekTimer); peekTimer = null; }
    /** 지도를 PEEK초 보여준 뒤 천으로 덮는다. 다트를 다 던졌으면 가리지 않고 결과를 보여준다. */
    function peek() {
        stopPeek();
        svg.classList.remove('blind');
        if (!blind || dartsLeft <= 0) { peeking = false; svg.classList.remove('peeking'); syncReady(); return; }
        peeking = true; svg.classList.add('peeking'); syncReady();
        let left = PEEK;
        status(`지도를 잘 외워두세요… ${left}`);
        peekTimer = setInterval(() => {
            left--;
            if (left > 0) { status(`지도를 잘 외워두세요… ${left}`); return; }
            stopPeek();
            peeking = false; svg.classList.remove('peeking'); svg.classList.add('blind'); syncReady();
            status('눈을 가렸어요! 기억을 믿고 당겼다 놓아보세요.');
        }, 1000);
    }
    function setBlind(on) {
        if (busy) return;
        blind = on;
        blindButton.setAttribute('aria-pressed', String(on));
        blindButton.textContent = on ? '🙈 눈 가리는 중 🙈' : '🙈 눈 가리고 고고 🙈';
        try { on ? sessionStorage.setItem(BLIND_KEY, '1') : sessionStorage.removeItem(BLIND_KEY); } catch (e) { /* 저장 못 해도 이번 화면에선 동작 */ }
        if (on) { cancel(); keyShot = null; placeReady(null); peek(); }
        else { stopPeek(); peeking = false; svg.classList.remove('blind', 'peeking'); syncReady(); status('눈가리개를 벗었어요. 지도를 보며 던져요.'); }
    }

        // ------------------------------------------------------------------ spin: 지도 돌리기

    /** time(ms) 순간의 지도 회전 각도. */
    function spinAngle(time) { return (time - spinStart) / 1000 * SPIN_SPEED; }
    /** time(ms) 순간의 지도 회전. 꺼져 있거나 다 던졌으면 회전 없음. */
    function spinMatrix(time) {
        if (!spin || dartsLeft <= 0) return new DOMMatrix();
        const cx = W / 2, cy = H / 2;
        return new DOMMatrix().translateSelf(cx, cy).rotateSelf(spinAngle(time)).scaleSelf(SPIN_SCALE).translateSelf(-cx, -cy);
    }
    // 진짜 지도 묶음(시·군·구, 경계선, 도장)을 돌리는 동안만 따로 떼어낸 층(spinLayer 안의 spinSvg)으로 옮긴다.
    // 그 층(div)을 통째로 돌리면 그래픽 카드가 처리해서, 매 프레임 경계선 500여 개를 다시 그리지 않아 가볍다.
    const worldHome = world.parentNode, worldNext = world.nextSibling;
    function drawSpin(time) { spinLayer.style.transform = `rotate(${spinAngle(time)}deg) scale(${SPIN_SCALE})`; }
    /** 떼어낸 층을 원래 지도 자리(화면 좌표)에 정확히 겹친다. */
    function placeSpinLayer() {
        const m = svg.getScreenCTM(), frame = spinLayer.parentElement.getBoundingClientRect();
        Object.assign(spinLayer.style, { left: `${m.e - SPIN_PAD * m.a - frame.left}px`, top: `${m.f - SPIN_PAD * m.d - frame.top}px`,
            width: `${(W + SPIN_PAD * 2) * m.a}px`, height: `${(H + SPIN_PAD * 2) * m.d}px` });
    }
    function showSpinLayer(on) {
        if (on) { placeSpinLayer(); spinSvg.append(world); spinLayer.hidden = false; }
        else { worldHome.insertBefore(world, worldNext); spinLayer.hidden = true; spinLayer.style.transform = ''; }
    }
    function spinLoop(time) {
        if (!spin || dartsLeft <= 0) { spinFrame = 0; showSpinLayer(false); return; }   // 세 발 다 던지면 멈추고 똑바로
        drawSpin(time);
        spinFrame = requestAnimationFrame(spinLoop);
    }
    /** 화면에서 조준한 점 → time 순간의 원래 지도 좌표. 서버는 원래 지도로 판정한다. */
    function toWorld(p, time) {
        const q = spinMatrix(time).inverse().transformPoint(new DOMPoint(p.x, p.y));
        const w = unzoomPoint({ x: q.x, y: q.y });
        return { x: Math.max(0, Math.min(W, w.x)), y: Math.max(0, Math.min(H, w.y)) };
    }
    /** 원래 지도 좌표 → time 순간의 화면 좌표. 날아가는 다트가 돌고 있는 도장 자리에 꽂히게 한다. */
    function toScreen(p, time) { const z = zoomPoint(p); const q = spinMatrix(time).transformPoint(new DOMPoint(z.x, z.y)); return { x: q.x, y: q.y }; }
    function setSpin(on) {
        if (busy) return;
        spin = on;
        spinButton.setAttribute('aria-pressed', String(on));
        spinButton.textContent = on ? '🌀 지도 도는 중 🌀' : '🌀 지도 돌리고 고고 🌀';
        try { on ? sessionStorage.setItem(SPIN_KEY, '1') : sessionStorage.removeItem(SPIN_KEY); } catch (e) { /* 저장 못 해도 이번 화면에선 동작 */ }
        cancel(); keyShot = null; placeReady(null);
        if (on) {
            if (dartsLeft <= 0) return;
            if (!blind) status('🌀 지도가 돌기 시작했어요! 다트가 날아가는 동안에도 도니까 미리 노려보세요.');
            spinStart = performance.now();
            showSpinLayer(true); drawSpin(spinStart);
            if (!spinFrame) spinFrame = requestAnimationFrame(spinLoop);
        } else {
            cancelAnimationFrame(spinFrame); spinFrame = 0; showSpinLayer(false);
            if (!blind) status('지도를 멈췄어요.');
        }
    }
    // ------------------------------------------------------------------ pointer: grab, pull, release

    function grab(event) {
        if (event.button !== 0 || !event.isPrimary || drag || !canThrow()) return;
        event.preventDefault();
        keyShot = null;
        drag = { id: event.pointerId, start: toMap(event), shot: null };
        svg.setPointerCapture(event.pointerId);
        svg.classList.add('pulling'); lastTick = -1;
        status('뒤로 당겨서 조준하고, 손을 놓으면 날아가요.');
    }
    function pull(event) {
        if (!drag || event.pointerId !== drag.id) return;
        const p = toMap(event);
        drag.shot = GogoDartAim.aim(p.x - drag.start.x, p.y - drag.start.y, MIN_PULL, MAX_PULL);
        placeReady(drag.shot);
        const tick = Math.floor(drag.shot.power * 5);
        if (drag.shot.valid && tick !== lastTick) { lastTick = tick; if (navigator.vibrate && event.pointerType === 'touch') navigator.vibrate(6); }
    }
    function release(event) {
        if (!drag || event.pointerId !== drag.id) return;
        pull(event);
        const shot = drag.shot; endDrag();
        if (!shot || !shot.valid) { placeReady(null); status('조금 더 아래로 당겼다가 놓아보세요.'); return; }
        throwShot(shot);
    }
    function endDrag() {
        if (!drag) return;
        if (svg.hasPointerCapture(drag.id)) svg.releasePointerCapture(drag.id);
        drag = null; svg.classList.remove('pulling');
    }
    function cancel() {
        if (!drag) return;
        endDrag(); placeReady(null); status('던지기를 취소했어요. 다시 잡아 당겨보세요.');
    }

    // ------------------------------------------------------------------ throw

    function throwShot(shot) {
        const target = GogoDartAim.target(home, shot, NEAR, FAR, W, H);
        const k = VISUAL / MAX_PULL, from = { x: home.x + shot.pullX * k, y: home.y + shot.pullY * k };
                // 지도가 도는 중이면, 다트가 꽂힐 순간(서버 왕복 + 비행 시간 뒤)의 지도 각도로 원래 좌표를 계산한다.
        const aim = toWorld(target, performance.now() + LATENCY + flightTime(from, target));
        send({ x: aim.x.toFixed(1), y: aim.y.toFixed(1) }, from);
    }
    async function send(params, from) {
        busy = true; syncReady(); status('슝— 다트가 날아가요!');
        let html;
        try {
            const response = await fetch(context + '/dart/throw', {
                method: 'POST', credentials: 'same-origin', headers: { 'X-Requested-With': 'fetch' },
                body: new URLSearchParams({ _csrf: csrf, ...params })
            });
            html = await response.text();
            if (!response.ok) throw new Error(html || '다트를 던지지 못했어요. 다시 시도해 주세요.');
        } catch (error) {
            busy = false; placeReady(null); syncReady();
            status(error.message === 'Failed to fetch' ? '서버에 연결하지 못했어요. 잠시 후 다시 던져주세요.' : error.message);
            return;
        }
        const doc = new DOMParser().parseFromString(html, 'text/html'), result = doc.getElementById('db-throw');
        ready.setAttribute('visibility', 'hidden'); aimGroup.classList.remove('on');
        placeReady(null);
        const hit = { x: parseFloat(result.dataset.x), y: parseFloat(result.dataset.y) };
        await fly(from || { ...home }, now => toScreen(hit, now));   // 도는 지도 위 도장 자리를 따라가며 꽂힌다
        svg.classList.remove('blind');   // 눈가리개를 벗고 어디에 꽂혔는지 공개
        $('#db-marks').replaceWith(document.importNode(doc.getElementById('db-marks'), true));
        $('#db-panel').replaceWith(document.importNode(doc.getElementById('db-panel'), true));
        $('#db-marks .db-mark:last-child')?.classList.add('pop');
        $('#db-panel .db-ticket:last-child')?.classList.add('fresh');
                const ticketList = $('#db-panel .db-ticket-list'); if (ticketList) ticketList.scrollLeft = ticketList.scrollWidth;   // 방금 받은 티켓이 보이게
        if (result.dataset.hit === 'true') world.querySelector(`path[data-code="${CSS.escape(result.dataset.code)}"]`)?.classList.add('picked', 'flash');
        dartsLeft = Number(result.dataset.dartsLeft);
        status(result.textContent);
        busy = false;
        ready.setAttribute('visibility', 'visible');
        // 눈가리개 모드면 결과를 잠깐 읽게 한 뒤 다음 다트를 위해 다시 3초 보여주고 가린다.
        if (blind && dartsLeft > 0) { peeking = true; peekTimer = setTimeout(peek, 2200); }
        syncReady();
        // 다음 다트 장전. 위치는 transform 속성이 정하므로 투명도만 애니메이션한다.
        if (dartsLeft > 0 && !calm.matches) ready.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 320, easing: 'ease-out' });
    }

    // 손을 떠난 다트가 포물선을 그리며 작아지다가 꽂힌다.
        /** 다트가 날아가는 시간(ms). 움직임 줄이기 설정이면 날지 않고 바로 꽂힌다. */
    function flightTime(from, to) { return calm.matches ? 0 : 480 + Math.hypot(to.x - from.x, to.y - from.y) * .22; }

    // 손을 떠난 다트가 포물선을 그리며 작아지다가 꽂힌다. target은 고정된 점이거나, 시각마다 바뀌는 점(도는 지도)을 돌려주는 함수다.
    function fly(from, target) {
        if (calm.matches) return Promise.resolve();
        const destAt = typeof target === 'function' ? target : () => target;
        const first = destAt(performance.now());
        const duration = flightTime(from, first), arc = 60 + Math.hypot(first.x - from.x, first.y - from.y) * .12;
        flying.setAttribute('visibility', 'visible');
        return new Promise(resolve => {
            const t0 = performance.now();
            let to = first;
            const at = t => {
                const e = 1 - (1 - t) ** 2.2;
                return { x: from.x + (to.x - from.x) * e, y: from.y + (to.y - from.y) * e - Math.sin(Math.PI * t) * arc };
            };
            const step = now => {
                to = destAt(now);
                const t = Math.min(1, (now - t0) / duration), p = at(t), q = at(Math.min(1, t + .02));
                const angle = t < 1 ? Math.atan2(q.x - p.x, -(q.y - p.y)) * 180 / Math.PI : 0;
                const scale = 1 - .6 * t;
                // 다트 심볼은 2배 크기로 그려져 촉이 (0, -92)에 있다. 촉이 궤적 위에 오도록 옮긴다.
                flying.setAttribute('transform', `translate(${p.x} ${p.y}) rotate(${angle}) translate(0 ${92 * scale}) scale(${scale})`);
                if (t < 1) requestAnimationFrame(step);
                else { flying.setAttribute('visibility', 'hidden'); resolve(); }
            };
            requestAnimationFrame(step);
        });
    }

    // ------------------------------------------------------------------ keyboard

    function keydown(event) {
        if (event.ctrlKey || event.altKey || event.metaKey) return;
        if (event.key === 'Escape') { if (drag) cancel(); else if (keyShot) { keyShot = null; placeReady(null); } return; }
        if (event.target.closest('button, a, input, select, textarea, [contenteditable]')) return;
        const step = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, 1], ArrowDown: [0, -1] }[event.key];
        if (step && canThrow() && !drag) {
            event.preventDefault();
            keyShot ||= { angle: 0, power: .5 };
            keyShot.angle = Math.max(-GogoDartAim.MAX_ANGLE, Math.min(GogoDartAim.MAX_ANGLE, keyShot.angle + step[0] * 3 * Math.PI / 180));
            keyShot.power = Math.max(0, Math.min(1, keyShot.power + step[1] * .04));
            const length = MIN_PULL + keyShot.power * (MAX_PULL - MIN_PULL);
            placeReady({ ...keyShot, pullX: -Math.sin(keyShot.angle) * length, pullY: Math.cos(keyShot.angle) * length, valid: true });
            status(`방향 ${Math.round(keyShot.angle * 180 / Math.PI)}°, 세기 ${Math.round(keyShot.power * 100)}%. Space로 던져요.`);
            return;
        }
        if ((event.code === 'Space' || event.key === 'Enter') && !event.repeat && keyShot && canThrow()) {
            event.preventDefault();
            const length = MIN_PULL + keyShot.power * (MAX_PULL - MIN_PULL);
            const shot = { ...keyShot, pullX: -Math.sin(keyShot.angle) * length, pullY: Math.cos(keyShot.angle) * length, valid: true };
            keyShot = null; throwShot(shot);
        }
    }

    launch.addEventListener('pointerdown', grab);
    ready.addEventListener('pointerdown', grab);
    svg.addEventListener('pointermove', pull);
    svg.addEventListener('pointerup', release);
    svg.addEventListener('pointercancel', cancel);
    svg.addEventListener('lostpointercapture', event => { if (drag && event.pointerId === drag.id) cancel(); });
    // iOS Safari는 SVG 요소의 touch-action을 무시할 때가 있어, 당기는 동안에는 스크롤을 직접 막는다.
    svg.addEventListener('touchmove', event => { if (drag) event.preventDefault(); }, { passive: false });
    window.addEventListener('blur', cancel);
    document.addEventListener('keydown', keydown);
    document.addEventListener('submit', event => {
        if (!event.target.matches('[data-lucky]')) return;
        event.preventDefault();
        if (!canThrow()) return;
        cancel(); keyShot = null; placeReady(null);
        send({ lucky: '1' }, { ...home });
    });
    if (blindButton) {
        blindButton.hidden = false;   // JavaScript가 있을 때만 쓸 수 있는 모드
        blindButton.addEventListener('click', () => setBlind(!blind));
        let saved = false;
        try { saved = sessionStorage.getItem(BLIND_KEY) === '1'; } catch (e) { /* 무시 */ }
        if (saved && dartsLeft > 0) setBlind(true);
    }
        window.addEventListener('resize', () => { if (!spinLayer.hidden) placeSpinLayer(); });
    if (spinButton && world && spinLayer && spinSvg) {
        spinSvg.setAttribute('viewBox', `${-SPIN_PAD} ${-SPIN_PAD} ${W + SPIN_PAD * 2} ${H + SPIN_PAD * 2}`);
        spinButton.hidden = false;   // JavaScript가 있을 때만 쓸 수 있는 모드
        spinButton.addEventListener('click', () => setSpin(!spin));
        let saved = false;
        try { saved = sessionStorage.getItem(SPIN_KEY) === '1'; } catch (e) { /* 무시 */ }
        if (saved && dartsLeft > 0) setSpin(true);
    }
    placeReady(null); syncReady();
})();