<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ include file="_top.jspf" %>
<c:set var="report" value="${schemaReport}"/>

<div class="adm-tiles adm-schema-tiles">
    <div class="adm-tile"><span>설계된 테이블</span><strong>${fn:length(schema.tables())}개</strong></div>
    <div class="adm-tile"><span>DB에 있는 테이블</span><strong><c:choose><c:when test="${empty report}">확인 못 함</c:when><c:otherwise>${report.present()}개</c:otherwise></c:choose></strong></div>
    <div class="adm-tile"><span>전체 행 수 (추정)</span><strong><c:choose><c:when test="${empty report}">—</c:when><c:otherwise>약 <fmt:formatNumber value="${report.rows()}"/></c:otherwise></c:choose></strong></div>
    <div class="adm-tile"><span>데이터 + 인덱스 용량</span><strong><c:out value="${empty report ? '—' : schemaBytes}"/></strong></div>
    <div class="adm-tile ${not empty report and report.differences() > 0 ? 'is-warn' : ''}"><span>설계와 다른 곳</span><strong><c:choose><c:when test="${empty report}">—</c:when><c:otherwise>${report.differences()}건</c:otherwise></c:choose></strong></div>
</div>

<c:if test="${not empty report and report.differences() > 0}">
    <section class="adm-card adm-schema-drift" aria-labelledby="drift-title">
        <header class="adm-card-head"><div><h2 id="drift-title">설계와 다른 곳</h2><p>카탈로그(<code>db/schema-catalog.json</code>)와 실제 DB의 <code>information_schema</code>를 비교한 결과예요. 읽기만 하고 DB는 바꾸지 않아요.</p></div></header>
        <ul class="adm-schema-diff">
            <c:forEach items="${report.tables()}" var="e">
                <c:if test="${not e.value.exists()}">
                    <li><span class="adm-badge is-warn">테이블 없음</span> <code>${e.key}</code>
                        <c:forEach items="${schema.tables()}" var="t"><c:if test="${t.name() == e.key and t.domain() == 'note'}"> · 여행 팁 게시판 마이그레이션(<code>db/migrations/20261006_travel_notes.sql</code>)을 아직 적용하지 않았어요.</c:if></c:forEach>
                    </li>
                </c:if>
                <c:forEach items="${e.value.missingColumns()}" var="name"><li><span class="adm-badge is-warn">컬럼 없음</span> <code>${e.key}.${name}</code> · 설계에는 있지만 DB에 없어요.</li></c:forEach>
                <c:forEach items="${e.value.extraColumns()}" var="name"><li><span class="adm-badge">설명 없는 컬럼</span> <code>${e.key}.${name}</code> · DB에는 있지만 카탈로그에 설명이 없어요.</li></c:forEach>
            </c:forEach>
            <c:forEach items="${report.extraTables()}" var="name"><li><span class="adm-badge">설명 없는 테이블</span> <code>${name}</code> · DB에는 있지만 카탈로그에 없어요.</li></c:forEach>
        </ul>
    </section>
</c:if>

<section class="adm-card is-flush adm-erd" aria-labelledby="erd-title">
    <header class="adm-card-head">
        <div>
            <h2 id="erd-title">관계도 (ERD)</h2>
            <p>테이블을 누르면 연결된 테이블만 강조하고 오른쪽에 상세 설명을 보여 줘요. 빈 곳을 끌면 화면이 움직여요.</p>
        </div>
        <div class="adm-erd-key" aria-label="선 모양 안내">
            <span><svg viewBox="0 0 46 12" aria-hidden="true"><path d="M0 6h34M34 6l12-6M34 6h12M34 6l12 6M36 0v12"/></svg>1 : N</span>
            <span><svg viewBox="0 0 46 12" aria-hidden="true"><path d="M0 6h46M39 0v12M43 0v12"/></svg>1 : 1</span>
            <span><svg viewBox="0 0 46 12" aria-hidden="true"><path d="M0 6h46" stroke-dasharray="5 4"/></svg>외래 키 없는 참조</span>
        </div>
    </header>
    <div class="adm-erd-tools">
        <label class="adm-search">
            <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4.5 4.5"/></svg>
            <input type="search" id="erd-search" placeholder="테이블·컬럼 이름 (예: USER_ID, 후기)" aria-label="테이블 또는 컬럼 찾기" autocomplete="off">
        </label>
        <div class="adm-erd-domains" id="erd-domains" role="group" aria-label="영역별 보기"></div>
        <div class="adm-erd-zoom">
            <button type="button" class="adm-btn is-ghost is-sm" id="erd-zoom-out" aria-label="축소">−</button>
            <button type="button" class="adm-btn is-ghost is-sm" id="erd-zoom-fit" title="화면 폭에 맞추기">100%</button>
            <button type="button" class="adm-btn is-ghost is-sm" id="erd-zoom-in" aria-label="확대">+</button>
        </div>
    </div>
    <div class="adm-erd-body">
        <div class="adm-erd-view" id="erd-view" tabindex="0" aria-label="테이블 관계도">
            <div class="adm-erd-sizer" id="erd-sizer"><div class="adm-erd-canvas" id="erd-canvas"></div></div>
            <noscript><div class="adm-empty">관계도는 자바스크립트가 켜져 있어야 보여요. 아래 테이블 설명은 그대로 볼 수 있어요.</div></noscript>
        </div>
        <aside class="adm-erd-detail" id="erd-detail" aria-live="polite">
            <div class="adm-empty">관계도나 아래 목록에서 테이블을 고르면 컬럼, 키, 쓰이는 화면과 코드가 여기에 나와요.</div>
        </aside>
    </div>
