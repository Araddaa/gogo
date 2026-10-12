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
    <link rel="stylesheet" href="${ctx}/assets/css/app.css?v=20261006-nav">
    <link rel="stylesheet" href="${ctx}/assets/css/route.css?v=20261010-notice">
    <%-- 상세 지도: Leaflet + OpenStreetMap 타일. 실패하면 아래 JSP SVG 지도가 그대로 보인다. --%>
    <%-- integrity: CDN 파일이 바뀌면 브라우저가 실행하지 않는다 (cdnjs 1.9.4 파일의 SHA-512). --%>
    <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css" integrity="sha512-h9FcoyWjHcOcmEVkxOfTLnmZFWIH0iZhZT1H2TbOq55xssQGEJHEaIm+PgoUaZbRvQTNTluNOEfb1ZRy6D3BOw==" crossorigin="anonymous" referrerpolicy="no-referrer">
    <script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js" integrity="sha512-puJW3E/qXDqYp9IfhAI54BJEaWIfloJ7JWs7OeD5i6ruC9JZL1gERT1wjtwXFlh7CjE7ZJ+/vcRZRkIYIb6p4g==" crossorigin="anonymous" referrerpolicy="no-referrer" defer></script>
    <script src="${ctx}/assets/js/header.js?v=20261006-nav" defer></script>
    <script src="${ctx}/assets/js/shared-rooms.js?v=5" defer></script>
    <script src="${ctx}/assets/js/route-map.js?v=20261012-retry" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/place-reviews.css?v=20261007-menu-composer">
    <script src="${ctx}/assets/js/place-info.js?v=20261007-menu" data-context="${ctx}" defer></script>
    <script src="${ctx}/assets/js/place-reviews.js?v=20261007-clean-composer" data-context="${ctx}" defer></script>
    <script src="${ctx}/assets/js/route-detail.js?v=20261007-menu" defer></script>
    <script src="${ctx}/assets/js/route-origin.js?v=20261001-permission" defer></script>
    <script src="${ctx}/assets/js/route-editor.js?v=20261002-selection" defer></script>
    <script src="${ctx}/assets/js/route-lodging.js?v=2" data-context="${ctx}" defer></script>
    <link rel="stylesheet" href="${ctx}/assets/css/easter.css">
    <script src="${ctx}/assets/js/easter.js" data-context="${ctx}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body>
