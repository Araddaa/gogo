<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ include file="_top.jspf" %>
<c:set var="filterLabels" value="${{'all':'전체','admin':'관리자','active':'활성','inactive':'비활성'}}"/>

<div class="adm-toolbar">
    <nav class="adm-segment" aria-label="회원 구분">
        <c:forEach items="${['all','admin','active','inactive']}" var="f">
            <c:url var="filterUrl" value="/admin/users"><c:if test="${f != 'all'}"><c:param name="filter" value="${f}"/></c:if><c:if test="${not empty users.query()}"><c:param name="q" value="${users.query()}"/></c:if></c:url>
            <a href="${filterUrl}" ${users.filter() == f ? 'aria-current="page"' : ''}>${filterLabels[f]}<span>${empty users ? '' : users.counts()[f]}</span></a>
        </c:forEach>
    </nav>
    <form class="adm-search" method="get" action="${ctx}/admin/users" role="search">
        <c:if test="${not empty users and users.filter() != 'all'}"><input type="hidden" name="filter" value="${users.filter()}"></c:if>
        <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4.5 4.5"/></svg>
        <label class="adm-sr" for="user-q">아이디 또는 별명</label>
        <input id="user-q" name="q" type="search" maxlength="50" placeholder="아이디 또는 별명 검색" value="<c:out value='${users.query()}'/>">
        <c:if test="${not empty users.query()}">
            <c:url var="clearUrl" value="/admin/users"><c:if test="${users.filter() != 'all'}"><c:param name="filter" value="${users.filter()}"/></c:if></c:url>
            <a class="adm-search-clear" href="${clearUrl}" aria-label="검색어 지우기">×</a>
        </c:if>
    </form>
</div>

