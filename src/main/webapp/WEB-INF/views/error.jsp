<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <meta name="robots" content="noindex, nofollow">
    <title><c:out value="${errorStatus}"/> · <c:out value="${errorTitle}"/> <c:out value="${errorSubtitle}"/> — 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css">
    <link rel="stylesheet" href="${ctx}/assets/css/error.css">
    <script src="${ctx}/assets/js/header.js?v=20261001-top-only" defer></script>
    <script src="${ctx}/assets/js/shared-rooms.js?v=2" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/easter.css">
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body class="error-page">
<a class="skip-link" href="#error-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="error-main" class="error-main" tabindex="-1">
    <div class="error-wayfinding">
        <a href="${ctx}/">시작 화면</a><span aria-hidden="true">/</span><span>감감 안내소</span>
        <button type="button" class="error-status egg-trigger" data-egg="lost" title="길을 잃은 건 나뿐일까요?">ERROR <c:out value="${errorStatus}"/></button>
    </div>
    <section class="error-hero" aria-labelledby="error-title">
        <div class="error-copy">
            <span class="sticker"><c:out value="${errorStamp}"/></span>
            <h1 id="error-title"><c:out value="${errorTitle}"/><br><mark><c:out value="${errorSubtitle}"/></mark></h1>
            <p class="error-description"><c:out value="${errorDescription}"/></p>
            <div class="error-actions">
                <a class="button primary" href="${ctx}/">시작 화면으로 <span aria-hidden="true">↗</span></a>
                <a class="button secondary" href="${ctx}/#games">여행 다시 찾기 <span aria-hidden="true">→</span></a>
            </div>
            <p class="error-hint"><span aria-hidden="true">ⓘ</span><c:out value="${errorHint}"/></p>
        </div>
        <div class="error-art" aria-hidden="true">
            <span class="error-orbit error-orbit-one"></span><span class="error-orbit error-orbit-two"></span>
            <span class="error-spark error-spark-one">✳</span><span class="error-spark error-spark-two">✦</span>
            <div class="error-ticket">
                <div class="error-ticket-top"><span>GOGO TRAVEL CLUB</span><span>편도 · ONE WAY ↗</span></div>
                <div class="error-ticket-body">
                    <span class="error-ticket-label"><c:out value="${errorLabel}"/></span>
                    <strong class="error-number"><c:out value="${errorStatus}"/></strong>
                    <svg class="error-map" viewBox="0 0 380 154" fill="none" xmlns="http://www.w3.org/2000/svg">
                        <path d="M14 143C84 124 45 66 114 77C160 84 145 141 205 111S254 52 321 62S367 14 380 11" stroke="#d6dfd2" stroke-width="35"/>
                        <path d="M14 143C84 124 45 66 114 77C160 84 145 141 205 111S254 52 321 62S367 14 380 11" stroke="#718a78" stroke-width="1.5" stroke-dasharray="5 7"/>
                        <circle cx="38" cy="125" r="8" fill="#3866ff" stroke="#fff" stroke-width="4"/>
                        <circle cx="321" cy="62" r="6" fill="#fbfaf5" stroke="#718a78" stroke-width="1.5"/>
                        <path d="M58 35L73 10L88 35H58Z" fill="#aec3a8"/><path d="M78 35L90 17L102 35H78Z" fill="#d6dfd2"/>
                        <path d="M294 135V115M285 121L294 110L303 121M285 128L294 117L303 128" stroke="#718a78" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
                        <path d="M126 130L132 124M126 124L132 130M339 19L345 13M339 13L345 19" stroke="#718a78" stroke-width="1.5" stroke-linecap="round"/>
                    </svg>
                    <div class="error-marker">
                        <svg viewBox="0 0 64 64" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                            <c:choose>
                                <c:when test="${errorIcon == 'lock'}"><rect x="18" y="28" width="28" height="23" rx="5"/><path d="M23 28V21a9 9 0 0 1 18 0v7"/><circle cx="32" cy="38" r="2"/><path d="M32 40v5"/></c:when>
                                <c:when test="${errorIcon == 'clock'}"><circle cx="32" cy="33" r="19"/><path d="M32 21v13l8 5M25 8h14M32 8v6"/></c:when>
                                <c:when test="${errorIcon == 'pause'}"><circle cx="32" cy="32" r="21"/><path d="M26 24v16M38 24v16" stroke-width="5"/></c:when>
                                <c:when test="${errorIcon == 'repair'}"><path d="M43 12a14 14 0 0 0-17 18L13 43a5.7 5.7 0 0 0 8 8l13-13a14 14 0 0 0 18-17L42 31l-9-9 10-10Z"/><circle cx="19" cy="45" r="1.5" fill="currentColor"/></c:when>
                                <c:when test="${errorIcon == 'ticket'}"><path d="M12 20h40v10a6 6 0 0 0 0 12v6H12v-6a6 6 0 0 0 0-12V20Z"/><path d="M36 24v20" stroke-dasharray="2 4"/><path d="M20 29h9M20 35h6"/></c:when>
                                <c:when test="${errorIcon == 'sign'}"><path d="M32 12v43M15 17h29l8 8-8 8H15V17ZM20 55h24"/><path d="M23 25h18"/></c:when>
                                <c:otherwise><circle cx="32" cy="32" r="22"/><path d="M42 21L37 37L21 43L27 27L42 21Z"/><path d="M27 27l10 10"/><circle cx="32" cy="32" r="2" fill="currentColor"/></c:otherwise>
                            </c:choose>
                        </svg>
                    </div>
                    <span class="error-map-note">YOU ARE HERE</span>
                </div>
                <div class="error-ticket-bottom">
                    <div><small>NEXT DESTINATION</small><strong>새로운 여행의 시작</strong></div>
                    <span>ㄱㄱ ↗</span>
                </div>
            </div>
            <span class="error-stamp">어디로 가든<br><b>다시, 감감</b><span>LET'S GO AGAIN</span></span>
        </div>
    </section>
    <aside class="error-next" aria-label="다음 여행 안내">
        <span class="error-next-icon" aria-hidden="true">↗</span>
        <div><strong>조금 돌아가도, 여행은 계속되니까.</strong><p>다트 한 번, 카드 한 장으로 뜻밖의 목적지를 만나보세요.</p></div>
        <a href="${ctx}/#games">새로운 여행 발견하기 <span aria-hidden="true">→</span></a>
    </aside>
</main>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span><%@ include file="partials/secret-footer.jspf" %></footer>
</body>
</html>
