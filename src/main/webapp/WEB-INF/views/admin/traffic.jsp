<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ include file="_top.jspf" %>

<c:if test="${trafficDbError}">
    <div class="adm-alert is-error" role="alert"><strong>저장된 트래픽 기록을 읽지 못했어요.</strong><span>실시간 수치와 많이 본 화면은 서버 메모리 기준으로 계속 보여줘요. 숫자는 DB가 돌아오면 다음 저장 때 합쳐져요.</span></div>
</c:if>

<div class="adm-kpis">
    <div class="adm-kpi">
        <span class="adm-kpi-label">오늘 방문자</span>
        <strong class="adm-kpi-value"><fmt:formatNumber value="${t.visitors}"/></strong>
        <span class="adm-kpi-sub">봇 제외 · 하루 기준 고유 방문</span>
    </div>
    <div class="adm-kpi">
        <span class="adm-kpi-label">오늘 페이지뷰</span>
        <strong class="adm-kpi-value"><fmt:formatNumber value="${t.pageViews}"/></strong>
        <span class="adm-kpi-sub">전체 요청 <fmt:formatNumber value="${t.requests}"/></span>
    </div>
    <div class="adm-kpi">
        <span class="adm-kpi-label">분당 요청</span>
        <strong class="adm-kpi-value">${t.perMinute}</strong>
        <span class="adm-kpi-sub">최근 5분 평균</span>
    </div>
    <div class="adm-kpi ${t.avgMs >= 1000 ? 'is-attention' : ''}">
        <span class="adm-kpi-label">평균 응답</span>
        <strong class="adm-kpi-value">${t.avgMs}<small>ms</small></strong>
        <span class="adm-kpi-sub">최근 1시간 · p95 ${t.p95}</span>
    </div>
    <div class="adm-kpi ${t.hourErrors5xx > 0 ? 'is-attention' : ''}">
        <span class="adm-kpi-label">서버 오류율</span>
        <strong class="adm-kpi-value">${t.errorRate}</strong>
        <span class="adm-kpi-sub">최근 1시간 · 오늘 5xx ${t.errors5xx}건</span>
    </div>
</div>

<div class="adm-grid adm-grid-main">
    <section class="adm-card" aria-labelledby="hour-title">
        <header class="adm-card-head">
            <div><h2 id="hour-title">시간대별 페이지뷰</h2><p>최근 24시간 · 합계 <fmt:formatNumber value="${hourChart.total()}"/></p></div>
            <button type="button" class="adm-btn is-ghost is-sm" data-table-toggle="hour-table" aria-expanded="false">표로 보기</button>
        </header>
        <c:set var="chart" value="${hourChart}"/><c:set var="chartLabel" value="최근 24시간 시간대별 페이지뷰"/>
        <%@ include file="_chart.jspf" %>
        <div class="adm-table-scroll" id="hour-table" hidden>
            <table class="adm-table adm-table-compact">
                <caption class="adm-sr">최근 24시간 시간대별 트래픽</caption>
                <thead><tr><th scope="col">시각</th><th scope="col" class="adm-num">페이지뷰</th><th scope="col" class="adm-num">방문자</th><th scope="col" class="adm-num">요청</th><th scope="col" class="adm-num">오류(5xx)</th></tr></thead>
                <tbody><c:forEach items="${trafficHours}" var="h"><tr><td class="adm-mono">${h.hour().toLocalDate()} ${h.hour().getHour()}시</td><td class="adm-num">${h.pageViews()}</td><td class="adm-num">${h.visitors()}</td><td class="adm-num">${h.requests()}</td><td class="adm-num">${h.errors5xx()}</td></tr></c:forEach></tbody>
            </table>
        </div>
    </section>

    <section class="adm-card" aria-labelledby="mix-title">
        <header class="adm-card-head"><div><h2 id="mix-title">오늘 요청 구성</h2><p>전체 <fmt:formatNumber value="${t.requests}"/>건</p></div></header>
        <c:set var="mixTotal" value="${t.requests > 0 ? t.requests : 1}"/>
        <ul class="adm-meters">
            <li><div><span>페이지뷰</span><b><fmt:formatNumber value="${t.pageViews}"/></b></div><span class="adm-meter"><i style="--w:${t.pageViews * 100 / mixTotal}%"></i></span></li>
            <li><div><span>API 호출</span><b><fmt:formatNumber value="${t.api}"/></b></div><span class="adm-meter"><i style="--w:${t.api * 100 / mixTotal}%"></i></span></li>
            <li><div><span>기타 (폼 전송·이동)</span><b><fmt:formatNumber value="${t.other}"/></b></div><span class="adm-meter"><i style="--w:${t.other * 100 / mixTotal}%"></i></span></li>
            <li><div><span>봇·자동화 도구</span><b><fmt:formatNumber value="${t.bots}"/></b></div><span class="adm-meter"><i style="--w:${t.bots * 100 / mixTotal}%"></i></span></li>
        </ul>
        <p class="adm-mix-errors">오늘 응답 오류 <span>4xx <b>${t.errors4xx}</b></span><span>5xx <b>${t.errors5xx}</b></span></p>
        <p class="adm-note">페이지뷰는 사람이 연 화면(GET, 정상 응답)만 세요. 봇은 방문자·페이지뷰에서 빼고 따로 세요. 4xx는 로그인 필요·없는 주소 같은 요청 쪽 문제예요.</p>
    </section>
