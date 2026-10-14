<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<%-- 지도 아래에 붙는 발사대 구역 높이 (지도 단위). 다트는 여기서 당겨 지도 위로 던진다. --%>
<c:set var="launch" value="${320}" />
<c:set var="homeX" value="${board.width / 2}" />
<c:set var="homeY" value="${board.height + 185}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <meta name="description" content="다트를 직접 당겼다 놓아 전국 시·군·구 지도에 던지고, 세 장의 여행 티켓 중 하나를 골라 떠나요.">
    <title>다트 여행 지도 · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css?v=20261006-nav">
    <link rel="stylesheet" href="${ctx}/assets/css/dart-board.css">
    <script src="${ctx}/assets/js/header.js?v=20261006-nav" defer></script>
    <script src="${ctx}/assets/js/shared-rooms.js?v=6" defer></script>
    <script src="${ctx}/assets/js/dart-board.js" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/easter.css">
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body data-context="${ctx}">
<a class="skip-link" href="#db-main">본문으로 바로가기</a>
<c:set var="headerHome" value="false"/>
<c:set var="headerSection" value="discover"/>
<%@ include file="partials/header.jspf" %>
<main id="db-main" class="db-page" tabindex="-1" data-dart-board data-darts-left="${round.dartsLeft}"
      data-width="${board.width}" data-height="${board.height}" data-home-x="${homeX}" data-home-y="${homeY}" data-csrf="${csrf}"
      <c:if test="${focus != null}">data-zoom="${focus.scale}" data-zoom-ox="${focus.originX}" data-zoom-oy="${focus.originY}" data-zoom-tx="${focus.translateX}" data-zoom-ty="${focus.translateY}"</c:if>>
    <div class="db-heading">
        <a class="text-button" href="${ctx}/#games">← 게임 라운지</a>
        <div>
            <span class="sticker">세 발, 세 장의 티켓 <button type="button" class="egg-trigger" data-egg="dart" aria-label="여행 나침반" title="가끔은 마음이 가는 쪽으로">⌖</button></span>
            <h1>감감 <mark>다트 여행 지도</mark></h1>
            <p>지도 아래 다트를 손으로 잡아 뒤로 당겼다가 놓아보세요. 당긴 반대 방향으로 날아가 꽂힌 곳이 여행 티켓이 돼요. 세 번 던져 모은 티켓 중 한 장을 골라 떠나세요.</p>
        </div>
    </div>

    <div class="db-layout">
        <section class="db-map-card" aria-labelledby="db-map-title">
            <div class="db-map-meta">
                <h2 id="db-map-title">
                    <c:choose>
                        <c:when test="${focus != null}"><c:out value="${focus.name}"/> 확대</c:when><c:otherwise>전국 시·군·구 <b>${board.districts.size()}</b>곳</c:otherwise>
                    </c:choose>
                </h2>
                <span>과녁 <b>${allowedCount}</b> / ${provinceTotal}개 시·도 · <a href="${ctx}/#conditions">여행 조건 바꾸기</a></span>
            </div>
            <div class="db-map-frame"<c:if test="${round.finished && !round.hasHit}"> style="--map-share:${board.height / (board.height + launch)}"</c:if>>
                <%-- 지도 돌리기 모드: 도는 동안 진짜 지도 묶음(#db-world)을 이 층으로 옮겨 층째로 돌린다. --%>
                <div id="db-spin-layer" class="db-spin-layer" aria-hidden="true" hidden><svg id="db-spin-svg"></svg></div>
                <svg id="db-map" class="db-map" viewBox="0 0 ${board.width} ${board.height + launch}" tabindex="0"
                     aria-labelledby="db-map-desc" aria-describedby="db-live">
                    <desc id="db-map-desc">대한민국 시·군·구 다트 지도. 아래 발사대의 다트를 마우스나 손가락으로 당겼다 놓아 던져요. 키보드는 방향키로 조준하고 Space로 던져요. 여행 조건에 맞는 곳은 색으로, 조건 밖의 곳은 회색으로 표시돼요.</desc>
                    <defs>
                        <symbol id="db-dart" viewBox="-24 -48 48 96"><path class="db-dart-flight" d="M0 12L-17 33L-15 45L0 37L15 45L17 33Z"/><rect class="db-dart-shaft" x="-2.6" y="2" width="5.2" height="38" rx="2"/><rect class="db-dart-barrel" x="-6.5" y="-24" width="13" height="30" rx="6"/><path class="db-dart-grip" d="M-6 -16H6M-6 -10H6M-6 -4H6"/><path class="db-dart-tip" d="M-2.6 -24L0 -46L2.6 -24Z"/></symbol>
                    </defs>
                    <%-- 지도 돌리기 모드: 이 묶음 전체가 빙글빙글 돈다. 발사대·조준점·눈가리개는 밖에 있어 그대로다. --%>
                    <g id="db-world" class="db-world">
                        <defs><clipPath id="db-map-clip"><rect x="0" y="0" width="${board.width}" height="${board.height}"/></clipPath></defs>
                        <%-- 고른 시·도는 이 묶음만 확대해서 지도 칸을 채운다. 발사대와 조준점은 밖에 있어 그대로다. --%>
                        <g id="db-zoom" clip-path="url(#db-map-clip)"<c:if test="${focus != null}"> transform="${focus.transform}"</c:if>>
                            <g class="db-foreign"><c:forEach items="${board.foreign}" var="f"><path d="${f.path}"/></c:forEach></g>
                            <g class="db-districts">
                                <c:forEach items="${board.districts}" var="d"><path d="${d.path}" data-code="${d.code}" class="p${d.provinceCode}${allowed[d.provinceCode] ? '' : ' off'}${picked.contains(d.code) ? ' picked' : ''}">
                                    <title><c:out value="${d.label}"/></title>
                                </path></c:forEach>
                            </g>
                            <c:if test="${focus == null}">
                                <c:set var="inset" value="${board.inset}" />
                                <rect class="db-inset" x="${inset[0]}" y="${inset[1]}" width="${inset[2]}" height="${inset[3]}" rx="8"/>
                                <text class="db-inset-label" x="${inset[0]}" y="${inset[1] - 10}">울릉도·독도</text>
                            </c:if>
                            <%@ include file="partials/dart-marks.jspf" %>
                        </g>
                        <text class="db-compass" x="${board.width - 50}" y="64">N</text>
                        <path class="db-compass" d="M${board.width - 50} 76l-13 36h26z"/>
                    </g>
                    <%-- 눈가리개 모드: 지도를 3초 보여준 뒤 이 천으로 덮는다. 조준점은 가리고, 날아가는 다트는 천 위에 보인다. --%>
                    <g id="db-blindfold" class="db-blindfold" aria-hidden="true">
                        <%-- 화면이 넓어 지도 칸 양옆까지 지도가 보여도 다 가리게 천을 크게 깐다. 발사대는 이 위에 그려져서 가려지지 않는다. --%>
                        <rect class="db-cloth" x="-5000" y="-5000" width="${board.width + 10000}" height="${board.height + launch + 10000}"/>
                        <text class="db-cloth-title" x="${board.width / 2}" y="${board.height / 2 + 50}">🙈 눈 가리는 중 🙈</text>
                        <text class="db-cloth-hint" x="${board.width / 2}" y="${board.height / 2 + 100}">방금 본 지도를 떠올리며 던져보세요</text>
                    </g>

                    <%-- 발사대: 여기서 다트를 잡아 당긴다. 터치 스크롤과 겹치지 않게 이 구역만 끌기를 받는다. --%>
                    <g class="db-launch" id="db-launch">
                        <rect class="db-launch-bg" x="0" y="${board.height}" width="${board.width}" height="${launch}"/>
                        <line class="db-throw-line" x1="0" y1="${board.height}" x2="${board.width}" y2="${board.height}"/>
                        <text class="db-launch-title" x="36" y="${board.height + 56}">THROWING LINE</text>
                        <text class="db-launch-hint" id="db-launch-hint" x="36" y="${board.height + 98}">↓ 다트를 잡아 당겼다 놓기</text>
                        <text class="db-launch-hint db-launch-count" id="db-launch-count" x="${board.width - 36}" y="${board.height + 98}">남은 다트 ${round.dartsLeft}</text>
                        <ellipse class="db-pad-shadow" cx="${homeX}" cy="${homeY + 108}" rx="120" ry="20"/>
                        <circle class="db-pad" id="db-pad" cx="${homeX}" cy="${homeY}" r="116"/>
                        <circle class="db-power" id="db-power" cx="${homeX}" cy="${homeY}" r="130" pathLength="100"/>
                        <line class="db-band" id="db-band-l" x1="${homeX - 150}" y1="${homeY + 20}" x2="${homeX}" y2="${homeY + 88}"/>
                        <line class="db-band" id="db-band-r" x1="${homeX + 150}" y1="${homeY + 20}" x2="${homeX}" y2="${homeY + 88}"/>
                        <circle class="db-post" cx="${homeX - 150}" cy="${homeY + 20}" r="12"/>
                        <circle class="db-post" cx="${homeX + 150}" cy="${homeY + 20}" r="12"/>
                    </g>
                    <g id="db-aim" class="db-aim" aria-hidden="true">
                        <line id="db-aim-line" x1="${homeX}" y1="${homeY}" x2="${homeX}" y2="${homeY}"/>
                        <circle id="db-aim-dot" r="30"/>
                        <path id="db-aim-cross" d="M-44 0h24M20 0h24M0 -44v24M0 20v24"/>
                    </g>
                    <use id="db-ready" class="db-ready${round.finished ? ' spent' : ''}" href="#db-dart" width="96" height="192" x="-48" y="-96" transform="translate(${homeX} ${homeY})"/>
                    <use id="db-flying" href="#db-dart" width="96" height="192" x="-48" y="-96" visibility="hidden"/>
                </svg>
                <c:if test="${round.finished && !round.hasHit}">
                    <div class="db-whiff-shade" aria-hidden="true"></div>
                    <div class="db-whiff">
                        <div class="db-whiff-card" role="dialog" aria-labelledby="db-whiff-title">
                            <p class="db-whiff-kicker">꽝 · 꽝 · 꽝</p>
                            <h2 id="db-whiff-title">세 발이 전부 빗나갔어요</h2>
                            <p>다트가 지도랑 눈치 게임을 했나 봐요. 이번엔 콕 집어봐요.</p>
                            <form method="post" action="${ctx}/dart/new">
                                <input type="hidden" name="_csrf" value="${csrf}">
                                <button class="db-again">다트 다시 던지기 🎯</button>
                            </form>
                        </div>
                    </div>
                </c:if>
            </div>
        </section>

        <aside class="db-side" aria-label="던지기와 여행 티켓">
            <div class="db-console">
                <p id="db-live" class="db-live" role="status"><c:out value="${flash}"/></p>
                <p class="db-keys">키보드: <kbd>←</kbd><kbd>→</kbd> 방향 · <kbd>↑</kbd><kbd>↓</kbd> 세기 · <kbd>Space</kbd> 던지기</p>
                <button type="button" id="db-blind" class="button secondary db-blind-toggle" aria-pressed="false" hidden>🙈 눈 가리고 고고 🙈</button>
                <button type="button" id="db-spin" class="button secondary db-blind-toggle" aria-pressed="false" hidden>🌀 지도 돌리고 고고 🌀</button>
                <c:if test="${round.finished}">
                    <form method="post" action="${ctx}/dart/new" class="db-new db-new-hero">
                        <input type="hidden" name="_csrf" value="${csrf}">
                        <button class="db-again">다트 다시 던지기</button>
                    </form>
                </c:if>
                <form method="post" action="${ctx}/dart/throw" data-lucky>
                    <input type="hidden" name="_csrf" value="${csrf}"><input type="hidden" name="lucky" value="1">
                    <button class="button secondary db-lucky"${round.finished ? ' disabled' : ''}>🎲 조준 없이 운에 맡기고 고고 🎲</button>
                </form>
                <noscript><p class="db-noscript">JavaScript가 꺼져 있어 '운에 맡기고 한 발'로 던질 수 있어요.</p></noscript>
            </div>
            <%@ include file="partials/dart-panel.jspf" %>
        </aside>
    </div>

    <section class="db-how" aria-labelledby="db-how-title">
        <h2 id="db-how-title">이렇게 놀아요</h2>
        <ol>
            <li><b>잡고 당기기</b><span>지도 아래 발사대의 다트를 잡고 뒤로 당겨요. 당긴 반대 방향으로 날아가고, 길게 당길수록 멀리 가요. 조준점이 지도에 표시돼요.</span></li>
            <li><b>놓아서 던지기</b><span>손을 놓으면 다트가 날아가요. 손이 살짝 떨려서 조준점 근처에 꽂혀요. 짧게 당기면 던지지 않아요.</span></li>
            <li><b>티켓 고르기</b><span>세 발로 모은 여행 티켓 중 한 장을 고르면 그 시·도의 추천 여행지로 이어지고, 여행 루트도 짤 수 있어요.</span></li>
        </ol>
        <p class="db-credit">
            지도 · 통계청 SGIS 행정구역 경계(공공누리 제1유형)를 vuski/admdongkor가 가공한 데이터(CC BY 4.0), 주변국 윤곽 Natural Earth. 여행 놀이용 지도로 공식 경계 판정이 아니에요.
        </p>
    </section>
</main>
<footer class="site-footer">
    <span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span>
    <%@ include file="partials/secret-footer.jspf" %>
</footer>
</body>
</html>
