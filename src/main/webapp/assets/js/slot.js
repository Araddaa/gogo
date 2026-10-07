'use strict';

// 릴이 어디에 설지는 서버(/api/slot)가 정한다. 이 스크립트는 레버, 멈추기, 자물쇠와 돌아가는 연출만 맡는다.
const CELL = 92;
const THEME = { NATURE: '자연', CITY: '도심', SEA: '바다', FOOD: '맛집', CAFE: '카페', CULTURE: '문화', ACTIVITY: '액티비티', RELAX: '휴식' };
const INK = 'fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"';
const WASH = {
    NEAR: '#f6f4ef', KTX: '#f6f4ef', FLIGHT: '#f6f4ef', STAY: '#f6f4ef',
    SOLO: '#f6f4ef', DUO: '#f6f4ef', GROUP: '#f6f4ef', FLEX: '#f6f4ef',
    CHILL: '#f6f4ef', CITY: '#f6f4ef', FOOD: '#f6f4ef', RUSH: '#f6f4ef',
    11: '#f6f4ef', 26: '#f6f4ef', 28: '#f6f4ef', 41: '#f6f4ef',
    46: '#f6f4ef', 47: '#f6f4ef', 50: '#f6f4ef', 51: '#f6f4ef',
    WILD_GO: '#f6f4ef', WILD_CHEF: '#f6f4ef'
};

