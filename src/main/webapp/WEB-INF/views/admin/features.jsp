<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ include file="_top.jspf" %>

<section class="adm-card is-flush" aria-labelledby="switch-title">
    <header class="adm-card-head">
        <div><h2 id="switch-title">서비스 기능</h2><p>바꾸면 서버를 다시 켜지 않아도 바로 적용되고, 재시작 후에도 유지돼요.</p></div>
    </header>
    <ul class="adm-switch-list">
        <c:forEach items="${switches}" var="row">
            <li>
                <div class="adm-switch-text">
                    <strong id="sw-${row.sw().key()}"><c:out value="${row.sw().label()}"/></strong>
                    <p><c:out value="${row.sw().description()}"/></p>
                    <small>
                        <code><c:out value="${row.sw().key()}"/></code>
                        <span class="adm-source is-${row.source() == '관리자 설정' ? 'admin' : row.source() == '.env' ? 'env' : 'default'}"><c:out value="${row.source()}"/></span>
                    </small>
                </div>
                <form class="adm-switch-form" method="post" action="${ctx}/admin/action"
                      data-confirm-title="${row.on() ? '기능 끄기' : '기능 켜기'}"
                      data-confirm="‘<c:out value='${row.sw().label()}'/>’ 기능을 ${row.on() ? '끌까요? 사용자 화면에 바로 반영돼요.' : '켤까요? 사용자 화면에 바로 반영돼요.'}"
                      data-confirm-label="${row.on() ? '끄기' : '켜기'}">
                    ${keep}<input type="hidden" name="action" value="SWITCH"><input type="hidden" name="key" value="<c:out value='${row.sw().key()}'/>">
                    <button type="submit" class="adm-switch" role="switch" aria-checked="${row.on()}" aria-labelledby="sw-${row.sw().key()}" name="value" value="${row.on() ? 'off' : 'on'}">
                        <span class="adm-switch-track" aria-hidden="true"><span class="adm-switch-thumb"></span></span>
                        <span class="adm-switch-state">${row.on() ? '켜짐' : '꺼짐'}</span>
                    </button>
                </form>
                <c:if test="${row.source() == '관리자 설정'}">
                    <form class="adm-switch-reset" method="post" action="${ctx}/admin/action">
                        ${keep}<input type="hidden" name="action" value="SWITCH"><input type="hidden" name="key" value="<c:out value='${row.sw().key()}'/>"><input type="hidden" name="value" value="default">
                        <button type="submit" class="adm-link" title="관리자 설정을 지우고 .env 값(없으면 기본값)을 따라요">.env 값으로 되돌리기</button>
                    </form>
                </c:if>
            </li>
        </c:forEach>
    </ul>
</section>

<div class="adm-grid adm-grid-main">
    <section class="adm-card is-flush" aria-labelledby="settings-title">
        <header class="adm-card-head"><div><h2 id="settings-title">서버 설정 값</h2><p>.env·환경변수·관리자 설정을 합친 실제 값 · 비밀값은 설정 여부만 표시</p></div></header>
        <div class="adm-table-wrap">
            <table class="adm-table">
                <thead><tr><th scope="col">키</th><th scope="col">값</th></tr></thead>
                <tbody>
                    <c:forEach items="${settings}" var="i"><tr><th scope="row" class="adm-mono adm-key"><c:out value="${i.label()}"/></th><td class="adm-mono adm-break"><c:out value="${i.value()}"/></td></tr></c:forEach>
                </tbody>
            </table>
        </div>
    </section>
    <section class="adm-card" aria-labelledby="order-title">
        <header class="adm-card-head"><div><h2 id="order-title">값이 정해지는 순서</h2></div></header>
        <ol class="adm-steps">
            <li><strong>관리자 설정</strong><span>이 화면에서 바꾼 값. DB에 저장돼 모든 서버에 같이 적용돼요.</span></li>
            <li><strong>환경변수</strong><span>서버를 실행할 때 지정한 값.</span></li>
            <li><strong>.env</strong><span>서버 PC의 설정 파일.</span></li>
            <li><strong>기본값</strong><span>아무 데도 없을 때 코드에 정해진 값.</span></li>
        </ol>
        <p class="adm-note">DB 주소·계정·API 키 같은 비밀값은 보안상 이 화면에서 바꿀 수 없어요. 서버 PC의 <code>.env</code>에서 바꿔 주세요.</p>
    </section>
</div>
<%@ include file="_bottom.jspf" %>
