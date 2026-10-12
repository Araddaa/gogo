<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#f7faf4">
    <meta name="description" content="네 칸 슬롯을 돌려 거리, 동행, 무드, 지역이 만나면 여행 티켓이 나와요.">
    <title>여행 슬롯 · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css?v=20261006-slot-art">
    <link rel="stylesheet" href="${ctx}/assets/css/slot.css?v=20261007-slot-full">
    <script src="${ctx}/assets/js/header.js?v=20261001-top-only" defer></script>
    <script src="${ctx}/assets/js/slot.js?v=20261007-slot-rail2" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
    <%@ include file="partials/technical-ppt.jspf" %>
</head>
<body data-context="${ctx}">
<a class="skip-link" href="#slot-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games" aria-current="page">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="slot-main" class="slot-page" tabindex="-1" data-csrf="${csrf}">
    <div class="slot-sparks" aria-hidden="true"><span></span><span></span><span></span><span></span><span></span></div>
    <div class="slot-heading">
        <a class="text-button" href="${ctx}/#games">← 게임 라운지</a>
        <div>
            <p class="slot-kicker">FOUR REELS · ONE TICKET</p>
            <h1>그림이 멈추면,<br>여행이 <em>정해져요.</em></h1>
            <p>레버를 당기면 거리, 동행, 무드, 지역이 그림으로 돌아가요. 멈추기 버튼으로 세우고, 마음에 드는 칸은 자물쇠로 고정한 뒤 나머지만 다시 돌리세요.</p>
        </div>
    </div>
    <div class="slot-machine">
    <div class="slot-cabinet" id="slot-cabinet">
        <div class="slot-marquee" aria-hidden="true"><i></i><i></i><span>돌려 보세요</span><i></i><i></i></div>
        <div class="slot-stage">
            <div class="slot-reels" id="slot-reels"></div>
        </div>
        <div class="slot-controls">
            <button type="button" class="button slot-mode" id="slot-mode" aria-pressed="true">한번에 멈추기</button>
            <button type="button" class="button slot-stop" id="slot-stop" disabled>릴 멈추기</button>
        </div>
        <p class="slot-status" id="slot-status" role="status">레버를 당기면 네 칸이 돌아가요. 히든 릴은 한 번에 멈출 때만 나타나요.</p>
    </div>
    <button type="button" class="slot-lever" id="slot-lever">
        <span class="slot-lever-arm" aria-hidden="true"><span class="slot-lever-rail"></span><span class="slot-lever-slide"><span class="slot-lever-knob"></span></span></span>
        <span class="slot-lever-label">레버</span>
    </button>
    </div>
    <div id="slot-jackpot" class="slot-jackpot" hidden>
        <div class="slot-confetti" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i></div>
        <div class="slot-jackpot-card" role="dialog" aria-modal="true" aria-labelledby="slot-jackpot-title">
            <span class="sticker">JACKPOT</span>
            <h2 id="slot-jackpot-title">최고의 궁합</h2>
            <p id="slot-jackpot-copy"></p>
            <button type="button" class="button primary" id="slot-jackpot-close">티켓 받기</button>
        </div>
    </div>
    <section id="slot-result" class="slot-result" hidden aria-labelledby="slot-spots-title">
        <div class="slot-spots">
            <div>
                <span class="eyebrow">CURATED SPOTS</span>
                <h2 id="slot-spots-title" tabindex="-1">이 조합에 어울리는 곳</h2>
            </div>
            <p id="slot-empty" class="slot-empty" hidden></p>
            <div id="slot-cards" class="slot-cards"></div>
        </div>
        <a class="slot-pass" id="slot-pass" data-href="${ctx}/#result" aria-disabled="true">
            <div class="slot-pass-main">
                <p class="slot-pass-brand">감감 AIR <span>GOGO</span></p>
                <p class="slot-pass-kicker" id="slot-pass-kicker">오늘의 여행 티켓</p>
                <h2 id="slot-pass-title" tabindex="-1"></h2>
                <p id="slot-pass-blurb"></p>
                <dl class="slot-pass-facts">
                    <div><dt>가는 길</dt><dd id="slot-pass-trip"></dd></div>
                    <div><dt>누구와</dt><dd id="slot-pass-party"></dd></div>
                    <div><dt>무드</dt><dd id="slot-pass-mood"></dd></div>
                    <div><dt>도착</dt><dd id="slot-pass-region"></dd></div>
                </dl>
                <div class="slot-pass-tags" id="slot-pass-tags"></div>
            </div>
            <div class="slot-pass-stub">
                <p id="slot-pass-code">GG-0000</p>
                <div class="slot-barcode" id="slot-barcode" aria-hidden="true"></div>
                <small>BOARDING PASS</small>
                <b class="slot-pass-go">여행지 추천 더보기</b>
            </div>
        </a>
        <button type="button" class="button slot-share" id="slot-share">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2.6 10.7 21.4 3.1 14.1 21.2l-2.5-7.1L2.6 10.7zm8.7 2.1 1.5 4.2 4.4-10.8-5.9 6.6z"/></svg>
            같이 떠날 친구에게 공유하기
        </button>
    </section>
</main>
<script id="slot-catalog" type="application/json">${catalogJson}</script>
</body>
</html>
