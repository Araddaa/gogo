<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <title>함께 짜는 여행 · 감감</title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/app.css">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/shared-trip.css?v=1">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/shared-trip-layout.css?v=20">
    <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css">
    <script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js" defer></script>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/shared-lodgings.css?v=1">
    <script src="${pageContext.request.contextPath}/assets/js/shared-trip.js?v=31" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/shared-rooms.js?v=6" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
    <%@ include file="partials/technical-ppt.jspf" %>
</head>
<body data-context="${pageContext.request.contextPath}">
<main class="shared-page">
    <header class="shared-head">
        <div class="shared-heading">
            <a href="${pageContext.request.contextPath}/#archive" class="shared-back" aria-label="나의 보관함으로 돌아가기">←</a>
            <div><span class="eyebrow">PLAN A TRIP TOGETHER</span><h1 id="shared-title">함께 짜는 여행</h1><p>친구와 함께 여행을 계획하세요.</p></div>
        </div>
        <div class="shared-head-actions">
            <div id="shared-online" aria-label="접속 중인 참여자"></div>
            <span id="shared-connection">준비 중</span><button id="shared-create" class="button primary" hidden>공유 여행방 만들기 →</button><button id="shared-close-room" class="shared-finish-room" type="button" hidden>여행 확정 · 종료</button><button id="shared-leave-room" type="button" hidden>방 나가기</button>
            <details class="shared-share-menu" id="shared-share-menu" hidden>
                <summary>공유 · 설정</summary>
                <div class="shared-share-popover">
                    <div class="shared-links">
                        <button id="shared-view-link">열람 링크 복사</button><button id="shared-edit-link" hidden>편집 초대 링크 복사</button><button id="shared-rotate" hidden>편집 링크 재발급</button>
                    </div>
                    <details class="shared-management">
                        <summary>여행 설정 · 참여자 권한</summary>
                        <form id="shared-settings">
                            <label>여행 이름<input id="shared-name" maxlength="80" required></label><label>여행 기간<span id="shared-days-label"></span><small>일정 패널에서 추가·줄이기</small></label><button type="submit">설정 저장</button>
                        </form>
                        <div id="shared-members"></div>
                        <small>링크 재발급은 기존 초대 링크만 만료시켜요. 이미 참여한 사람의 권한은 여기서 변경하세요.</small>
                    </details>
                </div>
            </details>
        </div>
    </header>
    <p id="shared-status" role="status" aria-live="polite"></p>
    <a id="shared-login" class="button secondary" href="${pageContext.request.contextPath}/#start" hidden>로그인하러 가기 →</a>
    <section id="shared-room-hub" class="shared-room-hub" aria-label="나의 함께여행 목록" hidden>
        <section class="shared-hub-section">
            <div class="shared-hub-heading">
                <div><span class="eyebrow">PLAN TOGETHER</span><h2>진행 중인 여행</h2></div>
                <span id="shared-hub-active-count"></span>
            </div>
            <div id="shared-hub-active" class="shared-hub-grid"></div>
        </section>
        <section class="shared-hub-section shared-hub-finished">
            <div class="shared-hub-heading">
                <div><span class="eyebrow">OUR FINISHED JOURNEYS</span><h2>완성된 여행</h2><p>함께 정한 여행을 모아뒀어요. 최종 일정과 지도를 다시 펼쳐보세요.</p></div>
                <span id="shared-hub-finished-count"></span>
            </div>
            <p id="shared-hub-notice" role="status" aria-live="polite"></p>
            <div id="shared-hub-finished" class="shared-hub-grid"></div>
            <nav id="shared-hub-pages" aria-label="완성된 여행 페이지"></nav>
        </section>
    </section>
    <div id="shared-content" hidden>
        <section class="shared-toolbar">
            <button id="shared-panel-toggle" aria-expanded="true" aria-controls="shared-dock">패널 접기</button><button id="shared-panel-reset" title="두 패널의 위치와 크기를 기본값으로 초기화">↺ 패널 제자리</button><button id="shared-fit">전체 일정 보기 ⤢</button><button id="shared-polls-show">여행지 투표</button>
        </section>
        <div class="shared-draw-tools">
            <button id="shared-draw-toggle" aria-pressed="false">✎ 그리기</button><input id="shared-draw-color" type="color" value="#3866ff" aria-label="그림 색상"><button id="shared-draw-erase" aria-pressed="false">지우개</button><button id="shared-draw-undo">되돌리기</button><button id="shared-draw-clear">내 그림 지우기</button><small id="shared-draw-help">지도 위에 표시를 남겨보세요.</small>
        </div>
        <div id="shared-workspace" class="shared-workspace" data-cursor-anchor="workspace">
            <section class="shared-map-panel" aria-label="함께 보는 지도"><div id="shared-map" data-cursor-anchor="map"></div></section>
            <aside id="shared-dock" class="shared-dock" aria-label="여행 편집 패널">
                <details class="shared-panel shared-search-panel" id="shared-search-panel" open>
                    <summary>
                        <span id="shared-search-grip" class="shared-panel-grip" tabindex="0" role="button" aria-label="여행지 찾기 패널 이동">⠿ 여행지 찾기</span>
                    </summary>
                    <div class="shared-panel-body">
                        <form id="shared-search-form">
                            <input id="shared-query" type="search" maxlength="80" placeholder="장소명 또는 지역 · 2자 이상" aria-label="여행지 검색"><button>검색</button>
                        </form>
                        <p id="shared-search-status" role="status"></p>
                        <div id="shared-search-results"></div>
                    </div>
                    <button id="shared-search-resize" class="shared-panel-resize" aria-label="여행지 찾기 크기 조절" type="button">◢</button>
                </details>
                <details class="shared-panel shared-plan" id="shared-plan-panel" open>
                    <summary>
                        <span id="shared-plan-grip" class="shared-panel-grip" tabindex="0" role="button" aria-label="여행 일정 패널 이동">⠿ 여행 일정</span>
                        <small id="shared-duration"></small><small id="shared-role"></small>
                    </summary>
                    <nav id="shared-day-tabs" class="shared-day-tabs" aria-label="날짜별 일정 바로가기"></nav>
                    <div id="shared-plan-body" class="shared-panel-body">
                        <div class="shared-duration-setting">
                            <span>여행 기간</span><strong id="shared-period-label" aria-live="polite"></strong>
                            <div class="shared-period-actions">
                                <button id="shared-add-night" type="button">+ 1박 추가</button><button id="shared-add-day" type="button">+ 1일 추가</button><button id="shared-remove-night" type="button" class="shared-period-minus">− 1박</button><button id="shared-remove-day" type="button" class="shared-period-minus">− 1일</button>
                            </div>
                            <small>1일은 날짜만, 1박은 숙박을 추가해요. 필요하면 다음 날도 늘어나요.</small>
                        </div>
                        <p class="shared-help">원하는 장소를 담고 자동 짜기를 누르면 날짜와 방문 순서를 함께 정해요. 이후 직접 조정할 수도 있어요.</p>
                        <div class="shared-period-actions"><button id="shared-optimize" type="button">↝ 선택한 곳으로 자동 짜기</button><button id="shared-auto-fill" type="button">+ 빈 일정 자동 채우기</button></div>
                        <small>자동 채우기는 숙소를 포함한 동선 10km 이내의 여행지로 여유 시간을 보충해요. 담아둔 장소와 숙소는 유지해요.</small>
                        <small>모든 장소를 포함해 거리와 하루 예상 부담을 고려해 배분해요. 방문 90분·이동시간 추정 기준이며 실제 교통·영업시간은 반영하지 않아요.</small>
                        <div id="shared-board"></div>
                    </div>
                    <button id="shared-plan-resize" class="shared-panel-resize" aria-label="여행 일정 크기 조절" type="button">◢</button>
                </details>
            </aside>
            <aside class="shared-people" aria-label="현재 접속자">
                <h2>함께 보는 사람 <span id="shared-people-count">0</span></h2>
                <div id="shared-people-list"><small>실시간 연결을 기다리고 있어요.</small></div>
            </aside>
            <div class="shared-map-legend">
                <div id="shared-day-legend" aria-label="날짜별 지도 색상"></div>
                <div class="shared-path-modes" aria-label="지도 경로 표시">
                    <button id="shared-path-road" type="button" aria-pressed="true">도로</button><button id="shared-path-foot" type="button" aria-pressed="false">보행</button><button id="shared-path-both" type="button" aria-pressed="false">둘 다</button><button id="shared-path-retry" type="button">경로 새로고침</button>
                </div>
                <p id="shared-path-status" role="status">도로 실선 · 보행 촘촘한 점선 · 경로 미조회 긴 점선. 대중교통 노선은 아니에요.</p>
            </div>
        </div>
        <section id="shared-poll-center" class="shared-poll-center" aria-label="여행지 찬반 투표" hidden></section>
    </div>
    <div id="shared-cursors" aria-hidden="true"></div>
    <section id="shared-place-menu" class="shared-place-menu" role="dialog" aria-label="여행지 일정 변경" hidden></section>
</main>
</body>
</html>
