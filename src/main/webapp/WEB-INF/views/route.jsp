<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<c:set var="backUrl" value="${empty savedId and empty archiveToken ? ctx.concat('/#result') : ctx.concat('/#archive')}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <title><c:out value="${empty route ? '여행 루트' : route.title}"/> · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css">
    <link rel="stylesheet" href="${ctx}/assets/css/route.css?v=20261001-modal-clean">
    <%-- 상세 지도: Leaflet + OpenStreetMap 타일. 실패하면 아래 JSP SVG 지도가 그대로 보인다. --%>
    <%-- integrity: CDN 파일이 바뀌면 브라우저가 실행하지 않는다 (cdnjs 1.9.4 파일의 SHA-512). --%>
    <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css" integrity="sha512-h9FcoyWjHcOcmEVkxOfTLnmZFWIH0iZhZT1H2TbOq55xssQGEJHEaIm+PgoUaZbRvQTNTluNOEfb1ZRy6D3BOw==" crossorigin="anonymous" referrerpolicy="no-referrer">
    <script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js" integrity="sha512-puJW3E/qXDqYp9IfhAI54BJEaWIfloJ7JWs7OeD5i6ruC9JZL1gERT1wjtwXFlh7CjE7ZJ+/vcRZRkIYIb6p4g==" crossorigin="anonymous" referrerpolicy="no-referrer" defer></script>
    <script src="${ctx}/assets/js/header.js?v=20261001-top-only" defer></script>
    <script src="${ctx}/assets/js/route-map.js" defer></script>
    <script src="${ctx}/assets/js/route-detail.js?v=20261001-modal-clean" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/easter.css">
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body>
<a class="skip-link" href="#rt-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="rt-main" class="rt-page" tabindex="-1">
    <a class="text-button" href="${backUrl}">← ${empty savedId and empty archiveToken ? '추천 결과로' : '보관함으로'}</a>
    <button type="button" class="egg-trigger egg-route" data-egg="route" aria-label="작은 산책 발자국" title="지도 밖으로 한 걸음">↝</button>
<c:choose>
<c:when test="${not empty problem}">
    <section class="rt-empty">
        <span class="sticker">루트 준비 중</span>
        <h1><c:out value="${problem}"/></h1>
        <a class="button primary" href="${ctx}/#games">게임으로 여행지 찾기 →</a>
    </section>
