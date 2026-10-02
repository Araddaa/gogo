'use strict';

(() => {
    const topbar = document.querySelector('.topbar');
    if (!topbar) return;

    function reset() {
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
