'use strict';

(() => {
    const topbar = document.querySelector('.topbar');
    if (!topbar) return;

    let lastScrollY = Math.max(0, window.scrollY);
    let scrollDirection = 0, scrollDistance = 0;

    function reset() {
        topbar.classList.remove('is-scroll-hidden');
        lastScrollY = Math.max(0, window.scrollY);
        scrollDirection = 0;
        scrollDistance = 0;
    }

    function updateVisibility() {
        const y = Math.max(0, window.scrollY);
        const delta = y - lastScrollY;
        lastScrollY = y;
        if (y <= 12) { reset(); return; }
        if (Math.abs(delta) < 1) return;

        const direction = Math.sign(delta);
        if (direction !== scrollDirection) { scrollDirection = direction; scrollDistance = 0; }
        scrollDistance += Math.abs(delta);
        if (direction > 0 && y > topbar.offsetHeight - 12 && scrollDistance > 20 && !topbar.contains(document.activeElement)) {
            topbar.classList.add('is-scroll-hidden');
        }
        if (direction < 0 && scrollDistance > 12) topbar.classList.remove('is-scroll-hidden');
    }

    window.GogoHeader = { reset };
    window.addEventListener('scroll', updateVisibility, { passive: true });
    window.addEventListener('pageshow', reset);
    topbar.addEventListener('focusin', reset);
    reset();
})();
