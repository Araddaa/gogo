'use strict';

(() => {
    const topbar = document.querySelector('.topbar');
    if (!topbar) return;

    function reset(screen) {
        if (typeof screen === 'string') {
            const discovery = ['preferences', 'conditions', 'games', 'pinball', 'roulette', 'mbti', 'worldcup', 'result'];
            const section = screen === 'archive' ? 'archive' : discovery.includes(screen) ? 'discover' : '';
            topbar.querySelectorAll('[data-nav-section]').forEach(link => {
                if (link.dataset.navSection === section) link.setAttribute('aria-current', 'page');
                else link.removeAttribute('aria-current');
            });
        }
        updateVisibility();
    }

    function updateVisibility() {
        const y = Math.max(0, window.scrollY);
        // Only reveal at the top; changing scroll direction must not reveal the bar.
        const hidden = y > 2;
        topbar.classList.toggle('is-scroll-hidden', hidden);
        topbar.inert = hidden;
    }

    window.GogoHeader = { reset };
    window.addEventListener('scroll', updateVisibility, { passive: true });
    window.addEventListener('pageshow', reset);
    reset();
})();
