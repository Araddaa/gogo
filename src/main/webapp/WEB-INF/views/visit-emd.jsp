<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%-- 나의 여행 지도: 시·군·구 하나를 확대한 읍면동 지도. 색칠은 travel-map.js가 /api/visit-map 결과로 입힌다. --%>
<svg class="tm-zoom-svg" viewBox="${viewBox}" role="img" aria-label="<c:out value='${district.label}'/> 읍면동 지도" data-sgg="${district.code}">
    <g class="tm-zoom-around"><c:forEach items="${around}" var="d"><path d="${d.path}"/></c:forEach></g>
    <g class="tm-emds"><c:forEach items="${emds}" var="e"><path d="${e.path}" data-code="${e.code}" data-label="<c:out value='${e.name}'/>">
        <title><c:out value="${e.name}"/></title>
    </path></c:forEach></g>
    <path class="tm-zoom-self" d="${district.path}"/>
</svg>