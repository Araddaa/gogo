'use strict';
// 여행 타로: 서버 JSP 테이블을 새로고침 없이 바꾼다. 판정·카드 정보는 모두 서버(TarotServlet)가 갖고,
// 이 스크립트는 폼을 fetch로 보내 돌려받은 #tr-table 조각으로 갈아 끼우고, 부채꼴에서 방향키 이동만 돕는다.
// JavaScript가 없어도 같은 폼이 일반 제출(PRG)로 동작한다.
(() => {
    const main = document.querySelector('[data-tarot]');
    if (!main) return;
    let busy = false;

    function live(text) { const el = document.getElementById('tr-live'); if (el) el.textContent = text; }

    async function send(form, submitter) {
        if (busy) return;
        busy = true;
        const table = document.getElementById('tr-table');
        // 누른 버튼의 name/value(pile, pos, slot)를 먼저 담는다. 비활성화된 버튼은 폼 값에서 빠진다.
        const body = new URLSearchParams(new FormData(form, submitter));
        const changingArt = form.hasAttribute('data-art-style-form');
        table.setAttribute('aria-busy', 'true');
        form.querySelectorAll('button').forEach(b => { b.disabled = true; });
        form.classList.add('busy');
        try {
            const response = await fetch(form.action, { method: 'POST', body, headers: { 'X-Requested-With': 'fetch' }, credentials: 'same-origin' });
            const text = await response.text();
            if (!response.ok) throw new Error(text || '잠시 후 다시 시도해 주세요.');
            const holder = document.createElement('div');
            holder.innerHTML = text.trim();
            const next = holder.querySelector('#tr-table');
            if (!next) throw new Error('화면을 새로 고쳐 주세요.');
            const top = table.getBoundingClientRect().top;
            table.replaceWith(next);
            // 테이블 높이가 바뀌어도 보던 자리를 유지한다.
            const shift = next.getBoundingClientRect().top - top;
            if (Math.abs(shift) > 1) window.scrollBy({ top: shift, behavior: 'instant' });
            if (changingArt) {
                // 그림 선택은 게임 진행과 독립적이다. 다음 카드로 초점이 넘어가지 않게 한다.
                next.querySelector('.tr-art-choice[aria-pressed="true"]')?.focus({ preventScroll: true });
                roving(next);
            } else focusAfter(next);
        } catch (error) {
            table.removeAttribute('aria-busy');
            form.querySelectorAll('button').forEach(b => { b.disabled = false; });
            form.classList.remove('busy');
            live(error.message);
        } finally { busy = false; }
    }

    /** 다음에 누를 곳으로 초점을 옮긴다 (키보드·화면 읽기 사용자가 흐름을 따라가도록). */
    function focusAfter(table) {
        const stage = table.dataset.stage, fresh = table.dataset.fresh;
        let target = null;
        if (stage === 'REVEAL') target = table.querySelector('.tr-flip-me');
        else if (stage === 'SPREAD' && fresh.startsWith('draw')) target = null; // 부채꼴에 머문다
        else if (stage === 'SPREAD') target = table.querySelector('.tr-fan-card:not([disabled])');
        else if (stage === 'CUTTING') target = table.querySelector('.tr-pile');
        else if (stage === 'READ') target = table.querySelector('.tr-reading h3');
        if (stage === 'SPREAD' && fresh.startsWith('draw')) {
            const cards = [...table.querySelectorAll('.tr-fan-card:not([disabled])')];
            target = cards[Math.min(cards.length - 1, lastFanIndex)] || cards[0];
        }
        if (target) {
            if (target.tagName === 'H3') target.tabIndex = -1;
            target.focus({ preventScroll: true });
        }
        roving(table);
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

    main.addEventListener('submit', event => {
        const form = event.target;
        if (!form.closest('#tr-table') || form.hasAttribute('data-plain')) return; // 여행지 보기는 일반 이동
        event.preventDefault();
        send(form, event.submitter);
    });
    roving(main);
})();
