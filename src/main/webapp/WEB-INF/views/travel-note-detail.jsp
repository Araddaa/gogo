<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageTitle" value="${note.title}"/>
<%@ include file="partials/travel-note-top.jspf" %>
<c:if test="${moderation}">
    <p class="tn-notice">
        관리자 확인 화면 · ${note.hidden ? '숨김 상태' : '공개 상태'}
        <a href="${ctx}/travel-notes/admin">신고 관리로 돌아가기</a>
    </p>
</c:if>
<article class="tn-detail">
    <header>
        <p class="tn-place"><c:out value="${note.placeName}"/> <small><c:out value="${note.regionName}"/></small></p>
        <h1><c:out value="${note.title}"/></h1>
        <div class="tn-tags">
            <c:forEach var="tag" items="${note.tags}"><span><c:out value="${tag.label}"/></span></c:forEach>
        </div>
        <p class="tn-visit tn-visit-banner"><span>실제 방문일</span><time><c:out value="${note.visitDate}"/></time></p>
        <div class="tn-meta">
            <span>작성자 <c:out value="${note.nickname}"/></span><span>작성 <time><c:out value="${note.createdAt}"/></time></span><span>수정 <time><c:out value="${note.updatedAt}"/></time></span>
        </div>
    </header>
    <p class="tn-notice">이 글은 방문 당시의 경험이에요. 시간이 지나면 현지 상황이 달라질 수 있으니 최신 운영 정보도 확인해 주세요.</p>
    <c:if test="${!moderation}">
        <button type="button" class="button secondary" data-mascot-notes data-place-id="${note.placeId}" data-place-name="<c:out value='${note.placeName}'/>">감감이에게 이 여행지 주의사항 요약받기</button>
    </c:if>
    <div class="tn-experience">
        <section><h2>가기 전에 알아두면 좋아요</h2><p class="tn-text"><c:out value="${note.warning}"/></p></section>
        <section class="tn-solution"><h2>내가 추천하는 팁</h2><p class="tn-text"><c:out value="${note.tip}"/></p></section>
    </div>
    <p class="tn-message" data-message role="status" tabindex="-1"></p>
    <div class="tn-actions">
        <c:choose><c:when test="${not empty viewer && !note.hidden && !moderation}">
            <form class="tn-async" data-helpful method="post" action="${ctx}/travel-notes/action">
                <%@ include file="partials/travel-note-query.jspf" %>
                <input type="hidden" name="action" value="HELPFUL"><input type="hidden" name="postId" value="${note.postId}"><input type="hidden" name="helpful" value="${!note.helped}"><button type="submit" class="button secondary" aria-pressed="${note.helped}">도움 됐어요 <span data-help-count>${note.helpfulCount}</span></button>
            </form>
        </c:when><c:otherwise><span class="tn-help-static">도움 됐어요 ${note.helpfulCount}</span><c:if test="${empty viewer}"><a href="${ctx}/#archive">로그인하고 도움 표시하기</a></c:if></c:otherwise></c:choose>
        <c:if test="${note.mine && !moderation}"><a class="button secondary" href="${ctx}/travel-notes/edit?id=${note.postId}&amp;<c:out value='${querySuffix}'/>">수정</a><form class="tn-async" data-delete method="post" action="${ctx}/travel-notes/action">
            <%@ include file="partials/travel-note-query.jspf" %>
            <input type="hidden" name="action" value="DELETE"><input type="hidden" name="postId" value="${note.postId}"><button class="button secondary tn-danger" type="submit">삭제</button>
        </form></c:if><a href="${ctx}/travel-notes?<c:out value='${querySuffix}'/>" class="button secondary">목록으로</a>
    </div>
</article>
<c:if test="${not empty viewer && !note.mine && !note.hidden && !moderation}">
    <details class="tn-report">
        <summary>이 글 신고하기</summary>
        <c:choose>
            <c:when test="${note.reported}"><p>이미 신고한 글이에요. 관리자가 확인합니다.</p></c:when>
            <c:otherwise>
                <form class="tn-async tn-form" data-report method="post" action="${ctx}/travel-notes/action">
                    <%@ include file="partials/travel-note-query.jspf" %>
                    <input type="hidden" name="action" value="REPORT"><input type="hidden" name="postId" value="${note.postId}"><label>신고 사유<select name="reason" required>
                        <option value="">사유 선택</option>
                        <c:forEach var="reason" items="${reasons}">
                            <option value="${reason.key}"><c:out value="${reason.value}"/></option>
                        </c:forEach>
                    </select></label>
                    <p class="tn-error" data-error="reason"></p>
                    <label>추가 설명 <small>선택 · 500자 이내</small><textarea name="detail" maxlength="500" rows="3"></textarea></label>
                    <p class="tn-error" data-error="detail"></p>
                    <p>신고 수로 자동 삭제하지 않습니다. 관리자가 내용을 확인해 처리해요.</p>
                    <p class="tn-message" data-message role="alert" tabindex="-1"></p>
                    <button class="button secondary" type="submit">신고 접수</button>
                </form>
            </c:otherwise>
        </c:choose>
    </details>
</c:if>
<c:if test="${moderation}">
    <form class="tn-async tn-form tn-report" data-moderate method="post" action="${ctx}/travel-notes/action">
        <%@ include file="partials/travel-note-query.jspf" %>
        <input type="hidden" name="action" value="MODERATE"><input type="hidden" name="postId" value="${note.postId}"><input type="hidden" name="operation" value="${note.hidden ? 'RESTORE' : 'HIDE'}"><label>관리 사유 <textarea name="moderatorNote" required maxlength="500" rows="3"></textarea></label>
        <p class="tn-error" data-error="moderatorNote"></p>
        <p class="tn-message" data-message role="alert" tabindex="-1"></p>
        <button class="button secondary" type="submit">${note.hidden ? '게시글 복구' : '게시글 숨김'}</button>
    </form>
</c:if>
<%@ include file="partials/travel-note-bottom.jspf" %>
