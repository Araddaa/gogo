<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ include file="_top.jspf" %>

<div class="adm-toolbar">
    <form class="adm-filter" method="get" action="${ctx}/admin/logs">
        <label for="log-type">작업 종류</label>
        <select id="log-type" name="type" data-autosubmit>
            <option value="">전체</option>
            <c:forEach items="${actionLabels}" var="a"><option value="${a.key}" ${logs.action() == a.key ? 'selected' : ''}>${a.value}</option></c:forEach>
        </select>
        <noscript><button class="adm-btn is-ghost is-sm" type="submit">적용</button></noscript>
    </form>
</div>

<section class="adm-card is-flush" aria-label="감사 로그">
    <c:choose>
        <c:when test="${empty logs or empty logs.rows()}"><div class="adm-empty is-large"><strong>기록이 없어요.</strong><span>관리자가 권한·계정·기능 설정을 바꾸거나 작업을 실행하면 여기에 남아요.</span></div></c:when>
        <c:otherwise>
            <div class="adm-table-wrap">
                <table class="adm-table">
                    <thead><tr><th scope="col">시각</th><th scope="col">관리자</th><th scope="col">작업</th><th scope="col">내용</th></tr></thead>
                    <tbody>
                        <c:forEach items="${logs.rows()}" var="l">
                            <tr>
                                <td class="adm-mono adm-nowrap"><c:out value="${l.time()}"/></td>
                                <td class="adm-nowrap"><c:out value="${l.admin()}"/></td>
                                <td class="adm-nowrap"><span class="adm-badge is-${l.actionCode() == 'USER_ACTIVE' or l.actionCode() == 'USER_ROLE' ? 'lime' : l.actionCode() == 'REPORT' ? 'warn' : 'plain'}">${l.action()}</span></td>
                                <td class="adm-break"><c:out value="${empty l.detail() ? '—' : l.detail()}"/></td>
                            </tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
            <footer class="adm-table-foot">
                <span>총 <b>${logs.total()}</b>건</span>
                <c:set var="pagerPath" value="/admin/logs"/><c:set var="pagerPage" value="${logs.page()}"/><c:set var="pagerPages" value="${logs.pages()}"/>
                <%@ include file="_pager.jspf" %>
            </footer>
        </c:otherwise>
    </c:choose>
</section>
<%@ include file="_bottom.jspf" %>