</div>

<div class="adm-grid adm-grid-2">
    <section class="adm-card" aria-labelledby="day-title">
        <header class="adm-card-head">
            <div><h2 id="day-title">일별 방문자</h2><p>최근 14일</p></div>
            <button type="button" class="adm-btn is-ghost is-sm" data-table-toggle="day-table" aria-expanded="false">표로 보기</button>
        </header>
        <c:set var="chart" value="${dayChart}"/><c:set var="chartLabel" value="최근 14일 일별 방문자 수"/>
        <%@ include file="_chart.jspf" %>
        <table class="adm-table adm-table-compact" id="day-table" hidden>
            <caption class="adm-sr">최근 14일 일별 방문자와 페이지뷰</caption>
            <thead><tr><th scope="col">날짜</th><th scope="col" class="adm-num">방문자</th><th scope="col" class="adm-num">페이지뷰</th><th scope="col" class="adm-num">요청</th></tr></thead>
            <tbody><c:forEach items="${trafficDays}" var="d"><tr><td class="adm-mono">${d.day()}</td><td class="adm-num">${d.visitors()}</td><td class="adm-num">${d.pageViews()}</td><td class="adm-num">${d.requests()}</td></tr></c:forEach></tbody>
        </table>
    </section>

    <section class="adm-card" aria-labelledby="live-title">
        <header class="adm-card-head">
            <div><h2 id="live-title">실시간 요청</h2><p>최근 60분 · 분당 요청 수 · 최근 1시간 ${t.hourRequests}건</p></div>
            <span class="adm-live"><span class="adm-dot is-ok" aria-hidden="true"></span>실시간</span>
        </header>
        <c:set var="chart" value="${minuteChart}"/><c:set var="chartLabel" value="최근 60분 분당 요청 수"/>
        <%@ include file="_chart.jspf" %>
    </section>
</div>

<section class="adm-card is-flush" aria-labelledby="paths-title">
    <header class="adm-card-head"><div><h2 id="paths-title">많이 본 화면</h2><p>서버 시작(${t.startedAt}) 이후 · 사람의 화면 열기와 API 호출 · 숫자로 된 주소는 :id로 묶음</p></div></header>
    <c:choose>
        <c:when test="${empty topPaths}"><div class="adm-empty is-large"><strong>아직 기록된 요청이 없어요.</strong><span>사용자가 화면을 열면 여기에 쌓여요.</span></div></c:when>
        <c:otherwise>
            <c:set var="pathTop" value="${topPaths[0].requests()}"/>
            <div class="adm-table-wrap">
                <table class="adm-table is-hover">
                    <thead><tr><th scope="col">경로</th><th scope="col" class="adm-col-meter">비중</th><th scope="col" class="adm-num">요청</th><th scope="col" class="adm-num">평균 응답</th><th scope="col" class="adm-num">오류</th></tr></thead>
                    <tbody>
                        <c:forEach items="${topPaths}" var="p">
                            <tr>
                                <td class="adm-mono adm-break"><c:out value="${p.path()}"/></td>
                                <td class="adm-col-meter"><span class="adm-meter"><i style="--w:${p.requests() * 100 / pathTop}%"></i></span></td>
                                <td class="adm-num"><fmt:formatNumber value="${p.requests()}"/></td>
                                <td class="adm-num ${p.averageMs() >= 1000 ? 'adm-warn-text' : ''}">${p.averageMs()}ms</td>
                                <td class="adm-num">${p.errors() > 0 ? p.errors() : '—'}</td>
                            </tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>

<p class="adm-note">IP 주소와 브라우저 정보는 저장하지 않아요. 방문자는 하루마다 새로 만드는 무작위 값과 섞은 값으로만 구분하고, DB에는 시간·날짜별 숫자만 남겨요(5분마다 저장). 관리자 콘솔·개발자 화면·정적 파일은 세지 않아요.</p>
<%@ include file="_bottom.jspf" %>
