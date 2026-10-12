(() => {
    'use strict';
    if (window.GogoDemoPhotos) return;
    const key = 'gogo-demo-photo-only', failed = new Set();
    let enabled = false;
    try { enabled = localStorage.getItem(key) === '1'; } catch (_) {}
    const hasPhoto = place => {
        if (typeof place?.imageUrl !== 'string' || place.imageUrl.length > 2048) return false;
        try { const u = new URL(place.imageUrl); return u.protocol === 'https:' && !u.username && !u.password && !failed.has(u.href); } catch (_) { return false; }
    };
    window.GogoDemoPhotos = { enabled: () => enabled, hasPhoto, filter: items => enabled ? items.filter(hasPhoto) : items };
    const label = document.createElement('label'); label.className = 'demo-photo-option';
    label.title = '시연용 화면 필터입니다. 저장한 장소와 기존 일정은 변경하지 않아요.';
    const input = document.createElement('input'); input.type = 'checkbox'; input.id = 'demo-photo-only'; input.checked = enabled;
    label.append(input, document.createTextNode('사진 있는 여행지만 보기'));
    const anchor = document.querySelector('.shared-head-actions') || document.querySelector('.topbar');
    if (anchor) anchor.insertBefore(label, document.getElementById('tech-ppt-trigger'));
    else { label.classList.add('is-floating'); document.body.append(label); }
    function refresh() { input.checked = enabled; document.body.classList.toggle('demo-photos-only', enabled); window.dispatchEvent(new Event('gogo-demo-mode-changed')); }
    input.addEventListener('change', () => { enabled = input.checked; try { localStorage.setItem(key, enabled ? '1' : '0'); } catch (_) {} refresh(); });
    window.addEventListener('storage', event => { if (event.key === key) { enabled = event.newValue === '1'; refresh(); } });
    document.addEventListener('error', event => {
        const img = event.target;
        if (!(img instanceof HTMLImageElement) || !img.matches('.place-photo,.shared-candidate img') || failed.has(img.src)) return;
        failed.add(img.src); if (enabled) queueMicrotask(refresh);
    }, true);
    document.body.classList.toggle('demo-photos-only', enabled);
})();
