'use strict';
// 보관함 '나의 여행 지도'. 보관함에서 '다녀왔어요'로 바꾼 여행지와 직접 표시한 곳을 지도에 색칠한다.
// 전국 시·군·구 지도(/visit-map)에서 시·군·구를 누르면 그곳의 읍면동 확대 지도(/visit-map/emd?sgg=)가 열리고,
// 읍면동 단위로 표시할 수 있다. 다녀온 정보는 /api/visit-map. app.js는 건드리지 않고
// 보관함 화면이 열리거나 보관함 카드가 다시 그려질 때(다녀왔어요로 바꾸기 등) 알아서 새로 불러온다.
(() => {
    const root = document.getElementById('travel-map');
    if (!root) return;
    const context = document.body.dataset.context || '';
    const $ = selector => root.querySelector(selector);
    const el = (tag, cls, text) => { const n = document.createElement(tag); if (cls) n.className = cls; if (text != null) n.textContent = text; return n; };
    const zooms = new Map();   // 시·군·구 코드 → 읍면동 확대 지도 SVG 문자열 (한 번 받은 건 다시 안 받는다)
    let svg = null, data = null, selected = null, busy = false, timer = 0;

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
    const emdStampOf = code => data?.emds.find(e => e.code === code);
    const labelOf = code => pathOf(code)?.dataset.label || '';
    function status(text) { $('#tm-status').textContent = text; }

    /** 보관함 화면과 지도가 보일 때만 새로 불러온다(숨어 있으면 지도 크기를 잴 수 없다). */
    async function refresh() {
        if (root.closest('[hidden]')) return;
        try { await loadMap(); } catch (error) { status(error.message); return; }
        try { data = await api('/visit-map'); status(''); }
        catch (error) {
            data = { districts: [], emds: [], provinceTotal: 17 };
            status(error.status === 401 ? '로그인하면 다녀온 곳이 지도에 표시돼요.' : error.message);
        }
        render();
    }
    function schedule() { clearTimeout(timer); timer = setTimeout(refresh, 250); }

    /**
     * 전국 지도 색칠. 보관함 여행이 있는 시·군·구는 연두, 직접 표시만 한 곳은 하늘색.
     * 안의 읍면동을 많이 다녀올수록 진하게 칠한다(--tm-fill).
     */
    function render() {
        if (!svg || !data) return;
        for (const path of paths()) {
            const stamp = stampOf(path.dataset.code);
            path.classList.toggle('visited', !!stamp);
            path.classList.toggle('manual-only', !!stamp && !stamp.trips.length);
            path.classList.toggle('selected', path.dataset.code === selected);
            if (!stamp) { path.style.removeProperty('--tm-fill'); continue; }
            const visited = Math.max(stamp.emdVisited, stamp.trips.length ? 1 : 0);
            const ratio = stamp.emdTotal ? visited / stamp.emdTotal : 0;
            path.style.setProperty('--tm-fill', (visited ? .45 + .55 * Math.min(1, ratio * 2) : .45).toFixed(2));
        }
        const total = Number(data.districtTotal) || paths().length;
        $('#tm-districts').textContent = data.districts.length;
        $('#tm-district-total').textContent = total;
        $('#tm-provinces').textContent = new Set(data.districts.map(d => d.provinceCode)).size;
        $('#tm-province-total').textContent = data.provinceTotal || 17;
        const emdCount = $('#tm-emds'); if (emdCount) emdCount.textContent = data.emds.length;
        const emdTotal = $('#tm-emd-total'); if (emdTotal) emdTotal.textContent = data.emdTotal || '-';
        $('#tm-progress-bar').style.width = `${Math.min(100, data.districts.length / total * 100)}%`;
        renderDetail();
    }

    function select(code) {
        selected = code;
        render();
        $('#tm-detail').scrollIntoView({ block: 'nearest', behavior: 'smooth' });
    }

    /** 고른 시·군·구: 읍면동 확대 지도 + 읍면동 목록 + 시·군·구째 표시 버튼. */
    function renderDetail() {
        const box = $('#tm-detail');
        if (!selected || !pathOf(selected)) { box.replaceChildren(el('p', 'tm-hint', '지도에서 시·군·구를 눌러보세요. 읍면동까지 표시할 수 있어요.')); return; }
        const path = pathOf(selected), stamp = stampOf(selected);
        const head = el('div', 'tm-detail-head');
        head.append(el('small', '', path.dataset.provinceName), el('h3', '', path.dataset.label));
        const count = el('p', 'tm-emd-count');
        const zoom = el('div', 'tm-zoom');
        const chips = el('div', 'tm-chips');
        const items = [head, count, zoom, chips];
        if (stamp?.trips.length) {
            const list = el('ul', 'tm-trips');
            list.append(...stamp.trips.map(t => el('li', '', t.name)));
            items.push(el('p', 'tm-detail-note', '보관함에서 다녀왔어요로 표시한 여행'), list);
        }
        if (stamp?.manual) {
            items.push(el('p', 'tm-detail-note', '읍면동 말고 시·군·구째로 표시한 기록이 있어요.'));
            items.push(action('시·군·구 표시 지우기', 'secondary', () => save({ districtCode: selected, action: 'REMOVE' })));
        } else if (!stamp) {
            items.push(action(`동은 모르지만 ${path.dataset.label} 다녀왔어요`, 'secondary', () => save({ districtCode: selected, action: 'ADD' })));
        }
        box.replaceChildren(...items);
        loadZoom(selected, zoom, chips, count);
    }

    /** 읍면동 확대 지도를 받아(처음 한 번) 다녀온 곳을 칠하고, 누를 수 있는 이름 목록을 만든다. */
    async function loadZoom(code, zoom, chips, count) {
        zoom.replaceChildren(el('p', 'tm-loading small', '읍면동을 펼치는 중이에요…'));
        let markup = zooms.get(code);
        if (!markup) {
            try {
                const response = await fetch(`${context}/visit-map/emd?sgg=${encodeURIComponent(code)}`, { credentials: 'same-origin' });
                if (!response.ok) throw new Error();
                markup = await response.text();
                zooms.set(code, markup);
            } catch { zoom.replaceChildren(el('p', 'tm-hint', '읍면동 지도를 불러오지 못했어요.')); return; }
        }
        if (code !== selected) return;   // 그사이 다른 곳을 눌렀으면 버린다
        zoom.innerHTML = markup;
        const emdPaths = [...zoom.querySelectorAll('.tm-emds path')];
        let visited = 0;
        for (const p of emdPaths) {
            const e = emdStampOf(p.dataset.code);
            p.classList.toggle('trip', !!e?.trips.length);
            p.classList.toggle('manual', !!e?.manual && !e.trips.length);
            if (e) visited++;
            p.addEventListener('click', () => toggleEmd(p.dataset.code, p.dataset.label));
        }
        count.textContent = `읍면동 ${visited} / ${emdPaths.length}곳 다녀왔어요`;
        // 작은 동은 지도에서 누르기 어려워 이름 목록도 같이 둔다.
        chips.replaceChildren(...emdPaths.map(p => {
            const e = emdStampOf(p.dataset.code);
            const chip = el('button', `tm-chip${e?.trips.length ? ' trip' : e ? ' manual' : ''}`, p.dataset.label);
            chip.type = 'button'; chip.disabled = busy;
            chip.setAttribute('aria-pressed', String(!!e));
            chip.addEventListener('click', () => toggleEmd(p.dataset.code, p.dataset.label));
            chip.addEventListener('mouseenter', () => p.classList.add('hover'));
            chip.addEventListener('mouseleave', () => p.classList.remove('hover'));
            return chip;
        }));
    }

    function toggleEmd(code, name) {
        const e = emdStampOf(code);
        if (e?.trips.length && !e.manual) { status(`${name}은(는) 보관함의 '다녀왔어요' 여행(${e.trips.join(', ')})으로 표시된 곳이에요.`); return; }
        save({ emdCode: code, action: e ? 'REMOVE' : 'ADD' }, name);
    }

    function action(text, kind, handler) {
        const button = el('button', `button ${kind} tm-action`, text);
        button.type = 'button'; button.disabled = busy;
        button.addEventListener('click', handler);
        return button;
    }

    async function save(body, name) {
        if (busy) return;
        busy = true; root.setAttribute('aria-busy', 'true');
        const label = name || labelOf(body.districtCode);
        try {
            data = await api('/visit-map', body);
            status(body.action === 'ADD' ? `${label} 다녀왔어요! 지도에 표시했어요.` : `${label} 표시를 지웠어요.`);
        } catch (error) {
            status(error.status === 401 ? '로그인하면 다녀온 곳을 직접 표시할 수 있어요.' : error.message);
        } finally {
            busy = false; root.removeAttribute('aria-busy'); render();
        }
    }

    // 이름으로 찾기: 시·군·구 이름이면 그곳을 열고, 열려 있는 시·군·구의 읍면동 이름이면 바로 표시한다.
    $('#tm-search').addEventListener('submit', event => {
        event.preventDefault();
        if (!svg) return;
        const query = $('#tm-search-input').value.trim().replace(/\s+/g, ' ');
        if (!query) return;
        const emd = selected && [...root.querySelectorAll('.tm-emds path')].find(p => p.dataset.label === query);
        if (emd) { toggleEmd(emd.dataset.code, emd.dataset.label); $('#tm-search-input').value = ''; return; }
        const all = paths();
        const found = all.filter(p => p.dataset.label === query);
        const matches = found.length ? found : all.filter(p => p.dataset.label.includes(query) || `${p.dataset.provinceName} ${p.dataset.label}`.includes(query));
        if (!matches.length) { status(`'${query}'에 맞는 시·군·구를 찾지 못했어요. 읍면동은 시·군·구를 먼저 열고 찾아주세요.`); return; }
        if (matches.length > 1) { status(`'${query}'인 곳이 ${matches.length}곳 있어요: ${matches.slice(0, 5).map(p => `${p.dataset.provinceName} ${p.dataset.label}`).join(', ')}. 목록에서 골라주세요.`); return; }
        select(matches[0].dataset.code);
        status(`${matches[0].dataset.label}을(를) 열었어요. 다녀온 읍면동을 눌러보세요.`);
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