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
    <link rel="stylesheet" href="${ctx}/assets/css/tarot.css">
    <script src="${ctx}/assets/js/header.js" defer></script>
    <script src="${ctx}/assets/js/tarot.js" defer></script>
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
</head>
<body class="tr-body">
<a class="skip-link" href="#tr-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games" aria-current="page">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="tr-main" class="tr-page" tabindex="-1" data-tarot>
    <div class="tr-heading">
        <a class="text-button" href="${ctx}/#games">← 게임 라운지</a>
        <span class="tr-eyebrow">THE TRAVEL TAROT · 78 CARDS</span>
        <h1>섞고, 떼고, 펼쳐서<br><em>세 장</em>에 묻는 여행.</h1>
        <p>메이저 아르카나 22장과 마이너 아르카나 56장, 실제 타로 덱 그대로예요. 직접 섞고 덱을 뗀 다음, 부채꼴로 펼친 카드에서 세 장을 골라 순서대로 뒤집어 보세요.</p>
    </div>

    <%@ include file="partials/tarot-table.jspf" %>

    <section class="tr-how" aria-labelledby="tr-how-title">
        <h2 id="tr-how-title">실제 타로처럼 진행해요</h2>
        <ol>
            <li><b>섞기</b><span>마음이 가라앉을 때까지 여러 번 섞어요. 섞을 때 덱 일부가 거꾸로 들어가면 역방향 카드가 돼요.</span></li>
            <li><b>떼기</b><span>덱을 세 더미로 나누고, 마음이 가는 더미를 맨 위로 올려 다시 모아요.</span></li>
            <li><b>세 장 뽑기</b><span>78장을 부채꼴로 펼치면 끌리는 카드 세 장을 차례로 뽑아 엎어 둬요.</span></li>
            <li><b>뒤집기</b><span>떠나는 마음 → 여행의 모습 → 만나게 될 곳, 순서대로 한 장씩 뒤집어요.</span></li>
            <li><b>읽기</b><span>세 장의 뜻과 메이저 카드 수, 많이 나온 원소를 함께 읽고, 카드가 고른 테마로 여행지를 찾아요.</span></li>
        </ol>
        <p class="tr-credit">카드 구성과 정·역방향 키워드는 라이더–웨이트 체계의 전통 의미를 따라요. 클래식과 귀여운 버전은 각각 78장으로, 카드의 상징과 한국의 여행 풍경을 담아 AI로 새로 만들었어요. 그림을 바꿔도 카드의 뜻은 같아요. 여행 풀이는 감감이 준비했으며, 재미로 즐기는 여행 놀이예요.</p>
    </section>
</main>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span><span>MADE FOR YOUR NEXT TRIP ↗</span></footer>
</body>
</html>
