<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <meta name="description" content="네 가지 게임으로 발견하는 나만의 국내 여행. 고민은 가볍게, 여행은 감감으로.">
    <title>감감 gogo — 고민은 가볍게, 여행은 감감으로</title>
    <link rel="icon" type="image/svg+xml" href="${pageContext.request.contextPath}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/app.css">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/games.css">
    <script src="${pageContext.request.contextPath}/assets/js/games.js" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/app.js" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/easter.js" data-context="${pageContext.request.contextPath}" defer></script>
</head>
<body data-context="${pageContext.request.contextPath}">
<a class="skip-link" href="#main-content">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="#start" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="#games">여행 발견하기</a><a href="#archive">나의 보관함</a></nav>
    <button class="profile" id="profile-button" aria-label="로그인"><span id="profile-initial">손</span><span class="profile-label" id="profile-label">로그인</span></button>
</header>
<div id="connection-error" class="connection-error" role="alert" hidden><span></span><button id="retry-connection">다시 연결</button></div>
<main id="main-content" tabindex="-1">
    <%@ include file="partials/onboarding.jspf" %>
    <%@ include file="partials/games.jspf" %>
    <section id="screen-result" class="screen result-page" hidden aria-labelledby="result-title">
        <div class="result-hero" id="result-hero"><span class="eyebrow">FOR YOUR NEXT TRIP</span><span class="region-badge" id="result-region"></span><h1 id="result-title" tabindex="-1"></h1><p id="result-description"></p><div class="result-tags" id="result-tags"></div><span class="result-illustration" aria-hidden="true">✳</span></div>
        <div class="result-body"><div class="result-section-heading"><div><span class="eyebrow">CURATED SPOTS</span><h2>감감이 고른 국내 여행지</h2></div><span class="score-badge" id="result-score"></span></div><p id="result-reason" class="result-reason"></p><div class="place-grid" id="result-places"></div></div>
        <div class="result-actions"><a class="button secondary" href="#games">다시 발견하기</a><a class="button secondary" id="result-route" href="${pageContext.request.contextPath}/route">여행 루트 짜기 <span>↝</span></a><button class="button primary" id="save-result">로그인하고 보관하기 <span>♡</span></button></div>
    </section>
    <section id="screen-archive" class="screen page archive-page" hidden aria-labelledby="archive-title">
        <div class="page-heading"><span class="eyebrow">MY ARCHIVE</span><h1 id="archive-title" tabindex="-1">다시 가고 싶은 여행을<br><mark>차곡차곡.</mark></h1><p>게임으로 발견하고 저장한 여행지를 모아봤어요.</p><div class="archive-stats"><div><b id="archive-count">0</b><small>저장한 여행</small></div><div><b id="archive-regions">0</b><small>새로운 지역</small></div></div></div>
        <div class="archive-tabs" role="group" aria-label="보관함 필터"><button data-archive-filter="all" aria-pressed="true">전체 <span id="count-all">0</span></button><button data-archive-filter="WISH" aria-pressed="false">가고 싶어요 <span id="count-wish">0</span></button><button data-archive-filter="VISITED" aria-pressed="false">다녀왔어요 <span id="count-visited">0</span></button></div>
        <div class="place-grid" id="archive-places"></div><div class="empty-state" id="archive-empty"><span>↗</span><h2>아직 펼치지 않은 여행이 기다려요.</h2><p>마음에 드는 추천 결과를 보관해 보세요.</p><button class="button primary" id="archive-login" hidden>로그인하고 보관함 보기 →</button></div>
        <a class="button secondary" href="#games">＋ 새로운 여행 발견하기</a><p class="micro">보관한 여행은 저장 당시의 추천 결과로 표시돼요.</p>
    </section>
</main>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span><span>MADE FOR YOUR NEXT TRIP ↗</span></footer>
<noscript><p class="noscript-note">게임과 화면 이동을 이용하려면 브라우저에서 JavaScript를 켜 주세요.</p></noscript>
<div class="toast" id="toast" role="status" hidden></div>
<dialog id="login-dialog" aria-labelledby="login-title"><button class="dialog-close" data-close-dialog aria-label="로그인 창 닫기">×</button><span class="brand-symbol">ㄱㄱ</span><span class="eyebrow">WELCOME TO GOGO</span><h2 id="login-title">다음 여행을,<br>함께 발견해요.</h2><p id="login-description">로그인하고 나만의 여행을 차곡차곡 모아보세요.</p><form id="login-form"><label for="login-id">아이디</label><input id="login-id" name="loginId" placeholder="영문·숫자·밑줄 3~40자" required minlength="3" maxlength="40" pattern="[a-zA-Z0-9_]{3,40}" autocomplete="username"><label for="password">비밀번호</label><input id="password" type="password" name="password" placeholder="10자 이상 입력해 주세요" required minlength="10" maxlength="128" autocomplete="current-password"><div id="nickname-field" hidden><label for="nickname">별명</label><input id="nickname" name="nickname" maxlength="30" placeholder="어떻게 불러드릴까요?" autocomplete="nickname"></div><p id="login-error" class="form-error" role="alert"></p><button class="button primary" id="login-submit" type="submit">로그인 <span>→</span></button></form><button class="text-button" id="auth-toggle">처음 오셨나요? 회원가입</button><button class="text-button" id="continue-guest">비회원으로 계속하기</button></dialog>
<dialog id="account-dialog" aria-labelledby="account-title"><button class="dialog-close" data-close-dialog aria-label="계정 창 닫기">×</button><span class="eyebrow">MY GOGO</span><h2 id="account-title"></h2><p>오늘은 어떤 여행을 발견해 볼까요?</p><button class="button primary" id="account-archive">나의 보관함 →</button><button class="text-button" id="logout">로그아웃</button></dialog>
<dialog id="place-dialog" class="place-dialog" aria-labelledby="place-dialog-title"><button class="dialog-close" data-close-dialog aria-label="여행지 상세 닫기">×</button><div id="place-detail"></div></dialog>
</body>
</html>