function icon(id) {
    const art = {
        NEAR: `<circle cx="46" cy="16" r="7" fill="#e7e2d8" stroke="currentColor" stroke-width="2.2"/><path d="M10 48 32 26l22 22z" fill="#fff" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/><path ${INK} d="M24 48V36h10v12"/>`,
        KTX: `<rect x="8" y="18" width="48" height="26" rx="10" fill="#fff" stroke="currentColor" stroke-width="2.4"/><path ${INK} d="M20 18v26M36 18v26"/><circle cx="20" cy="48" r="4" fill="currentColor"/><circle cx="44" cy="48" r="4" fill="currentColor"/><path ${INK} d="M24 28h8M40 28h8"/>`,
        FLIGHT: `<path ${INK} d="M8 36h18l8-14h8l-4 14h14l6-8h6l-4 12 4 8h-8l-6-6H30l4 12h-8L18 42H8z" fill="#e7e2d8"/>`,
        STAY: `<path ${INK} d="M10 36v14M54 36v14M10 40h44"/><path ${INK} d="M14 40v-6a8 8 0 0 1 8-8h4a8 8 0 0 1 8 8"/><path ${INK} d="M8 50h48"/>`,
        SOLO: `<circle cx="32" cy="18" r="8" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4"/><path ${INK} d="M16 50c2-12 10-16 16-16s14 4 16 16"/>`,
        DUO: `<circle cx="22" cy="20" r="7" fill="#fff" stroke="currentColor" stroke-width="2.4"/><circle cx="42" cy="20" r="7" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4"/><path ${INK} d="M8 50c1-10 7-14 14-14s12 4 14 12c2-8 7-12 14-12s13 4 14 14"/>`,
        GROUP: `<circle cx="16" cy="22" r="6" fill="#fff" stroke="currentColor" stroke-width="2.2"/><circle cx="32" cy="18" r="7" fill="#e7e2d8" stroke="currentColor" stroke-width="2.2"/><circle cx="48" cy="22" r="6" fill="#fff" stroke="currentColor" stroke-width="2.2"/><path ${INK} d="M6 50c1-8 5-12 10-12s9 4 10 10M22 50c1-10 6-14 10-14s9 4 10 14M42 50c1-8 5-12 10-12s9 4 10 12"/>`,
        FLEX: `<path d="M32 8 52 32 32 56 12 32Z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/><path ${INK} d="M32 20v24M24 32h16"/>`,
        CHILL: `<path d="M32 44 14 44 32 16l18 28z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/><path ${INK} d="M32 44v8M22 52h20"/>`,
        CITY: `<path ${INK} d="M12 50V26h12v24M24 50V16h16v34M40 50V30h12v20"/><path ${INK} d="M16 32h4M16 40h4M28 24h4M28 32h4M28 40h4M44 36h4"/>`,
        FOOD: `<path ${INK} d="M14 30h36c-2 14-10 20-18 20S16 44 14 30z" fill="#fff"/><path ${INK} d="M24 30c0-8 4-12 8-12s8 4 8 12"/><path ${INK} d="M22 18c2 4 2 4 0 8M32 14c2 4 2 4 0 8M42 18c2 4 2 4 0 8"/>`,
        RUSH: `<path d="M36 6 16 34h14L26 58 50 28H34z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/>`,
        11: `<path ${INK} d="M32 6v44"/><ellipse cx="32" cy="16" rx="10" ry="5" fill="#e7e2d8" stroke="currentColor" stroke-width="2.2"/><path ${INK} d="M18 30h28M22 48h20"/>`,
        26: `<path ${INK} d="M8 28h48"/><path d="M14 28c0 16 36 16 36 0" fill="none" stroke="currentColor" stroke-width="2.4"/><path ${INK} d="M6 48c8-6 12-6 18 0s10 6 16 0 10-6 16 0"/>`,
        28: `<path ${INK} d="M10 40h44M32 40V18"/><path d="M32 22 50 30H32z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path ${INK} d="M18 40c0-8 6-12 14-12"/>`,
        41: `<path ${INK} d="M8 44h48M18 44V30h12v14M34 44V24h12v20"/><path ${INK} d="M22 30 24 22h8"/>`,
        46: `<path ${INK} d="M6 42c8 4 44 4 52 0"/><path d="M20 42c2-14 8-22 12-22s10 8 12 22z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4"/><path ${INK} d="M32 20v-6"/>`,
        47: `<path d="M8 48 24 18l10 16 8-12 16 26z" fill="#fff" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/><path ${INK} d="M24 28 28 36"/>`,
        50: `<circle cx="32" cy="34" r="16" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4"/><path ${INK} d="M32 18c6-8 14-8 16-2-8 0-12 4-16 8z"/>`,
        51: `<path ${INK} d="M32 50V24"/><path d="M32 26 18 40h10l-4 8h16l-4-8h10z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/>`,
        WILD_GO: `<path d="M32 6 38 24 56 26 42 38 46 56 32 46 18 56 22 38 8 26 26 24z" fill="#e7e2d8" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/>`,
        WILD_CHEF: `<path ${INK} d="M16 30c-6 0-8-6-4-10 2-8 12-10 16-4h8c4-6 14-4 16 4 4 4 2 10-4 10"/><path ${INK} d="M18 30h28v16H18zM24 46v6M40 46v6"/>`
    };
    const body = art[id] || art.WILD_GO;
    const wash = WASH[id] || '#fff8ea';
    return `<svg viewBox="0 0 64 64" aria-hidden="true"><rect width="64" height="64" fill="${wash}"/><g transform="translate(32 32) scale(.74) translate(-32 -32)">${body}</g></svg>`;
}

