<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ include file="_top.jspf" %>
<c:set var="o" value="${overview}"/>

<div class="adm-kpis">
    <a class="adm-kpi" href="${ctx}/admin/traffic">
        <span class="adm-kpi-label">오늘 방문자</span>
        <strong class="adm-kpi-value"><fmt:formatNumber value="${trafficToday.visitors}"/></strong>
        <span class="adm-kpi-sub">페이지뷰 ${trafficToday.pageViews < 0 ? '—' : trafficToday.pageViews} · 분당 요청 ${trafficToday.perMinute}</span>
    </a>
    <a class="adm-kpi" href="${ctx}/admin/users?filter=active">
        <span class="adm-kpi-label">활성 회원</span>
        <strong class="adm-kpi-value"><c:choose><c:when test="${empty o}">—</c:when><c:otherwise><fmt:formatNumber value="${o.activeUsers()}"/></c:otherwise></c:choose></strong>
        <span class="adm-kpi-sub"><c:if test="${not empty o}">오늘 가입 <b>+${o.newToday()}</b> · 7일 +${o.newWeek()}</c:if></span>
    </a>
    <div class="adm-kpi">
        <span class="adm-kpi-label">지금 접속</span>
        <strong class="adm-kpi-value">${sessions[1]}<small>명 로그인</small></strong>
        <span class="adm-kpi-sub">열린 세션 ${sessions[0]}개 (손님 포함)</span>
    </div>
    <a class="adm-kpi ${navReports > 0 ? 'is-attention' : ''}" href="${ctx}/admin/reports">
        <span class="adm-kpi-label">처리 대기 신고</span>
        <strong class="adm-kpi-value">${navReports < 0 ? '—' : navReports}</strong>
        <span class="adm-kpi-sub">${navReports > 0 ? '확인이 필요해요 →' : '모두 처리됐어요'}</span>
    </a>
    <a class="adm-kpi ${navErrors > 0 ? 'is-attention' : ''}" href="${ctx}/admin/system#errors">
        <span class="adm-kpi-label">서버 오류</span>
        <strong class="adm-kpi-value">${navErrors}</strong>
        <span class="adm-kpi-sub">서버 시작 후 500번대 응답</span>
    </a>
</div>

<div class="adm-grid adm-grid-main">
    <section class="adm-card" aria-labelledby="signup-title">
        <header class="adm-card-head">
            <div>
                <h2 id="signup-title">신규 가입</h2>
                <p>최근 14일 · 총 ${signupChart.total()}명</p>
            </div>
            <button type="button" class="adm-btn is-ghost is-sm" data-table-toggle="signup-table" aria-expanded="false">표로 보기</button>
        </header>
        <c:choose>
            <c:when test="${empty signups}"><p class="adm-empty">가입 추이를 불러오지 못했어요.</p></c:when>
            <c:otherwise>
                <c:set var="chart" value="${signupChart}"/><c:set var="chartLabel" value="최근 14일 날짜별 신규 가입 수"/>
                <%@ include file="_chart.jspf" %>
                <table class="adm-table adm-table-compact" id="signup-table" hidden>
                    <caption class="adm-sr">최근 14일 날짜별 신규 가입 수</caption>
                    <thead><tr><th scope="col">날짜</th><th scope="col" class="adm-num">신규 가입</th></tr></thead>
                    <tbody><c:forEach items="${signups}" var="d"><tr><td>${d.date()}${d.today() ? ' (오늘)' : ''}</td><td class="adm-num">${d.count()}</td></tr></c:forEach></tbody>
                </table>
            </c:otherwise>
        </c:choose>
    </section>

    <section class="adm-card" aria-labelledby="service-title">
        <header class="adm-card-head">
            <div><h2 id="service-title">서비스 상태</h2><p>요청할 때마다 직접 확인해요</p></div>
            <a class="adm-card-link" href="${ctx}/admin/system">자세히 →</a>
        </header>
        <ul class="adm-status-list">
            <c:forEach items="${services}" var="s">
                <li>
                    <span class="adm-dot is-${s.state() == 'OK' ? 'ok' : s.state() == 'OFF' ? 'off' : 'down'}" aria-hidden="true"></span>
                    <div><strong><c:out value="${s.name()}"/></strong><small><c:out value="${s.detail()}"/></small></div>
                    <span class="adm-state is-${s.state() == 'OK' ? 'ok' : s.state() == 'OFF' ? 'off' : 'down'}">${s.state() == 'OK' ? '정상' : s.state() == 'OFF' ? '꺼짐' : '응답 없음'}<c:if test="${s.state() != 'OFF'}"><small>${s.millis()}ms</small></c:if></span>
                </li>
            </c:forEach>
        </ul>
    </section>
