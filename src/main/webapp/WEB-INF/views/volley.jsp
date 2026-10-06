<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#7ccaf5">
    <meta name="robots" content="noindex">
    <title>감귤 배구 · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css">
    <link rel="stylesheet" href="${ctx}/assets/css/volley.css">
    <script src="${ctx}/assets/js/header.js?v=20261001-top-only" defer></script>
    <script src="${ctx}/assets/js/shared-rooms.js?v=4" defer></script>
    <script src="${ctx}/assets/js/volley.js" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/easter.css">
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body class="vb-body" data-context="${ctx}">
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main class="vb-page">
    <div class="vb-heading">
        <span class="vb-secret">⚡ SECRET GAME FOUND</span>
        <h1>감귤 배구</h1>
        <p>숨은 게임을 찾았어요! 감과 귤의 한판 비치발리볼.</p>
    </div>

    <div class="vb-stage">
        <canvas id="vb-canvas" width="864" height="608" tabindex="0" aria-label="감귤 배구 경기장. 왼쪽 감을 방향키와 Space로 조작해요."></canvas>
        <div class="vb-hud"><button type="button" id="vb-sound" aria-pressed="false">소리 OFF</button><button type="button" id="vb-pause-button">일시정지 (P)</button></div>
        <p class="vb-network-status" id="vb-network-status" hidden></p>

        <section id="vb-menu" class="vb-panel" aria-labelledby="vb-menu-title">
            <h2 id="vb-menu-title">감 <b>vs</b> 귤</h2>
            <div class="vb-choice" role="group" aria-label="경기 방식">
                <button type="button" data-mode="1p" aria-pressed="true">혼자 하기 (vs COM)</button>
                <button type="button" data-mode="2p" aria-pressed="false">한 기기 둘이 하기</button>
                <button type="button" data-mode="online" aria-pressed="false">온라인 대전</button>
            </div>
            <div class="vb-choice" id="vb-levels" role="group" aria-label="컴퓨터 실력">
                <button type="button" data-level="easy" aria-pressed="false">쉬움</button>
                <button type="button" data-level="normal" aria-pressed="true">보통</button>
                <button type="button" data-level="hard" aria-pressed="false">어려움</button>
                <button type="button" data-level="master" aria-pressed="false" title="수를 읽고 빈 곳으로 스파이크를 꽂는 최강 컴퓨터">고수 ⚡</button>
            </div>
            <div class="vb-choice" id="vb-assist" role="group" aria-label="내 선수 어시스트">
                <button type="button" data-assist="0" aria-pressed="false" title="원작 그대로">어시스트 끄기</button>
                <button type="button" data-assist="1" aria-pressed="true" title="떨어질 자리 표시 · 넓은 판정 · 넉넉한 스파이크 타이밍">어시스트 약하게</button>
                <button type="button" data-assist="2" aria-pressed="false" title="약하게 + 받을 자리로 끌어 주기 · 방향 없이 치면 빈 곳 조준">어시스트 강하게</button>
            </div>
            <div class="vb-choice" role="group" aria-label="목표 점수">
                <button type="button" data-target="7" aria-pressed="false">7점 승부</button>
                <button type="button" data-target="15" aria-pressed="true">15점 (원작)</button>
            </div>
            <div class="vb-online" id="vb-online" hidden>
                <label for="vb-name">내 별명</label><input id="vb-name" maxlength="12" value="여행자" autocomplete="nickname" aria-describedby="vb-online-status">
                <p id="vb-online-status" role="status">온라인 서버에 연결 중이에요…</p>
                <div id="vb-online-lobby">
                    <div class="vb-online-actions"><button type="button" id="vb-create">새 방 만들기</button><button type="button" id="vb-reconnect" hidden>다시 연결</button></div>
                    <div class="vb-join"><label for="vb-code">방 코드로 참가</label><input id="vb-code" maxlength="4" inputmode="text" autocomplete="off" placeholder="ABCD"><button type="button" id="vb-join">참가</button></div>
                    <div class="vb-room-heading"><strong>참가 가능한 방</strong><button type="button" id="vb-refresh">새로고침 ↻</button></div>
                    <ul id="vb-rooms" class="vb-rooms"><li>열린 방을 불러오는 중이에요.</li></ul>
                </div>
                <div id="vb-online-wait" class="vb-online-wait" hidden>
                    <span>상대를 기다리는 중</span><strong id="vb-room-code"></strong>
                    <div class="vb-online-actions"><button type="button" id="vb-copy-code">방 코드 복사</button><button type="button" id="vb-leave-room">방 나가기</button></div>
                    <small>친구에게 방 코드를 알려주세요. 참가하면 경기가 바로 시작돼요.</small>
                </div>
            </div>
            <button type="button" class="vb-start" id="vb-start">경기 시작 ▶</button>
            <dl class="vb-keys">
                <div><dt>혼자 하기</dt><dd><kbd>←</kbd><kbd>→</kbd> 이동 · <kbd>↑</kbd> 점프 · <kbd>Space</kbd> 파워</dd></div>
                <div><dt>둘이 하기</dt><dd>감 <kbd>A</kbd><kbd>D</kbd><kbd>W</kbd><kbd>S</kbd>+<kbd>F</kbd> · 귤 <kbd>←</kbd><kbd>→</kbd><kbd>↑</kbd><kbd>↓</kbd>+<kbd>Enter</kbd></dd></div>
                <div id="vb-online-keys" hidden><dt>온라인 대전</dt><dd>각자 <kbd>←</kbd><kbd>→</kbd> 이동 · <kbd>↑</kbd> 점프 · <kbd>Space</kbd> 파워 (WASD도 가능)</dd></div>
                <div><dt>파워</dt><dd>공중에서 누르면 <b>스파이크</b>(↓ 내려찍기 · ↑ 띄우기 · 뒤쪽 키 짧게), 땅에서 방향키와 함께 누르면 <b>다이빙</b></dd></div>
            </dl>
        </section>

        <section id="vb-pause" class="vb-panel" hidden aria-labelledby="vb-pause-title">
            <h2 id="vb-pause-title">잠깐 쉬어요</h2>
            <button type="button" class="vb-start" id="vb-resume">계속하기 ▶</button>
            <button type="button" class="vb-link" id="vb-quit">메뉴로</button>
        </section>

        <section id="vb-over" class="vb-panel" hidden aria-labelledby="vb-over-title" aria-live="polite">
            <h2 id="vb-over-title"></h2>
            <p class="vb-final" id="vb-over-score"></p>
            <p id="vb-over-note"></p>
            <button type="button" class="vb-start" id="vb-again">한 판 더 ↻</button>
            <button type="button" class="vb-link" id="vb-menu-back">메뉴로</button>
        </section>
    </div>

    <div class="vb-touch" aria-label="터치 조작">
        <div><button type="button" data-touch="left" aria-label="왼쪽">◀</button><button type="button" data-touch="right" aria-label="오른쪽">▶</button><button type="button" data-touch="down" aria-label="아래 (내려찍기)">▼</button></div>
        <div><button type="button" data-touch="up" aria-label="점프">점프</button><button type="button" data-touch="power" class="vb-power" aria-label="파워">⚡</button></div>
    </div>

    <p class="vb-credit">1997년 일본 프리웨어 <b>「対戦ぴかちゅ～ ﾋﾞｰﾁﾊﾞﾚｰ編」(피카츄 배구)</b>에 보내는 오마주예요. 규칙과 조작 느낌을 따라 감감이 새로 만든 게임이며, 캐릭터와 그림은 원작과 관계없어요.
        진짜 피카츄 배구는 <a href="https://gorisanson.github.io/pikachu-volleyball/ko/" target="_blank" rel="noopener noreferrer">웹 복각판 ↗</a>에서 즐길 수 있어요.</p>
    <p class="vb-back"><a class="text-button" href="${ctx}/#games">← 여행 게임 라운지로 돌아가기</a></p>
</main>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>해변에서도, 다음 여행을.</span><%@ include file="partials/secret-footer.jspf" %></footer>
</body>
</html>
