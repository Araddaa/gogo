<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="여행 주의노트"/>
<%@ include file="partials/travel-note-top.jspf" %>
<section class="tn-hero"><div><span class="sticker">가기 전에, 함께 알아두기</span><h1>즐거운 여행에도<br><mark>작은 함정은 있으니까.</mark></h1><p>헤맨 입구, 긴 기다림, 예상 못 한 비용.<br>직접 겪은 불편과 해결 팁을 다음 여행자에게 알려주세요.</p></div>
<a class="button primary" href="${ctx}/travel-notes/new?<c:out value='${querySuffix}'/>">주의노트 쓰기 ↗</a></section>
<form class="tn-search" method="get" action="${ctx}/travel-notes">
<label>장소·지역·제목<input name="q" type="search" maxlength="100" value="<c:out value='${query.q}'/>" placeholder="어디로 떠나세요?"></label>
<label>주의사항 태그<select name="tag"><option value="">전체 태그</option><c:forEach var="tag" items="${tags}"><option value="${tag.key}" ${query.tag == tag.key ? 'selected' : ''}><c:out value="${tag.value}"/></option></c:forEach></select></label>
<label>정렬<select name="sort"><option value="latest" ${query.sort == 'latest' ? 'selected' : ''}>최신 작성순</option><option value="visited" ${query.sort == 'visited' ? 'selected' : ''}>최근 방문순</option><option value="helpful" ${query.sort == 'helpful' ? 'selected' : ''}>도움 많은 순</option></select></label>
<button class="button primary" type="submit">찾아보기</button></form>
<div class="tn-section-line"><span>주의노트 <strong><c:out value="${result.total}"/></strong>개</span><c:if test="${admin}"><a href="${ctx}/travel-notes/admin">신고 관리 →</a></c:if></div>
<c:choose><c:when test="${empty result.items}"><section class="tn-empty"><span aria-hidden="true">✳</span><h2>${result.emptyBoard ? '아직 여행 주의노트가 없어요.' : '검색 조건에 맞는 노트가 없어요.'}</h2><p>${result.emptyBoard ? '첫 번째 경험과 해결 팁을 나눠주세요.' : '검색어를 바꾸거나 다른 태그로 찾아보세요.'}</p><a href="${ctx}/travel-notes${result.emptyBoard ? '/new' : ''}" class="button secondary">${result.emptyBoard ? '첫 노트 쓰기' : '전체 노트 보기'}</a></section></c:when>
<c:otherwise><div class="tn-list"><c:forEach var="note" items="${result.items}"><article class="tn-card"><div class="tn-place"><c:out value="${note.placeName}"/> <small><c:out value="${note.regionName}"/></small></div><h2><a href="${ctx}/travel-notes/view?id=${note.postId}&amp;<c:out value='${querySuffix}'/>"><c:out value="${note.title}"/></a></h2><div class="tn-tags"><c:forEach var="tag" items="${note.tags}" end="2"><span><c:out value="${tag.label}"/></span></c:forEach><c:if test="${note.tags.size() > 3}"><span>+${note.tags.size()-3}</span></c:if></div><div class="tn-meta"><span class="tn-visit">방문 <time><c:out value="${note.visitDate}"/></time></span><span>도움 <strong>${note.helpfulCount}</strong></span><span><c:out value="${note.nickname}"/></span></div></article></c:forEach></div>
<nav class="tn-pagination" aria-label="게시글 페이지"><c:if test="${result.page > 1}"><a class="button secondary" href="${ctx}/travel-notes?<c:out value='${prevQuery}'/>">← 이전</a></c:if><span>${result.page} / ${result.pages}</span><c:if test="${result.page < result.pages}"><a class="button secondary" href="${ctx}/travel-notes?<c:out value='${nextQuery}'/>">다음 →</a></c:if></nav></c:otherwise></c:choose>
<%@ include file="partials/travel-note-bottom.jspf" %>
