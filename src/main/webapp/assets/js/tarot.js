'use strict';
// 여행 타로: 서버 JSP 테이블을 새로고침 없이 바꾼다. 판정·카드 정보는 모두 서버(TarotServlet)가 갖고,
// 이 스크립트는 폼을 fetch로 보내 #tr-table을 바꾸고, 섞기 연출과 키보드 이동을 돕는다.
// JavaScript가 없어도 같은 폼이 일반 제출(PRG)로 동작한다.
(() => {
    const main = document.querySelector('[data-tarot]');
    if (!main) return;
    let busy = false;
    let resultCueObserver = null;

    function observeResultCue(table) {
        resultCueObserver?.disconnect();
        resultCueObserver = null;
        const cue = table?.querySelector('.tr-result-cue');
        const title = table?.querySelector('#tr-reading-title');
        if (!cue || !title || typeof window.IntersectionObserver !== 'function') return;
        resultCueObserver = new window.IntersectionObserver(entries => {
            const entry = entries[0];
            // 결과가 보이거나 이미 지나쳤다면 안내를 감춘다. 카드로 올라오면 다시 표시한다.
            cue.hidden = entry.isIntersecting || entry.boundingClientRect.top < 0;
        }, { rootMargin: '0px 0px -10% 0px', threshold: 0 });
        resultCueObserver.observe(title);
    }

    function live(text) { const el = document.getElementById('tr-live'); if (el) el.textContent = text; }

    // 서버가 직접 알린 실패(text/plain)만 그대로 보여 준다. 에러 페이지 HTML이 안내 문구 자리에 찍히지 않게 한다.
    class ShownError extends Error {}
    function failure(response, text) {
        const plain = (response.headers?.get('Content-Type') || '').startsWith('text/plain');
        if (plain && text.trim()) return new ShownError(text.trim());
        return new ShownError(response.status >= 500
            ? '잠시 문제가 생겼어요. 잠시 후 다시 시도해 주세요.'
            : '요청을 처리하지 못했어요. 화면을 새로 고친 뒤 다시 시도해 주세요.');
    }

    // 원래부터 잠긴 버튼(첫 섞기 전의 '떼기' 등)은 요청이 끝나도 잠긴 상태로 둔다.
    function lockTable(table) {
        const buttons = [...table.querySelectorAll('button:not(:disabled)')];
        table.setAttribute('aria-busy', 'true');
        buttons.forEach(button => { button.disabled = true; });
        return () => {
            table.removeAttribute('aria-busy');
            buttons.forEach(button => { button.disabled = false; });
        };
    }

    async function shuffleDeck(table) {
        const deck = table.querySelector('.tr-deck.shuffling');
        if (!deck) return;
        deck.classList.remove('shuffling'); // CSS의 일반 폼 제출용 연출 대신 장별로 움직인다.
        const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
        if (motion.matches || !deck.animate) return;

        const status = table.querySelector('#tr-live');
        const doneMessage = status.textContent;
        status.textContent = '두 묶음의 카드를 한 장씩 맞물려 섞고 있어요…';
        deck.classList.add('is-shuffling');
        const animations = [];
        const cancel = () => animations.forEach(animation => animation.cancel());
        const onMotionChange = event => { if (event.matches) cancel(); };
        motion.addEventListener('change', onMotionChange);
        try {
            const start = document.timeline.currentTime;
            deck.querySelectorAll('.tr-shuffle-card').forEach((card, i) => {
                const side = i % 2 === 0 ? -1 : 1;
                const layer = i * .3;
                const rest = `translate3d(${i * .15}px,${-layer}px,0)`;
                const lifted = `translate3d(${i * .15 - 3}px,${-layer - 16}px,8px) rotate(-3deg)`;
                const split = `translate3d(calc(var(--riffle-distance) * ${side}),${-22 - layer}px,12px) rotate(${side * 12}deg) rotateY(${side * -18}deg)`;
                const released = `translate3d(${side * 24}px,${8 - layer}px,0) rotate(${side * 3}deg)`;
                // 아랫장부터 좌·우 번갈아 떨어뜨린다. 앞면이나 실제 카드 순서는 쓰지 않는다.
                const releaseAt = .31 + i * .009;
                const animation = card.animate([
                    { offset: 0, transform: rest, easing: 'ease-out' },
                    { offset: .1, transform: lifted, easing: 'cubic-bezier(.4,0,.2,1)' },
                    { offset: .24, transform: split },
                    { offset: releaseAt, transform: split, easing: 'cubic-bezier(.3,0,.7,1)' },
                    { offset: releaseAt + .085, transform: released },
                    { offset: .7, transform: released, easing: 'cubic-bezier(.4,0,.2,1)' },
                    { offset: .83, transform: `translate3d(${i * .15}px,${-layer - 4}px,0)` },
                    { offset: .9, transform: `translate3d(${i * .15 - 3}px,${-layer - 9}px,0) rotate(-2deg)`, easing: 'ease-in' },
                    { offset: 1, transform: rest }
                ], { duration: 3100, fill: 'both' });
                if (start !== null) animation.startTime = start;
                animations.push(animation);
            });
            // 취소(동작 줄이기 변경 포함)도 완료로 처리해 조작이 잠긴 채 남지 않게 한다.
            await Promise.allSettled(animations.map(animation => animation.finished));
        } finally {
            cancel();
            motion.removeEventListener('change', onMotionChange);
            deck.classList.remove('is-shuffling');
            status.textContent = doneMessage;
        }
    }

    async function send(form, submitter) {
        if (busy) return;
        busy = true;
        const table = document.getElementById('tr-table');
        // 누른 버튼의 name/value(pile, pos, slot)를 먼저 담는다. 비활성화된 버튼은 폼 값에서 빠진다.
        const body = new URLSearchParams(new FormData(form, submitter));
        const changingArt = form.hasAttribute('data-art-style-form');
        let unlock = lockTable(table);
        let next = null;
        form.classList.add('busy');
        try {
            const response = await fetch(form.action, { method: 'POST', body, headers: { 'X-Requested-With': 'fetch' }, credentials: 'same-origin' });
            const text = await response.text();
            if (!response.ok) throw failure(response, text);
            const holder = document.createElement('div');
            holder.innerHTML = text.trim();
            next = holder.querySelector('#tr-table');
            if (!next) throw new ShownError('화면을 새로 고쳐 주세요.');
            const top = table.getBoundingClientRect().top;
            unlock();
            unlock = lockTable(next);
            table.replaceWith(next);
            // 테이블 높이가 바뀌어도 보던 자리를 유지한다.
            const shift = next.getBoundingClientRect().top - top;
            if (Math.abs(shift) > 1) window.scrollBy({ top: shift, behavior: 'instant' });
            await shuffleDeck(next);
        } catch (error) {
            // 연결이 끊긴 경우 등 브라우저 오류('Failed to fetch')는 사용자용 문구로 바꾼다.
            live(error instanceof ShownError ? error.message : '서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.');
        } finally {
            unlock();
            form.classList.remove('busy');
            busy = false;
        }
        if (next) {
            observeResultCue(next);
            if (changingArt) {
                // 그림 선택은 게임 진행과 독립적이다. 다음 카드로 초점이 넘어가지 않게 한다.
                next.querySelector('.tr-art-choice[aria-pressed="true"]')?.focus({ preventScroll: true });
                roving(next);
            } else focusAfter(next);
        } else submitter?.focus({ preventScroll: true });
    }

    /** 조작 영역이 잘렸을 때만 스크롤한다. 이미 보이는 카드 선택 위치는 유지한다. */
    function showPlayArea(area) {
        if (!area || !window.innerHeight) return;
        const rect = area.getBoundingClientRect();
        const headerHeight = document.querySelector('.topbar')?.getBoundingClientRect?.().height || 70;
        const top = headerHeight + 24, bottom = window.innerHeight - 28;
        if (rect.top >= top && rect.bottom <= bottom) return;
        const available = bottom - top;
        const shift = rect.height > available ? rect.top - top : (rect.top + rect.bottom) / 2 - (top + bottom) / 2;
        if (Math.abs(shift) > 2) window.scrollBy({ top: shift, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' });
    }

    /** 다음에 누를 곳으로 초점을 옮긴다 (키보드·화면 읽기 사용자가 흐름을 따라가도록). */
    function focusAfter(table) {
        const stage = table.dataset.stage, fresh = table.dataset.fresh;
        let target = null;
        if (stage === 'SHUFFLE') target = table.querySelector('.tr-actions button');
        else if (stage === 'REVEAL') target = table.querySelector('.tr-flip-me');
        else if (stage === 'SPREAD') {
            const cards = [...table.querySelectorAll('.tr-fan-card:not([disabled])')];
            target = cards[Math.min(cards.length - 1, lastFanIndex)] || cards[0];
        }
        else if (stage === 'CUTTING') target = table.querySelector('.tr-pile');
        else if (stage === 'READ') target = table.querySelector('.tr-result-cue') || table.querySelector('.tr-reading h3');
        if (target) {
            if (target.tagName === 'H3') target.tabIndex = -1;
            target.focus({ preventScroll: true });
        }
        roving(table);
        if (stage === 'SPREAD') showPlayArea(table.querySelector('.tr-fan'));
        else if (stage === 'REVEAL' && fresh.startsWith('draw')) showPlayArea(table.querySelector('.tr-spread'));
    }

    // 부채꼴 78장: Tab 한 번으로 들어가고 ←/→ 로 옮겨 다니며 Enter/Space로 뽑는다.
    let lastFanIndex = 38;
    function roving(root) {
        const cards = [...root.querySelectorAll('.tr-fan-card:not([disabled])')];
        if (!cards.length) return;
        const active = cards.includes(document.activeElement) ? document.activeElement : cards[Math.min(cards.length - 1, lastFanIndex)] || cards[0];
        cards.forEach(card => { card.tabIndex = card === active ? 0 : -1; });
    }
    main.addEventListener('keydown', event => {
        const card = event.target.closest('.tr-fan-card');
        if (!card || !['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
        const cards = [...main.querySelectorAll('.tr-fan-card:not([disabled])')];
        let i = cards.indexOf(card);
        i = event.key === 'Home' ? 0 : event.key === 'End' ? cards.length - 1 : i + (event.key === 'ArrowRight' ? 1 : -1);
        if (i < 0 || i >= cards.length) return;
        event.preventDefault();
        cards.forEach(c => { c.tabIndex = -1; });
        cards[i].tabIndex = 0; cards[i].focus();
        lastFanIndex = i;
    });
    main.addEventListener('focusin', event => {
        const card = event.target.closest('.tr-fan-card');
        if (card) lastFanIndex = [...main.querySelectorAll('.tr-fan-card:not([disabled])')].indexOf(card);
    });

    main.addEventListener('click', event => {
        const cue = event.target.closest('.tr-result-cue');
        if (!cue) return;
        const title = document.getElementById('tr-reading-title');
        if (!title) return;
        event.preventDefault();
        title.tabIndex = -1;
        title.focus({ preventScroll: true });
        title.scrollIntoView({ behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth', block: 'start' });
    });
    main.addEventListener('submit', event => {
        const form = event.target;
        if (!form.closest('#tr-table') || form.hasAttribute('data-plain')) return; // 여행지 보기는 일반 이동
        event.preventDefault();
        send(form, event.submitter);
    });
    roving(main);
    // 일반 폼 제출 후 돌아오거나 새로고침한 화면에서도 연출 중 중복 제출을 막는다.
    const initial = document.getElementById('tr-table');
    observeResultCue(initial);
    if (initial?.dataset.stage === 'SPREAD') focusAfter(initial);
    if (initial?.querySelector('.tr-deck.shuffling')) {
        busy = true;
        const unlock = lockTable(initial);
        shuffleDeck(initial).catch(() => {}).finally(() => { unlock(); busy = false; });
    }
})();