</div>

<div class="adm-grid adm-grid-3">
    <section class="adm-card" aria-labelledby="recent-title">
        <header class="adm-card-head">
            <div><h2 id="recent-title">최근 가입 회원</h2></div>
            <a class="adm-card-link" href="${ctx}/admin/users">전체 →</a>
        </header>
        <c:choose>
            <c:when test="${empty recentUsers}"><p class="adm-empty">아직 가입한 회원이 없어요.</p></c:when>
            <c:otherwise>
                <ul class="adm-people">
                    <c:forEach items="${recentUsers}" var="u">
                        <li>
                            <span class="adm-avatar is-sm ${u.admin() ? 'is-admin' : ''}" aria-hidden="true"><c:out value="${fn:substring(u.nickname(), 0, 1)}"/></span>
                            <div><strong><c:out value="${u.nickname()}"/></strong><small>@<c:out value="${u.loginId()}"/></small></div>
                            <time><c:out value="${u.createdAt()}"/></time>
                        </li>
                    </c:forEach>
                </ul>
            </c:otherwise>
        </c:choose>
    </section>

    <section class="adm-card" aria-labelledby="content-title">
        <header class="adm-card-head"><div><h2 id="content-title">콘텐츠 현황</h2></div></header>
        <dl class="adm-stats">
            <div><dt>장소 후기</dt><dd>${empty o or o.reviews() < 0 ? '—' : o.reviews()}</dd></div>
            <div><dt>여행 팁 게시글</dt><dd>${empty o or o.notes() < 0 ? '—' : o.notes()}</dd></div>
            <div><dt>보관한 추천</dt><dd>${empty o or o.saved() < 0 ? '—' : o.saved()}</dd></div>
            <div><dt>활성 장소</dt><dd><c:choose><c:when test="${empty o or o.places() < 0}">—</c:when><c:otherwise><fmt:formatNumber value="${o.places()}"/></c:otherwise></c:choose></dd></div>
        </dl>
    </section>

    <section class="adm-card" aria-labelledby="feature-title">
        <header class="adm-card-head">
            <div><h2 id="feature-title">기능 설정</h2></div>
            <a class="adm-card-link" href="${ctx}/admin/features">변경 →</a>
        </header>
        <ul class="adm-flags">
            <c:forEach items="${switches}" var="row">
                <li><span><c:out value="${row.sw().label()}"/></span><span class="adm-state is-${row.on() ? 'ok' : 'off'}">${row.on() ? '켜짐' : '꺼짐'}</span></li>
            </c:forEach>
        </ul>
    </section>
</div>

<section class="adm-card" aria-labelledby="activity-title">
    <header class="adm-card-head">
        <div><h2 id="activity-title">최근 관리 활동</h2></div>
        <a class="adm-card-link" href="${ctx}/admin/logs">감사 로그 →</a>
    </header>
    <c:choose>
        <c:when test="${empty log}"><p class="adm-empty">아직 관리 활동이 없어요.</p></c:when>
        <c:otherwise>
            <div class="adm-table-wrap">
                <table class="adm-table">
                    <thead><tr><th scope="col">시각</th><th scope="col">관리자</th><th scope="col">작업</th><th scope="col">내용</th></tr></thead>
                    <tbody>
                        <c:forEach items="${log}" var="l">
                            <tr><td class="adm-mono adm-nowrap"><c:out value="${l.time()}"/></td><td class="adm-nowrap"><c:out value="${l.admin()}"/></td><td><span class="adm-badge">${l.action()}</span></td><td><c:out value="${l.detail()}"/></td></tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>
<%@ include file="_bottom.jspf" %>
