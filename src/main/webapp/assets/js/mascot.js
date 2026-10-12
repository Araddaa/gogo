'use strict';
// 감감은 화면 가장자리를 산책한다. 대화는 별도 모듈이 처리하며 계정 정보는 읽지 않는다.
(() => {
    if (document.getElementById('gm-roamer')) return;
    const context = document.currentScript?.dataset.context ?? '';
    const storageKey = 'gogo.mascot.v1';
    const motion = matchMedia('(prefers-reduced-motion: reduce)');
    const small = matchMedia('(max-width: 760px)');
    let settings = { paused: false, hidden: false };
    try {
        const saved = JSON.parse(localStorage.getItem(storageKey));
        if (saved) settings = { paused: saved.paused === true, hidden: saved.hidden === true };
    } catch { /* 브라우저 저장이 막혀도 동작한다. */ }
    let x = 20, y = 20, destination, frame = 0, lastFrame = 0, nextWalk, bubbleTimer, reactionTimer;
    let menuOpen = false, hovering = false, reacting = false, mounted = false, lastInterest = '', interestTime = 0;
    let refreshTimer, actionTimer, idleTimer, speed = 0, gait = 0, walkSpeed = 43, facing = 'left';
    let motionReady = false, walkReady = false, currentSheet = 'classic', currentIndex = 0, renderedSize = 0;
    let transition, fading;
    let drag = null, suppressClick = false, manuallyPlaced = false;
    const fallbackFrames = { classic: { file: 'gamgam-atlas.png', width: 1536, height: 1024,
        frames: [[126,16,336,486],[599,15,334,483],[1096,12,309,486],[132,522,335,478],[618,523,321,480],[1088,519,336,482]] } };
    let frames = fallbackFrames;
    function node(tag, className, text) {
        const el = document.createElement(tag);
        el.className = className;
        if (text !== undefined) el.textContent = text;
        return el;
    }
    const roamer = node('div', 'gm-roamer');
    roamer.id = 'gm-roamer';
    roamer.dataset.pose = 'idle';
    const body = node('button', 'gm-body');
    body.type = 'button';
    body.setAttribute('aria-label', '감감이와 인사하고 산책 설정 열기');
    body.setAttribute('aria-expanded', 'false');
    body.setAttribute('aria-controls', 'gm-controls');
    body.title = '클릭하면 설정 · 잡아 끌면 자리 옮기기';
    body.setAttribute('aria-description', '마우스나 손가락으로 잡아 옮길 수 있어요. 옮기는 중 Escape를 누르면 취소해요.');
    const sprite = node('span', 'gm-sprite');
    sprite.setAttribute('aria-hidden', 'true');
    sprite.style.backgroundImage = `url("${context}/assets/images/mascot/gamgam-atlas.png")`;
    body.append(sprite);
    const bubble = node('div', 'gm-bubble'), message = node('p', 'gm-bubble-message');
    message.setAttribute('role', 'status');
    bubble.hidden = true;
    const controls = node('div', 'gm-controls');
    controls.id = 'gm-controls';
    controls.hidden = true;
    const pause = node('button', '', '쉬게 하기'), hide = node('button', '', '숨기기'), chat = node('button', '', '감감과 대화');
    pause.type = hide.type = chat.type = 'button';
    controls.append(pause, hide, chat);
    bubble.append(message, controls);
    roamer.append(body, bubble);
    const launch = node('button', 'gm-launch', '감감');
    launch.type = 'button';
    launch.setAttribute('aria-label', '감감 친구 산책 설정');
    launch.setAttribute('aria-controls', 'gm-controls');
    launch.setAttribute('aria-expanded', 'false');
    const size = () => small.matches ? 84 : 116;
    const clamp = (n, lo, hi) => Math.min(Math.max(n, lo), Math.max(lo, hi));
    function remember() { try { localStorage.setItem(storageKey, JSON.stringify(settings)); } catch { /* optional */ } }
    function drawFrame(sheet, index) {
        const walking = sheet === 'walk' || roamer.dataset.pose === 'walk';
        const mirror = walking && facing === 'right' ? '-1 1' : '1';
        if (sheet === currentSheet && index === currentIndex && renderedSize === size() && sprite.style.scale === mirror) return;
        const atlas = frames[sheet] || frames.classic;
        const [sx, sy, w, h] = atlas.frames[index] || atlas.frames[0];
        // 걷는 동안 크기를 매 프레임 다시 맞추면 머리와 가방까지 늘어났다 줄어든다.
        const walkFrames = sheet === 'motion' ? atlas.frames.slice(0, 8) : sheet === 'classic' ? atlas.frames.slice(1, 3) : atlas.frames;
        const referenceHeight = walking ? Math.max(...walkFrames.map(f => f[3])) : h;
        const scale = size() * .88 / referenceHeight;
        const padding = 4;
        const changingPose = renderedSize && sheet !== currentSheet && !motion.matches;
        if (sheet !== currentSheet || motion.matches) {
            fading?.cancel(); transition?.remove(); transition = null;
        }
        if (changingPose) {
            transition = sprite.cloneNode(false);
            transition.className = 'gm-transition';
            body.append(transition);
            const previous = transition;
            previous.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 160, fill: 'forwards' })
                .finished.then(() => { previous.remove(); if (transition === previous) transition = null; });
            fading = sprite.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 160 });
        }
        currentSheet = sheet; currentIndex = index; renderedSize = size();
        // 그림 전체 대신 현재 캐릭터 영역만 표시해 이웃 프레임의 발이 비치지 않게 한다.
        sprite.style.width = `${(w + padding * 2) * scale}px`;
        sprite.style.height = `${(h + padding * 2) * scale}px`;
        sprite.style.left = `${size() / 2 - (w / 2 + padding) * scale}px`;
        sprite.style.top = `${size() * .94 - (h + padding) * scale}px`;
        sprite.style.backgroundImage = `url("${context}/assets/images/mascot/${atlas.file}")`;
        sprite.style.backgroundSize = `${atlas.width * scale}px ${atlas.height * scale}px`;
        sprite.style.backgroundPosition = `${(padding - sx) * scale}px ${(padding - sy) * scale}px`;
        sprite.style.scale = mirror;
        roamer.dataset.frame = `${sheet}:${index}`;
    }
    function clip(sequence, durations, done) {
        let index = 0;
        function next() {
            drawFrame('motion', sequence[index]);
            actionTimer = setTimeout(() => { actionTimer = 0; if (++index < sequence.length) next(); else done?.(); }, durations[index]);
        }
        next();
    }
    function idleAction() {
        if (!available() || roamer.dataset.pose !== 'idle') return;
        const choice = Math.random();
        pose(choice < .65 ? 'blink' : choice < .9 ? 'look' : 'wave');
    }
    function pose(value, force = false) {
        if (!force && roamer.dataset.pose === value) return;
        clearTimeout(actionTimer); actionTimer = 0; clearTimeout(idleTimer);
        roamer.dataset.pose = value;
        // 새 이벤트의 같은 표정도 이미 끝난 점프를 다시 시작한다.
        if (force && value === 'happy') {
            sprite.style.animation = 'none';
            void sprite.offsetWidth;
            sprite.style.removeProperty('animation');
        }
        if (value === 'settle' && walkReady && !motion.matches) {
            drawFrame('walk', Math.floor(gait) % 2 ? 5 : 1);
            actionTimer = setTimeout(() => { pose('idle', true); schedule(); }, 220);
        } else if (motionReady && !motion.matches && ['blink', 'look', 'wave', 'turn'].includes(value)) {
            const sequences = {
                blink: [[8,9,10,9,8], [60,65,95,65,150]],
                look: [[8,11,11,8], [100,360,420,160]],
                wave: [[12,13,14,15,13,15,12,8], [100,140,120,130,140,130,130,160]],
                turn: [[8,11], [140,180]]
            };
            const [sequence, durations] = sequences[value];
            clip(sequence, durations, () => { pose('idle', true); if (!nextWalk) schedule(); });
        } else if (motionReady && ['idle', 'walk', 'blink', 'look', 'wave', 'turn'].includes(value)) {
            if (value === 'walk') drawWalk(0); else drawFrame('motion', 8);
        } else if (value === 'walk') {
            drawWalk(0);
        } else {
            drawFrame('classic', ({ idle:0, walk:1, happy:3, sleep:4, curious:5 })[value] ?? 0);
        }
        if (value === 'idle' && motionReady && available()) idleTimer = setTimeout(idleAction, 2500 + Math.random() * 2500);
    }
    function paint() {
        x = clamp(x, 8, innerWidth - size() - 8);
        y = clamp(y, 8, innerHeight - size() - 10);
        roamer.style.transform = `translate3d(${x}px,${y}px,0)`;
        roamer.dataset.edge = x < 100 ? 'left' : x + size() > innerWidth - 100 ? 'right' : 'middle';
        roamer.dataset.bubbleVertical = y < 155 ? 'below' : 'above';
        if (renderedSize && renderedSize !== size()) drawFrame(currentSheet, currentIndex);
    }
    function obstacles() {
        return [...document.querySelectorAll('button,a,input,select,textarea,canvas,[role="button"],.vb-touch,.egg-toast')]
            .filter(el => !roamer.contains(el) && el !== launch && el.getClientRects().length)
            .map(el => el.getBoundingClientRect());
    }
    function safeSpot(preferred, baseline) {
        const width = size(), floor = Math.max(8, innerHeight - width - 14);
        const max = Math.max(8, innerWidth - width - 8), boxes = obstacles();
        const candidates = [preferred, 8, max, max * .25, max * .5, max * .75];
        let best = { x: 8, y: floor }, score = Infinity;
        const rows = baseline === undefined ? [floor, Math.max(8, floor - 90)] : [clamp(baseline, 8, floor)];
        for (const py of rows) for (const px of candidates) {
            const cx = clamp(px, 8, max);
            const hits = boxes.filter(b => cx < b.right + 6 && cx + width > b.left - 6 && py < b.bottom + 6 && py + width > b.top - 6).length;
            const cost = hits * 10000 + Math.abs(cx - preferred) + (floor - py) * 2;
            if (cost < score) { score = cost; best = { x: cx, y: py }; }
        }
        return best;
    }
    function blocked() {
        return !mounted || settings.hidden || document.hidden || !!document.querySelector('dialog[open]');
    }
    function available() {
        return !drag && !blocked() && !document.body.classList.contains('gm-chat-open') && !settings.paused && !motion.matches && !menuOpen && !hovering && !reacting && !roamer.contains(document.activeElement);
    }
    function stop() {
        cancelAnimationFrame(frame); frame = 0; lastFrame = 0; destination = null;
        clearTimeout(nextWalk); nextWalk = 0; clearTimeout(actionTimer); actionTimer = 0; clearTimeout(idleTimer); speed = 0;
        roamer.dataset.moving = 'false';
        // 좁은 화면에서 안전한 빈자리가 없으면 아래 링크·버튼으로 클릭이 통과한다.
        roamer.dataset.passThrough = String(mounted && obstacles().some(b => x < b.right && x + size() > b.left && y < b.bottom && y + size() > b.top));
    }
    function schedule(delay = small.matches ? 7000 + Math.random() * 5000 : 3300 + Math.random() * 4000) {
        clearTimeout(nextWalk);
        nextWalk = 0;
        if (available())
            nextWalk = setTimeout(() => { nextWalk = 0; wander(); }, delay);
    }
    function step(time) {
        if (drag || blocked() || document.body.classList.contains('gm-chat-open') || settings.paused || motion.matches || menuOpen || hovering || roamer.contains(document.activeElement)) { stop(); return; }
        const dt = lastFrame ? Math.min(time - lastFrame, 50) / 1000 : 0;
        lastFrame = time;
        const dx = destination.x - x, dy = destination.y - y, distance = Math.hypot(dx, dy);
        if (distance < .75) { stop(); pose(walkReady ? 'settle' : 'idle', true); if (!walkReady) schedule(); return; }
        // 남은 거리로 제동 속도를 정하고, 발 주기는 실제 이동 거리에 맞춘다.
        const wanted = Math.min(walkSpeed, Math.sqrt(2 * 85 * distance));
        speed += clamp(wanted - speed, -85 * dt, 65 * dt);
        const travel = Math.min(distance, dt * speed);
        x += dx / distance * travel; y += dy / distance * travel;
        // 새 그림은 4단계 발 디딤이 두 번 이어지는 8프레임이다.
        gait += travel / (small.matches ? 36 : 48);
        const index = Math.floor(gait * 8) % 8;
        drawWalk(index);
        paint(); frame = requestAnimationFrame(step);
    }
    function drawWalk(index) {
        // 똑같은 앞발 접지 그림이 연속하면 한 박자 멈칫하므로 통과 자세를 사이에 둔다.
        if (walkReady) drawFrame('walk', [0,1,2,1,4,5,6,5][index]);
        else if (motionReady) drawFrame('motion', index);
        else drawFrame('classic', index < 4 ? 1 : 2);
    }
    function beginWalk(spot) {
        stop(); destination = spot;
        const direction = spot.x >= x ? 'right' : 'left';
        walkSpeed = small.matches ? 29 + Math.random() * 5 : 41 + Math.random() * 9;
        gait = 0;
        roamer.dataset.moving = 'true';
        function start() {
            if (!available()) { stop(); return; }
            facing = direction; roamer.dataset.facing = direction;
            pose('walk', true); frame = requestAnimationFrame(step);
        }
        if (motionReady && direction !== facing) {
            roamer.dataset.turning = direction;
            roamer.dataset.pose = 'turn';
            clip([8,11], [140,180], start);
        } else start();
    }
    function wander() {
        if (!available()) return;
        const direction = Math.random() < .72 ? facing : facing === 'left' ? 'right' : 'left';
        const length = (small.matches ? 65 : 130) + Math.random() * (small.matches ? 65 : 160);
        let spot = safeSpot(x + (direction === 'right' ? length : -length), y);
        if (Math.hypot(spot.x - x, spot.y - y) < 24) spot = safeSpot(x + (direction === 'right' ? -length : length), y);
        if (Math.hypot(spot.x - x, spot.y - y) < 8) { pose('look', true); return; }
        beginWalk(spot);
    }
    function say(text, expression = 'idle', duration = 3800) {
        if (drag || blocked() || menuOpen || document.body.classList.contains('gm-chat-open')) return;
        stop(); clearTimeout(bubbleTimer); clearTimeout(reactionTimer);
        reacting = true; pose(expression, true);
        message.textContent = text; bubble.hidden = false;
        bubbleTimer = setTimeout(() => { if (!menuOpen) bubble.hidden = true; }, duration);
        reactionTimer = setTimeout(() => {
            reacting = false; if (!menuOpen) pose(settings.paused || motion.matches ? 'sleep' : 'idle'); schedule();
        }, duration);
    }
    function update() {
        roamer.hidden = settings.hidden;
        launch.textContent = settings.hidden ? '감감 부르기' : '감감';
        launch.setAttribute('aria-label', settings.hidden ? '숨긴 감감 친구 다시 부르기' : '감감 친구 산책 설정');
        pause.textContent = settings.paused ? '산책하기' : '쉬게 하기';
        pause.setAttribute('aria-pressed', String(settings.paused));
        if (drag) return;
        if (settings.paused || motion.matches) { stop(); pose('sleep'); }
        else if (!menuOpen && !reacting) { stop(); pose('idle', true); schedule(); }
    }
    function closeMenu() {
        if (controls.contains(document.activeElement) && !settings.hidden) body.focus({ preventScroll: true });
        menuOpen = false; body.setAttribute('aria-expanded', 'false'); controls.hidden = true; bubble.hidden = true;
        launch.setAttribute('aria-expanded', 'false');
        update();
    }
    function openMenu() {
        if (blocked()) return;
        stop(); clearTimeout(bubbleTimer); clearTimeout(reactionTimer); reacting = false;
        menuOpen = true; body.setAttribute('aria-expanded', 'true');
        launch.setAttribute('aria-expanded', 'true');
        controls.hidden = false; bubble.hidden = false;
        pose(settings.paused || motion.matches ? 'sleep' : 'wave', true);
        message.textContent = settings.paused ? '별 친구와 쉬고 있어요. 다시 같이 걸을까요?' : '안녕! 나는 감감이야. 좋은 마음으로 같이 여행해요 ♡';
    }
    function finishDrag(cancelled = false) {
        if (!drag) return;
        const finished = drag; drag = null;
        roamer.dataset.dragging = 'false';
        if (cancelled) { x = finished.x; y = finished.y; }
        else if (finished.moved) manuallyPlaced = true;
        if (finished.moved || cancelled) {
            suppressClick = true;
        }
        if (body.hasPointerCapture(finished.id)) body.releasePointerCapture(finished.id);
        if (finished.moved && document.activeElement === body) body.blur();
        hovering = roamer.matches(':hover');
        paint(); update();
    }
    body.addEventListener('pointerdown', event => {
        if (!event.isPrimary || event.button !== 0 || drag || blocked() || document.body.classList.contains('gm-chat-open')) return;
        suppressClick = false;
        drag = { id: event.pointerId, px: event.clientX, py: event.clientY, x, y, moved: false };
        // Keep the character still from the first press; a short click still opens its menu.
        event.preventDefault(); stop();
        body.setPointerCapture(event.pointerId);
    });
    body.addEventListener('pointermove', event => {
        if (!drag || event.pointerId !== drag.id) return;
        if (!drag.moved && Math.hypot(event.clientX - drag.px, event.clientY - drag.py) < 6) return;
        if (!drag.moved) {
            drag.moved = true; closeMenu();
            clearTimeout(bubbleTimer); clearTimeout(reactionTimer); reacting = false;
            bubble.hidden = true; roamer.dataset.dragging = 'true'; pose('curious', true);
        }
        event.preventDefault();
        x = drag.x + event.clientX - drag.px; y = drag.y + event.clientY - drag.py;
        paint();
    });
    body.addEventListener('pointerup', event => { if (drag?.id === event.pointerId) finishDrag(); });
    body.addEventListener('pointercancel', event => { if (drag?.id === event.pointerId) finishDrag(true); });
    body.addEventListener('lostpointercapture', event => { if (drag?.id === event.pointerId) finishDrag(true); });
    body.addEventListener('dragstart', event => event.preventDefault());
    body.addEventListener('click', event => {
        if (suppressClick && event.detail !== 0) { suppressClick = false; event.preventDefault(); return; }
        suppressClick = false;
        body.focus({ preventScroll: true });
        if (menuOpen) closeMenu(); else openMenu();
    });
    body.addEventListener('focus', () => { stop(); if (!menuOpen && !reacting) pose('curious'); });
    roamer.addEventListener('focusout', () => { setTimeout(() => { if (!roamer.contains(document.activeElement)) update(); }, 0); });
    pause.addEventListener('click', () => { settings.paused = !settings.paused; remember(); closeMenu(); });
    hide.addEventListener('click', () => { settings.hidden = true; remember(); stop(); closeMenu(); launch.focus(); });
    chat.addEventListener('click', () => { closeMenu(); document.dispatchEvent(new CustomEvent('gogo:mascot-chat')); });
    document.addEventListener('gogo:mascot-chat-state', event => {
        if (event.detail?.open) { finishDrag(true); stop(); pose(settings.paused || motion.matches ? 'sleep' : 'curious'); }
        else update();
    });
    launch.addEventListener('click', () => {
        if (settings.hidden) { settings.hidden = false; remember(); update(); }
        if (menuOpen) closeMenu(); else openMenu();
    });
    roamer.addEventListener('pointerenter', () => { hovering = true; if (!drag) { stop(); if (!menuOpen && !reacting) pose('curious'); } });
    roamer.addEventListener('pointerleave', () => { hovering = false; if (!drag && !menuOpen && !reacting) update(); });
    document.addEventListener('click', event => { if (menuOpen && !roamer.contains(event.target) && event.target !== launch) closeMenu(); });
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && drag) { event.preventDefault(); finishDrag(true); }
        else if (event.key === 'Escape' && menuOpen) { closeMenu(); if (roamer.contains(document.activeElement)) body.focus(); }
    });
    const interests = {
        'dart-card': ['나침반 준비 완료! 어디에 꽂힐까?', 'curious'],
        'roulette-card': ['행운의 바람을 불어줄게요 ✦', 'happy'],
        'mbti-card': ['너만의 여행 이야기가 궁금해!', 'curious'],
        'tarot-card': ['별 친구가 좋은 카드를 골라줄 거예요 ☾', 'happy'],
        'slot-card': ['레버를 당기면 뜻밖의 여행이 나와요.', 'curious']
    };
    document.addEventListener('pointerover', event => {
        const card = event.target.closest?.('.game-card');
        if (!card || card.contains(event.relatedTarget)) return;
        const id = Object.keys(interests).find(name => card.classList.contains(name));
        if (!id || (lastInterest === id && Date.now() - interestTime < 10000)) return;
        lastInterest = id; interestTime = Date.now(); say(...interests[id]);
    });
    function pageGreeting() {
        const screen = location.hash.slice(1), path = location.pathname;
        if (screen === 'result') say('우리가 찾은 여행지! 좋은 추억이 기다릴 거예요 ✳', 'happy');
        else if (screen === 'archive') say('소중한 여행은 내 가방에 차곡차곡 ♡', 'sleep');
        else if (screen === 'games') say('어떤 여행 게임을 같이 해볼까요?', 'curious');
        else if (path.endsWith('/tarot')) say('별 친구와 마음을 가라앉히고, 한 장씩 ☾', 'sleep');
        else if (path.endsWith('/dart')) say('세 번의 기회! 감감이가 응원할게요.', 'happy');
        else if (path.endsWith('/slot')) say('레버를 당겨 봐요. 멈추는 순간이 여행이에요.', 'curious');
        else if (path.endsWith('/route')) say('가방 챙겼어요! 이제 같이 떠나볼까요?', 'happy');
        else if (document.body.classList.contains('error-page')) say('길을 잃어도 괜찮아. 같이 돌아가요 ♡', 'curious');
        else if (!document.body.classList.contains('vb-body')) say('안녕, 감감이야! 오늘은 어디로 떠날까요?', 'idle');
    }
    addEventListener('hashchange', () => { closeMenu(); pageGreeting(); });
    function refresh() {
        if (drag) { if (blocked()) finishDrag(true); else return; }
        if (blocked()) { stop(); return; }
        // 탭·모달 때문에 취소된 짧은 클립은 중간 그림에 남겨 두지 않는다.
        if (!destination && !actionTimer && ['walk', 'turn', 'settle', 'blink', 'look', 'wave'].includes(roamer.dataset.pose)) pose('idle', true);
        if (!manuallyPlaced && !destination && available()) {
            const spot = safeSpot(x, y);
            if (Math.hypot(spot.x - x, spot.y - y) > 4) { beginWalk(spot); return; }
        }
        paint();
        if (!destination) schedule();
    }
    addEventListener('resize', () => {
        finishDrag(true); stop();
        if (!manuallyPlaced) { const spot = safeSpot(x); x = spot.x; y = spot.y; }
        paint();
        if (!reacting && !menuOpen) pose(settings.paused || motion.matches ? 'sleep' : 'idle', true);
        schedule();
    });
    addEventListener('scroll', () => { clearTimeout(refreshTimer); refreshTimer = setTimeout(refresh, 180); }, { passive: true });
    document.addEventListener('visibilitychange', () => { if (document.hidden) { finishDrag(true); stop(); } else refresh(); });
    addEventListener('blur', () => { if (drag) finishDrag(true); });
    addEventListener('pagehide', () => { finishDrag(true); stop(); reacting = false; clearTimeout(bubbleTimer); clearTimeout(reactionTimer); clearTimeout(refreshTimer); });
    addEventListener('pageshow', () => { if (mounted) refresh(); });
    motion.addEventListener('change', update);
    const observer = new MutationObserver(records => {
        let dialogChanged = records.some(r => r.target.matches?.('dialog'));
        for (const record of records) for (const added of record.addedNodes) {
            if (added.nodeType !== 1) continue;
            if (added.tagName === 'DIALOG') {
                observer.observe(added, { attributes: true, attributeFilter: ['open'] });
                dialogChanged ||= added.open;
            }
            if (added.classList.contains('egg-toast')) say('와! 작은 비밀을 찾았네요 ✦', 'happy');
        }
        if (dialogChanged) refresh();
        if (records.some(r => r.target.id === 'toast') && !document.getElementById('toast').hidden
            && document.getElementById('toast').textContent.includes('여행을 저장')) say('추억 하나를 소중히 챙겼어요 ♡', 'happy');
    });
    function imageReady(file) {
        return new Promise(resolve => {
            const image = new Image();
            image.onload = () => resolve(true); image.onerror = () => resolve(false);
            image.src = context + '/assets/images/mascot/' + file;
        });
    }
    Promise.all([
        fetch(context + '/assets/images/mascot/gamgam-frames.json?v=20261012-wave-sparkle').then(response => response.ok ? response.json() : fallbackFrames).catch(() => fallbackFrames),
        imageReady('gamgam-atlas.png'), imageReady('gamgam-motion-atlas.png'), imageReady('gamgam-walk-atlas.png')
    ]).then(([metadata, classicLoaded, motionLoaded, walkLoaded]) => {
        if (!classicLoaded) return;
        if (metadata?.classic?.frames?.length === 6) frames = metadata;
        motionReady = motionLoaded && frames.motion?.frames?.length === 16;
        walkReady = walkLoaded && frames.walk?.frames?.length === 8;
        document.body.append(roamer, launch); mounted = true;
        const spot = safeSpot(innerWidth * .2); x = spot.x; y = spot.y; paint(); pose('idle', true); update();
        observer.observe(document.body, { childList: true });
        const appToast = document.getElementById('toast');
        if (appToast) observer.observe(appToast, { childList: true, attributes: true, attributeFilter: ['hidden'] });
        document.querySelectorAll('dialog').forEach(dialog => observer.observe(dialog, { attributes: true, attributeFilter: ['open'] }));
        if (!settings.hidden && !settings.paused) pageGreeting();
    });
})();