<a class="skip-link" href="#rt-main">본문으로 바로가기</a>
<c:set var="headerHome" value="false"/>
<c:set var="headerSection" value="${empty savedId and empty archiveToken ? 'discover' : 'archive'}"/>
<%@ include file="partials/header.jspf" %>
<main id="rt-main" class="rt-page" tabindex="-1">
    <a class="text-button" href="${backUrl}">← ${empty savedId and empty archiveToken ? '추천 결과로' : '보관함으로'}</a>
    <button type="button" class="egg-trigger egg-route" data-egg="route" aria-label="작은 산책 발자국" title="지도 밖으로 한 걸음">↝</button>
    <c:if test="${not empty routeNotice}"><p class="rt-notice" role="alert"><c:out value="${routeNotice}"/></p></c:if>
    <c:choose>
        <c:when test="${not empty problem}">
            <section class="rt-empty">
                <span class="sticker">루트 준비 중</span>
                <h1><c:out value="${problem}"/></h1>
                <c:if test="${not empty origin and not empty sourceKey}">
                    <form method="post" action="${ctx}/route">
                        <input type="hidden" name="_csrf" value="<c:out value='${csrf}'/>"><input type="hidden" name="sourceKey" value="<c:out value='${sourceKey}'/>"><button type="submit" name="clearOrigin" value="true" class="button secondary">출발지 설정 지우고 다시 보기</button>
                    </form>
                </c:if>
                <a class="button primary" href="${ctx}/#games">게임으로 여행지 찾기 →</a>
            </section>
        </c:when>
        <c:otherwise>
            <div class="rt-heading">
                <div class="rt-heading-info">
                    <span class="eyebrow">AUTO ROUTE · 감감이 짠 동선</span>
                    <h1><c:out value="${route.title}"/></h1>
                    <ul class="rt-chips">
                        <li>${route.periodLabel}</li>
                        <li>${route.styleLabel}</li>
                        <li>${route.transportLabel}</li>
                        <li>${route.stopCount}곳 · 이동 약 ${route.moveText} · ${route.totalKmText}</li>
                    </ul>
                </div>
                <a class="rt-share-action" href="${ctx}/shared-trip?fromRoute=1"><span class="rt-share-label">친구와 이 일정 함께 짜기</span><span class="rt-share-arrow" aria-hidden="true">↗</span></a>
            </div>

            <section class="rt-journey-bar" aria-label="여행 출발지">
                <div>
                    <span class="eyebrow">START YOUR TRIP</span><strong><c:out value="${empty origin ? '어디에서 출발하세요?' : origin.name}"/></strong><small>${empty origin ? '출발지를 정하면 첫 관광지까지의 이동도 반영해요.' : origin.departureText.concat(' 출발 · 이번 일정에만 사용')}</small>
                </div>
                <button type="button" class="button secondary" data-open-origin>${empty origin ? '출발지 설정' : '출발지 변경'} →</button>
            </section>
            <dialog id="rt-origin-dialog" class="rt-origin-dialog" aria-labelledby="rt-origin-title">
                <button type="button" class="dialog-close" id="rt-origin-close" aria-label="출발지 설정 닫기">×</button>
                <span class="eyebrow">WHERE DO WE START?</span>
                <h2 id="rt-origin-title">여행의 시작점을 정해요.</h2>
                <section id="rt-location-permission" class="rt-location-permission" aria-label="위치 권한 안내" aria-live="polite">
                    <strong>현재 위치로 출발지 정하기</strong>
                    <p id="rt-location-help">아래 버튼을 누른 뒤 브라우저 상단의 위치 요청에서 ‘허용’을 선택해주세요.</p>
                    <button type="button" id="rt-location-request" class="button secondary">위치 권한 요청하기</button>
                </section>
                <form id="rt-origin-form" method="post" action="${ctx}/route">
                    <input type="hidden" name="_csrf" value="<c:out value='${csrf}'/>">
                    <input type="hidden" name="sourceKey" value="<c:out value='${sourceKey}'/>">
                    <label>출발지 이름 <input name="originName" id="rt-origin-name" maxlength="80" value="<c:out value='${empty origin ? "출발지" : origin.name}'/>" required placeholder="집, 서울역 등"></label>
                    <label>출발시간 <input type="time" name="departureTime" value="${empty origin ? '09:00' : origin.departureText}" max="17:59" required></label>
                    <input type="hidden" id="rt-origin-lat" name="originLat" value="${origin.lat}">
                    <input type="hidden" id="rt-origin-lng" name="originLng" value="${origin.lng}">
                    <label class="rt-origin-check"><input type="checkbox" name="returnHome" ${origin.returnHome ? 'checked' : ''}> 마지막 날 출발지로 돌아오기</label>
                    <label>장거리 편도 이동시간 (분) <input type="number" name="intercityMinutes" min="0" max="1439" value="${origin.intercityMinutes}" placeholder="예: 360 = 6시간"></label>
                    <label class="rt-origin-check"><input type="checkbox" name="arrivalDayOnly" ${origin.arrivalDayOnly ? 'checked' : ''}> 첫날은 이동·휴식만, 다음 날 관광 시작</label>
                    <div class="rt-origin-actions">
                        <button type="button" id="rt-origin-current" class="button secondary">현재 위치 사용</button><button type="submit" class="button primary">출발지 반영해서 다시 계산</button><button type="submit" name="clearOrigin" value="true" formnovalidate class="text-button">출발지 설정 지우기</button>
                    </div>
                    <p id="rt-origin-status" role="status">지도에서 출발지를 누르거나 현재 위치를 사용하세요. 이름 입력은 주소 검색이 아니에요.</p>
                    <div id="rt-origin-map" aria-label="출발지 선택 지도"></div>
                    <p class="micro">
                        장거리 이동은 실제 기차·버스의 편도 소요시간을 분 단위로 입력할 수 있어요. 비워두면 추정해요. 늦게 도착하면 첫날을 이동일로 배정해요(여행 기간에 포함). 귀가도 입력한 편도 시간과 동일하게 가정하며, 미입력 시 추정해요. 위치는 세션에만 보관하며 DB에 저장하지 않아요.
                    </p>
                </form>
            </dialog>
            <button type="button" class="rt-editor-launch" id="rt-editor-open">커스텀 여행루트 짜기 <span>가고 싶은 곳을 고르면 감감이 동선을 계산해요 ↗</span></button>
            <dialog class="rt-editor-dialog" id="rt-editor" aria-labelledby="rt-editor-title">
                <header class="rt-editor-dialog-head">
                    <div><span class="eyebrow">YOUR OWN JOURNEY</span><h2 id="rt-editor-title">나만의 여행 동선</h2></div>
                    <button type="button" id="rt-editor-close" class="text-button" aria-label="동선 편집 닫기">닫기 ×</button>
                </header>
                <form id="rt-editor-form" method="post" action="${ctx}/route" data-search-url="${ctx}/api/place-search">
                    <input type="hidden" name="_csrf" value="<c:out value='${csrf}'/>"><input type="hidden" name="sourceKey" value="<c:out value='${sourceKey}'/>">
                    <input type="hidden" name="placeIds" id="rt-editor-ids" value="<c:out value='${customIds}'/>">
                    <div class="rt-editor-top">
                        <p>가고 싶은 곳을 추가해주세요. 출발지와 이동 거리를 고려해 방문 순서를 정해드려요.</p>
                        <button type="button" class="text-button" data-open-origin>출발지 ${empty origin ? '설정' : '변경'} ↗</button>
                    </div>
                    <div class="rt-editor-workspace">
                        <section class="rt-editor-candidates">
                            <h3>더 넣고 싶은 여행지</h3>
                            <div class="rt-editor-search">
                                <label for="rt-editor-query">여행지 검색</label>
                                <div>
                                    <input type="search" id="rt-editor-query" maxlength="80" placeholder="장소명, 지역 또는 주소"><button type="button" id="rt-editor-search">검색</button><button type="button" id="rt-editor-search-clear" aria-label="검색 해제">초기화</button>
                                </div>
                                <small id="rt-editor-search-status" role="status">DB에 등록된 여행지를 검색해서 추가할 수 있어요.</small>
                            </div>
                            <div class="rt-editor-pool-scroll" id="rt-editor-pool-scroll">
                                <div id="rt-editor-pool"></div>
                                <p id="rt-editor-pool-empty" hidden>추천 후보를 모두 넣었어요. 장소를 빼면 여기에서 다시 추가할 수 있어요.</p>
                            </div>
                        </section>
                        <section class="rt-editor-sidebar">
                            <h3>가고 싶은 곳 <small>여기로 끌어 넣기</small></h3>
                            <div id="rt-editor-order" aria-label="가고 싶은 여행지 선택"></div>
                            <p id="rt-editor-status" role="status"></p>
                        </section>
                        <section class="rt-editor-visual">
                            <h3>선택한 장소 지도</h3>
                            <div id="rt-editor-map" aria-label="가고 싶은 장소 위치 지도"></div>
                            <p class="rt-editor-map-note">선택한 위치만 표시해요. 방문 순서와 동선은 계산 후 확인할 수 있어요.</p>
                        </section>
                    </div>
                    <footer class="rt-editor-dialog-foot">
                        <span>기간·이동시간에 따라 일부 장소는 일정에서 제외될 수 있어요.</span><button class="text-button" type="submit" name="action" value="resetEdit" formnovalidate>추천 장소로 복원</button><button class="button primary" type="submit" name="action" value="edit">선택한 곳으로 동선 계산 →</button>
                    </footer>
                </form>
            </dialog>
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
                            <c:remove var="prev"/><c:remove var="prevLodging"/>
                            <c:forEach items="${route.days}" var="day">
                                <c:if test="${not empty day.stops}">
                                    <c:set var="first" value="${day.stops[0]}"/>
                                    <c:if test="${not empty prev}"><c:choose>
                                        <c:when test="${not empty prevLodging}"><line class="rt-overnight" x1="${prev.x}" y1="${prev.y}" x2="${prevLodging.x}" y2="${prevLodging.y}"/><line class="rt-overnight" x1="${prevLodging.x}" y1="${prevLodging.y}" x2="${first.x}" y2="${first.y}"/></c:when>
                                        <c:otherwise><line class="rt-overnight" x1="${prev.x}" y1="${prev.y}" x2="${first.x}" y2="${first.y}"/></c:otherwise>
                                    </c:choose></c:if>
                                    <polyline class="rt-line" points="${day.points}" style="stroke:${day.color}"/>
                                    <c:set var="prev" value="${day.stops[fn:length(day.stops) - 1]}"/>
                                    <c:set var="prevLodging" value="${day.lodging}"/>
                                </c:if>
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
                        <g class="rt-lodging-pins"><c:forEach items="${route.days}" var="day"><c:if test="${not empty day.lodging}">
                            <g transform="translate(${day.lodging.x} ${day.lodging.y})"><rect x="${unit * -10}" y="${unit * -10}" width="${unit * 20}" height="${unit * 20}" rx="${unit * 5}"/><text y="${unit * 4.5}" font-size="${unit * 12}">🛏</text><title><c:out value="${day.number}일차 숙소 · ${day.lodging.name}"/></title></g>
                        </c:if></c:forEach></g>
                    </svg>
                    <ul class="rt-legend">
                        <c:forEach items="${route.days}" var="day"><li><i style="background:${day.color}"></i>${day.number}일차</li></c:forEach>
                        <li class="rt-legend-live"><i class="rt-legend-foot"></i>도보 경로</li>
                        <c:if test="${fn:length(route.days) > 1}">
                            <li><i class="rt-legend-night"></i>다음 날 아침 이동</li>
                            <li><i class="rt-legend-lodging"></i>숙소</li>
                        </c:if>
                    </ul>
                    <p class="rt-map-note">
                        <%-- 길찾기를 쉬는 중이면 route-map.js가 30초마다 다시 받아 지도와 이 문구를 바꾼다. --%>
                        <span id="rt-route-status" role="status"${routingPaused and roadCount == 0 ? ' data-routing-retry="1"' : ''}><c:choose>
                            <c:when test="${routingPaused and roadCount == 0}">길찾기 서버 응답이 지연되고 있어요. 확인되지 않은 경로는 표시하지 않아요. 경로를 받으면 자동으로 표시해요.</c:when>
                            <c:otherwise>도로 ${roadCount}구간 · 보행 ${footCount}구간. 조회된 경로만 지도에 표시해요.</c:otherwise>
                        </c:choose></span>
                        지도 © OpenStreetMap 기여자, 길찾기 OSRM(FOSSGIS).
                    </p>
                </section>

                <div class="rt-days">
                    <c:forEach items="${route.days}" var="day">
                        <section class="rt-day" style="--day:${day.color}" aria-labelledby="rt-day-${day.number}">
                            <header>
                                <h2 id="rt-day-${day.number}">
                                    ${day.number}일차
                                    <small class="rt-stop-count"><c:choose><c:when test="${day.travelOnly}">이동일</c:when><c:otherwise>${fn:length(day.stops)}곳</c:otherwise></c:choose></small>
                                </h2>
                                <span>${day.start} – ${day.end} · 이동 ${day.moveText} · ${day.kmText}</span>
                                <c:if test="${not empty day.dayUrl}"><a class="rt-kakao" href="<c:out value='${day.dayUrl}'/>" target="_blank" rel="noopener noreferrer">카카오맵에서 이 날 경로 보기 ↗</a></c:if>
                            </header>
                            <c:if test="${day.travelOnly}"><p class="rt-travel-day"><c:out value="${day.travelDescription}"/></p></c:if>
                            <ol>
                                <c:forEach items="${day.stops}" var="s" varStatus="st">
                                    <c:if test="${s.hasLeg}">
                                        <li class="rt-leg">
                                            <span>${s.overnightLeg ? (empty day.morningFrom ? '전날 마지막 장소 → ' : '숙소에서 출발 · ') : ''}${fn:startsWith(s.legSource, '도보') ? '도보' : route.travelMode == 'car' ? '자동차' : '대중교통'} ${s.legText} · ${s.legKmText} <em class="rt-source${fn:endsWith(s.legSource, '실측') ? ' real' : ''}">${s.legSource}</em></span>
                                            <c:set var="legUrl" value="${st.first ? day.overnightUrl : day.legUrls[st.index - 1]}"/>
                                            <c:if test="${not empty legUrl}"><a href="<c:out value='${legUrl}'/>" target="_blank" rel="noopener noreferrer">길찾기 ↗</a></c:if>
                                        </li>
                                    </c:if>
                                    <li class="rt-stop" data-order="${s.order}">
                                        <button type="button" class="rt-no" data-focus="${s.order}" aria-label="${s.order}번 지도에서 보기">${s.order}</button>
                                        <div>
                                            <time>${s.arrive} – ${s.leave}</time>
                                            <button type="button" class="rt-place-open" data-place-id="${s.placeId}" aria-haspopup="dialog"><strong><c:out value="${s.name}"/></strong></button>
                                            <details class="rt-stop-extra">
                                                <summary>장소 정보 · 출발지 변경</summary>
                                                <small><c:out value="${s.regionName}"/><c:if test="${not empty s.address}"> · <c:out value="${s.address}"/></c:if></small>
                                                <span class="rt-tags"><c:forEach items="${s.themes}" var="t"><i>#<c:out value="${t}"/></i></c:forEach></span>
                                                <c:if test="${s.placeId != route.startPlaceId}">
                                                    <a class="rt-restart" href="<c:url value='/route'><c:param name='start' value='${s.placeId}'/><c:if test='${not empty savedId}'><c:param name='saved' value='${savedId}'/></c:if><c:if test='${not empty archiveToken}'><c:param name='archive' value='${archiveToken}'/></c:if></c:url>">여기서 출발하도록 다시 짜기 ↻</a>
                                                </c:if>
                                            </details>
                                        </div>
                                    </li>
                                </c:forEach>
                            </ol>
                            <%-- 이 날 밤 숙소: 다음 날이 있는 날만. 고르면 마지막 방문지 → 숙소 이동이 붙고, 다음 날은 숙소에서 출발한다. --%>
                            <c:if test="${not day.travelOnly and not empty day.stops and day.number < fn:length(route.days)}">
                                <c:set var="lastStop" value="${day.stops[fn:length(day.stops) - 1]}"/>
                                <c:choose>
                                    <c:when test="${not empty day.lodging}">
                                        <ol class="rt-lodging-list">
                                            <li class="rt-leg">
                                                <span>${fn:startsWith(day.lodging.legSource, '도보') ? '도보' : route.travelMode == 'car' ? '자동차' : '대중교통'} ${day.lodging.legText} · ${day.lodging.legKmText} <em class="rt-source${fn:endsWith(day.lodging.legSource, '실측') ? ' real' : ''}">${day.lodging.legSource}</em></span>
                                                <a href="<c:out value='${day.lodging.url}'/>" target="_blank" rel="noopener noreferrer">길찾기 ↗</a>
                                            </li>
                                            <li class="rt-lodging">
                                                <span class="rt-lodging-icon" aria-hidden="true">🛏</span>
                                                <div>
                                                    <time>${day.lodging.arrive} 도착 · ${day.number}일차 밤</time>
                                                    <strong><c:out value="${day.lodging.name}"/></strong>
                                                    <small><c:out value="${day.lodging.address}"/><c:if test="${not empty day.lodging.tel}"> · <c:out value="${day.lodging.tel}"/></c:if></small>
                                                    <div class="rt-lodging-actions">
                                                        <a href="<c:out value='${day.lodging.searchUrl}'/>" target="_blank" rel="noopener noreferrer">카카오맵에서 보기 ↗</a>
                                                        <button type="button" class="text-button" data-lodging-night="${day.number}" data-lat="${lastStop.latitude}" data-lng="${lastStop.longitude}" data-near="<c:out value='${lastStop.name}'/>">숙소 바꾸기</button>
                                                        <form method="post" action="${ctx}/route">
                                                            <input type="hidden" name="_csrf" value="<c:out value='${csrf}'/>"><input type="hidden" name="sourceKey" value="<c:out value='${sourceKey}'/>"><input type="hidden" name="night" value="${day.number}"><button class="text-button" name="action" value="clearLodging">숙소 빼기</button>
                                                        </form>
                                                    </div>
                                                </div>
                                            </li>
                                        </ol>
                                    </c:when>
                                    <c:otherwise>
                                        <button type="button" class="rt-lodging-add" data-lodging-night="${day.number}" data-lat="${lastStop.latitude}" data-lng="${lastStop.longitude}" data-near="<c:out value='${lastStop.name}'/>">
                                            <span aria-hidden="true">🛏</span>
                                            ${day.number}일차 밤 숙소 정하기
                                            <small><c:out value="${lastStop.name}"/> 근처 숙소를 찾거나, 예약한 숙소를 넣어요</small>
                                        </button>
                                    </c:otherwise>
                                </c:choose>
                            </c:if>
                        </section>
                    </c:forEach>

                    <c:if test="${not empty route.unused}">
                        <section class="rt-more" aria-labelledby="rt-more-title">
                            <h2 id="rt-more-title">루트에 넣지 않은 추천지 <small>${route.candidateCount}곳 중 ${route.stopCount}곳으로 짰어요</small></h2>
                            <ul>
                                <c:forEach items="${route.unused}" var="p">
                                    <li>
                                        <span><c:out value="${p.name}"/> <small><c:out value="${p.regionName}"/></small></span>
                                        <a href="<c:url value='/route'><c:param name='start' value='${p.placeId}'/><c:if test='${not empty savedId}'><c:param name='saved' value='${savedId}'/></c:if><c:if test='${not empty archiveToken}'><c:param name='archive' value='${archiveToken}'/></c:if></c:url>">여기서 시작 ↻</a>
                                    </li>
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
<c:if test="${not empty route}">
    <%-- 숙소 고르기 (route-lodging.js). 목록은 /api/lodgings에서 받고, 고르면 숙소 번호만 POST /route로 보낸다. --%>
    <dialog id="rt-lodging-dialog" class="rt-lodging-dialog" aria-labelledby="rt-lodging-title">
        <button type="button" class="dialog-close" data-lodging-close aria-label="숙소 고르기 닫기">×</button>
        <span class="eyebrow">WHERE TO STAY</span>
        <h2 id="rt-lodging-title">숙소 정하기</h2>
        <p class="rt-lodging-sub" id="rt-lodging-sub"></p>
        <div class="rt-lodging-tabs" role="tablist">
            <button type="button" role="tab" data-lodging-tab="near" aria-selected="true">근처 숙소</button>
            <button type="button" role="tab" data-lodging-tab="search" aria-selected="false">예약한 숙소 찾기</button>
        </div>
        <form class="rt-lodging-search" id="rt-lodging-search" hidden>
            <input type="search" id="rt-lodging-query" maxlength="40" placeholder="숙소 이름 (예: 강릉 씨마크호텔)" autocomplete="off"><button class="button secondary">찾기</button>
        </form>
        <p class="rt-lodging-status" id="rt-lodging-status" role="status"></p>
        <ul class="rt-lodging-results" id="rt-lodging-results"></ul>
        <form id="rt-lodging-choose" method="post" action="${ctx}/route" hidden>
            <input type="hidden" name="_csrf" value="<c:out value='${csrf}'/>"><input type="hidden" name="sourceKey" value="<c:out value='${sourceKey}'/>">
            <input type="hidden" name="action" value="lodging"><input type="hidden" name="night" id="rt-lodging-night"><input type="hidden" name="contentId" id="rt-lodging-content">
        </form>
        <p class="micro">숙소 정보 · 한국관광공사. 가격과 빈방은 숙소나 예약 사이트에서 확인해주세요. 고른 숙소는 이번 일정에만 쓰고 저장하지 않아요.</p>
    </dialog>
</c:if>
<dialog id="rt-place-dialog" class="rt-place-dialog" aria-labelledby="rt-detail-title">
    <button type="button" id="rt-detail-close" class="rt-detail-close" aria-label="상세정보 닫기" autofocus>×</button>
    <div id="rt-detail-content"></div>
</dialog>
<footer class="site-footer">
    <span><b>감감</b> gogo</span><span>지도 · 통계청 SGIS 경계(공공누리 제1유형), vuski/admdongkor(CC BY 4.0)</span>
    <%@ include file="partials/secret-footer.jspf" %>
</footer>
</body>
</html>
