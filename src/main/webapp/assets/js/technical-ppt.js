(() => {
    'use strict';
    if (document.getElementById('tech-ppt-trigger')) return;
    const context = document.currentScript?.dataset.context || '';
    const base = `${context}/assets/presentation/`;
    const topics = {
        home: { title: '감감 서비스 구조', slides: [6, 9] },
        preferences: { title: '취향과 여행 조건', slides: [7, 11] },
        games: { title: '게임과 여행지 추천', slides: [10, 11] },
        result: { title: '추천 결과 처리', slides: [11, 10, 9] },
        archive: { title: '보관함과 여행 일정', slides: [12, 14, 16, 18, 19, 26] },
        route: { title: '여행 동선 계산', slides: [14, 15, 16, 17, 18, 19, 20] },
        shared: { title: '함께 여행 · 공동 편집과 동선 만들기', slides: [22, 23, 24, 25, 'shared-controls', 'shared-flow', 15, 16, 17, 20] },
        reviews: { title: '후기와 여행 기록', slides: [26, 9] }
    };
    function currentTopic() {
        const path = location.pathname.slice(context.length);
        if (path.startsWith('/shared-trip')) return topics.shared;
        if (path.startsWith('/route')) return topics.route;
        if (path.startsWith('/travel-notes') || path.startsWith('/visit')) return topics.reviews;
        if (/^\/(dart|tarot|slot|volley)/.test(path)) return topics.games;
        const visibleScreen = document.querySelector('.screen:not([hidden])');
        const hash = visibleScreen?.id.replace(/^screen-/, '') || location.hash.slice(1).split('?')[0];
        if (hash === 'archive') {
            if (document.querySelector('#travel-map:not([hidden])')) return topics.reviews;
            return topics.archive;
        }
        if (hash === 'mypage') return topics.reviews;
        if (hash === 'preferences' || hash === 'conditions') return topics.preferences;
        if (hash === 'result') return topics.result;
        if (hash === 'games' || /roulette|tarot|worldcup|pinball|marble|dart|slot|mbti/.test(hash)) return topics.games;
        return topics.home;
    }
    const trigger = document.createElement('button');
    trigger.id = 'tech-ppt-trigger'; trigger.type = 'button';
    trigger.className = 'tech-ppt-trigger';
    trigger.textContent = 'PPT';
    trigger.setAttribute('aria-haspopup', 'dialog');
    trigger.setAttribute('aria-controls', 'tech-ppt-dialog');
    const anchor = document.querySelector('.shared-head-actions') || document.querySelector('.topbar');
    if (anchor) anchor.append(trigger);
    else { trigger.classList.add('is-floating'); document.body.append(trigger); }
    const dialog = document.createElement('dialog');
    dialog.id = 'tech-ppt-dialog'; dialog.className = 'tech-ppt-dialog';
    dialog.setAttribute('aria-labelledby', 'tech-ppt-title');
    dialog.innerHTML = `<header class="tech-ppt-head"><div><h2 id="tech-ppt-title"></h2><p>현재 페이지의 기능과 구현 원리</p></div><button type="button" class="tech-ppt-close" aria-label="기술 PPT 닫기">×</button></header><div class="tech-ppt-stage"><img alt=""><p class="tech-ppt-status" role="status"></p></div><footer class="tech-ppt-footer"><span class="tech-ppt-page" aria-live="polite"></span><div class="tech-ppt-footer-group"><button type="button" data-tech-prev aria-label="이전 기술 슬라이드">← 이전</button><button type="button" data-tech-next aria-label="다음 기술 슬라이드">다음 →</button></div></footer>`;
    document.body.append(dialog);
    const image = dialog.querySelector('img');
    const status = dialog.querySelector('.tech-ppt-status');
    const previous = dialog.querySelector('[data-tech-prev]');
    const next = dialog.querySelector('[data-tech-next]');
    const page = dialog.querySelector('.tech-ppt-page');
    let topic = topics.home, index = 0, titles = {}, manifestPromise;
    const positions = new Map();
    function positionKey() {
        const name = Object.keys(topics).find(key => topics[key] === topic);
        return `gogo-tech-ppt:last-slide:${context}:${name}`;
    }
    function restorePosition() {
        const key = positionKey();
        let saved = positions.get(key);
        try { saved = sessionStorage.getItem(key) ?? saved; } catch (_) { /* Storage may be unavailable. */ }
        const savedIndex = topic.slides.findIndex(slide => String(slide) === saved);
        return savedIndex < 0 ? 0 : savedIndex;
    }
    function savePosition() {
        const key = positionKey(), slide = String(topic.slides[index]);
        positions.set(key, slide);
        try { sessionStorage.setItem(key, slide); } catch (_) { /* Keep the in-page fallback. */ }
    }
    function render() {
        savePosition();
        const number = topic.slides[index];
        const title = titles[number] || '기술 설명';
        dialog.querySelector('h2').textContent = topic.title;
        page.textContent = `${index + 1} / ${topic.slides.length} · ${title}`;
        previous.disabled = index === 0; next.disabled = index === topic.slides.length - 1;
        status.textContent = '슬라이드를 불러오는 중이에요.'; status.hidden = false;
        image.alt = `${topic.title}: ${title}`;
        image.src = `${base}slide-${String(number).padStart(2, '0')}.png`;
        if (image.complete && image.naturalWidth) status.hidden = true;
    }
    image.addEventListener('load', () => { status.hidden = true; });
    image.addEventListener('error', () => { status.textContent = '슬라이드를 불러오지 못했어요. 페이지를 새로고침해 주세요.'; status.hidden = false; });
    trigger.addEventListener('click', async () => {
        topic = currentTopic(); index = restorePosition(); render(); dialog.showModal(); document.documentElement.classList.add('tech-ppt-open');
        manifestPromise ||= fetch(`${base}slides.json`).then(r => { if (!r.ok) throw Error(); return r.json(); }).catch(() => ({}));
        titles = await manifestPromise;
        if (dialog.open) render();
    });
    function close() { dialog.close(); trigger.focus(); }
    dialog.addEventListener('close', () => { document.documentElement.classList.remove('tech-ppt-open'); });
    dialog.querySelector('.tech-ppt-close').addEventListener('click', close);
    dialog.addEventListener('click', event => { if (event.target === dialog) { const r = dialog.getBoundingClientRect(); if (event.clientX < r.left || event.clientX > r.right || event.clientY < r.top || event.clientY > r.bottom) close(); } });
    previous.addEventListener('click', () => { if (index > 0) { index--; render(); } });
    next.addEventListener('click', () => { if (index < topic.slides.length - 1) { index++; render(); } });
    dialog.addEventListener('keydown', event => {
        if (event.key === 'ArrowLeft') { event.preventDefault(); previous.click(); }
        if (event.key === 'ArrowRight') { event.preventDefault(); next.click(); }
    });
    function label() { trigger.title = `${currentTopic().title} 기술 PPT`; trigger.setAttribute('aria-label', `${currentTopic().title} 기술 PPT 열기`); }
    window.addEventListener('hashchange', label); label();
})();
