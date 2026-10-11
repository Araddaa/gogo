<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ include file="_top.jspf" %>
<c:set var="statusLabels" value="${{'OPEN':'처리 대기','RESOLVED':'처리 완료','DISMISSED':'반려','ALL':'전체'}}"/>

<nav class="adm-tabs" aria-label="신고 종류">
    <a href="${ctx}/admin/reports" ${tab == 'note' ? 'aria-current="page"' : ''}>게시판 신고<c:if test="${not empty noteCounts}"><span class="${noteCounts['OPEN'] > 0 ? 'is-hot' : ''}">${noteCounts['OPEN']}</span></c:if></a>
    <a href="${ctx}/admin/reports?tab=review" ${tab == 'review' ? 'aria-current="page"' : ''}>후기 신고<c:if test="${not empty reviewReports}"><span>${reviewReports.total()}</span></c:if></a>
</nav>

<c:choose>
<c:when test="${tab == 'note'}">
    <c:choose>
        <c:when test="${empty noteCounts}">
            <section class="adm-card"><div class="adm-empty is-large"><strong>게시판 신고 기능이 아직 이 데이터베이스에 없어요.</strong><span>여행 팁 게시판 마이그레이션을 적용하면 여기서 신고를 처리할 수 있어요.</span></div></section>
        </c:when>
        <c:otherwise>
            <div class="adm-toolbar">
                <nav class="adm-segment" aria-label="처리 상태">
                    <c:forEach items="${['OPEN','RESOLVED','DISMISSED','ALL']}" var="s">
                        <a href="${ctx}/admin/reports${s == 'OPEN' ? '' : '?status='.concat(s)}" ${status == s ? 'aria-current="page"' : ''}>${statusLabels[s]}<span>${noteCounts[s]}</span></a>
                    </c:forEach>
                </nav>
            </div>
            <section class="adm-card is-flush" aria-label="게시판 신고 목록">
                <c:choose>
                    <c:when test="${empty noteReports or empty noteReports.items}">
                        <div class="adm-empty is-large"><strong>${status == 'OPEN' ? '처리를 기다리는 신고가 없어요.' : '해당 상태의 신고가 없어요.'}</strong></div>
                    </c:when>
                    <c:otherwise>
                        <div class="adm-table-wrap">
                            <table class="adm-table">
                                <thead><tr><th scope="col">번호</th><th scope="col">게시글</th><th scope="col">사유</th><th scope="col">신고자</th><th scope="col">상태</th><th scope="col">접수</th><th scope="col"><span class="adm-sr">처리</span></th></tr></thead>
                                <tbody>
                                    <c:forEach items="${noteReports.items}" var="r">
                                        <tr>
                                            <td class="adm-mono">#${r.reportId}</td>
                                            <td class="adm-cell-wide">
                                                <a class="adm-strong-link" href="${ctx}/travel-notes/admin-view?id=${r.postId}"><c:out value="${r.title}"/></a>
                                                <c:if test="${r.hidden}"><span class="adm-badge is-warn">숨김</span></c:if>
                                            </td>
                                            <td><c:out value="${r.reason}"/><c:if test="${not empty r.detail}"><small class="adm-cell-sub"><c:out value="${fn:length(r.detail) > 40 ? fn:substring(r.detail, 0, 40).concat('…') : r.detail}"/></small></c:if></td>
                                            <td class="adm-nowrap"><c:out value="${r.nickname}"/></td>
                                            <td><span class="adm-state is-${r.status == 'OPEN' ? 'warn' : r.status == 'RESOLVED' ? 'ok' : 'off'}">${statusLabels[r.status]}</span></td>
                                            <td class="adm-mono adm-nowrap"><c:out value="${r.createdAt}"/></td>
                                            <td class="adm-row-menu"><button type="button" class="adm-btn is-ghost is-sm" data-expand="report-${r.reportId}" aria-expanded="false" aria-controls="report-${r.reportId}">${r.status == 'OPEN' ? '처리' : '보기'}</button></td>
                                        </tr>
                                        <tr class="adm-detail-row" id="report-${r.reportId}" hidden>
                                            <td colspan="7">
                                                <div class="adm-detail">
                                                    <div class="adm-detail-info">
                                                        <h3>신고 내용</h3>
                                                        <p><c:out value="${empty r.detail ? '(추가 설명 없음)' : r.detail}"/></p>
                                                        <c:if test="${not empty r.handledAt}">
                                                            <h3>처리 기록</h3>
                                                            <p><span class="adm-mono"><c:out value="${r.handledAt}"/></span> · <c:out value="${r.handlerNote}"/></p>
                                                        </c:if>
                                                        <a class="adm-card-link" href="${ctx}/travel-notes/admin-view?id=${r.postId}">게시글 원문 보기 →</a>
                                                    </div>
                                                    <form class="adm-detail-form" method="post" action="${ctx}/admin/action">
                                                        ${keep}<input type="hidden" name="postId" value="${r.postId}"><input type="hidden" name="reportId" value="${r.reportId}">
                                                        <input type="hidden" name="operation" value="${r.hidden ? 'RESTORE' : 'HIDE'}">
                                                        <fieldset class="adm-radios">
                                                            <legend>처리 결과</legend>
                                                            <label><input type="radio" name="status" value="RESOLVED" ${r.status != 'DISMISSED' ? 'checked' : ''}> 처리 완료</label>
                                                            <label><input type="radio" name="status" value="DISMISSED" ${r.status == 'DISMISSED' ? 'checked' : ''}> 반려</label>
                                                            <c:if test="${r.status != 'OPEN'}"><label><input type="radio" name="status" value="OPEN"> 대기로 되돌리기</label></c:if>
                                                        </fieldset>
                                                        <label class="adm-field">
                                                            <span>처리 메모 <small>신고자에게는 보이지 않아요 · 필수</small></span>
                                                            <textarea name="note" rows="2" maxlength="500" required placeholder="예: 광고성 글 확인, 숨김 처리"></textarea>
                                                        </label>
                                                        <div class="adm-detail-actions">
                                                            <button class="adm-btn" type="submit" name="action" value="NOTE_REPORT">처리 상태 저장</button>
                                                            <button class="adm-btn ${r.hidden ? 'is-ghost' : 'is-danger-ghost'}" type="submit" name="action" value="NOTE_VISIBILITY"
                                                                    data-confirm-title="${r.hidden ? '게시글 다시 공개' : '게시글 숨기기'}"
                                                                    data-confirm="${r.hidden ? '숨긴 게시글을 다시 공개할까요?' : '이 게시글을 숨길까요? 작성자와 다른 사용자 모두 볼 수 없게 돼요.'}"
                                                                    data-confirm-label="${r.hidden ? '다시 공개' : '숨기기'}" ${r.hidden ? '' : 'data-danger'}>${r.hidden ? '게시글 다시 공개' : '게시글 숨기기'}</button>
                                                        </div>
                                                    </form>
                                                </div>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </tbody>
                            </table>
                        </div>
                        <footer class="adm-table-foot">
                            <span>${statusLabels[status]} <b>${noteReports.total}</b>건</span>
                            <c:set var="pagerPath" value="/admin/reports"/><c:set var="pagerPage" value="${noteReports.page}"/><c:set var="pagerPages" value="${noteReports.pages}"/>
                            <%@ include file="_pager.jspf" %>
                        </footer>
                    </c:otherwise>
                </c:choose>
            </section>
        </c:otherwise>
    </c:choose>