document.addEventListener('DOMContentLoaded', () => {
    const main = document.querySelector('[data-csrf]');
    if (!main) return;
    const ctx = document.body.dataset.context || '';
    const csrf = main.dataset.csrf || '';
    const catalog = JSON.parse(document.getElementById('slot-catalog').textContent);
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const reelsRoot = document.getElementById('slot-reels');
    const lever = document.getElementById('slot-lever');
    const stopBtn = document.getElementById('slot-stop');
    const modeBtn = document.getElementById('slot-mode');
    const status = document.getElementById('slot-status');
    const result = document.getElementById('slot-result');
    const jackpot = document.getElementById('slot-jackpot');
    const cards = document.getElementById('slot-cards');
    const empty = document.getElementById('slot-empty');
    const pass = document.getElementById('slot-pass');
    const share = document.getElementById('slot-share');

    const reels = catalog.map((spec, index) => buildReel(spec, index));
    let round = null;
    let landing = 0;
    let audioCtx = null;
    let ticks = 0;
    let shown = null;
    let loggedIn = false;

    lever.addEventListener('click', pull);
    stopBtn.addEventListener('click', halt);
    modeBtn.addEventListener('click', () => {
        if (round) return;
        const all = modeBtn.getAttribute('aria-pressed') !== 'true';
        modeBtn.setAttribute('aria-pressed', String(all));
        modeBtn.textContent = all ? '한번에 멈추기' : '하나씩 멈추기';
        stopBtn.textContent = all ? '릴 모두 멈추기' : '다음 릴 멈추기';
        status.textContent = all
            ? '한 번에 멈추면 아주 낮은 확률로 히든 릴이 끼어들어요.'
            : '멈추기를 누를 때마다 왼쪽부터 한 칸씩 섭니다. 이 방식에는 히든 릴이 없어요.';
    });
    document.getElementById('slot-jackpot-close').addEventListener('click', () => {
        jackpot.hidden = true;
        result.hidden = false;
        releaseControls();
        document.getElementById('slot-spots-title').focus();
    });
    share.addEventListener('click', shareTicket);

    function buildReel(spec, index) {
        const reel = { id: spec.id, name: spec.name, faces: spec.faces, face: spec.faces[0], held: false, index, offset: 0, spinning: false };
        const root = document.createElement('div');
        root.className = 'slot-reel';
        const name = document.createElement('p');
        name.className = 'slot-reel-name';
        name.textContent = spec.name;
        const windowEl = document.createElement('div');
        windowEl.className = 'slot-window';
        const strip = document.createElement('div');
        strip.className = 'slot-strip';
        windowEl.append(strip);
        const caption = document.createElement('p');
        caption.className = 'slot-caption';
        const hold = document.createElement('button');
        hold.type = 'button';
        hold.className = 'slot-hold';
        hold.disabled = true;
        hold.setAttribute('aria-pressed', 'false');
        hold.setAttribute('aria-label', spec.name + ' 고정');
        const lock = document.createElement('span');
        lock.className = 'slot-lock';
        lock.setAttribute('aria-hidden', 'true');
        hold.append(lock);
        hold.addEventListener('click', () => toggleHold(reel, hold));
        root.append(name, windowEl, caption, hold);
        reelsRoot.append(root);
        reel.root = root;
        reel.window = windowEl;
        reel.strip = strip;
        reel.caption = caption;
        reel.hold = hold;
        showFace(reel, reel.face);
        return reel;
    }

    function neighbor(reel, face, step) {
        const list = reel.faces;
        const at = Math.max(0, list.findIndex(item => item.id === face.id));
        return list[(at + step + list.length) % list.length];
    }

    function showFace(reel, face) {
        stopMotion(reel);
        const around = [neighbor(reel, face, -1), face, neighbor(reel, face, 1)];
        reel.strip.replaceChildren(...around.map(faceNode));
        reel.offset = 0;
        reel.strip.style.transform = 'translateY(0)';
        reel.caption.textContent = face.label;
        reel.window.setAttribute('aria-label', reel.name + ', ' + face.label);
    }

    function faceNode(face) {
        const node = document.createElement('div');
        node.className = 'slot-face';
        const glyph = document.createElement('span');
        glyph.className = 'slot-glyph';
        glyph.innerHTML = icon(face.id);
        node.append(glyph);
        return node;
    }

    function stopMotion(reel) {
        reel.spinning = false;
        if (reel.raf) cancelAnimationFrame(reel.raf);
        reel.raf = 0;
        reel.window.classList.remove('is-spinning', 'is-settling');
    }

    function paintOffset(reel) {
        reel.strip.style.transform = 'translateY(' + (-reel.offset) + 'px)';
    }

    function toggleHold(reel, hold) {
        if (round) return;
        const next = hold.getAttribute('aria-pressed') !== 'true';
        if (next && reels.filter(item => item.held).length >= reels.length - 1) {
            status.textContent = '한 칸은 열어 두어야 다시 돌릴 수 있어요.';
            return;
        }
        reel.held = next;
        hold.setAttribute('aria-pressed', String(next));
        hold.setAttribute('aria-label', reel.name + (next ? ' 고정 해제' : ' 고정'));
    }

    async function pull() {
        if (round) return;
        const stopAll = modeBtn.getAttribute('aria-pressed') === 'true';
        const locks = {};
        for (const reel of reels) if (reel.held && reel.face) locks[reel.id] = reel.face.id;
        lever.disabled = true;
        modeBtn.disabled = true;
        for (const reel of reels) reel.hold.disabled = true;
        lever.classList.add('is-pulled');
        window.setTimeout(() => lever.classList.remove('is-pulled'), 1650);
        leverSound();
        let data;
        try {
            data = await post('/api/slot', { stopAll, locks });
        } catch (error) {
            status.textContent = error.message;
            lever.disabled = false;
            modeBtn.disabled = false;
            if (shown) for (const reel of reels) reel.hold.disabled = false;
            return;
        }
        const pending = reels.filter(reel => !reel.held).map(reel => reel.id);
        round = { data, pending };
        landing = 0;
        for (const reel of reels) {
            if (reel.held) continue;
            spinReel(reel);
            reel.caption.textContent = '';
            reel.window.setAttribute('aria-label', reel.name + ' 릴이 돌아가는 중');
        }
        if (!pending.length) { finish(); return; }
        stopBtn.disabled = false;
        stopBtn.textContent = stopAll ? '릴 모두 멈추기' : '다음 릴 멈추기';
        status.textContent = stopAll ? '돌아가고 있어요. 멈추기로 네 칸을 모두 세우세요.' : '돌아가고 있어요. 멈추기를 누를 때마다 한 칸씩 섭니다.';
        startTicks();
    }

    function cellOf(reel) {
        const value = parseFloat(getComputedStyle(reel.window).getPropertyValue('--cell'));
        return value || CELL;
    }

    function spinReel(reel) {
        if (reduce) return;
        const symbols = [];
        for (let copy = 0; copy < 24; copy++) symbols.push(...reel.faces);
        reel.symbols = symbols;
        reel.strip.replaceChildren(...symbols.map(faceNode));
        const start = Math.max(0, reel.faces.findIndex(item => item.id === reel.face.id));
        reel.offset = (start + reel.faces.length - 1) * cellOf(reel);
        reel.spinning = true;
        reel.window.classList.add('is-spinning');
        reel.last = performance.now();
        const tick = (now) => {
            if (!reel.spinning) return;
            const dt = Math.min(34, now - reel.last);
            reel.last = now;
            const cell = cellOf(reel);
            reel.offset += dt * 1.55;
            const lap = reel.faces.length * cell * 8;
            if (reel.offset > lap) reel.offset -= reel.faces.length * cell * 6;
            paintOffset(reel);
            reel.raf = requestAnimationFrame(tick);
        };
        reel.raf = requestAnimationFrame(tick);
    }

    function halt() {
        if (!round || !round.pending.length) return;
        const stopAll = modeBtn.getAttribute('aria-pressed') === 'true';
        const ids = stopAll ? round.pending.slice() : round.pending.slice(0, 1);
        round.pending = round.pending.filter(id => !ids.includes(id));
        if (!round.pending.length) stopBtn.disabled = true;
        landing += ids.length;
        ids.forEach((id, index) => window.setTimeout(() => landReel(id), stopAll ? index * 380 : 0));
    }

    function landReel(id) {
        const reel = reels.find(item => item.id === id);
        const face = round.data.faces.find(item => item.reel === id);
        land(reel, face).then(() => {
            landing -= 1;
            reel.face = face;
            if (round && !round.pending.length && landing === 0) finish();
        });
    }

    function land(reel, face) {
        if (reduce || !reel.spinning) {
            showFace(reel, face);
            thud();
            return Promise.resolve();
        }
        stopMotion(reel);
        reel.window.classList.add('is-spinning');
        const cell = cellOf(reel);
        const centerIndex = Math.round(reel.offset / cell) + 1;
        let index = centerIndex + 11 + reel.index * 2;
        const known = reel.faces.findIndex(item => item.id === face.id);
        if (known >= 0) {
            while ((index % reel.faces.length) !== known) index += 1;
        }
        while (reel.strip.children.length <= index + 2) reel.faces.forEach(item => reel.strip.append(faceNode(item)));
        if (known < 0) reel.strip.children[index].replaceWith(faceNode(face));
        const from = reel.offset;
        const to = (index - 1) * cell;
        const duration = 1500 + reel.index * 280;
        const started = performance.now();
        return new Promise(resolve => {
            const step = (now) => {
                const t = Math.min(1, (now - started) / duration);
                let eased;
                if (t < 0.74) {
                    const u = t / 0.74;
                    eased = (1 - Math.pow(1 - u, 3)) * 1.06;
                } else {
                    const u = (t - 0.74) / 0.26;
                    eased = 1.06 - 0.06 * (1 - Math.pow(1 - u, 2));
                }
                reel.offset = from + (to - from) * eased;
                paintOffset(reel);
                if (t > 0.42) {
                    reel.window.classList.remove('is-spinning');
                    reel.window.classList.add('is-settling');
                }
                if (t < 1) {
                    reel.raf = requestAnimationFrame(step);
                    return;
                }
                reel.window.classList.remove('is-settling');
                reel.caption.textContent = face.label;
                reel.window.setAttribute('aria-label', reel.name + ', ' + face.label);
                thud();
                resolve();
            };
            reel.raf = requestAnimationFrame(step);
        });
    }

    function finish() {
        const data = round.data;
        round = null;
        landing = 0;
        stopTicks();
        stopBtn.disabled = true;
        shown = data;
        paintTicket(data);
        status.textContent = data.blurb;
        loadPlaces(data.token);
        if (data.jackpot) {
            result.hidden = true;
            document.getElementById('slot-jackpot-title').textContent = data.title;
            document.getElementById('slot-jackpot-copy').textContent = data.blurb;
            jackpot.hidden = false;
            fanfare();
            document.getElementById('slot-jackpot-close').focus();
            return;
        }
        jackpot.hidden = true;
        result.hidden = false;
        releaseControls();
    }

    function releaseControls() {
        lever.disabled = false;
        modeBtn.disabled = false;
        for (const reel of reels) reel.hold.disabled = false;
    }

    function paintTicket(data) {
        const byReel = Object.fromEntries(data.faces.map(face => [face.reel, face.label]));
        document.getElementById('slot-pass-kicker').textContent = data.title;
        document.getElementById('slot-pass-title').textContent = data.jackpot ? '최고의 궁합' : '이번 여행은 이 티켓';
        document.getElementById('slot-pass-blurb').textContent = data.blurb;
        document.getElementById('slot-pass-trip').textContent = byReel.trip || '';
        document.getElementById('slot-pass-party').textContent = byReel.party || '';
        document.getElementById('slot-pass-mood').textContent = byReel.mood || '';
        document.getElementById('slot-pass-region').textContent = byReel.region || '';
        document.getElementById('slot-pass-code').textContent = 'GG-' + String(data.token || '').slice(0, 4).toUpperCase();
        const tags = document.getElementById('slot-pass-tags');
        tags.replaceChildren(...(data.hashtags || []).map(tag => {
            const span = document.createElement('span');
            span.textContent = tag;
            return span;
        }));
        const barcode = document.getElementById('slot-barcode');
        barcode.replaceChildren();
        const token = String(data.token || 'gogo');
        for (let i = 0; i < 28; i++) {
            const bar = document.createElement('i');
            const n = token.charCodeAt(i % token.length);
            bar.style.height = (28 + (n % 24)) + 'px';
            bar.style.width = (n % 3 === 0 ? 3 : 1) + 'px';
            barcode.append(bar);
        }
    }

    async function loadPlaces(token) {
        cards.replaceChildren();
        armPass(false);
        empty.hidden = true;
        try {
            const session = await (await fetch(ctx + '/api/session')).json();
            loggedIn = Boolean(session.user);
            const body = { gameType: 'SLOT', gamePayload: { slotToken: token } };
            if (session.tripCondition) body.tripCondition = session.tripCondition;
            if (session.preferences) body.sessionPreference = session.preferences;
            const recommendation = await post('/api/recommendations', body);
            const places = recommendation.candidates || [];
            if (!places.length) {
                empty.hidden = false;
                empty.textContent = recommendation.emptyReason || '이 조합에 바로 보여줄 곳이 적어요. 자물쇠를 바꿔 다시 돌려 보세요.';
                return;
            }
            cards.replaceChildren(...featuredPlaces(places).map(place => spotCard(place, recommendation)));
            armPass(true);
        } catch (error) {
            empty.hidden = false;
            empty.textContent = error.message;
        }
    }

    function armPass(on) {
        if (on) {
            pass.href = pass.dataset.href;
            pass.classList.add('is-linked');
            pass.removeAttribute('aria-disabled');
        } else {
            pass.removeAttribute('href');
            pass.classList.remove('is-linked');
            pass.setAttribute('aria-disabled', 'true');
        }
    }

    function photoUrl(place) {
        if (typeof place.imageUrl !== 'string' || place.imageUrl.length > 2048) return '';
        try {
            const url = new URL(place.imageUrl);
            if (url.protocol === 'https:' && !url.username && !url.password) return url.href;
        } catch (_) { /* 주소가 아니면 사진 없는 곳으로 본다. */ }
        return '';
    }

    function featuredPlaces(places) {
        const pictured = [];
        const rest = [];
        for (const place of places) (photoUrl(place) ? pictured : rest).push(place);
        return pictured.concat(rest).slice(0, 3);
    }

    function spotCard(place, recommendation) {
        const article = document.createElement('article');
        article.className = 'slot-spot';
        const href = photoUrl(place);
        if (href) {
            const figure = document.createElement('div');
            figure.className = 'slot-spot-photo';
            if (place.imageCopyrightCode === 'Type3') figure.classList.add('is-contain');
            const photo = document.createElement('img');
            photo.alt = place.name + ' 사진';
            photo.loading = 'lazy';
            photo.decoding = 'async';
            photo.referrerPolicy = 'no-referrer';
            photo.addEventListener('load', () => figure.classList.add('is-ready'));
            photo.addEventListener('error', () => figure.remove());
            photo.src = href;
            figure.append(photo);
            if (place.source && place.source.sourceCode === 'KTO_TOURAPI') {
                const credit = document.createElement('span');
                credit.className = 'slot-spot-credit';
                credit.textContent = '사진: 한국관광공사';
                figure.append(credit);
            }
            article.append(figure);
        }
        const body = document.createElement('div');
        body.className = 'slot-spot-body';
        const title = document.createElement('h3');
        title.textContent = place.name;
        const where = document.createElement('p');
        where.textContent = [place.provinceName, place.regionName].filter(Boolean).join(' · ');
        const tags = document.createElement('div');
        tags.className = 'slot-spot-tags';
        for (const theme of place.themes || []) {
            const span = document.createElement('span');
            span.textContent = '#' + (THEME[theme] || theme);
            tags.append(span);
        }
        body.append(title, where, tags);
        article.append(body);
        if (loggedIn && recommendation && recommendation.resultToken && place.placeId) {
            const save = document.createElement('button');
            save.type = 'button';
            save.className = 'slot-heart';
            save.setAttribute('aria-pressed', 'false');
            save.setAttribute('aria-label', place.name + ' 보관하기');
            save.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 19.2S5.4 15.1 5.4 11a3.4 3.4 0 0 1 6.6-1.2A3.4 3.4 0 0 1 18.6 11c0 4.1-6.6 8.2-6.6 8.2z"/></svg>';
            save.addEventListener('click', () => toggleSave(place, recommendation, save));
            article.append(save);
        }
        return article;
    }

    async function toggleSave(place, recommendation, button) {
        if (button.dataset.busy === '1') return;
        button.dataset.busy = '1';
        const saved = button.getAttribute('aria-pressed') === 'true';
        try {
            if (saved) {
                await post('/api/saved-recommendations', { action: 'REMOVE', savedId: Number(button.dataset.savedId) });
                button.setAttribute('aria-pressed', 'false');
                button.removeAttribute('data-saved-id');
                button.setAttribute('aria-label', place.name + ' 보관하기');
                status.textContent = place.name + ' 보관을 취소했어요.';
            } else {
                const response = await post('/api/saved-recommendations', {
                    resultToken: recommendation.resultToken,
                    saveKey: recommendation.resultToken + '_pl_' + place.placeId,
                    placeId: place.placeId
                });
                button.dataset.savedId = String(response.savedId);
                button.setAttribute('aria-pressed', 'true');
                button.setAttribute('aria-label', place.name + ' 보관 취소');
                status.textContent = place.name + ' 여행지를 보관했어요. 하트를 다시 누르면 취소돼요.';
            }
        } catch (error) {
            status.textContent = error.message;
        } finally {
            delete button.dataset.busy;
        }
    }

    async function shareTicket() {
        if (!shown) return;
        const text = [shown.blurb, ...(shown.hashtags || [])].join('\n');
        const url = location.origin + ctx + '/slot';
        if (navigator.share) {
            try {
                await navigator.share({ title: '감감 여행 슬롯', text, url });
                return;
            } catch (error) {
                if (error && error.name === 'AbortError') return;
            }
        }
        try {
            await navigator.clipboard.writeText(text + '\n' + url);
            status.textContent = '티켓 문구를 복사했어요. 같이 떠날 친구에게 보내 주세요.';
        } catch {
            status.textContent = text;
        }
    }

    async function post(path, body) {
        const response = await fetch(ctx + path, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
            body: JSON.stringify(body)
        });
        const data = await response.json().catch(() => ({}));
        if (!response.ok) throw new Error(data.message || '다시 시도해 주세요.');
        return data;
    }

    function audio() {
        const Ctx = window.AudioContext || window.webkitAudioContext;
        if (!Ctx) return null;
        if (!audioCtx) audioCtx = new Ctx();
        if (audioCtx.state === 'suspended') audioCtx.resume();
        return audioCtx;
    }
    function tone(freq, dur, type, gain) {
        const ctx = audio();
        if (!ctx) return;
        const osc = ctx.createOscillator();
        const amp = ctx.createGain();
        osc.type = type;
        osc.frequency.setValueAtTime(freq, ctx.currentTime);
        amp.gain.setValueAtTime(gain, ctx.currentTime);
        amp.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + dur);
        osc.connect(amp);
        amp.connect(ctx.destination);
        osc.start();
        osc.stop(ctx.currentTime + dur);
    }
    function leverSound() {
        const ctx = audio();
        if (!ctx) return;
        const osc = ctx.createOscillator();
        const amp = ctx.createGain();
        osc.type = 'sawtooth';
        osc.frequency.setValueAtTime(240, ctx.currentTime);
        osc.frequency.exponentialRampToValueAtTime(70, ctx.currentTime + 0.18);
        amp.gain.setValueAtTime(0.035, ctx.currentTime);
        amp.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.2);
        osc.connect(amp);
        amp.connect(ctx.destination);
        osc.start();
        osc.stop(ctx.currentTime + 0.2);
    }
    function startTicks() {
        stopTicks();
        ticks = window.setInterval(() => tone(180, 0.035, 'square', 0.025), 110);
    }
    function stopTicks() {
        if (ticks) window.clearInterval(ticks);
        ticks = 0;
    }
    function thud() { tone(120, 0.12, 'sine', 0.05); }
    function fanfare() {
        [523, 659, 784, 1046].forEach((freq, index) => {
            const ctx = audio();
            if (!ctx) return;
            const osc = ctx.createOscillator();
            const amp = ctx.createGain();
            const at = ctx.currentTime + index * 0.12;
            osc.type = 'triangle';
            osc.frequency.value = freq;
            amp.gain.setValueAtTime(0.0001, at);
            amp.gain.exponentialRampToValueAtTime(0.06, at + 0.02);
            amp.gain.exponentialRampToValueAtTime(0.0001, at + 0.28);
            osc.connect(amp);
            amp.connect(ctx.destination);
            osc.start(at);
            osc.stop(at + 0.3);
        });
    }
});
