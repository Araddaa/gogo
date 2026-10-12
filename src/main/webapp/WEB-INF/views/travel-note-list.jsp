<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="여행 팁 모아보기"/>
<%@ include file="partials/travel-note-top.jspf" %>
<section class="tn-hero">
    <div>
        <span class="sticker">가기 전에, 함께 알아두기</span>
        <h1>여행자의 경험에서<br><mark>다음 여행의 힌트를.</mark></h1>
        <p>후기 속 주차·대기·사진 명소 팁을 모았어요.<br>기존 여행자 메모도 별점 없이 그대로 보관해요.</p>
    </div>
    <a class="button primary" href="${ctx}/travel-notes/new?<c:out value='${querySuffix}'/>">후기와 팁 남기기 ↗</a>
</section>
<form class="tn-search" method="get" action="${ctx}/travel-notes">
    <label>장소·지역·제목<input name="q" type="search" maxlength="100" value="<c:out value='${query.q}'/>" placeholder="어디로 떠나세요?"></label>
    <label>여행 팁 태그<select name="tag">
        <option value="">전체 태그</option>
        <c:forEach var="tag" items="${tags}">
            <option value="${tag.key}" ${query.tag == tag.key ? 'selected' : ''}><c:out value="${tag.value}"/></option>
        </c:forEach>
    </select></label>
    <label>정렬<select name="sort">
        <option value="latest" ${query.sort == 'latest' ? 'selected' : ''}>최신 수정순</option>
        <option value="visited" ${query.sort == 'visited' ? 'selected' : ''}>최근 방문순</option>
        <option value="helpful" ${query.sort == 'helpful' ? 'selected' : ''}>도움 많은 순</option>
    </select></label>
    <button class="button primary" type="submit">찾아보기</button>
</form>
<div class="tn-section-line">
    <span>여행 팁 <strong><c:out value="${result.total}"/></strong>개</span><c:if test="${admin}"><a href="${ctx}/travel-notes/admin">신고 관리 →</a></c:if>
</div>
<c:choose>
    <c:when test="${empty result.items}">
        <section class="tn-empty">
            <span aria-hidden="true">✳</span>
            <h2>${result.emptyBoard ? '아직 여행 팁이 없어요.' : '검색 조건에 맞는 팁이 없어요.'}</h2>
            <p>${result.emptyBoard ? '후기에 첫 번째 여행 팁을 덧붙여주세요.' : '검색어를 바꾸거나 다른 태그로 찾아보세요.'}</p>
            <a href="${ctx}/travel-notes${result.emptyBoard ? '/new' : ''}" class="button secondary">${result.emptyBoard ? '첫 후기와 팁 남기기' : '전체 팁 보기'}</a>
        </section>
    </c:when>
    <c:otherwise>
        <div class="tn-list">
            <c:forEach var="note" items="${result.items}">
                <article class="tn-card tn-tip-card">
                    <c:set var="tipUrl" value="${ctx}/travel-notes/${note.source == 'REVIEW' ? 'review?placeId=' : 'view?id='}${note.source == 'REVIEW' ? note.placeId : note.postId}"/>
                    <a class="tn-tip-media" href="<c:out value='${tipUrl}'/>" aria-label="<c:out value='${note.placeName}'/> 여행 팁 보기"><div class="tn-tip-photo-empty" ${not empty note.photoId or not empty note.placeImageUrl ? 'hidden' : ''}>
                        <span aria-hidden="true">✳</span><small>여행지 사진 준비 중</small>
                    </div><c:choose><c:when test="${not empty note.photoId}"><img src="${ctx}/review-photos/${note.photoId}" alt="<c:out value='${note.placeName}'/> 여행자가 올린 후기 사진" loading="lazy" decoding="async" width="640" height="360"><span class="tn-tip-photo-label">후기 사진 · ${note.photoCount}장</span></c:when><c:when test="${not empty note.placeImageUrl}"><img src="<c:out value='${note.placeImageUrl}'/>" alt="<c:out value='${note.placeName}'/> 여행지 사진" loading="lazy" decoding="async" referrerpolicy="no-referrer" width="640" height="360"><span class="tn-tip-photo-label">여행지 사진</span></c:when></c:choose></a>
                    <div class="tn-place"><c:out value="${note.placeName}"/> <small><c:out value="${note.regionName}"/></small></div>
                    <h2>
                        <a href="${ctx}/travel-notes/${note.source == 'REVIEW' ? 'review?placeId=' : 'view?id='}${note.source == 'REVIEW' ? note.placeId : note.postId}&amp;<c:out value='${querySuffix}'/>"><c:out value="${note.title}"/></a>
                    </h2>
                    <p class="tn-tip-preview"><c:out value="${note.tip}"/></p>
                    <div class="tn-tags">
                        <c:forEach var="tag" items="${note.tags}" end="2"><span><c:out value="${tag.label}"/></span></c:forEach><c:if test="${note.tags.size() > 3}"><span>+${note.tags.size()-3}</span></c:if>
                    </div>
                    <div class="tn-meta">
                        <c:if test="${not empty note.visitDate}"><span class="tn-visit">방문 <time><c:out value="${note.visitDate}"/></time></span></c:if><c:choose><c:when test="${note.source == 'REVIEW'}"><span>★ ${note.rating} · 후기 속 팁</span></c:when><c:otherwise><span>여행자 메모 · 도움 ${note.helpfulCount}</span></c:otherwise></c:choose><span><c:out value="${note.nickname}"/></span>
                    </div>
                </article>
            </c:forEach>
        </div>
        <nav class="tn-pagination" aria-label="게시글 페이지">
            <c:if test="${result.page > 1}"><a class="button secondary" href="${ctx}/travel-notes?<c:out value='${prevQuery}'/>">← 이전</a></c:if><span>${result.page} / ${result.pages}</span><c:if test="${result.page < result.pages}"><a class="button secondary" href="${ctx}/travel-notes?<c:out value='${nextQuery}'/>">다음 →</a></c:if>
        </nav>
    </c:otherwise>
</c:choose>
<%@ include file="partials/travel-note-bottom.jspf" %>