<section class="adm-card is-flush" aria-label="회원 목록">
    <c:choose>
        <c:when test="${empty users}"><p class="adm-empty">회원 목록을 불러오지 못했어요.</p></c:when>
        <c:when test="${empty users.rows()}">
            <div class="adm-empty is-large">
                <strong>${empty users.query() ? '해당하는 회원이 없어요.' : '검색 결과가 없어요.'}</strong>
                <c:if test="${not empty users.query()}"><span>‘<c:out value="${users.query()}"/>’와 일치하는 아이디나 별명이 없어요.</span></c:if>
            </div>
        </c:when>
        <c:otherwise>
            <div class="adm-table-wrap">
                <table class="adm-table is-hover">
                    <thead>
                        <tr><th scope="col">회원</th><th scope="col">권한</th><th scope="col">상태</th><th scope="col" class="adm-num">후기</th><th scope="col" class="adm-num">여행 팁</th><th scope="col" class="adm-num">보관</th><th scope="col">가입일</th><th scope="col"><span class="adm-sr">작업</span></th></tr>
                    </thead>
                    <tbody>
                        <c:forEach items="${users.rows()}" var="u">
                            <c:set var="self" value="${u.userId() == me.userId()}"/>
                            <tr class="${u.active() ? '' : 'is-muted'}">
                                <td>
                                    <div class="adm-person">
                                        <span class="adm-avatar is-sm ${u.admin() ? 'is-admin' : ''}" aria-hidden="true"><c:out value="${fn:substring(u.nickname(), 0, 1)}"/></span>
                                        <div>
                                            <strong><c:out value="${u.nickname()}"/><c:if test="${self}"> <span class="adm-tag">나</span></c:if></strong>
                                            <small>@<c:out value="${u.loginId()}"/> · #${u.userId()}</small>
                                        </div>
                                    </div>
                                </td>
                                <td><span class="adm-badge ${u.admin() ? 'is-lime' : ''}">${u.admin() ? '관리자' : '회원'}</span></td>
                                <td><span class="adm-state is-${u.active() ? 'ok' : 'off'}">${u.active() ? '활성' : '비활성'}</span></td>
                                <td class="adm-num">${u.reviews() < 0 ? '—' : u.reviews()}</td>
                                <td class="adm-num">${u.notes() < 0 ? '—' : u.notes()}</td>
                                <td class="adm-num">${u.saved() < 0 ? '—' : u.saved()}</td>
                                <td class="adm-mono adm-nowrap"><c:out value="${u.createdAt()}"/></td>
                                <td class="adm-row-menu">
                                    <c:choose>
                                        <c:when test="${self}"><span class="adm-muted-note" title="내 계정은 다른 관리자가 바꿀 수 있어요">—</span></c:when>
                                        <c:otherwise>
                                            <details class="adm-pop">
                                                <summary class="adm-icon-btn is-sm" aria-label="<c:out value='${u.nickname()}'/> 관리 메뉴"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="5.5" cy="12" r="1.4"/><circle cx="12" cy="12" r="1.4"/><circle cx="18.5" cy="12" r="1.4"/></svg></summary>
                                                <div class="adm-pop-menu" role="menu">
                                                    <c:if test="${u.active()}">
                                                        <form method="post" action="${ctx}/admin/action"
                                                              data-confirm-title="${u.admin() ? '관리자 권한 해제' : '관리자로 지정'}"
                                                              data-confirm="<c:out value='${u.nickname()}'/>님을 ${u.admin() ? '일반 회원으로 바꿀까요? 관리자 콘솔에 더 이상 들어올 수 없어요.' : '관리자로 지정할까요? 서버 설정과 다른 회원을 관리할 수 있게 돼요.'}"
                                                              data-confirm-label="${u.admin() ? '권한 해제' : '관리자로 지정'}">
                                                            ${keep}<input type="hidden" name="action" value="USER_ROLE"><input type="hidden" name="userId" value="${u.userId()}"><input type="hidden" name="role" value="${u.admin() ? 'USER' : 'ADMIN'}">
                                                            <button type="submit" role="menuitem">${u.admin() ? '관리자 권한 해제' : '관리자로 지정'}</button>
                                                        </form>
                                                        <form method="post" action="${ctx}/admin/action" data-confirm-title="모든 기기에서 로그아웃" data-confirm="<c:out value='${u.nickname()}'/>님의 모든 로그인(자동 로그인 포함)을 끊을까요?" data-confirm-label="로그아웃시키기">
                                                            ${keep}<input type="hidden" name="action" value="USER_LOGOUT"><input type="hidden" name="userId" value="${u.userId()}">
                                                            <button type="submit" role="menuitem">모든 기기에서 로그아웃</button>
                                                        </form>
                                                    </c:if>
                                                    <form method="post" action="${ctx}/admin/action"
                                                          data-confirm-title="${u.active() ? '계정 비활성화' : '계정 다시 활성화'}"
                                                          data-confirm="<c:out value='${u.nickname()}'/>님 계정을 ${u.active() ? '비활성화할까요? 로그인할 수 없게 되고 작성한 글이 숨겨져요. 데이터는 지워지지 않아요.' : '다시 활성화할까요? 다시 로그인할 수 있게 돼요.'}"
                                                          data-confirm-label="${u.active() ? '비활성화' : '다시 활성화'}" ${u.active() ? 'data-danger' : ''}>
                                                        ${keep}<input type="hidden" name="action" value="USER_ACTIVE"><input type="hidden" name="userId" value="${u.userId()}"><input type="hidden" name="active" value="${not u.active()}">
                                                        <button type="submit" role="menuitem" class="${u.active() ? 'is-danger' : ''}">${u.active() ? '계정 비활성화' : '계정 다시 활성화'}</button>
                                                    </form>
                                                </div>
                                            </details>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                            </tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
            <footer class="adm-table-foot">
                <span>총 <b>${users.total()}</b>명 중 ${users.from()}–${users.to()}</span>
                <c:set var="pagerPath" value="/admin/users"/><c:set var="pagerPage" value="${users.page()}"/><c:set var="pagerPages" value="${users.pages()}"/>
                <%@ include file="_pager.jspf" %>
            </footer>
        </c:otherwise>
    </c:choose>
</section>
<%@ include file="_bottom.jspf" %>