</section>

<section class="adm-card adm-schema-ref" aria-labelledby="ref-title">
    <header class="adm-card-head"><div><h2 id="ref-title">테이블 설명</h2><p>영역별 전체 목록 · 펼치면 컬럼 설명까지 볼 수 있어요</p></div></header>
    <c:forEach items="${schema.domains()}" var="d">
        <div class="adm-schema-domain" data-domain="${d.key()}">
            <h3><i aria-hidden="true"></i><c:out value="${d.name()}"/></h3>
            <p><c:out value="${d.description()}"/></p>
            <c:forEach items="${schema.tables()}" var="t">
                <c:if test="${t.domain() == d.key()}">
                    <c:set var="live" value="${empty report ? null : report.tables()[t.name()]}"/>
                    <details class="adm-schema-table" id="table-${t.name()}">
                        <summary>
                            <code>${t.name()}</code>
                            <span><c:out value="${t.label()}"/></span>
                            <c:choose>
                                <c:when test="${empty live}"></c:when>
                                <c:when test="${not live.exists()}"><span class="adm-badge is-warn">DB에 없음</span></c:when>
                                <c:otherwise><span class="adm-badge">약 <fmt:formatNumber value="${live.rows()}"/>행</span></c:otherwise>
                            </c:choose>
                            <button type="button" class="adm-btn is-ghost is-sm" data-erd-show="${t.name()}">관계도에서 보기</button>
                        </summary>
                        <div class="adm-schema-table-body">
                            <p class="adm-schema-summary"><c:out value="${t.summary()}"/></p>
                            <dl class="adm-schema-meta">
                                <div><dt>쓰이는 곳</dt><dd><c:forEach items="${t.features()}" var="x" varStatus="s"><c:out value="${x}"/><c:if test="${not s.last}"> · </c:if></c:forEach></dd></div>
                                <div><dt>읽고 쓰는 코드</dt><dd><c:forEach items="${t.code()}" var="x" varStatus="s"><code><c:out value="${x}"/></code><c:if test="${not s.last}"> </c:if></c:forEach></dd></div>
                                <div><dt>정의된 파일</dt><dd><code><c:out value="${t.file()}"/></code></dd></div>
                            </dl>
                            <div class="adm-table-wrap">
                                <table class="adm-table adm-schema-cols">
                                    <thead><tr><th scope="col">컬럼</th><th scope="col">타입</th><th scope="col">NULL</th><th scope="col">설명</th></tr></thead>
                                    <tbody>
                                        <c:forEach items="${t.columns()}" var="col">
                                            <tr>
                                                <td class="adm-mono adm-nowrap"><c:if test="${col.pk()}"><span class="adm-colkey is-pk">PK</span> </c:if><c:if test="${not empty col.references()}"><span class="adm-colkey is-fk">FK</span> </c:if>${col.name()}</td>
                                                <td class="adm-mono adm-nowrap"><c:out value="${col.type()}"/></td>
                                                <td class="adm-nowrap">${col.notNull() ? 'NOT NULL' : '허용'}</td>
                                                <td><c:if test="${not empty col.references()}"><span class="adm-schema-ref-to">→ <code>${col.references()}</code><c:if test="${col.oneToOne()}"> (1:1)</c:if><c:if test="${col.logical()}"> (외래 키 없음)</c:if></span> </c:if><c:out value="${col.description()}"/><c:if test="${col.unique()}"> <span class="adm-badge">UNIQUE 구성</span></c:if></td>
                                            </tr>
                                        </c:forEach>
                                    </tbody>
                                </table>
                            </div>
                            <c:if test="${not empty t.notes()}">
                                <ul class="adm-schema-notes"><c:forEach items="${t.notes()}" var="n"><li><c:out value="${n}"/></li></c:forEach></ul>
                            </c:if>
                        </div>
                    </details>
                </c:if>
            </c:forEach>
        </div>
    </c:forEach>
</section>

<script type="application/json" id="schema-data">${schemaJson}</script>
<script src="${ctx}/assets/js/admin-schema.js?v=20261012-schema" defer></script>
<%@ include file="_bottom.jspf" %>
