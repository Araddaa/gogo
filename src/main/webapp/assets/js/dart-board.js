'use strict';

// 다트 여행 지도의 조준선과 비행 연출만 맡는다. 손 떨림·판정·티켓·여권은 서버(DartServlet)가 정하고 JSP 조각으로 돌려준다.
// JavaScript가 없어도 '운에 맡기고 한 발' 폼과 티켓 고르기 폼으로 게임이 진행된다.
(() => {
    const page = document.querySelector('[data-dart-board]');
    if (!page) return;
    const $ = (selector, root = document) => root.querySelector(selector);
    const context = document.body.dataset.context || '';
    const svg = $('#db-map'), aim = $('#db-aim'), lineX = $('#db-aim-x'), lineY = $('#db-aim-y'), dot = $('#db-aim-dot'), dart = $('#db-flying');
    const button = $('#db-aim-button'), live = $('#db-live');
    const W = parseFloat(page.dataset.width), H = parseFloat(page.dataset.height), csrf = page.dataset.csrf;
    const SPEED = { slow: 260, normal: 430, fast: 680 }[page.dataset.speed] || 430; // SVG 단위/초 (지도 가로 1000)
    const calm = matchMedia('(prefers-reduced-motion: reduce)');
    let dartsLeft = Number(page.dataset.dartsLeft), phase = 'ready', x = 0, y = 0, frame = 0, started = 0;

    // 조준선은 가장자리 5%를 뺀 구간을 일정한 속도로 오간다. 시작 위치는 매번 달라서 첫 멈춤을 외울 수 없다.
    const sweep = (seconds, size) => { const min = size * .05, span = size * .9, d = (seconds * SPEED) % (span * 2); return min + (d < span ? d : span * 2 - d); };

    function label(text, key) {
        button.replaceChildren(text);
        if (key) { const k = document.createElement('kbd'); k.textContent = key; button.append(k); }
    }
    function ready() {
        phase = 'ready'; cancelAnimationFrame(frame);
        aim.classList.remove('on', 'crossed'); svg.classList.remove('aiming'); lineY.style.visibility = 'hidden';
        button.hidden = false;
        if (dartsLeft > 0) { button.disabled = false; label(dartsLeft === 3 ? '조준 시작' : `${4 - dartsLeft}번째 다트 조준`, 'Space'); }
        else { button.disabled = true; label('세 발을 모두 던졌어요 · 티켓을 골라주세요'); }
    }
    function startX() {
        phase = 'x'; started = performance.now() - Math.random() * 6000;
        aim.classList.add('on'); aim.classList.remove('crossed'); svg.classList.add('aiming');
        lineX.classList.remove('locked'); lineY.classList.remove('locked'); lineY.style.visibility = 'hidden';
        label('여기서 가로 멈춤', 'Space'); live.textContent = '세로 조준선이 좌우로 움직여요. 원하는 곳에서 멈추세요.';
        tick();
    }
    function tick() {
        cancelAnimationFrame(frame);
        frame = requestAnimationFrame(now => {
            const seconds = (now - started) / 1000;
            if (phase === 'x') { x = sweep(seconds, W); lineX.setAttribute('x1', x); lineX.setAttribute('x2', x); }
            if (phase === 'y') { y = sweep(seconds, H); lineY.setAttribute('y1', y); lineY.setAttribute('y2', y); }
            if (phase === 'x' || phase === 'y') tick();
        });
    }
    function press() {
        if (phase === 'ready' && dartsLeft > 0) startX();
        else if (phase === 'x') {
            phase = 'y'; started = performance.now() - Math.random() * 6000;
            lineX.classList.add('locked'); lineY.style.visibility = 'visible';
            label('여기서 세로 멈춤 · 던지기', 'Space'); live.textContent = '이번엔 가로 조준선이 위아래로 움직여요.';
            tick();
        } else if (phase === 'y') {
            phase = 'throwing'; cancelAnimationFrame(frame); lineY.classList.add('locked');
            dot.setAttribute('cx', x); dot.setAttribute('cy', y); aim.classList.add('crossed');
            send({ x: x.toFixed(1), y: y.toFixed(1) });
        }
    }

    async function send(params) {
        phase = 'throwing'; button.disabled = true; label('슝—'); live.textContent = '다트가 날아가요…';
        let html;
        try {
            const response = await fetch(context + '/dart/throw', {
                method: 'POST', credentials: 'same-origin', headers: { 'X-Requested-With': 'fetch' },
                body: new URLSearchParams({ _csrf: csrf, ...params })
            });
            html = await response.text();
            if (!response.ok) throw new Error(html || '다트를 던지지 못했어요. 다시 시도해 주세요.');
        } catch (error) {
            live.textContent = error.message === 'Failed to fetch' ? '서버에 연결하지 못했어요. 잠시 후 다시 던져주세요.' : error.message;
            ready(); return;
        }
        const doc = new DOMParser().parseFromString(html, 'text/html'), result = doc.getElementById('db-throw');
        await fly({ x: parseFloat(result.dataset.x), y: parseFloat(result.dataset.y) });
        aim.classList.remove('on', 'crossed');
        $('#db-marks').replaceWith(document.importNode(doc.getElementById('db-marks'), true));
        $('#db-panel').replaceWith(document.importNode(doc.getElementById('db-panel'), true));
        $('#db-marks .db-mark:last-child')?.classList.add('pop');
        $('#db-panel .db-ticket:last-child')?.classList.add('fresh');
        if (result.dataset.hit === 'true') {
            const district = svg.querySelector(`path[data-code="${CSS.escape(result.dataset.code)}"]`);
            district?.classList.add('picked', 'flash');
        }
        dartsLeft = Number(result.dataset.dartsLeft);
        $('.db-lucky').disabled = dartsLeft <= 0;
        live.textContent = result.textContent;
        ready();
    }

    // 오른쪽 아래 모서리에서 조준점까지 포물선으로 날아와 꽂힌다.
    function fly(to) {
        if (calm.matches) return Promise.resolve();
        const from = { x: W * .96, y: H * 1.02 }, duration = 620;
        dart.setAttribute('visibility', 'visible');
        return new Promise(resolve => {
            const t0 = performance.now();
            const step = now => {
                const t = Math.min(1, (now - t0) / duration), e = 1 - (1 - t) ** 2.4;
                const px = from.x + (to.x - from.x) * e, py = from.y + (to.y - from.y) * e - Math.sin(Math.PI * t) * H * .12;
                const angle = Math.atan2(to.x - from.x, -(to.y - from.y) + Math.cos(Math.PI * t) * H * .3) * 180 / Math.PI;
                const scale = 2.2 - 1.8 * e;
                // 다트 심볼은 2배 크기로 그려져 촉이 (0, -92)에 있다. 촉이 조준점에 닿도록 옮긴다.
                dart.setAttribute('transform', `translate(${px} ${py}) rotate(${angle}) translate(0 ${92 * scale}) scale(${scale})`);
                if (t < 1) requestAnimationFrame(step);
                else { dart.setAttribute('visibility', 'hidden'); resolve(); }
            };
            requestAnimationFrame(step);
        });
    }

    button.addEventListener('click', press);
    svg.addEventListener('pointerdown', event => {
        if (event.button !== 0 || !['ready', 'x', 'y'].includes(phase) || dartsLeft <= 0) return;
        event.preventDefault(); press();
    });
    document.addEventListener('keydown', event => {
        if (event.code !== 'Space' || event.repeat || event.ctrlKey || event.altKey || event.metaKey) return;
        if (event.target.closest('button, a, input, select, textarea, [contenteditable]')) return;
        event.preventDefault(); press();
    });
    document.addEventListener('submit', event => {
        if (!event.target.matches('[data-lucky]')) return;
        event.preventDefault();
        if (phase === 'throwing' || dartsLeft <= 0) return;
        cancelAnimationFrame(frame); aim.classList.remove('on', 'crossed');
        send({ lucky: '1' });
    });
    ready();
})();
