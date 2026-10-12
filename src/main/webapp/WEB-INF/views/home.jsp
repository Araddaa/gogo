<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#fbfaf5">
    <meta name="description" content="다섯 가지 게임으로 발견하는 나만의 국내 여행. 고민은 가볍게, 여행은 감감으로.">
    <title>감감 gogo — 고민은 가볍게, 여행은 감감으로</title>
    <link rel="icon" type="image/svg+xml" href="${pageContext.request.contextPath}/assets/images/favicon.svg">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/app.css?v=20261007-merge2">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/games.css?v=20261001-character-compact-2">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/pinball.css?v=20261006-game-entry">
    <script src="${pageContext.request.contextPath}/assets/js/pinball.js?v=20261007-variety2" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/games.js?v=20261006-marble3" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/header.js?v=20261006-marble3" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/shared-rooms.js?v=5" defer></script>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/worldcup.css?v=1">
    <script src="${pageContext.request.contextPath}/assets/js/worldcup.js?v=4" defer></script>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/place-reviews.css?v=20261007-menu-composer">
    <script src="${pageContext.request.contextPath}/assets/js/place-info.js?v=20261007-menu" data-context="${pageContext.request.contextPath}" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/place-reviews.js?v=20261007-clean-composer" data-context="${pageContext.request.contextPath}" defer></script>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/travel-map.css?v=2">
    <script src="${pageContext.request.contextPath}/assets/js/travel-map.js?v=1" defer></script>
    <script src="${pageContext.request.contextPath}/assets/js/app.js?v=20261012-demo-photos" defer></script>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/assets/css/easter.css">
    <script src="${pageContext.request.contextPath}/assets/js/easter.js" data-context="${pageContext.request.contextPath}" defer></script>
    <%@ include file="partials/mascot-assets.jspf" %>
</head>
<body data-context="${pageContext.request.contextPath}">
<a class="skip-link" href="#main-content">본문으로 바로가기</a>
<c:set var="headerHome" value="true"/>
<c:set var="headerSection" value=""/>
<%@ include file="partials/header.jspf" %>
<div id="connection-error" class="connection-error" role="alert" hidden>
    <span></span><button id="retry-connection">다시 연결</button>
