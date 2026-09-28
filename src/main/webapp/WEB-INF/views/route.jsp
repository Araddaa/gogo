<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<c:set var="backUrl" value="${empty savedId ? ctx.concat('/#result') : ctx.concat('/#archive')}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <title><c:out value="${empty route ? '여행 루트' : route.title}"/> · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css">
    <link rel="stylesheet" href="${ctx}/assets/css/route.css">
</head>
<body>
<a class="skip-link" href="#rt-main">본문으로 바로가기</a>
<header class="topbar">
    <a class="brand" href="${ctx}/" aria-label="감감 시작 화면"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><small>gogo</small></a>
    <nav aria-label="주 메뉴"><a href="${ctx}/#games">여행 발견하기</a><a href="${ctx}/#archive">나의 보관함</a></nav>
</header>
<main id="rt-main" class="rt-page" tabindex="-1">
    <a class="text-button" href="${backUrl}">← ${empty savedId ? '추천 결과로' : '보관함으로'}</a>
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
            <h2 id="rt-map-title" class="rt-map-head">방문 순서 지도 <small>숫자 순서대로 이동해요</small></h2>
            <svg class="rt-map" viewBox="${view[0]} ${view[1]} ${view[2]} ${view[3]}" role="img" aria-labelledby="rt-map-desc">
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
                <c:if test="${fn:length(route.days) > 1}"><li><i class="rt-legend-night"></i>다음 날 아침 이동</li></c:if>
            </ul>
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
                                    <span>${s.overnightLeg ? '숙소 근처에서 10:00 출발 · ' : ''}${route.travelMode == 'car' ? '자동차' : '대중교통'} 약 ${s.legText} · ${s.legKmText}</span>
                                    <c:if test="${!st.first}"><a href="<c:out value='${day.legUrls[st.index - 1]}'/>" target="_blank" rel="noopener noreferrer">길찾기 ↗</a></c:if>
                                </li>
                            </c:if>
                            <li class="rt-stop">
                                <span class="rt-no">${s.order}</span>
                                <div>
                                    <time>${s.arrive} – ${s.leave}</time>
                                    <strong><c:out value="${s.name}"/></strong>
                                    <small><c:out value="${s.regionName}"/><c:if test="${not empty s.address}"> · <c:out value="${s.address}"/></c:if></small>
                                    <span class="rt-tags"><c:forEach items="${s.themes}" var="t"><i>#<c:out value="${t}"/></i></c:forEach></span>
                                    <c:if test="${s.placeId != route.startPlaceId}">
                                        <a class="rt-restart" href="<c:url value='/route'><c:param name='start' value='${s.placeId}'/><c:if test='${not empty savedId}'><c:param name='saved' value='${savedId}'/></c:if></c:url>">여기서 출발하도록 다시 짜기 ↻</a>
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
                                <a href="<c:url value='/route'><c:param name='start' value='${p.placeId}'/><c:if test='${not empty savedId}'><c:param name='saved' value='${savedId}'/></c:if></c:url>">여기서 시작 ↻</a></li>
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
<footer class="site-footer"><span><b>감감</b> gogo</span><span>지도 · 통계청 SGIS 경계(공공누리 제1유형), vuski/admdongkor(CC BY 4.0)</span><span>MADE FOR YOUR NEXT TRIP ↗</span></footer>
</body>
</html>
