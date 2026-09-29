'use strict';
// 이스터 에그: 숨은 게임 "감귤 배구"(/volley)로 가는 비밀 입구. 메뉴에는 없다.
//  - 키보드로 p·i·k·a 를 차례로 누르기 (한/영 상관없이 키 위치로 판단)
//  - 코나미 커맨드 ↑↑↓↓←→←→BA
//  - 왼쪽 위 ㄱㄱ 로고를 빠르게 다섯 번 누르기 (휴대폰용). 한 번만 누르면 원래대로 이동한다.
(() => {
    const script = document.currentScript;
    const context = script?.dataset.context ?? '';
    const secrets = [['KeyP', 'KeyI', 'KeyK', 'KeyA'], ['ArrowUp', 'ArrowUp', 'ArrowDown', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'ArrowLeft', 'ArrowRight', 'KeyB', 'KeyA']];
    let typed = [], found = false;

    function reveal() {
        if (found) return;
        found = true;
        const toast = document.createElement('div');
        toast.setAttribute('role', 'status');
        toast.textContent = '⚡ 숨겨진 게임을 찾았어요!';
        toast.style.cssText = 'position:fixed;left:50%;top:24px;transform:translateX(-50%) scale(.8);z-index:1000;padding:12px 22px;border-radius:99px;'
            + 'background:#ffe14d;color:#1c2924;border:2px solid #1c2924;box-shadow:4px 5px 0 #1c2924;font:800 15px/1.4 "Noto Sans KR",sans-serif;'
            + 'transition:transform .25s cubic-bezier(.2,1.6,.4,1);';
        document.body.append(toast);
        requestAnimationFrame(() => { toast.style.transform = 'translateX(-50%) scale(1)'; });
        setTimeout(() => { location.href = context + '/volley'; }, 900);
    }

    addEventListener('keydown', event => {
        if (event.ctrlKey || event.altKey || event.metaKey || event.repeat) return;
        if (event.target.closest?.('input, textarea, select, [contenteditable]')) return;
        typed.push(event.code);
        if (typed.length > 10) typed.shift();
        if (secrets.some(code => code.length <= typed.length && code.every((c, i) => typed[typed.length - code.length + i] === c))) reveal();
    });

    // 로고 다섯 번: 누를 때마다 잠깐 기다렸다가 더 누르지 않으면 원래 링크로 간다.
    let taps = 0, timer = 0;
    document.addEventListener('click', event => {
        const symbol = event.target.closest?.('.brand-symbol');
        if (!symbol) return;
        const link = symbol.closest('a');
        event.preventDefault();
        taps++;
        clearTimeout(timer);
        if (taps >= 5) { taps = 0; reveal(); return; }
        symbol.style.transform = `rotate(${-7 + taps * 14}deg)`;
        timer = setTimeout(() => {
            symbol.style.transform = '';
            taps = 0;
            if (link) link.click();
        }, 380);
    }, true);
})();
