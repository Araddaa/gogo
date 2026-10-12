'use strict';
// 관리자 콘솔: 모바일 메뉴, 확인 대화상자, 행 작업 메뉴, 알림, 차트 툴팁, 신고 펼치기, 자동 새로고침.
(() => {
    const $ = (selector, root = document) => root.querySelector(selector);
    const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];

    // ----- 모바일: 왼쪽 메뉴 서랍 -----
    const menuButton = $('.adm-menu');
    const scrim = $('.adm-scrim');
    const setNav = open => {
        document.body.classList.toggle('adm-nav-open', open);
        if (scrim) scrim.hidden = !open;
        if (menuButton) {
            menuButton.setAttribute('aria-expanded', String(open));
            menuButton.setAttribute('aria-label', open ? '메뉴 닫기' : '메뉴 열기');
        }
    };
    menuButton?.addEventListener('click', () => setNav(!document.body.classList.contains('adm-nav-open')));
    scrim?.addEventListener('click', () => setNav(false));

    // ----- 행 작업 메뉴(⋯): 하나만 열고, 바깥을 누르거나 Esc로 닫는다 -----
    const pops = $$('.adm-pop');
    const closePops = except => pops.forEach(pop => { if (pop !== except) pop.open = false; });
    // 표는 가로 스크롤 상자 안에 있어서, 메뉴를 화면 기준(fixed)으로 띄워야 아래쪽 행이나 짧은 목록에서 잘리지 않는다.
    const place = pop => {
        const menu = $('.adm-pop-menu', pop);
        const anchor = $('summary', pop).getBoundingClientRect();
        menu.style.position = 'fixed';
        const below = window.innerHeight - anchor.bottom, height = menu.offsetHeight;
        const top = below < height + 12 && anchor.top > below ? anchor.top - height - 6 : anchor.bottom + 6;
        menu.style.top = `${Math.max(8, top)}px`;
        menu.style.left = `${Math.max(8, Math.min(anchor.right - menu.offsetWidth, window.innerWidth - menu.offsetWidth - 8))}px`;
        menu.style.right = 'auto';
        menu.style.bottom = 'auto';
    };
    pops.forEach(pop => pop.addEventListener('toggle', () => {
        if (!pop.open) return;
        closePops(pop);
        place(pop);
        $('.adm-pop-menu button', pop)?.focus();
    }));
    document.addEventListener('click', event => { if (!event.target.closest('.adm-pop')) closePops(null); });
    // A fixed menu would drift away from its row when the page or the table scrolls.
    window.addEventListener('resize', () => closePops(null));
    document.addEventListener('scroll', event => { if (!event.target.closest?.('.adm-pop-menu')) closePops(null); }, { passive: true, capture: true });
    document.addEventListener('keydown', event => {
        if (event.key !== 'Escape') return;
        const open = pops.find(pop => pop.open);
        if (open) { open.open = false; $('summary', open).focus(); }
        if (document.body.classList.contains('adm-nav-open')) { setNav(false); menuButton?.focus(); }
    });

    // ----- 확인 대화상자: data-confirm이 있는 폼이나 버튼 -----
    const dialog = $('#adm-confirm');
    const ask = source => new Promise(resolve => {
        if (!dialog || typeof dialog.showModal !== 'function') { resolve(window.confirm(source.dataset.confirm)); return; }
        $('#adm-confirm-title').textContent = source.dataset.confirmTitle || '확인';
        $('#adm-confirm-text').textContent = source.dataset.confirm;
        const ok = $('#adm-confirm-ok');
        ok.textContent = source.dataset.confirmLabel || '확인';
        ok.classList.toggle('is-danger', source.hasAttribute('data-danger'));
        dialog.returnValue = '';
        dialog.addEventListener('close', () => resolve(dialog.returnValue === 'ok'), { once: true });
        dialog.showModal();
        $('.is-ghost', dialog).focus();
    });
    $$('form[method="post"]').forEach(form => {
        form.addEventListener('submit', async event => {
            if (form.dataset.submitting) { event.preventDefault(); return; }
            const submitter = event.submitter;
            const source = submitter?.dataset.confirm ? submitter : form.dataset.confirm ? form : null;
            if (source && !form.dataset.confirmed) {
                event.preventDefault();
                if (!(await ask(source))) { submitter?.focus(); return; }
                form.dataset.confirmed = '1';
                form.requestSubmit(submitter || undefined);
                return;
            }
            form.dataset.submitting = '1';
            // 눌린 버튼의 name/value가 전송된 뒤에 막는다.
            setTimeout(() => $$('button', form).forEach(button => { button.disabled = true; }), 0);
        });
    });

    // ----- 알림: 6초 뒤 사라지고, 마우스를 올리면 기다린다 -----
    const toast = $('.adm-toast');
    if (toast) {
        let timer;
        const leave = () => { toast.classList.add('is-leaving'); setTimeout(() => toast.remove(), 220); };
        const schedule = () => { clearTimeout(timer); timer = setTimeout(leave, toast.classList.contains('is-error') ? 9000 : 6000); };
        $('.adm-toast-close', toast)?.addEventListener('click', leave);
        toast.addEventListener('mouseenter', () => clearTimeout(timer));
        toast.addEventListener('mouseleave', schedule);
        schedule();
    }

    // ----- 차트: 막대 위 툴팁(마우스·키보드 공통) -----
    let tip = null;
    const showTip = slot => {
        if (!tip) { tip = document.createElement('div'); tip.className = 'adm-tooltip'; tip.setAttribute('aria-hidden', 'true'); document.body.append(tip); }
        tip.textContent = slot.dataset.tip;
        const bar = $('.adm-bar', slot);
        const rect = (bar && bar.offsetHeight > 0 ? bar : slot).getBoundingClientRect();
        tip.style.left = `${Math.min(Math.max(rect.left + rect.width / 2, 80), window.innerWidth - 80)}px`;
        tip.style.top = `${bar && bar.offsetHeight > 0 ? rect.top : slot.getBoundingClientRect().bottom - 30}px`;
        tip.hidden = false;
    };
    const hideTip = () => { if (tip) tip.hidden = true; };
    $$('.adm-bar-slot').forEach(slot => {
        slot.addEventListener('mouseenter', () => showTip(slot));
        slot.addEventListener('focus', () => showTip(slot));
        slot.addEventListener('mouseleave', hideTip);
        slot.addEventListener('blur', hideTip);
    });
    window.addEventListener('scroll', hideTip, { passive: true });

    // ----- 차트 ↔ 표 전환 -----
    $$('[data-table-toggle]').forEach(button => {
        const table = document.getElementById(button.dataset.tableToggle);
        const chart = button.closest('.adm-card')?.querySelector('[data-chart]');
        button.addEventListener('click', () => {
            const showTable = table.hidden;
            table.hidden = !showTable;
            if (chart) chart.hidden = showTable;
            button.textContent = showTable ? '차트로 보기' : '표로 보기';
            button.setAttribute('aria-expanded', String(showTable));
        });
    });

    // ----- 신고 처리 패널 펼치기 -----
    $$('[data-expand]').forEach(button => {
        const row = document.getElementById(button.dataset.expand);
        if (!row) return;
        button.addEventListener('click', () => {
            const open = row.hidden;
            row.hidden = !open;
            button.setAttribute('aria-expanded', String(open));
            if (open) $('textarea', row)?.focus();
        });
    });

    // ----- 목록 필터: 고르면 바로 적용 -----
    $$('select[data-autosubmit]').forEach(select => select.addEventListener('change', () => select.form.requestSubmit()));

    // ----- 자동 새로고침(대시보드·서버 모니터링): 입력 중이거나 창이 열려 있으면 미룬다 -----
    const auto = $('#adm-auto');
    if (auto) {
        const KEY = 'gogo-admin-auto-refresh';
        let timer = null;
        const busy = () => dialog?.open || pops.some(pop => pop.open) || document.activeElement?.matches('input:not([type=checkbox]), textarea, select');
        const apply = () => {
            clearTimeout(timer);
            if (auto.checked) timer = setTimeout(() => { if (busy() || document.hidden) apply(); else location.reload(); }, 30000);
        };
        try { auto.checked = localStorage.getItem(KEY) === '1'; } catch (e) { /* 저장소를 못 쓰면 꺼진 상태로 시작 */ }
        auto.addEventListener('change', () => {
            try { localStorage.setItem(KEY, auto.checked ? '1' : '0'); } catch (e) { /* 무시 */ }
            apply();
        });
        apply();
    }
})();
