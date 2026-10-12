<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="여행 팁 신고 관리"/>
<%@ include file="partials/travel-note-top.jspf" %>
<section class="tn-heading"><h1>여행 팁 신고 관리</h1><p>신고 내용을 확인한 뒤 처리 상태를 기록하세요. 숨김과 신고 처리는 각각 변경합니다.</p></section>
<form class="tn-search" method="get" action="${ctx}/travel-notes/admin">
    <label>처리 상태<select name="status">
        <option value="OPEN" ${reportStatus == 'OPEN' ? 'selected' : ''}>접수</option>
        <option value="RESOLVED" ${reportStatus == 'RESOLVED' ? 'selected' : ''}>처리 완료</option>
        <option value="DISMISSED" ${reportStatus == 'DISMISSED' ? 'selected' : ''}>반려</option>
        <option value="ALL" ${reportStatus == 'ALL' ? 'selected' : ''}>전체</option>
    </select></label><button class="button secondary" type="submit">조회</button>
</form>
<p>신고 ${result.total}건</p>
<c:if test="${empty result.items}"><section class="tn-empty"><h2>해당 상태의 신고가 없어요.</h2></section></c:if>
<c:forEach var="report" items="${result.items}">
    <article class="tn-card">
        <p class="tn-meta">
            신고 #${report.reportId} ·
            <c:out value="${report.createdAt}"/>
            ·
            <c:out value="${report.nickname}"/>
        </p>
        <h2><a href="${ctx}/travel-notes/admin-view?id=${report.postId}"><c:out value="${report.title}"/></a></h2>
        <p>
            <strong><c:out value="${report.reason}"/></strong>
            · ${report.hidden ? '숨김' : '공개'} · ${report.status == 'OPEN' ? '접수' : report.status == 'RESOLVED' ? '처리 완료' : '반려'}
        </p>
        <p class="tn-text"><c:out value="${report.detail}"/></p>
        <c:if test="${not empty report.handledAt}">
            <p class="tn-text">처리 <c:out value="${report.handledAt}"/> · <c:out value="${report.handlerNote}"/></p>
        </c:if>
        <form class="tn-async tn-form" data-moderate method="post" action="${ctx}/travel-notes/action">
            <%@ include file="partials/travel-note-query.jspf" %>
            <input type="hidden" name="action" value="MODERATE"><input type="hidden" name="operation" value="REPORT_STATUS"><input type="hidden" name="postId" value="${report.postId}"><input type="hidden" name="reportId" value="${report.reportId}"><label>새 처리 상태<select name="status">
                <option value="OPEN" ${report.status == 'OPEN' ? 'selected' : ''}>접수</option>
                <option value="RESOLVED" ${report.status == 'RESOLVED' ? 'selected' : ''}>처리 완료</option>
                <option value="DISMISSED" ${report.status == 'DISMISSED' ? 'selected' : ''}>반려</option>
            </select></label><label>처리 메모 <textarea name="moderatorNote" maxlength="500" required rows="2"></textarea></label>
            <p class="tn-error" data-error="moderatorNote"></p>
            <p class="tn-message" data-message role="alert" tabindex="-1"></p>
            <div class="tn-actions">
                <button class="button secondary" type="submit">처리 상태 저장</button><a class="button secondary" href="${ctx}/travel-notes/admin-view?id=${report.postId}">글 확인·숨김·복구 →</a>
            </div>
        </form>
    </article>
</c:forEach>
<nav class="tn-pagination" aria-label="신고 페이지">
    <c:if test="${result.page > 1}"><a class="button secondary" href="${ctx}/travel-notes/admin?status=${reportStatus}&amp;page=${result.page-1}">← 이전</a></c:if><span>${result.page} / ${result.pages == 0 ? 1 : result.pages}</span><c:if test="${result.page < result.pages}"><a class="button secondary" href="${ctx}/travel-notes/admin?status=${reportStatus}&amp;page=${result.page+1}">다음 →</a></c:if>
</nav>
<%@ include file="partials/travel-note-bottom.jspf" %>