</c:when>
<c:otherwise>
    <div class="adm-alert is-info"><span>후기 신고는 처리 상태 없이 접수 내역만 모여요. 같은 후기에 신고가 여러 번 들어오면 한 줄로 묶어 보여줘요.</span></div>
    <section class="adm-card is-flush" aria-label="후기 신고 목록">
        <c:choose>
            <c:when test="${empty reviewReports or empty reviewReports.rows()}"><div class="adm-empty is-large"><strong>신고된 후기가 없어요.</strong></div></c:when>
            <c:otherwise>
                <div class="adm-table-wrap">
                    <table class="adm-table">
                        <thead><tr><th scope="col">후기</th><th scope="col">장소</th><th scope="col">작성자</th><th scope="col" class="adm-num">신고</th><th scope="col">최근 사유</th><th scope="col">최근 신고</th></tr></thead>
                        <tbody>
                            <c:forEach items="${reviewReports.rows()}" var="r">
                                <tr>
                                    <td class="adm-cell-wide"><strong><c:out value="${r.title()}"/></strong><small class="adm-cell-sub"><c:out value="${r.excerpt()}"/></small></td>
                                    <td><c:out value="${r.place()}"/></td>
                                    <td class="adm-nowrap"><c:out value="${r.author()}"/></td>
                                    <td class="adm-num"><span class="adm-badge ${r.reports() > 1 ? 'is-warn' : ''}">${r.reports()}</span></td>
                                    <td><ul class="adm-reasons"><c:forEach items="${r.reasons()}" var="reason"><li><c:out value="${reason}"/></li></c:forEach></ul></td>
                                    <td class="adm-mono adm-nowrap"><c:out value="${r.lastAt()}"/></td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </div>
                <footer class="adm-table-foot">
                    <span>신고된 후기 <b>${reviewReports.total()}</b>개</span>
                    <c:set var="pagerPath" value="/admin/reports"/><c:set var="pagerPage" value="${reviewReports.page()}"/><c:set var="pagerPages" value="${reviewReports.pages()}"/>
                    <%@ include file="_pager.jspf" %>
                </footer>
            </c:otherwise>
        </c:choose>
    </section>
</c:otherwise>
</c:choose>
<%@ include file="_bottom.jspf" %>
