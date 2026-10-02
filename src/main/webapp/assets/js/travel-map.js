'use strict';
// 보관함 '나의 여행 지도'. 보관함에서 '다녀왔어요'로 바꾼 여행지와 직접 찍은 곳을 시·군·구 지도에 도장으로 보여준다.
// 지도(SVG)는 /visit-map에서 한 번만 받아오고, 도장 정보는 /api/visit-map에서 받는다. app.js는 건드리지 않고
// 보관함 화면이 열리거나 보관함 카드가 다시 그려질 때(다녀왔어요로 바꾸기 등) 알아서 새로 불러온다.
(() => {
    const root = document.getElementById('travel-map');
    if (!root) return;
    const context = document.body.dataset.context || '';
    const SVG = 'http://www.w3.org/2000/svg';
    const $ = selector => root.querySelector(selector);
    const el = (tag, cls, text) => { const n = document.createElement(tag); if (cls) n.className = cls; if (text != null) n.textContent = text; return n; };
    let svg = null, data = null, selected = null, busy = false, timer = 0, shown = new Set();   // shown: 이미 그린 도장(새 도장만 쾅 애니메이션)

    async function api(path, body) {
        let token = '';
        if (body) {   // 다른 화면에서 로그인하면 토큰이 바뀔 수 있어, 보내기 직전에 세션에서 새로 받는다.
            const session = await fetch(context + '/api/session', { credentials: 'same-origin' }).then(r => r.json()).catch(() => ({}));
            token = session.csrfToken || '';
        }
        const response = await fetch(context + '/api' + path, {
            method: body ? 'POST' : 'GET', credentials: 'same-origin',
            headers: body ? { 'Content-Type': 'application/json', 'X-CSRF-Token': token } : {},
            body: body ? JSON.stringify(body) : undefined
        });
        let json;
        try { json = await response.json(); } catch { throw new Error('서버 응답을 확인할 수 없어요. 잠시 후 다시 시도해 주세요.'); }
        if (!response.ok) { const error = new Error(json.message || '요청을 처리하지 못했어요.'); error.status = response.status; throw error; }
        return json;
    }

    /** 전국 지도를 처음 한 번만 받아 끼운다. */
    async function loadMap() {
        if (svg) return;
        const response = await fetch(context + '/visit-map', { credentials: 'same-origin' });
        if (!response.ok) throw new Error('지도를 불러오지 못했어요.');
        const holder = $('#tm-map');
        holder.innerHTML = await response.text();
        svg = holder.querySelector('svg');
        holder.removeAttribute('aria-busy');
        svg.addEventListener('click', event => { const path = event.target.closest('.tm-districts path'); if (path) select(path.dataset.code); });
        $('#tm-district-total').textContent = paths().length;
        $('#tm-district-list').replaceChildren(...paths().map(p => { const option = document.createElement('option'); option.value = p.dataset.label; option.label = p.dataset.provinceName; return option; }));
    }
    const paths = () => [...svg.querySelectorAll('.tm-districts path')];
    const pathOf = code => svg?.querySelector(`.tm-districts path[data-code="${CSS.escape(code)}"]`);
    const stampOf = code => data?.districts.find(d => d.code === code);
    const labelOf = code => pathOf(code)?.dataset.label || '';
    function status(text) { $('#tm-status').textContent = text; }

    /** 보관함 화면이 보일 때만 새로 불러온다(숨어 있으면 지도 크기를 잴 수 없다). */
    async function refresh() {
        if (root.closest('[hidden]')) return;
        try { await loadMap(); } catch (error) { status(error.message); return; }
        try { data = await api('/visit-map'); status(''); }
        catch (error) {
            data = { districts: [], provinceTotal: 17 };
            status(error.status === 401 ? '로그인하면 다녀온 곳이 지도에 도장으로 찍혀요.' : error.message);
        }
        render();
    }
    function schedule() { clearTimeout(timer); timer = setTimeout(refresh, 250); }

    function render() {
        if (!svg || !data) return;
        const visited = new Set(data.districts.map(d => d.code));
        for (const path of paths()) {
            const stamp = stampOf(path.dataset.code);
            path.classList.toggle('visited', visited.has(path.dataset.code));
            path.classList.toggle('manual-only', !!stamp && !stamp.trips.length);
            path.classList.toggle('selected', path.dataset.code === selected);
        }
        const total = Number(data.districtTotal) || paths().length;
        const provinces = new Set(data.districts.map(d => d.provinceCode)).size;
        $('#tm-districts').textContent = data.districts.length;
        $('#tm-district-total').textContent = total;
        $('#tm-provinces').textContent = provinces;
        $('#tm-province-total').textContent = data.provinceTotal || 17;
        $('#tm-progress-bar').style.width = `${Math.min(100, data.districts.length / total * 100)}%`;
        renderDetail();
    }
    function stamp(x, y, kind, code) {
        const g = document.createElementNS(SVG, 'g');
        g.setAttribute('class', `tm-stamp ${kind}`);
        g.setAttribute('transform', `translate(${x} ${y}) rotate(-14)`);
        const ink = document.createElementNS(SVG, 'g');   // 애니메이션은 안쪽 묶음에만 (바깥 묶음은 자리·기울기)
        ink.setAttribute('class', 'tm-stamp-ink');
        const ring = document.createElementNS(SVG, 'circle'); ring.setAttribute('r', '11');
        const mark = document.createElementNS(SVG, 'path'); mark.setAttribute('d', kind === 'trip' ? 'M-5.5 .5l3.5 4 7.5-9' : 'M-5 0h10M0 -5v10');
        ink.append(ring, mark); g.append(ink);
        if (code === selected) g.classList.add('selected');
        if (!shown.has(code)) g.classList.add('fresh');   // 방금 찍힌 도장만 쾅
        return g;
    }

    function select(code) {
        selected = code;
        render();
        $('#tm-detail').scrollIntoView({ block: 'nearest', behavior: 'smooth' });
    }

    /** 고른 시·군·구의 도장 상태와 찍기/지우기 버튼. */
    function renderDetail() {
        const box = $('#tm-detail');
        if (!selected || !pathOf(selected)) { box.replaceChildren(el('p', 'tm-hint', '지도에서 시·군·구를 눌러보세요.')); return; }
        const path = pathOf(selected), stamp = stampOf(selected);
        const head = el('div', 'tm-detail-head');
        head.append(el('small', '', path.dataset.provinceName), el('h3', '', path.dataset.label));
        const items = [head];
        if (stamp?.trips.length) {
            items.push(el('p', 'tm-detail-note', '보관함에서 다녀왔어요로 표시한 여행이에요.'));
            const list = el('ul', 'tm-trips');
            list.append(...stamp.trips.map(t => el('li', '', t.name)));
            items.push(list);
        }
        if (stamp?.manual) {
            items.push(el('p', 'tm-detail-note', stamp.trips.length ? '직접 찍은 도장도 함께 있어요.' : '직접 찍은 도장이에요.'));
            items.push(action('도장 지우기', 'secondary', () => save(selected, 'REMOVE')));
        } else if (!stamp?.trips.length) {
            items.push(el('p', 'tm-detail-note', '아직 도장이 없어요. 다녀온 곳이라면 찍어보세요!'));
            items.push(action('다녀왔어요 도장 쾅', 'primary', () => save(selected, 'ADD')));
        }
        box.replaceChildren(...items);
    }
    function action(text, kind, handler) {
        const button = el('button', `button ${kind} tm-action`, text);
        button.type = 'button'; button.disabled = busy;
        button.addEventListener('click', handler);
        return button;
    }

    async function save(code, action) {
        if (busy) return;
        busy = true; root.setAttribute('aria-busy', 'true'); renderDetail();
        try {
            data = await api('/visit-map', { districtCode: code, action });
            selected = code;
            const label = labelOf(code), still = !!stampOf(code);
            status(action === 'ADD' ? `${label}에 도장 쾅! 다녀온 곳으로 찍었어요.` : still ? `${label}의 직접 찍은 도장을 지웠어요. 보관함 여행 도장은 남아 있어요.` : `${label} 도장을 지웠어요.`);
        } catch (error) {
            status(error.status === 401 ? '로그인하면 다녀온 곳을 직접 찍을 수 있어요.' : error.message);
        } finally {
            busy = false; root.removeAttribute('aria-busy'); render();
        }
    }

    // 이름으로 찾아 찍기: 서울 구처럼 작아서 누르기 어려운 곳을 위해.
    $('#tm-search').addEventListener('submit', async event => {
        event.preventDefault();
        if (!svg) return;
        const query = $('#tm-search-input').value.trim().replace(/\s+/g, ' ');
        if (!query) return;
        const all = paths();
        const found = all.filter(p => p.dataset.label === query);
        const matches = found.length ? found : all.filter(p => p.dataset.label.includes(query) || `${p.dataset.provinceName} ${p.dataset.label}`.includes(query));
        if (!matches.length) { status(`'${query}'에 맞는 시·군·구를 찾지 못했어요.`); return; }
        if (matches.length > 1) { status(`'${query}'인 곳이 ${matches.length}곳 있어요: ${matches.slice(0, 5).map(p => `${p.dataset.provinceName} ${p.dataset.label}`).join(', ')}. 목록에서 골라주세요.`); return; }
        const code = matches[0].dataset.code;
        select(code);
        if (!stampOf(code)) await save(code, 'ADD');
        else status(`${labelOf(code)}에는 이미 도장이 있어요.`);
        $('#tm-search-input').value = '';
    });

    // 보관함 화면이 열릴 때, 그리고 보관함 카드가 다시 그려질 때(다녀왔어요로 바꾸기, 보관 취소 등) 새로 불러온다.
    const screen = root.closest('.screen');
    if (screen) new MutationObserver(schedule).observe(screen, { attributes: true, attributeFilter: ['hidden'] });
    const cards = document.getElementById('archive-places');
    if (cards) new MutationObserver(schedule).observe(cards, { childList: true });
    
    // 보관함 위쪽 '나의 여행 지도' 버튼으로 펼치고 접는다. 펼칠 때 새로 불러온다(숨어 있는 동안엔 불러오지 않는다).
    const opener = document.getElementById('tm-open');
    function toggleMap(open) {
        root.hidden = !open;
        if (opener) {
            opener.setAttribute('aria-expanded', String(open));
            opener.textContent = open ? '🗺️ 여행 지도 닫기' : '🗺️ 나의 여행 지도';
        }
        if (open) { schedule(); root.scrollIntoView({ behavior: 'smooth', block: 'start' }); }
        else opener?.focus();
    }
    opener?.addEventListener('click', () => toggleMap(root.hidden));
    $('[data-tm-close]')?.addEventListener('click', () => toggleMap(false));
    schedule();
})();