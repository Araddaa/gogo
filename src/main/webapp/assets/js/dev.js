'use strict';
// 개발자 화면: 자동 새로고침 선택을 이 브라우저에 기억한다.
(() => {
    const box = document.getElementById('dev-auto');
    if (!box) return;
    const KEY = 'gogo-dev-auto-refresh';
    let timer = null;
    const apply = () => {
        clearTimeout(timer);
        if (box.checked) timer = setTimeout(() => location.reload(), 15000);
    };
    try { box.checked = localStorage.getItem(KEY) === '1'; } catch (e) { /* 저장소를 못 쓰면 매번 꺼진 상태로 시작 */ }
    box.addEventListener('change', () => {
        try { localStorage.setItem(KEY, box.checked ? '1' : '0'); } catch (e) { /* 무시 */ }
        apply();
    });
    apply();
})();
