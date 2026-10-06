<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#1f2536">
    <meta name="description" content="78장 타로 덱을 직접 섞고, 떼고, 펼쳐 세 장을 뽑아 여행을 점쳐요.">
    <title>여행 타로 · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css">
    <link rel="stylesheet" href="${ctx}/assets/css/tarot.css?v=20260930-result-cue-2">
    <script src="${ctx}/assets/js/header.js?v=20261001-top-only" defer></script>
    <script src="${ctx}/assets/js/shared-rooms.js?v=4" defer></script>
    <script src="${ctx}/assets/js/tarot.js?v=20260930-fan-focus-1" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/easter.css">
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body class="tr-body">
<a class="skip-link" href="#tr-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games" aria-current="page">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="tr-main" class="tr-page" tabindex="-1" data-tarot>

    <%@ include file="partials/tarot-table.jspf" %>

    <section class="tr-how" aria-labelledby="tr-how-title">
        <h2 id="tr-how-title">실제 타로처럼 진행해요 <button type="button" class="egg-trigger" data-egg="tarot" aria-label="타로 테이블의 작은 달" title="덱 너머에도 이야기가 있을까요?">☾</button></h2>
        <ol>
            <li><b>섞기</b><span>마음이 가라앉을 때까지 카드를 섞어요.</span></li>
            <li><b>떼기</b><span>세 더미 중 하나를 골라 맨 위로 올려요.</span></li>
            <li><b>세 장 뽑기</b><span>끌리는 카드 세 장을 차례로 골라요.</span></li>
            <li><b>뒤집기</b><span>떠나는 마음 → 여행의 모습 → 만나게 될 곳 순서로 뒤집어요.</span></li>
            <li><b>읽기</b><span>카드의 뜻을 읽고 어울리는 여행지를 찾아요.</span></li>
        </ol>
        <p class="tr-credit">라이더–웨이트 체계의 78장으로 즐기는 여행 놀이예요. 카드 그림은 AI로 만들었으며, 두 그림 버전의 카드 뜻은 같아요.</p>
    </section>
</main>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span><%@ include file="partials/secret-footer.jspf" %></footer>
</body>
</html>
