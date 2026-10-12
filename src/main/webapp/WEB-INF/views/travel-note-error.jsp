<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="여행 팁 모아보기 안내"/>
<%@ include file="partials/travel-note-top.jspf" %>
<section class="tn-empty">
    <h1>잠깐, 확인해 주세요.</h1>
    <p role="alert"><c:out value="${errorMessage}"/></p>
    <div class="tn-actions">
        <a class="button secondary" href="${ctx}/travel-notes">노트 목록으로</a><c:if test="${empty viewer}"><a class="button primary" href="${ctx}/#archive">로그인하기 →</a></c:if>
    </div>
</section>
<%@ include file="partials/travel-note-bottom.jspf" %>
