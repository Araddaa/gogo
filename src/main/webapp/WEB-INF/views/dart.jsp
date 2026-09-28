<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <meta name="description" content="가로선과 세로선을 멈춰 전국 시·군·구 지도에 다트를 던지고, 세 장의 여행 티켓 중 하나를 골라 떠나요.">
    <title>다트 여행 지도 · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css">
    <link rel="stylesheet" href="${ctx}/assets/css/dart-board.css">
    <script src="${ctx}/assets/js/dart-board.js" defer></script>
</head>
<body data-context="${ctx}">
<a class="skip-link" href="#db-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games" aria-current="page">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="db-main" class="db-page" tabindex="-1" data-dart-board data-speed="${round.speed}" data-darts-left="${round.dartsLeft}"
      data-width="${board.width}" data-height="${board.height}" data-csrf="${csrf}">
    <div class="db-heading">
        <a class="text-button" href="${ctx}/#games">← 게임 라운지</a>
        <div>
            <span class="sticker">세 발, 세 장의 티켓</span>
            <h1>감감 <mark>다트 여행 지도</mark></h1>
            <p>움직이는 가로선과 세로선을 차례로 멈춰 과녁을 정하면 다트가 날아가요. 세 번 던져 모은 여행 티켓 중 마음에 드는 한 장을 골라 떠나세요.</p>
        </div>
    </div>

    <div class="db-layout">
        <section class="db-map-card" aria-labelledby="db-map-title">
            <div class="db-map-meta">
                <h2 id="db-map-title">전국 시·군·구 <b>${board.districts.size()}</b>곳</h2>
                <span>과녁 <b>${allowedCount}</b> / ${provinceTotal}개 시·도 · <a href="${ctx}/#conditions">여행 조건 바꾸기</a></span>
            </div>
            <div class="db-map-frame">
                <svg id="db-map" class="db-map" viewBox="0 0 ${board.width} ${board.height}" role="img" aria-labelledby="db-map-desc">
                    <desc id="db-map-desc">대한민국 시·군·구 지도. 여행 조건에 맞는 곳은 색으로, 조건 밖의 곳은 회색으로 표시돼요. 번호 도장은 이번 판에 다트가 꽂힌 자리예요.</desc>
                    <defs>
                        <symbol id="db-dart" viewBox="-24 -48 48 96"><path class="db-dart-flight" d="M0 12L-17 33L-15 45L0 37L15 45L17 33Z"/><rect class="db-dart-shaft" x="-2.6" y="2" width="5.2" height="38" rx="2"/><rect class="db-dart-barrel" x="-6.5" y="-24" width="13" height="30" rx="6"/><path class="db-dart-grip" d="M-6 -16H6M-6 -10H6M-6 -4H6"/><path class="db-dart-tip" d="M-2.6 -24L0 -46L2.6 -24Z"/></symbol>
                    </defs>
                    <g class="db-foreign"><c:forEach items="${board.foreign}" var="f"><path d="${f.path}"/></c:forEach></g>
                    <g class="db-districts">
                        <c:forEach items="${board.districts}" var="d"><path d="${d.path}" data-code="${d.code}" class="p${d.provinceCode}${allowed[d.provinceCode] ? '' : ' off'}${picked.contains(d.code) ? ' picked' : ''}"><title><c:out value="${d.label}"/></title></path></c:forEach>
                    </g>
                    <c:set var="inset" value="${board.inset}" />
                    <rect class="db-inset" x="${inset[0]}" y="${inset[1]}" width="${inset[2]}" height="${inset[3]}" rx="8"/>
                    <text class="db-inset-label" x="${inset[0]}" y="${inset[1] - 10}">울릉도·독도</text>
                    <text class="db-compass" x="${board.width - 50}" y="64">N</text>
                    <path class="db-compass" d="M${board.width - 50} 76l-13 36h26z"/>
                    <%@ include file="partials/dart-marks.jspf" %>
                    <g id="db-aim" class="db-aim" aria-hidden="true">
                        <line id="db-aim-x" x1="0" y1="0" x2="0" y2="${board.height}"/>
                        <line id="db-aim-y" x1="0" y1="0" x2="${board.width}" y2="0"/>
                        <circle id="db-aim-dot" r="24"/>
                    </g>
                    <use id="db-flying" href="#db-dart" width="96" height="192" x="-48" y="-96" visibility="hidden"/>
                </svg>
            </div>
        </section>

        <aside class="db-side" aria-label="조준과 여행 티켓">
            <div class="db-console">
                <button type="button" id="db-aim-button" class="db-aim-button" hidden>조준 시작</button>
                <p id="db-live" class="db-live" role="status"><c:out value="${flash}"/></p>
                <div class="db-console-row">
                    <form method="post" action="${ctx}/dart/throw" data-lucky>
                        <input type="hidden" name="_csrf" value="${csrf}"><input type="hidden" name="lucky" value="1">
                        <button class="button secondary db-lucky"${round.finished ? ' disabled' : ''}>운에 맡기고 한 발 <span aria-hidden="true">🎲</span></button>
                    </form>
                    <form method="post" action="${ctx}/dart/speed" class="db-speed" aria-label="조준선 속도">
                        <input type="hidden" name="_csrf" value="${csrf}">
                        <span>조준선 속도</span>
                        <button name="speed" value="slow" aria-pressed="${round.speed == 'slow'}">천천히</button>
                        <button name="speed" value="normal" aria-pressed="${round.speed == 'normal'}">보통</button>
                        <button name="speed" value="fast" aria-pressed="${round.speed == 'fast'}">빠르게</button>
                    </form>
                </div>
                <noscript><p class="db-noscript">JavaScript가 꺼져 있어 조준선 대신 '운에 맡기고 한 발'로 던질 수 있어요.</p></noscript>
            </div>
            <%@ include file="partials/dart-panel.jspf" %>
        </aside>
    </div>

    <section class="db-how" aria-labelledby="db-how-title">
        <h2 id="db-how-title">이렇게 놀아요</h2>
        <ol>
            <li><b>가로선 멈추기</b><span>좌우로 움직이는 세로 조준선을 원하는 경도에서 멈춰요. 지도나 버튼을 누르거나 Space.</span></li>
            <li><b>세로선 멈추기</b><span>이번엔 위아래로 움직이는 가로 조준선을 멈추면 두 선이 만나는 곳으로 다트가 날아가요.</span></li>
            <li><b>티켓 고르기</b><span>손이 살짝 떨려 조준점 근처에 꽂혀요. 세 발로 모은 티켓 중 한 장을 고르면 그 시·도의 추천 여행지로 이어져요.</span></li>
        </ol>
        <p class="db-credit">지도 · 통계청 SGIS 행정구역 경계(공공누리 제1유형)를 vuski/admdongkor가 가공한 데이터(CC BY 4.0), 주변국 윤곽 Natural Earth. 여행 놀이용 지도로 공식 경계 판정이 아니에요.</p>
    </section>
</main>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span><span>MADE FOR YOUR NEXT TRIP ↗</span></footer>
</body>
</html>
