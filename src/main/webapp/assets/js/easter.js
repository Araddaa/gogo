'use strict';
// 발견한 비밀은 이 기기에만 기록하고 게임·추천 결과는 건드리지 않는다.
(() => {
    const context = document.currentScript?.dataset.context ?? '';
    const storageKey = 'gogo.secret-passport.v1';
    const eggs = {
        volley: { symbol: '🍊', title: '감과 귤의 비밀 해변', text: '여행 가방 안에 배구공도 챙겼어요. 감과 귤이 기다리는 해변에 놀러 가요!', action: '비밀 해변 입장 →', path: '/volley' },
        star: { symbol: '✳', title: '주머니 속 별사탕', text: '출발 전에 작은 별 하나를 챙겼어요. 길을 잃어도 반짝이는 쪽으로 걸어가면 돼요.' },
        post: { symbol: '✉', title: '미래의 나에게 보낸 엽서', text: '“그날 망설이지 않고 떠나줘서 고마워.” 아직 만나지 않은 내가 보낸 한 줄이에요.' },
        ticket: { symbol: '🎫', title: '목적지 없는 0번 승강장', text: '이 티켓의 목적지는 “어디든 좋아”. 가끔은 계획에 없는 정거장에서 가장 좋은 하루를 만나요.' },
        story: { symbol: '🐈', title: '골목의 작은 안내자', text: '낯선 골목에서 고양이를 만났어요. 오늘의 조언: 햇볕 드는 자리에서 잠깐 쉬어 가기.' },
        tarot: { symbol: '☾', title: '덱에 없는 79번째 카드', text: '카드 이름은 “나만 아는 우연”. 정방향: 작은 발견. 역방향: 한 번 더 둘러보기. 이 카드는 수첩에만 있어요.' },
        dart: { symbol: '🧭', title: '나침반의 다섯 번째 방향', text: '동서남북 다음은 마음이 가는 쪽. 오늘의 여행에는 정답 대신 뜻밖의 풍경이 기다려요.' },
        archive: { symbol: '📦', title: '보관함 안의 타임캡슐', text: '아직 비어 있는 칸에도 미래의 추억이 자라고 있어요. 다음 여행의 첫 사진을 넣어둘 자리예요.' },
        route: { symbol: '👣', title: '지도 밖의 작은 산책', text: '가장 짧은 길 옆에 가장 좋아하게 될 골목이 숨어 있을지도 몰라요. 오늘은 잠깐 돌아가도 좋아요.' },
        lost: { symbol: '🛸', title: '길 잃은 우주 여행자', text: '“지구의 404번 행성을 찾고 있어요.” 우주 여행자도 가끔 길을 잃네요. 함께 시작 화면으로 돌아가요.' },
        night: { symbol: '🌌', title: '감감의 밤 기차', text: '모두 잠든 사이, 작은 별들이 다음 여행을 준비하고 있어요. 창밖을 보니 우리의 별자리가 반짝여요.' }
    };
    const known = id => Object.prototype.hasOwnProperty.call(eggs, id);
    function read() {
        try {
            const value = JSON.parse(localStorage.getItem(storageKey));
            return new Set(Array.isArray(value) ? value.filter(id => typeof id === 'string' && known(id)) : []);
        } catch { return new Set(); }
    }
    let collected = read(), typed = [], keyTime = 0, toastTimer, effectTimer;
    let notebook, list, progress, toast, particles;
    function node(tag, className, text) {
        const el = document.createElement(tag);
        el.className = className;
        if (text !== undefined) el.textContent = text;
        return el;
    }
    function ensureNotebook() {
        if (notebook) return;
        notebook = node('dialog', 'egg-notebook');
        notebook.setAttribute('aria-labelledby', 'egg-notebook-title');
        const close = node('button', 'egg-close', '×');
        close.type = 'button';
        close.setAttribute('aria-label', '비밀 여행 수첩 닫기');
        close.addEventListener('click', () => notebook.close());
        const title = node('h2', '', '나만의 비밀 여행 수첩');
        title.id = 'egg-notebook-title';
        progress = node('p', 'egg-progress');
        list = node('ul', 'egg-collection');
        notebook.append(close, node('span', 'eyebrow', 'GOGO · LITTLE DISCOVERIES'), title, progress, list,
            node('p', 'egg-note', '작은 표식에 조금 더 머물러 보세요. 발견 기록은 이 브라우저에만 남아요.'));
        document.body.append(notebook);
    }
    function renderNotebook() {
        ensureNotebook();
        list.replaceChildren();
        progress.textContent = collected.size === Object.keys(eggs).length
            ? '모든 비밀을 찾았어요! 당신은 감감의 구석구석 탐험가 ✳'
            : `작은 비밀 ${collected.size} / ${Object.keys(eggs).length}개 발견`;
        for (const [id, egg] of Object.entries(eggs)) {
            if (!collected.has(id)) continue;
            const item = node('li', 'egg-entry'), copy = node('div', 'egg-entry-copy');
            const symbol = node('span', 'egg-entry-symbol', egg.symbol);
            symbol.setAttribute('aria-hidden', 'true');
            copy.append(node('h3', '', egg.title), node('p', '', egg.text));
            if (egg.path) {
                const link = node('a', 'egg-link', egg.action);
                link.href = context + egg.path;
                copy.append(link);
            }
            item.append(symbol, copy);
            list.append(item);
        }
    }
    function openNotebook() {
        renderNotebook();
        if (!document.querySelector('dialog[open]')) notebook.showModal();
    }
    function updateEntry() {
        document.querySelectorAll('[data-egg-notebook]').forEach(button => {
            button.hidden = collected.size === 0;
            button.setAttribute('aria-label', `비밀 여행 수첩 · ${collected.size}개 발견`);
        });
    }
    function celebrate(egg, night) {
        clearTimeout(effectTimer);
        particles?.remove();
        particles = node('div', `egg-sky${night ? ' egg-night' : ''}`);
        particles.setAttribute('aria-hidden', 'true');
        for (let i = 0; i < 12; i++) {
            const spark = node('span', 'egg-spark', i % 3 ? '✦' : egg.symbol);
            spark.style.setProperty('--egg-i', i);
            particles.append(spark);
        }
        document.body.append(particles);
        effectTimer = setTimeout(() => particles?.remove(), night ? 7000 : 2200);
    }
    function discover(id) {
        if (!known(id)) return;
        const first = !collected.has(id);
        collected.add(id);
        try {
            collected = new Set([...read(), ...collected]);
            localStorage.setItem(storageKey, JSON.stringify([...collected]));
        } catch { /* 저장이 막혀도 이번 방문 동안은 수집할 수 있다. */ }
        updateEntry();
        if (notebook?.open) renderNotebook();
        toast?.remove();
        clearTimeout(toastTimer);
        toast = node('aside', 'egg-toast');
        const message = node('span', 'egg-toast-message', `${eggs[id].symbol} ${first ? '발견! ' : ''}${eggs[id].title}`);
        message.setAttribute('role', 'status');
        const button = node('button', 'egg-toast-open', '수첩 열기 ↗');
        button.type = 'button';
        button.addEventListener('click', openNotebook);
        const close = node('button', 'egg-toast-close', '×');
        close.type = 'button';
        close.setAttribute('aria-label', '발견 알림 닫기');
        close.addEventListener('click', () => toast.remove());
        toast.append(message, button, close);
        document.body.append(toast);
        toastTimer = setTimeout(() => { if (!toast?.contains(document.activeElement)) toast?.remove(); }, 10000);
        celebrate(eggs[id], id === 'night');
    }
    const secrets = [
        { id: 'volley', code: ['KeyP', 'KeyI', 'KeyK', 'KeyA'] },
        { id: 'volley', code: ['ArrowUp', 'ArrowUp', 'ArrowDown', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'ArrowLeft', 'ArrowRight', 'KeyB', 'KeyA'] },
        { id: 'night', code: ['KeyG', 'KeyO', 'KeyG', 'KeyO'] }
    ];
    addEventListener('keydown', event => {
        if (event.ctrlKey || event.altKey || event.metaKey || event.repeat || event.isComposing
            || event.target.closest?.('input, textarea, select, [contenteditable], canvas, [data-dart-board], [data-tarot]')
            || document.querySelector('dialog[open]')) { typed = []; return; }
        if (Date.now() - keyTime > 1800) typed = [];
        keyTime = Date.now();
        typed.push(event.code);
        typed = typed.slice(-10);
        for (const secret of secrets) {
            if (secret.code.every((code, i) => typed[typed.length - secret.code.length + i] === code)) {
                discover(secret.id);
                typed = [];
                break;
            }
        }
    });
    // 표식은 기본 기능이 없는 버튼이다. 로고만 원래 이동을 잠시 기다린다.
    const taps = new WeakMap();
    let logoTimer, logoCount = 0, logo;
    document.addEventListener('click', event => {
        if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey || event.button > 0) return;
        if (event.target.closest?.('[data-egg-notebook]')) { openNotebook(); return; }
        const trigger = event.target.closest?.('[data-egg]');
        if (trigger) {
            const id = trigger.dataset.egg;
            if (!known(id)) return;
            const previous = taps.get(trigger);
            const count = previous && Date.now() - previous.time < 1400 ? previous.count + 1 : 1;
            taps.set(trigger, { count, time: Date.now() });
            if (count >= 3) { taps.delete(trigger); discover(id); }
            return;
        }
        const symbol = event.target.closest?.('.topbar .brand-symbol');
        const link = symbol?.closest('a');
        if (!link) return;
        event.preventDefault();
        if (logo !== symbol) logoCount = 0;
        logo = symbol;
        logoCount++;
        clearTimeout(logoTimer);
        if (logoCount >= 5) { logoCount = 0; symbol.style.transform = ''; discover('volley'); return; }
        symbol.style.transform = `rotate(${-7 + logoCount * 14}deg)`;
        logoTimer = setTimeout(() => { symbol.style.transform = ''; logoCount = 0; link.click(); }, 500);
    }, true);
    addEventListener('storage', event => {
        if (event.key !== storageKey && event.key !== null) return;
        collected = read();
        updateEntry();
        if (notebook?.open) renderNotebook();
    });
    updateEntry();
    if (document.body.classList.contains('vb-body') && !collected.has('volley')) discover('volley');
})();
