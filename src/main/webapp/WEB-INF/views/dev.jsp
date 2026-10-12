<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="robots" content="noindex, nofollow">
    <title>개발자 화면 · 감감 gogo</title>
    <link rel="icon" type="image/svg+xml" href="${ctx}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${ctx}/assets/css/app.css?v=20261006-nav">
    <link rel="stylesheet" href="${ctx}/assets/css/dev.css?v=1">
    <script src="${ctx}/assets/js/dev.js?v=1" defer></script>
</head>
<body class="dev-page">
<header class="dev-top">
    <a class="dev-brand" href="${ctx}/"><span class="brand-symbol">ㄱㄱ</span><strong>감감</strong><span>개발자 화면</span></a>
    <span class="dev-badge">로컬 전용</span>
    <div class="dev-actions">
        <span class="dev-time">기준 <c:out value="${dev.generatedAt()}"/></span>
        <label class="dev-auto"><input type="checkbox" id="dev-auto"> 15초마다 새로고침</label>
        <a class="button secondary dev-refresh" href="${ctx}/dev">새로고침 ↻</a>
    </div>
</header>
<main class="dev-main">
    <section aria-labelledby="dev-services">
        <h2 id="dev-services">시스템 상태</h2>
        <div class="dev-services">
            <c:forEach items="${dev.services()}" var="s">
                <article class="dev-service is-${s.state() == 'OK' ? 'ok' : s.state() == 'OFF' ? 'off' : 'down'}">
                    <div class="dev-service-head">
                        <span class="dev-dot" aria-hidden="true"></span>
                        <strong><c:out value="${s.name()}"/></strong>
                        <span class="dev-state">${s.state() == 'OK' ? '정상' : s.state() == 'OFF' ? '꺼짐' : '응답 없음'}</span>
                    </div>
                    <p><c:out value="${s.detail()}"/></p>
                    <c:if test="${s.state() != 'OFF'}"><small>${s.millis()} ms</small></c:if>
                </article>
            </c:forEach>
        </div>
    </section>

    <div class="dev-columns">
        <section aria-labelledby="dev-runtime">
            <h2 id="dev-runtime">실행 환경</h2>
            <dl class="dev-list">
                <c:forEach items="${dev.runtime()}" var="i"><div><dt><c:out value="${i.label()}"/></dt><dd><c:out value="${i.value()}"/></dd></div></c:forEach>
            </dl>
        </section>
        <section aria-labelledby="dev-realtime">
            <h2 id="dev-realtime">실시간 현황</h2>
            <dl class="dev-list">
                <c:forEach items="${dev.realtime()}" var="i"><div><dt><c:out value="${i.label()}"/></dt><dd><c:out value="${i.value()}"/></dd></div></c:forEach>
            </dl>
        </section>
    </div>

    <section aria-labelledby="dev-data">
        <h2 id="dev-data">데이터 현황</h2>
        <div class="dev-tiles">
            <c:forEach items="${dev.data()}" var="i"><div class="dev-tile"><span><c:out value="${i.label()}"/></span><strong><c:out value="${i.value()}"/></strong></div></c:forEach>
        </div>
    </section>

    <section aria-labelledby="dev-errors">
        <h2 id="dev-errors">최근 서버 오류 <small>서버 시작 후 ${dev.errorTotal()}건 · 최근 50건까지 보관</small></h2>
        <c:choose>
            <c:when test="${empty dev.errors()}"><p class="dev-empty">서버가 시작된 뒤 500번대 오류가 없어요.</p></c:when>
            <c:otherwise>
                <div class="dev-table-wrap">
                    <table class="dev-table">
                        <thead><tr><th>시각</th><th>상태</th><th>메서드</th><th>경로</th><th>예외</th></tr></thead>
                        <tbody>
                            <c:forEach items="${dev.errors()}" var="e">
                                <tr><td><c:out value="${e.time()}"/></td><td><span class="dev-status">${e.status()}</span></td><td><c:out value="${e.method()}"/></td><td class="dev-mono"><c:out value="${e.path()}"/></td><td class="dev-mono"><c:out value="${empty e.type() ? '—' : e.type()}"/></td></tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </div>
            </c:otherwise>
        </c:choose>
    </section>

    <section aria-labelledby="dev-settings">
        <h2 id="dev-settings">기능 설정 <small>.env와 환경변수 · 비밀값은 설정 여부만 표시</small></h2>
        <div class="dev-table-wrap">
            <table class="dev-table">
                <tbody>
                    <c:forEach items="${dev.settings()}" var="i"><tr><th scope="row" class="dev-mono"><c:out value="${i.label()}"/></th><td class="dev-mono"><c:out value="${i.value()}"/></td></tr></c:forEach>
                </tbody>
            </table>
        </div>
    </section>
    <p class="dev-note">이 화면은 서버 PC에서 직접 접속할 때만 열려요. 프록시를 거친 요청은 막히고, <code>GOGO_DEV_DASHBOARD=false</code>로 끌 수 있어요.</p>
</main>
</body>
</html>
