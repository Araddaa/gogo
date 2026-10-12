'use strict';
// 여행 루트의 숙소 고르기. 일정표의 "n일차 밤 숙소 정하기"를 누르면 그날 마지막 방문지 근처 숙소를 보여주고,
// 이름으로 예약한 숙소도 찾을 수 있다. 목록은 /api/lodgings(관광공사), 고르면 숙소 번호만 POST /route로 보낸다.
(() => {
    const dialog = document.getElementById('rt-lodging-dialog');
    if (!dialog) return;
    const context = document.currentScript?.dataset.context || '';
    const $ = id => document.getElementById(id);
    const results = $('rt-lodging-results'), status = $('rt-lodging-status'), searchForm = $('rt-lodging-search'), query = $('rt-lodging-query');
    let night = null, near = null, version = 0;

    const el = (tag, cls, text) => { const n = document.createElement(tag); if (cls) n.className = cls; if (text != null) n.textContent = text; return n; };
    const distance = m => m == null ? '' : m < 1000 ? `${m}m` : `${(m / 1000).toFixed(1)}km`;

    function open(button) {
        night = button.dataset.lodgingNight;
        near = { lat: button.dataset.lat, lng: button.dataset.lng, name: button.dataset.near };
        $('rt-lodging-title').textContent = `${night}일차 밤 숙소`;
        $('rt-lodging-sub').textContent = `${near.name} 근처에서 찾았어요. 고르면 그날 일정이 숙소에서 끝나고, 다음 날은 숙소에서 출발해요.`;
        tab('near');
        dialog.showModal();
    }

    function tab(which) {
        dialog.querySelectorAll('[data-lodging-tab]').forEach(b => b.setAttribute('aria-selected', String(b.dataset.lodgingTab === which)));
        searchForm.hidden = which !== 'search';
        version++;   // 이전 탭에서 아직 오고 있는 응답은 버린다
        results.replaceChildren();
        if (which === 'near') load(`lat=${encodeURIComponent(near.lat)}&lng=${encodeURIComponent(near.lng)}`, '근처 숙소를 찾는 중이에요…');
        else { status.textContent = '예약한 숙소 이름을 입력해주세요. 지역 이름을 같이 쓰면 더 잘 찾아요.'; query.focus(); }
    }

    async function load(params, waiting) {
        const mine = ++version;
        status.textContent = waiting;
        results.replaceChildren();
        let data;
        try {
            const response = await fetch(`${context}/api/lodgings?${params}`, { credentials: 'same-origin' });
            data = await response.json().catch(() => ({}));
            if (!response.ok) throw new Error(data.message || '숙소 정보를 불러오지 못했어요.');
        } catch (error) {
            if (mine === version) status.textContent = error.message === 'Failed to fetch' ? '서버에 연결하지 못했어요. 잠시 후 다시 시도해주세요.' : error.message;
            return;
        }
        if (mine !== version) return;   // 그사이 다른 탭·검색을 눌렀으면 버린다
        const items = data.items || [];
        status.textContent = items.length ? `${items.length}곳을 찾았어요.` : '조건에 맞는 숙소를 찾지 못했어요. 다른 이름으로 찾아보세요.';
        results.replaceChildren(...items.map(card));
    }

    function card(item) {
        const li = el('li', 'rt-lodging-card');
        if (item.imageUrl) {
            const img = el('img'); img.src = item.imageUrl; img.alt = ''; img.loading = 'lazy'; img.referrerPolicy = 'no-referrer';
            img.addEventListener('error', () => img.remove());
            li.append(img);
        } else li.append(el('span', 'rt-lodging-noimg', '🛏'));
        const info = el('div', 'rt-lodging-info');
        info.append(el('strong', '', item.name));
        const meta = [item.address, item.tel].filter(Boolean).join(' · ');
        if (meta) info.append(el('small', '', meta));
        if (item.distanceMeters != null) info.append(el('em', '', `${near.name}에서 ${distance(item.distanceMeters)}`));
        const choose = el('button', 'button primary', '여기서 묵을래요');
        choose.type = 'button';
        choose.addEventListener('click', () => {
            $('rt-lodging-night').value = night;
            $('rt-lodging-content').value = item.contentId;
            choose.disabled = true; choose.textContent = '일정에 넣는 중…';
            $('rt-lodging-choose').submit();
        });
        li.append(info, choose);
        return li;
    }

    document.querySelectorAll('[data-lodging-night]').forEach(b => b.addEventListener('click', () => open(b)));
    dialog.querySelectorAll('[data-lodging-tab]').forEach(b => b.addEventListener('click', () => tab(b.dataset.lodgingTab)));
    dialog.querySelector('[data-lodging-close]')?.addEventListener('click', () => dialog.close());
    dialog.addEventListener('click', event => { if (event.target === dialog) dialog.close(); });
    searchForm.addEventListener('submit', event => {
        event.preventDefault();
        const q = query.value.trim();
        if (q.length < 2) {
            version++;   // 이전 결과와 오고 있는 응답을 버려, 안내 아래에 예전 숙소가 남지 않게 한다
            results.replaceChildren();
            status.textContent = '숙소 이름을 두 글자 이상 입력해주세요.';
            return;
        }
        load(`q=${encodeURIComponent(q)}`, `'${q}' 숙소를 찾는 중이에요…`);
    });
})();