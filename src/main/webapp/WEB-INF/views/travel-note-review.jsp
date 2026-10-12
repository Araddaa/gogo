<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="후기와 여행 팁"/>
<%@ include file="partials/travel-note-top.jspf" %>
<section class="tn-heading">
    <span class="sticker">한 번의 후기에, 다음 여행자를 위한 팁까지</span>
    <h1>후기와 여행 팁</h1>
    <p>별점·후기·사진을 남기고, 알려주고 싶은 팁은 선택해서 덧붙여주세요.</p>
</section>
<section id="tn-review-picker" class="tn-card" data-place-id="<c:out value='${values.placeId}'/>" data-compose="${compose}">
    <label for="tn-review-query">어느 여행지의 경험인가요?</label>
    <div class="tn-place-search">
        <input id="tn-review-query" type="search" maxlength="80" value="<c:out value='${values.placeLabel}'/>" placeholder="여행지명이나 지역을 2자 이상 입력"><button id="tn-review-search" type="button" class="button secondary">검색</button>
    </div>
    <p id="tn-review-status" class="tn-hint" role="status"></p>
    <div id="tn-review-results" class="tn-place-results"></div>
</section>
<section class="tn-card" id="tn-review-selected" hidden>
    <h2 id="tn-review-place-name"></h2>
    <div id="tn-review-host"></div>
</section>
<script src="${ctx}/assets/js/travel-tip-compose.js?v=1" defer></script>
<%@ include file="partials/travel-note-bottom.jspf" %>
