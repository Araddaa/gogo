<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ include file="_top.jspf" %>

<div class="adm-services">
    <c:forEach items="${dev.services()}" var="s">
        <c:set var="tone" value="${s.state() == 'OK' ? 'ok' : s.state() == 'OFF' ? 'off' : 'down'}"/>
        <article class="adm-service is-${tone}">
            <div class="adm-service-head">
                <span class="adm-dot is-${tone}" aria-hidden="true"></span>
                <strong><c:out value="${s.name()}"/></strong>
                <span class="adm-state is-${tone}">${s.state() == 'OK' ? '정상' : s.state() == 'OFF' ? '꺼짐' : '응답 없음'}</span>
            </div>
            <p><c:out value="${s.detail()}"/></p>
            <small><c:choose><c:when test="${s.state() == 'OFF'}">기능 설정에서 켤 수 있어요</c:when><c:otherwise>응답 ${s.millis()}ms</c:otherwise></c:choose></small>
        </article>
    </c:forEach>
</div>

<div class="adm-grid adm-grid-2">
    <section class="adm-card" aria-labelledby="runtime-title">
        <header class="adm-card-head"><div><h2 id="runtime-title">실행 환경</h2></div></header>
        <dl class="adm-dl">
            <c:forEach items="${dev.runtime()}" var="i"><div><dt><c:out value="${i.label()}"/></dt><dd><c:out value="${i.value()}"/></dd></div></c:forEach>
        </dl>
    </section>
    <section class="adm-card" aria-labelledby="realtime-title">
        <header class="adm-card-head"><div><h2 id="realtime-title">실시간 접속</h2></div></header>
        <dl class="adm-dl">
            <c:forEach items="${dev.realtime()}" var="i"><div><dt><c:out value="${i.label()}"/></dt><dd><c:out value="${i.value()}"/></dd></div></c:forEach>
        </dl>
    </section>
</div>

<section class="adm-card" aria-labelledby="data-title">
    <header class="adm-card-head"><div><h2 id="data-title">데이터 현황</h2><p>데이터베이스 표별 건수</p></div></header>
    <div class="adm-tiles">
        <c:forEach items="${dev.data()}" var="i"><div class="adm-tile"><span><c:out value="${i.label()}"/></span><strong><c:out value="${i.value()}"/></strong></div></c:forEach>
    </div>
</section>

<section class="adm-card" aria-labelledby="jobs-title" id="jobs">
    <header class="adm-card-head"><div><h2 id="jobs-title">작업</h2><p>서버에서 바로 실행하는 관리 작업</p></div></header>
    <ul class="adm-jobs">
        <li>
            <div>
                <strong>음식점 정보 채우기</strong>
                <p>관광공사 API로 메뉴가 없는 음식점을 오늘 남은 한도(하루 700곳)만큼 채워요. 평소에는 3시간마다 자동으로 돌아요.</p>
                <small class="adm-job-status">
                    <c:choose>
                        <c:when test="${backfill.running()}"><span class="adm-state is-warn">실행 중</span> 끝나면 새로고침해서 결과를 확인하세요.</c:when>
                        <c:when test="${not empty backfill.lastRunAt()}"><span class="adm-state is-off">마지막 실행 <c:out value="${backfill.lastRunAt()}"/></span> <c:out value="${backfill.lastResult()}"/></c:when>
                        <c:otherwise><span class="adm-state is-off">서버 시작 후 실행 기록 없음</span></c:otherwise>
                    </c:choose>
                </small>
            </div>
            <form method="post" action="${ctx}/admin/action" data-confirm-title="음식점 정보 채우기" data-confirm="지금 음식점 정보 채우기를 시작할까요? 관광공사 API 하루 한도를 사용해요." data-confirm-label="시작">
                ${keep}<input type="hidden" name="action" value="RUN_BACKFILL"><input type="hidden" name="anchor" value="jobs">
                <button class="adm-btn" type="submit" ${backfill.running() ? 'disabled' : ''}>지금 실행</button>
            </form>
        </li>
        <li>
            <div>
                <strong>기능 설정 다시 읽기</strong>
                <p>다른 서버나 DB에서 직접 바꾼 기능 설정을 지금 반영해요. <code>.env</code>는 요청마다 새로 읽어요.</p>
            </div>
            <form method="post" action="${ctx}/admin/action">
                ${keep}<input type="hidden" name="action" value="RELOAD_SETTINGS"><input type="hidden" name="anchor" value="jobs">
                <button class="adm-btn is-ghost" type="submit">다시 읽기</button>
            </form>
        </li>
        <li>
            <div>
                <strong>오류 기록 비우기</strong>
                <p>아래 최근 서버 오류 목록과 누적 건수를 0으로 되돌려요. 원인을 고친 뒤 새로 생기는지 볼 때 써요.</p>
            </div>
            <form method="post" action="${ctx}/admin/action" data-confirm-title="오류 기록 비우기" data-confirm="서버 오류 기록 ${dev.errorTotal()}건을 모두 지울까요?" data-confirm-label="비우기" data-danger>
                ${keep}<input type="hidden" name="action" value="CLEAR_ERRORS"><input type="hidden" name="anchor" value="errors">
                <button class="adm-btn is-ghost" type="submit" ${dev.errorTotal() == 0 ? 'disabled' : ''}>비우기</button>
            </form>
        </li>
        <li class="is-info">
            <div>
                <strong>서버 재시작</strong>
                <p>보안상 웹에서는 재시작하지 않아요. 서버 PC의 실행 창에서 <kbd>Enter</kbd>를 누르면 다시 빌드하고 재시작해요.</p>
            </div>
        </li>
    </ul>
</section>

<section class="adm-card is-flush" aria-labelledby="errors-title" id="errors">
    <header class="adm-card-head"><div><h2 id="errors-title">최근 서버 오류</h2><p>서버 시작 후 ${dev.errorTotal()}건 · 최근 50건까지 보관 · 요청 내용과 개인정보는 남기지 않아요</p></div></header>
    <c:choose>
        <c:when test="${empty dev.errors()}"><div class="adm-empty is-large"><strong>500번대 오류가 없어요.</strong><span>서버가 정상적으로 응답하고 있어요.</span></div></c:when>
        <c:otherwise>
            <div class="adm-table-wrap">
                <table class="adm-table">
                    <thead><tr><th scope="col">시각</th><th scope="col">상태</th><th scope="col">메서드</th><th scope="col">경로</th><th scope="col">예외</th></tr></thead>
                    <tbody>
                        <c:forEach items="${dev.errors()}" var="e">
                            <tr><td class="adm-mono adm-nowrap"><c:out value="${e.time()}"/></td><td><span class="adm-badge is-danger">${e.status()}</span></td><td class="adm-mono"><c:out value="${e.method()}"/></td><td class="adm-mono adm-break"><c:out value="${e.path()}"/></td><td class="adm-mono"><c:out value="${empty e.type() ? '—' : e.type()}"/></td></tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
        </c:otherwise>
    </c:choose>
</section>
<%@ include file="_bottom.jspf" %>
