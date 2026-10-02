<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%-- 보관함 '나의 여행 지도'에 끼워 넣는 전국 시·군·구 지도. 도장과 색칠은 travel-map.js가 /api/visit-map 결과로 입힌다. --%>
<c:set var="inset" value="${board.inset}" />
<svg class="tm-svg" viewBox="0 0 ${board.width} ${board.height}" role="img" aria-label="나의 여행 지도: 전국 시·군·구">
    <g class="tm-foreign"><c:forEach items="${board.foreign}" var="f"><path d="${f.path}"/></c:forEach></g>
    <g class="tm-districts"><c:forEach items="${board.districts}" var="d"><path d="${d.path}" data-code="${d.code}" data-province="${d.provinceCode}" data-label="<c:out value='${d.label}'/>" data-province-name="<c:out value='${d.provinceName}'/>"><title><c:out value="${d.label}"/></title></path></c:forEach></g>
    <rect class="tm-inset" x="${inset[0]}" y="${inset[1]}" width="${inset[2]}" height="${inset[3]}" rx="8"/>
    <text class="tm-inset-label" x="${inset[0]}" y="${inset[1] - 10}">울릉도·독도</text>
    <g class="tm-stamps" aria-hidden="true"></g>
</svg>