</c:when>
<c:otherwise>
    <div class="rt-heading">
        <span class="eyebrow">AUTO ROUTE · 감감이 짠 동선</span>
        <h1><c:out value="${route.title}"/></h1>
        <ul class="rt-chips">
            <li>${route.periodLabel}</li><li>${route.styleLabel}</li><li>${route.transportLabel}</li>
            <li>${route.stopCount}곳 · 이동 약 ${route.moveText} · ${route.totalKmText}</li>
        </ul>
    </div>

    <div class="rt-layout">
        <section class="rt-map-card" aria-labelledby="rt-map-title">
            <div class="rt-map-head">
                <h2 id="rt-map-title">경로 지도 <small>숫자 순서대로 이동해요</small></h2>
                <div class="rt-modes" role="group" aria-label="지도에 보일 경로" hidden>
                    <button type="button" data-layer="road" aria-pressed="${route.travelMode == 'car'}">도로</button>
                    <button type="button" data-layer="foot" aria-pressed="false"${footCount == 0 ? ' disabled title="4km 이내 도보 구간이 없어요"' : ''}>도보</button>
                    <button type="button" data-layer="both" aria-pressed="${route.travelMode != 'car'}">둘 다</button>
                </div>
            </div>
            <div id="rt-leaflet" class="rt-leaflet" hidden aria-label="확대·이동할 수 있는 상세 경로 지도"></div>
            <script type="application/json" id="rt-map-data">${mapJson}</script>
            <svg class="rt-map rt-static" viewBox="${view[0]} ${view[1]} ${view[2]} ${view[3]}" role="img" aria-labelledby="rt-map-desc">
                <desc id="rt-map-desc"><c:forEach items="${route.days}" var="day">${day.number}일차: <c:forEach items="${day.stops}" var="s" varStatus="st"><c:out value="${s.name}"/>${st.last ? '. ' : ' → '}</c:forEach></c:forEach></desc>
                <rect class="rt-sea" x="${view[0]}" y="${view[1]}" width="${view[2]}" height="${view[3]}"/>
                <g class="rt-districts"><c:forEach items="${districts}" var="d"><path d="${d.path}" class="p${d.provinceCode}"><title><c:out value="${d.label}"/></title></path></c:forEach></g>
                <g class="rt-lines">
                    <c:remove var="prev"/>
                    <c:forEach items="${route.days}" var="day">
                        <c:set var="first" value="${day.stops[0]}"/>
                        <c:if test="${not empty prev}"><line class="rt-overnight" x1="${prev.x}" y1="${prev.y}" x2="${first.x}" y2="${first.y}"/></c:if>
                        <polyline class="rt-line" points="${day.points}" style="stroke:${day.color}"/>
                        <c:set var="prev" value="${day.stops[fn:length(day.stops) - 1]}"/>
                    </c:forEach>
                </g>
                <g class="rt-pins">
                    <c:forEach items="${route.days}" var="day"><c:forEach items="${day.stops}" var="s">
                        <g transform="translate(${s.x} ${s.y})">
                            <circle r="${unit * 11}" style="fill:${day.color}"/>
                            <text class="rt-pin-no" y="${unit * 4.2}" font-size="${unit * 12}">${s.order}</text>
                            <c:if test="${labelled.contains(s.order)}"><text class="rt-pin-label" y="${unit * -16}" font-size="${unit * 12}" stroke-width="${unit * 4}"><c:out value="${s.name}"/></text></c:if>
                        </g>
                    </c:forEach></c:forEach>
                </g>
            </svg>
            <ul class="rt-legend">
                <c:forEach items="${route.days}" var="day"><li><i style="background:${day.color}"></i>${day.number}일차</li></c:forEach>
                <li class="rt-legend-live"><i class="rt-legend-foot"></i>도보 경로</li>
                <c:if test="${fn:length(route.days) > 1}"><li><i class="rt-legend-night"></i>다음 날 아침 이동</li></c:if>
            </ul>
            <p class="rt-map-note">
                <c:choose>
                    <c:when test="${routingPaused and roadCount == 0}">길찾기 서버가 지금 응답하지 않아 이번에는 직선과 추정 시간으로 보여줘요. 몇 분 뒤 다시 열면 실제 도로·도보 경로로 바뀌어요.</c:when>
                    <c:otherwise>도로 경로 ${roadCount}구간 · 도보 경로 ${footCount}구간을 실제 길로 받았어요. 받지 못한 구간은 직선으로 그려요.</c:otherwise>
                </c:choose>
                지도 © OpenStreetMap 기여자, 길찾기 OSRM(FOSSGIS).
            </p>
        </section>

        <div class="rt-days">
            <c:forEach items="${route.days}" var="day">
                <section class="rt-day" style="--day:${day.color}" aria-labelledby="rt-day-${day.number}">
                    <header>
                        <h2 id="rt-day-${day.number}">${day.number}일차</h2>
                        <span>${day.start} – ${day.end} · 이동 ${day.moveText} · ${day.kmText}</span>
                        <c:if test="${not empty day.dayUrl}"><a class="rt-kakao" href="<c:out value='${day.dayUrl}'/>" target="_blank" rel="noopener noreferrer">카카오맵에서 이 날 경로 보기 ↗</a></c:if>
                    </header>
                    <ol>
                        <c:forEach items="${day.stops}" var="s" varStatus="st">
                            <c:if test="${s.hasLeg}">
                                <li class="rt-leg">
                                    <span>${s.overnightLeg ? '숙소 근처에서 10:00 출발 · ' : ''}${fn:startsWith(s.legSource, '도보') ? '걸어서' : route.travelMode == 'car' ? '자동차' : '대중교통'} 약 ${s.legText} · ${s.legKmText} <em class="rt-source${fn:endsWith(s.legSource, '실측') ? ' real' : ''}">${s.legSource}</em></span>
                                    <c:set var="legUrl" value="${st.first ? day.overnightUrl : day.legUrls[st.index - 1]}"/>
                                    <c:if test="${not empty legUrl}"><a href="<c:out value='${legUrl}'/>" target="_blank" rel="noopener noreferrer">길찾기 ↗</a></c:if>
                                </li>
                            </c:if>
                            <li class="rt-stop" data-order="${s.order}">
                                <button type="button" class="rt-no" data-focus="${s.order}" aria-label="${s.order}번 지도에서 보기">${s.order}</button>
                                <div>
                                    <time>${s.arrive} – ${s.leave}</time>
                                    <button type="button" class="rt-place-open" data-place-id="${s.placeId}" aria-haspopup="dialog"><strong><c:out value="${s.name}"/></strong></button>
                                    <small><c:out value="${s.regionName}"/><c:if test="${not empty s.address}"> · <c:out value="${s.address}"/></c:if></small>
                                    <span class="rt-tags"><c:forEach items="${s.themes}" var="t"><i>#<c:out value="${t}"/></i></c:forEach></span>
                                    <c:if test="${s.placeId != route.startPlaceId}">
                                        <a class="rt-restart" href="<c:url value='/route'><c:param name='start' value='${s.placeId}'/><c:if test='${not empty savedId}'><c:param name='saved' value='${savedId}'/></c:if><c:if test='${not empty archiveToken}'><c:param name='archive' value='${archiveToken}'/></c:if></c:url>">여기서 출발하도록 다시 짜기 ↻</a>
                                    </c:if>
                                </div>
                            </li>
                        </c:forEach>
                    </ol>
                </section>
            </c:forEach>

            <c:if test="${not empty route.unused}">
                <section class="rt-more" aria-labelledby="rt-more-title">
                    <h2 id="rt-more-title">루트에 넣지 않은 추천지 <small>${route.candidateCount}곳 중 ${route.stopCount}곳으로 짰어요</small></h2>
                    <ul>
                        <c:forEach items="${route.unused}" var="p">
                            <li><span><c:out value="${p.name}"/> <small><c:out value="${p.regionName}"/></small></span>
                                <a href="<c:url value='/route'><c:param name='start' value='${p.placeId}'/><c:if test='${not empty savedId}'><c:param name='saved' value='${savedId}'/></c:if><c:if test='${not empty archiveToken}'><c:param name='archive' value='${archiveToken}'/></c:if></c:url>">여기서 시작 ↻</a></li>
                        </c:forEach>
                    </ul>
                </section>
            </c:if>

            <ul class="rt-notes">
                <c:forEach items="${route.notes}" var="n"><li><c:out value="${n}"/></li></c:forEach>
            </ul>
        </div>
    </div>
</c:otherwise>
</c:choose>
</main>
<c:if test="${not empty route}">
    <script type="application/json" id="rt-place-data">${routePlacesJson}</script>
</c:if>
<dialog id="rt-place-dialog" class="rt-place-dialog" aria-labelledby="rt-detail-title">
    <button type="button" id="rt-detail-close" class="rt-detail-close" aria-label="상세정보 닫기" autofocus>×</button>
    <div id="rt-detail-content"></div>
</dialog>
<footer class="site-footer"><span><b>감감</b> gogo</span><span>지도 · 통계청 SGIS 경계(공공누리 제1유형), vuski/admdongkor(CC BY 4.0)</span><%@ include file="partials/secret-footer.jspf" %></footer>
</body>
</html>
