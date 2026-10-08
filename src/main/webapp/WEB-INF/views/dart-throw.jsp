<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%-- 한 발을 던진 뒤 dart-board.js가 바꿔 끼우는 조각: 판정 결과, 지도 도장, 오른쪽 패널. --%>
<c:set var="ctx" value="${pageContext.request.contextPath}" />
<div id="db-throw" data-hit="${ticket.hit}" data-x="${ticket.x}" data-y="${ticket.y}" data-code="<c:out value='${ticket.code}'/>" data-darts-left="${round.dartsLeft}">
    <c:out value="${ticket.message}"/>
</div>
<svg xmlns="http://www.w3.org/2000/svg"><%@ include file="partials/dart-marks.jspf" %></svg>
<%@ include file="partials/dart-panel.jspf" %>