</div>
<main id="main-content" tabindex="-1">
    <%@ include file="partials/onboarding.jspf" %>
    <%@ include file="partials/games.jspf" %>
    <%@ include file="partials/pinball.jspf" %>
    <section id="screen-result" class="screen result-page" hidden aria-labelledby="result-title">
        <div class="result-hero" id="result-hero">
            <span class="eyebrow">FOR YOUR NEXT TRIP</span><span class="region-badge" id="result-region"></span>
            <h1 id="result-title" tabindex="-1"></h1>
            <p id="result-description"></p>
            <div class="result-tags" id="result-tags"></div>
            <span class="result-illustration" aria-hidden="true">✳</span>
        </div>
        <%@ include file="partials/worldcup.jspf" %>
        <div class="result-body">
            <div class="result-section-heading">
                <div><span class="eyebrow">CURATED SPOTS</span><h2>감감이 고른 국내 여행지</h2></div>
                <span class="score-badge" id="result-score"></span>
            </div>
            <p id="result-reason" class="result-reason"></p>
            <section id="result-tarot-reading" hidden aria-labelledby="result-tarot-heading">
                <h2 id="result-tarot-heading">세 장이 전하는 여행 이야기</h2>
                <p id="result-tarot-overall"></p>
                <div id="result-tarot-cards"></div>
                <p class="micro">카드의 상징을 연결한 여행 제안이에요.</p>
            </section>
            <div class="place-grid" id="result-places"></div>
        </div>
        <div class="result-actions">
            <a class="button secondary" href="#games">다시 발견하기</a><a class="button secondary" id="result-route" href="${pageContext.request.contextPath}/route">여행 루트 짜기 <span>↝</span></a><button class="button primary" id="save-result">로그인하고 보관하기 <span>♡</span></button>
        </div>
    </section>
    <section id="screen-archive" class="screen page archive-page" hidden aria-labelledby="archive-title">
        <div class="archive-hero">
            <div class="page-heading">
                <span class="eyebrow"><button type="button" class="egg-trigger" data-egg="archive" title="추억 사이에 숨은 작은 상자">MY ARCHIVE</button></span>
                <h1 id="archive-title" tabindex="-1">다시 가고 싶은 여행을<br><mark>차곡차곡.</mark></h1>
                <p>게임으로 발견하고 저장한 여행지를 모아봤어요.</p>
                <div class="archive-stats">
                    <div><b id="archive-count">0</b><small>저장한 여행</small></div>
                    <div><b id="archive-regions">0</b><small>새로운 지역</small></div>
                </div>
                <button type="button" id="tm-open" class="button primary tm-open" aria-controls="travel-map" aria-expanded="false">🗺️ 나의 여행 지도</button>
            </div>
            <aside class="archive-highlights" aria-label="오늘의 추천 여행지">
                <section id="archive-highlight" class="archive-highlight"></section>
            </aside>
        </div>
        <%-- 나의 여행 지도: '다녀왔어요' 여행지와 직접 표시한 시·군·구·읍면동을 지도에 색칠한다. travel-map.js가 채운다. --%>
        <section id="travel-map" class="travel-map" aria-labelledby="travel-map-title" hidden>
            <div class="tm-head">
                <div>
                    <span class="eyebrow">MY TRAVEL MAP</span>
                    <h2 id="travel-map-title">나의 여행 지도</h2>
                    <p>다녀온 곳이 색칠돼요. 시·군·구를 누르면 읍면동까지 표시할 수 있어요. 감감을 쓰기 전에 다녀온 곳도 직접 표시해 보세요.</p>
                </div>
                <div class="tm-stats">
                    <div><b id="tm-districts">0</b><small>/ <span id="tm-district-total">0</span> 시·군·구</small></div>
                    <div><b id="tm-provinces">0</b><small>/ <span id="tm-province-total">17</span> 시·도</small></div>
                    <div><b id="tm-emds">0</b><small>/ <span id="tm-emd-total">-</span> 읍면동</small></div>
                    <button type="button" class="tm-close" data-tm-close aria-label="여행 지도 닫기">✕</button>
                </div>
            </div>
            <div class="tm-progress" aria-hidden="true"><span id="tm-progress-bar"></span></div>
            <div class="tm-body">
                <div class="tm-map" id="tm-map" aria-busy="true"><p class="tm-loading">지도를 펼치는 중이에요…</p></div>
                <aside class="tm-side" aria-label="다녀온 곳 표시">
                    <form id="tm-search" class="tm-search">
                        <label for="tm-search-input">시·군·구·읍면동 이름으로 찾기</label>
                        <div>
                            <input id="tm-search-input" list="tm-district-list" placeholder="예: 강릉시, 해운대구" autocomplete="off"><button class="button primary">찾기</button>
                        </div>
                        <datalist id="tm-district-list"></datalist>
                    </form>
                    <p id="tm-status" class="tm-status" role="status"></p>
                    <div id="tm-detail" class="tm-detail"><p class="tm-hint">지도에서 시·군·구를 눌러보세요.</p></div>
                    <ul class="tm-legend"><li><i class="trip"></i>보관함의 '다녀왔어요' 여행</li><li><i class="manual"></i>직접 표시한 곳</li></ul>
                </aside>
            </div>
        </section>
        <div class="archive-tabs" role="group" aria-label="보관함 필터">
            <button data-archive-filter="all" aria-pressed="true">전체 <span id="count-all">0</span></button><button data-archive-filter="WISH" aria-pressed="false">가고 싶어요 <span id="count-wish">0</span></button><button data-archive-filter="VISITED" aria-pressed="false">다녀왔어요 <span id="count-visited">0</span></button>
        </div>
        <section id="archive-controls" class="archive-controls" aria-label="보관함 정렬과 동선 설정">
            <div class="archive-control-row archive-filter-row">
                <strong>보관한 여행지 <small id="archive-list-count"></small></strong>
                <div class="archive-control-fields">
                    <label>정렬 <select id="archive-sort">
                        <option value="recent">최근 보관순</option>
                        <option value="province">시·도 → 시·군·구순</option>
                        <option value="district">시·군·구순</option>
                        <option value="name">장소 이름순</option>
                    </select></label><label>지역 <select id="archive-area"><option value="">전체 지역</option></select></label>
                </div>
            </div>
            <div class="archive-control-row archive-trip-row">
                <div class="archive-control-fields">
                    <label>여행 기간 <select id="archive-period">
                        <option value="DAY_TRIP">당일</option>
                        <option value="ONE_NIGHT" selected>1박 2일</option>
                        <option value="TWO_NIGHTS">2박 3일</option>
                        <option value="LONG_TRIP">3박 이상</option>
                    </select></label><label>이동 수단 <select id="archive-transport"><option value="PUBLIC">대중교통</option><option value="CAR">자동차</option></select></label><label>일정 구성 <select id="archive-fill-mode">
                        <option value="SELECTED_ONLY" selected>선택한 여행지만</option>
                        <option value="AUTO_FILL">빈 일정 자동 채우기</option>
                    </select></label>
                </div>
                <div class="archive-build-action">
                    <span id="archive-selected-count" role="status">0 / 12곳 선택</span><button type="button" id="archive-route" class="button primary" disabled>동선 만들기 →</button>
                </div>
            </div>
            <div class="archive-control-footer">
                <div>
                    <button type="button" id="archive-select-all" class="text-button">현재 페이지 선택</button><button type="button" id="archive-clear-selection" class="text-button">선택 해제</button>
                </div>
                <details class="archive-control-help">
                    <summary>동선 구성 안내</summary>
                    <p>2~12곳을 선택하세요. 페이지를 바꿔도 선택은 유지돼요. 정렬은 목록 표시용이며 동선은 거리·이동시간·기간을 고려해 재배치해요. 일정에 따라 일부 장소가 제외될 수 있어요.</p>
                    <p>
                        자동 채우기는 기본 동선에서 10km 이내, 선택한 시·도 안의 관광지로 빈 일정을 보충해요. 추가 이동은 대중교통 30분·자동차 40분 이내 추정 기준이에요. 숙소·실제 환승·운영시간은 아직 반영하지 않아요.
                    </p>
                </details>
            </div>
        </section>
        <div class="place-grid" id="archive-places"></div>
        <div class="empty-state" id="archive-empty">
            <span>↗</span>
            <h2>아직 펼치지 않은 여행이 기다려요.</h2>
            <p>마음에 드는 추천 결과를 보관해 보세요.</p>
            <button class="button primary" id="archive-login" hidden>로그인하고 보관함 보기 →</button>
        </div>
        <nav id="archive-pagination" class="archive-pagination" aria-label="보관함 페이지" hidden></nav>
        <a class="button secondary" href="#games">＋ 새로운 여행 발견하기</a>
        <p class="micro">보관한 여행은 저장 당시의 추천 결과로 표시돼요.</p>
    </section>
    <section id="screen-mypage" class="screen page mypage-page" hidden aria-labelledby="mypage-title">
        <div class="page-heading">
            <span class="eyebrow">MY GOGO</span>
            <h1 id="mypage-title" tabindex="-1">나의 여행을<br><mark>한눈에.</mark></h1>
            <p>좋아하는 여행과 저장한 순간을 모아봤어요.</p>
        </div>
        <div id="mypage-guest" class="empty-state" hidden>
            <span>↗</span>
            <h2>로그인하고 나의 여행을 만나보세요.</h2>
            <p>저장한 취향과 여행 보관함을 이곳에서 확인할 수 있어요.</p>
            <button class="button primary" id="mypage-login">로그인하기 →</button>
        </div>
        <div id="mypage-content" hidden>
            <div class="mypage-grid">
                <section class="mypage-card mypage-profile" aria-labelledby="mypage-profile-title">
                    <span class="eyebrow">TRAVELER PROFILE</span>
                    <div class="mypage-identity">
                        <span class="mypage-avatar" id="mypage-avatar" aria-hidden="true"></span>
                        <div><h2 id="mypage-profile-title"><span id="mypage-nickname"></span>님의 여행</h2><p id="mypage-login-id"></p></div>
                    </div>
                    <p class="mypage-character" id="mypage-character"></p>
                    <span class="mypage-mbti" id="mypage-mbti" hidden></span>
                </section>
                <section class="mypage-card mypage-summary" aria-labelledby="mypage-summary-title">
                    <span class="eyebrow">MY JOURNEY</span>
                    <h2 id="mypage-summary-title">차곡차곡 모인 여행</h2>
                    <div class="mypage-numbers">
                        <div><b id="mypage-saved-count">0</b><small>보관한 여행</small></div>
                        <div><b id="mypage-visited-count">0</b><small>다녀온 여행</small></div>
                    </div>
                    <a class="button secondary" href="#archive">나의 보관함 보기 →</a>
                </section>
            </div>
            <section class="mypage-card mypage-preferences" aria-labelledby="mypage-preferences-title">
                <div>
                    <span class="eyebrow">YOUR TASTE</span>
                    <h2 id="mypage-preferences-title">내가 좋아하는 여행</h2>
                    <p>설정한 기본 취향을 추천에 반영해요.</p>
                </div>
                <div class="mypage-themes" id="mypage-themes"></div>
                <a class="button secondary" href="#preferences">취향 다시 설정하기 →</a>
            </section>
            <section class="mypage-card mypage-account" aria-labelledby="mypage-account-title">
                <span class="eyebrow">ACCOUNT SETTINGS</span>
                <h2 id="mypage-account-title">계정 관리</h2>
                <p>변경할 때마다 현재 비밀번호로 본인 확인을 해요.</p>
                <details>
                    <summary>아이디 변경 <span>→</span></summary>
                    <form id="change-id-form" class="mypage-account-form">
                        <label for="new-login-id">새 아이디</label><input id="new-login-id" name="newLoginId" required minlength="3" maxlength="40" pattern="[a-zA-Z0-9_]{3,40}" autocomplete="username" placeholder="영문·숫자·밑줄 3~40자"><label for="id-current-password">현재 비밀번호</label><input id="id-current-password" name="currentPassword" type="password" required autocomplete="current-password">
                        <p class="form-error" role="alert"></p>
                        <button class="button secondary" type="submit">아이디 변경하기 →</button>
                    </form>
                </details>
                <details>
                    <summary>비밀번호 변경 <span>→</span></summary>
                    <form id="change-password-form" class="mypage-account-form">
                        <label for="password-current">현재 비밀번호</label><input id="password-current" name="currentPassword" type="password" required autocomplete="current-password"><label for="password-new">새 비밀번호</label><input id="password-new" name="newPassword" type="password" required minlength="10" maxlength="128" autocomplete="new-password" placeholder="10자 이상"><label for="password-confirm">새 비밀번호 확인</label><input id="password-confirm" name="newPasswordConfirm" type="password" required minlength="10" maxlength="128" autocomplete="new-password">
                        <p class="form-error" role="alert"></p>
                        <button class="button secondary" type="submit">비밀번호 변경하기 →</button>
                        <p class="micro">변경 후 현재 기기에서 로그아웃됩니다.</p>
                    </form>
                </details>
                <details class="mypage-danger">
                    <summary>회원 탈퇴 <span>→</span></summary>
                    <form id="deactivate-account-form" class="mypage-account-form">
                        <p>탈퇴하면 계정이 비활성화되어 로그인할 수 없어요. 저장한 취향과 여행 보관함은 DB에 남으며, 이 화면에서 직접 복구할 수 없습니다.</p>
                        <label for="deactivate-current-password">현재 비밀번호</label><input id="deactivate-current-password" name="currentPassword" type="password" required autocomplete="current-password"><label for="deactivate-confirmation">확인을 위해 ‘탈퇴’를 입력해 주세요</label><input id="deactivate-confirmation" name="confirmation" required autocomplete="off" placeholder="탈퇴">
                        <p class="form-error" role="alert"></p>
                        <button class="button danger" type="submit">계정 비활성화하기</button>
                    </form>
                </details>
            </section>
        </div>
    </section>
