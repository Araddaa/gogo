<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="${action == 'UPDATE' ? '기존 여행 팁 수정' : '여행 팁 작성'}"/>
<%@ include file="partials/travel-note-top.jspf" %>
<section class="tn-heading">
    <span class="sticker">나의 경험이 누군가의 여행 팁으로</span>
    <h1><c:out value="${pageTitle}"/></h1>
    <p>구체적으로 겪은 불편과 해결 방법을 적어주세요. 개인정보와 광고는 올리지 말아주세요.</p>
</section>
<form class="tn-form" id="tn-editor" method="post" action="${ctx}/travel-notes/action">
    <%@ include file="partials/travel-note-query.jspf" %>
    <input name="action" type="hidden" value="<c:out value='${action}'/>"><input name="postId" type="hidden" value="<c:out value='${values.postId}'/>">
    <p class="tn-message" data-message role="alert" tabindex="-1"><c:out value="${formMessage}"/></p>
    <c:if test="${empty viewer}"><p class="tn-notice">작성 내용을 복사해 보관한 뒤 <a href="${ctx}/#archive">로그인</a>해 주세요.</p></c:if>
    <div class="tn-field">
        <label for="tn-title">제목 <small>필수 · 100자 이내</small></label><input id="tn-title" name="title" required maxlength="100" value="<c:out value='${values.title}'/>" aria-describedby="error-title">
        <p class="tn-error" id="error-title" data-error="title"><c:out value="${fields.title}"/></p>
    </div>
    <div class="tn-field">
        <label for="tn-place">여행지 <small>필수 · 기존 여행지에서 선택</small></label>
        <div class="tn-place-search">
            <input id="tn-place" name="placeLabel" value="<c:out value='${values.placeLabel}'/>" autocomplete="off" maxlength="200" placeholder="여행지명이나 지역을 2자 이상 입력" aria-describedby="error-placeId tn-place-hint"><button type="button" class="button secondary" id="tn-place-search">검색</button>
        </div>
        <input id="tn-place-id" name="placeId" type="hidden" value="<c:out value='${values.placeId}'/>">
        <p id="tn-place-hint" class="tn-hint">검색 결과의 장소를 눌러 선택하세요. 장소와 지역은 등록된 정보로 저장됩니다.</p>
        <div id="tn-place-results" class="tn-place-results" role="group" aria-label="여행지 검색 결과" aria-live="polite"></div>
        <p class="tn-error" id="error-placeId" data-error="placeId"><c:out value="${fields.placeId}"/></p>
        <noscript><p class="tn-notice">여행지 검색에는 JavaScript가 필요합니다. JavaScript를 켜거나 장소 ID가 포함된 작성 링크로 접속해 주세요.</p></noscript>
    </div>
    <div class="tn-field">
        <label for="tn-date">방문 날짜 <small>필수 · 실제 방문한 날</small></label><input id="tn-date" name="visitDate" type="date" min="1900-01-01" max="${today}" required value="<c:out value='${values.visitDate}'/>" aria-describedby="error-visitDate">
        <p class="tn-error" id="error-visitDate" data-error="visitDate"><c:out value="${fields.visitDate}"/></p>
    </div>
    <fieldset class="tn-field">
        <legend>주의사항 태그 <small>필수 · 1개 이상</small></legend>
        <div class="tn-tag-choices">
            <c:forEach var="tag" items="${tags}"><label><input type="checkbox" name="tags" value="${tag.key}" ${values.tags.contains(tag.key) ? 'checked' : ''} aria-describedby="error-tags"><span><c:out value="${tag.value}"/></span></label></c:forEach>
        </div>
        <p class="tn-error" id="error-tags" data-error="tags"><c:out value="${fields.tags}"/></p>
    </fieldset>
    <div class="tn-field">
        <label for="tn-warning">주의할 점 <small>필수 · 3,000자 이내</small></label><textarea id="tn-warning" name="warning" required maxlength="3000" rows="7" aria-describedby="error-warning" placeholder="언제, 어디서, 어떤 불편을 겪었나요?"><c:out value="${values.warning}"/></textarea>
        <p class="tn-error" id="error-warning" data-error="warning"><c:out value="${fields.warning}"/></p>
    </div>
    <div class="tn-field">
        <label for="tn-tip">이렇게 해결했어요 <small>필수 · 2,000자 이내</small></label><textarea id="tn-tip" name="tip" required maxlength="2000" rows="6" aria-describedby="error-tip" placeholder="다음 여행자가 활용할 수 있는 방법을 알려주세요."><c:out value="${values.tip}"/></textarea>
        <p class="tn-error" id="error-tip" data-error="tip"><c:out value="${fields.tip}"/></p>
    </div>
    <p class="tn-notice">방문 후 시간이 지나면 운영시간, 요금, 교통 등 현지 상황이 달라질 수 있어요.</p>
    <div class="tn-actions">
        <button type="submit" class="button primary">노트 저장하기 ↗</button><a href="${ctx}/travel-notes?<c:out value='${querySuffix}'/>" class="button secondary">목록으로</a>
    </div>
</form>
<%@ include file="partials/travel-note-bottom.jspf" %>