</main>
<footer class="site-footer">
    <span><b>감감</b> gogo</span><span>우연히 만나서, 오래 기억할 여행.</span>
    <%@ include file="partials/secret-footer.jspf" %>
</footer>
<noscript><p class="noscript-note">게임과 화면 이동을 이용하려면 브라우저에서 JavaScript를 켜 주세요.</p></noscript>
<div class="toast" id="toast" role="status" hidden></div>
<dialog id="login-dialog" aria-labelledby="login-title">
    <button class="dialog-close" data-close-dialog aria-label="로그인 창 닫기">×</button><span class="brand-symbol">ㄱㄱ</span><span class="eyebrow">WELCOME TO GOGO</span>
    <h2 id="login-title">다음 여행을,<br>함께 발견해요.</h2>
    <p id="login-description">로그인하고 나만의 여행을 차곡차곡 모아보세요.</p>
    <form id="login-form">
        <label for="login-id">아이디</label><input id="login-id" name="loginId" placeholder="영문·숫자·밑줄 3~40자" required minlength="3" maxlength="40" pattern="[a-zA-Z0-9_]{3,40}" autocomplete="username">
        <label for="password">비밀번호</label><input id="password" type="password" name="password" placeholder="10자 이상 입력해 주세요" required minlength="10" maxlength="128" autocomplete="current-password">
        <div id="nickname-field" hidden>
            <label for="nickname">별명</label><input id="nickname" name="nickname" maxlength="30" placeholder="어떻게 불러드릴까요?" autocomplete="nickname">
        </div>
        <div class="login-options" id="login-options">
            <label for="remember-id"><input id="remember-id" type="checkbox">아이디 기억</label><label for="auto-login"><input id="auto-login" type="checkbox" aria-describedby="login-options-note">자동 로그인</label>
        </div>
        <p class="login-options-note" id="login-options-note">자동 로그인은 30일 동안 유지돼요. 공용 기기에서는 선택하지 마세요.</p>
        <p id="login-error" class="form-error" role="alert"></p>
        <button class="button primary" id="login-submit" type="submit">로그인 <span>→</span></button>
    </form>
    <button class="text-button" id="auth-toggle">처음 오셨나요? 회원가입</button><button class="text-button" id="continue-guest">비회원으로 계속하기</button>
</dialog>
<dialog id="account-dialog" aria-labelledby="account-title">
    <button class="dialog-close" data-close-dialog aria-label="계정 창 닫기">×</button><span class="eyebrow">MY GOGO</span>
    <h2 id="account-title"></h2>
    <p>오늘은 어떤 여행을 발견해 볼까요?</p>
    <button class="button primary" id="account-mypage">마이페이지 →</button><button class="button secondary" id="account-archive">나의 보관함 →</button><button class="text-button" id="logout">로그아웃</button>
</dialog>
<dialog id="place-dialog" class="place-dialog" aria-labelledby="place-dialog-title">
    <button class="dialog-close" data-close-dialog aria-label="여행지 상세 닫기">×</button>
    <div id="place-detail"></div>
</dialog>
</body>
</html>
