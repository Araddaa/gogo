'use strict';

(() => {
    const $ = (selector, root = document) => root.querySelector(selector);
    const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
    const context = document.body.dataset.context;
    const invitationReturn = sharedInvitationReturn(location.hash, context);
    let invitationLoginShown = false;
    function sharedInvitationReturn(hash, contextPath) {
        if (!hash.startsWith('#shared-login=')) return null;
        try {
            const target = new URL(decodeURIComponent(hash.slice('#shared-login='.length)), location.origin);
            const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
            const token = new URLSearchParams(target.hash.slice(1)).get('edit');
            if (target.origin !== location.origin || target.pathname !== contextPath + '/shared-trip'
                || !uuid.test(target.searchParams.get('room') || '') || (token !== null && !uuid.test(token))) return null;
            return target.pathname + '?room=' + encodeURIComponent(target.searchParams.get('room'))
                + (token ? '#edit=' + encodeURIComponent(token) : '');
        } catch { return null; }
    }
    const themes = [
        ['NATURE', '자연', '산과 숲에서 충전', '▲', 'nature'],
        ['CITY', '도시', '새로운 동네 탐험', '▥', 'city'],
        ['SEA', '바다', '파도와 수평선', '≈', 'sea'],
        ['FOOD', '음식', '지역 맛집 도장 깨기', '◉', 'food'],
        ['CAFE', '카페', '분위기 좋은 공간', '☕', 'cafe'],
        ['CULTURE', '문화', '전시와 역사 산책', '▥', 'culture'],
        ['ACTIVITY', '활동', '몸으로 즐기는 체험', '✳', 'activity'],
        ['RELAX', '휴식', '아무것도 안 하기', '☁', 'relax']
    ];
    const themeNames = Object.fromEntries(themes.map(([id, label]) => [id, label]));
    const gameNames = { DART: '다트 여행 지도', ROULETTE: '지역 룰렛', MBTI: '성향 테스트', TAROT: '여행 타로', SLOT: '여행 슬롯' };
    // 여행 성향 검사 결과를 심리 진단이 아닌 여행 이야기로 표현한다.
    const travelCharacters = {
        ESTJ: '도시의 이야기를 읽는 여행자', ESTP: '골목 끝 바다를 찾는 여행자',
        ESFJ: '한 도시의 맛을 모으는 여행자', ESFP: '도시의 오후를 즐기는 여행자',
        ENTJ: '움직이며 문화를 만나는 여행자', ENTP: '파도 너머로 향하는 여행자',
        ENFJ: '길 위의 맛을 찾는 여행자', ENFP: '카페를 따라 걷는 여행자',
        ISTJ: '오래된 이야기에 쉬어 가는 여행자', ISTP: '파도 곁에 머무는 여행자',
        ISFJ: '따뜻한 한 끼를 품는 여행자', ISFP: '작은 카페에 머무는 여행자',
        INTJ: '숲길의 이야기를 찾는 여행자', INTP: '숲과 바다 사이를 걷는 여행자',
        INFJ: '풍경과 한 끼를 기억하는 여행자', INFP: '초록빛 쉼표를 찾는 여행자'
    };
    // Pool: five questions per EI / SN / TF / JP axis. The game draws three per axis.
    const questions = [
        ['여행지에서 처음 만난 사람들과, 나는?', '먼저 말을 걸며 이야기를 나눈다', '혼자 풍경을 느끼는 시간이 좋다'],
        ['충전이 필요한 주말, 더 끌리는 여행은?', '친구들과 활기차게 돌아다니기', '나만의 조용한 시간을 즐기기'],
        ['새로운 동네에 도착했다면?', '사람들이 모이는 거리를 찾아간다', '한적한 골목부터 걸어본다'],
        ['게스트하우스에서 저녁 모임에 초대받았다면?', '다른 여행자들과 어울리며 이야기를 나눈다', '내 공간에서 하루를 조용히 정리한다'],
        ['멋진 풍경을 마주한 순간, 더 하고 싶은 것은?', '누군가와 감탄을 나누며 함께 즐기기', '혼자 충분히 바라보며 마음에 담기'],
        ['여행지를 고를 때 먼저 보는 것은?', '구체적인 동선과 편의시설', '그곳에서 상상되는 새로운 경험'],
        ['기억에 오래 남는 여행 이야기는?', '직접 맛본 음식과 눈앞의 풍경', '그 여행에서 떠오른 생각과 영감'],
        ['처음 보는 장소를 발견하면?', '어떤 곳인지 안내문부터 읽는다', '이곳에 담긴 이야기를 상상한다'],
        ['오래된 건물 앞에서 내 시선이 머무는 곳은?', '벽돌의 질감과 창문의 모양 같은 세부 모습', '이곳에서 살았을 사람들의 이야기'],
        ['여행을 마치고 한 장의 기록을 남긴다면?', '다녀온 장소와 맛본 음식을 자세히 적는다', '여행에서 떠오른 생각과 의미를 적는다'],
        ['여행 계획이 갑자기 바뀐다면?', '가능한 대안을 비교해 결정한다', '함께 간 사람들의 마음부터 살핀다'],
        ['친구에게 여행지를 추천한다면?', '교통과 장점을 정리해서 설명한다', '내가 느꼈던 감동을 전한다'],
        ['둘 중 하나만 갈 수 있다면?', '시간을 효율적으로 쓸 수 있는 곳', '왠지 더 마음이 끌리는 곳'],
        ['동행과 가고 싶은 장소가 다를 때, 나는?', '이동 시간과 비용을 비교해 합리적으로 정한다', '서로 왜 가고 싶은지 마음을 먼저 들어본다'],
        ['친구가 여행 중 실수해서 속상해한다면?', '지금 해결할 수 있는 방법부터 함께 찾는다', '속상한 마음부터 들어주고 다독인다'],
        ['여행 전날 밤의 나는?', '일정과 준비물을 한 번 더 확인한다', '큰 방향만 정하고 내일을 기대한다'],
        ['예약한 카페로 가는 길에 멋진 골목이 보이면?', '계획대로 카페에 먼저 간다', '골목을 구경하고 일정을 바꾼다'],
        ['가장 편안한 여행의 모습은?', '하루의 동선이 정해져 있는 여행', '그날의 기분에 따라 움직이는 여행'],
        ['인기 있는 식당을 가보고 싶다면?', '미리 예약하고 방문 시간을 정해 둔다', '근처에 갔을 때 상황을 보고 들른다'],
        ['여행 마지막 날, 시간이 두 시간 남았다면?', '미리 정해 둔 마지막 코스를 마무리한다', '그때 눈에 들어오는 곳으로 발걸음을 옮긴다']
    ];
    const conditionFields = [
        ['periodCode', '기간', [['DAY_TRIP', '당일'], ['ONE_NIGHT', '1박 2일'], ['TWO_NIGHTS', '2박 3일'], ['LONG_TRIP', '3박 이상']], 'ONE_NIGHT'],
        ['companionCode', '동행', [['SOLO', '혼자'], ['COUPLE', '연인'], ['FRIENDS', '친구'], ['FAMILY', '가족'], ['PET', '반려동물']], 'FRIENDS'],
        ['budgetCode', '현지 예산 · 1인', [['UNDER_100K', '10만원 이하'], ['UNDER_200K', '10~20만원'], ['UNDER_400K', '20~40만원'], ['OVER_400K', '40만원 이상']], 'UNDER_200K'],
        ['theme', '여행 테마', [['', '전체'], ...themes.map(([id, label]) => [id, label])], ''],
        ['travelStyleCode', '여행 스타일', [['BUSY', '빼곡하게'], ['BALANCED', '균형 있게'], ['RELAXED', '느긋하게']], 'BALANCED'],
        ['transportCode', '이동 방식', [['PUBLIC', '대중교통'], ['CAR', '자차'], ['RENTAL', '렌터카'], ['ANY', '상관없음']], 'PUBLIC']
    ];
    let csrf = '', user = null, admin = false, catalog = { regions: [], provinces: [], cards: {} }, current = '', arcade = null;
    let ready = false, result = null, savedItems = [], archiveFilter = 'all', savedResultId = null, worldcup = null;
    let register = false, afterLogin = null, toastTimer;
    const archiveSelection = new Set();
    let archiveVisible = [], archivePage = 0, archivePageKey = '';
    const heroSlides = [
        { region:'부산', title:'부산의 골목에서', index:'01 — BUSAN, KOREA', image:`${context}/assets/images/busan-village.jpg`, alt:'부산의 알록달록한 산복마을 풍경', tone:'light' },
        { region:'서울', title:'서울의 밤거리에서', index:'02 — SEOUL, KOREA', image:'https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a1/Seoul%2C_South_Korea_%28Unsplash%29.jpg/1920px-Seoul%2C_South_Korea_%28Unsplash%29.jpg', alt:'밤에 빛나는 서울 도심 풍경', credit:'Alexandre Chambon · CC0', source:'https://commons.wikimedia.org/wiki/File:Seoul,_South_Korea_(Unsplash).jpg', tone:'light' },
        { region:'제주', title:'제주의 푸른 해안에서', index:'03 — JEJU, KOREA', image:'https://thumb.wikimedia.org/wikipedia/commons/thumb/f/fc/Seongsan_Ilchulbong_01.jpg/1920px-Seongsan_Ilchulbong_01.jpg', alt:'제주 성산일출봉과 해안 풍경', credit:'Bernard Gagnon · CC0', source:'https://commons.wikimedia.org/wiki/File:Seongsan_Ilchulbong_01.jpg', tone:'dark' },
        { region:'경주', title:'경주의 오래된 시간 속에서', index:'04 — GYEONGJU, KOREA', image:'https://thumb.wikimedia.org/wikipedia/commons/thumb/7/73/Bulguksa_Temple%2C_Gyeongju_-_Bulguska2632.jpg/1920px-Bulguksa_Temple%2C_Gyeongju_-_Bulguska2632.jpg', alt:'경주 불국사 경내 풍경', credit:'lumoplank · CC0', source:'https://commons.wikimedia.org/wiki/File:Bulguksa_Temple,_Gyeongju_-_Bulguska2632.jpg', tone:'dark' }
    ];
    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
    let heroIndex = 0, heroTimer = null, heroBusy = false;
    const failedHeroSlides = new Set();

    function startHeroCarousel() {
        if (heroTimer || current !== 'start' || document.hidden || reducedMotion.matches) return;
        heroTimer = window.setInterval(advanceHero, 7000);
    }
    function stopHeroCarousel() { window.clearInterval(heroTimer); heroTimer = null; }
    async function advanceHero() {
        if (heroBusy || current !== 'start' || document.hidden) return;
        let nextIndex = (heroIndex + 1) % heroSlides.length;
        while (failedHeroSlides.has(nextIndex) && nextIndex !== heroIndex) nextIndex = (nextIndex + 1) % heroSlides.length;
        if (nextIndex === heroIndex) { stopHeroCarousel(); return; }
        heroBusy = true;
        const slide = heroSlides[nextIndex];
        try {
            const preload = new Image();
            preload.src = slide.image;
            await preload.decode();
            if (current !== 'start' || document.hidden) { heroBusy = false; return; }
            const visual = $('#hero-visual');
            const oldPhoto = $('.hero-photo.is-active', visual);
            const newPhoto = $('.hero-photo:not(.is-active)', visual);
            newPhoto.src = slide.image;
            newPhoto.alt = slide.alt;
            newPhoto.removeAttribute('aria-hidden');
            visual.classList.add('is-changing');
            newPhoto.classList.add('is-active');
            oldPhoto.classList.remove('is-active');
            oldPhoto.setAttribute('aria-hidden', 'true');
            heroIndex = nextIndex;
            window.setTimeout(() => {
                $('#hero-region-name').textContent = `${slide.region} 어때요?`;
                $('#hero-next').setAttribute('aria-label', `다음 지역 사진 보기 · 현재 ${slide.region}`);
                $('#hero-photo-index').textContent = slide.index;
                $('#screen-start').dataset.photoTone = slide.tone;
                const credit = $('#hero-photo-credit');
                credit.hidden = !slide.source;
                if (slide.source) { credit.href = slide.source; credit.textContent = `사진: ${slide.credit}`; }
                visual.classList.remove('is-changing');
            }, reducedMotion.matches ? 0 : 300);
            window.setTimeout(() => { heroBusy = false; }, reducedMotion.matches ? 0 : 1200);
        } catch { failedHeroSlides.add(nextIndex); heroBusy = false; } // Keep the current photo and caption if the next image cannot load.
    }

    function node(tag, className, text) {
        const el = document.createElement(tag);
        if (className) el.className = className;
        if (text !== undefined) el.textContent = text;
        return el;
    }
    function notify(message) {
        clearTimeout(toastTimer); $('#toast').textContent = message; $('#toast').hidden = false;
        toastTimer = setTimeout(() => { $('#toast').hidden = true; }, 5000);
    }
    async function api(path, body) {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 25000);
        try {
            const response = await fetch(`${context}/api${path}`, {
                method: body === undefined ? 'GET' : 'POST', credentials: 'same-origin', signal: controller.signal,
                headers: body === undefined ? {} : { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
                body: body === undefined ? undefined : JSON.stringify(body)
            });
            let data;
            try { data = await response.json(); } catch { throw new Error('서버 응답을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.'); }
            if (!response.ok) {
                const error = new Error(data.message || '요청을 처리하지 못했어요. 다시 시도해 주세요.');
                error.status = response.status;
                if (response.status === 401) { user = null; updateAccount(); }
                if (response.status === 403) {
                    ready = false;
                    $('#connection-error span').textContent = '세션이 만료됐어요. 다시 연결한 후 진행해 주세요.';
                    $('#connection-error').hidden = false;
                }
                throw error;
            }
            return data;
        } catch (error) {
            if (error.name === 'AbortError') throw new Error('응답 시간이 길어지고 있어요. 연결을 확인하고 다시 시도해 주세요.');
            throw error;
        } finally { clearTimeout(timeout); }
    }
    async function action(button, callback) {
        if (button.disabled) return;
        button.disabled = true;
        try { await callback(); } catch (error) { notify(error.message); }
        finally { button.disabled = false; }
    }
    function go(screen) { if (location.hash === `#${screen}`) route(); else location.hash = screen; }
    function route() {
        let screen = location.hash.slice(1) || 'start';
        if (screen === 'main-content') { $('#main-content').focus(); return; }
        if (screen === 'dart' || screen === 'tarot') { location.replace(`${context}/${screen}`); return; } // 다트·타로는 서버 렌더링 JSP 페이지
        if (!$(`#screen-${CSS.escape(screen)}`)) screen = 'start';
        if (screen === 'result' && !result) screen = 'games';
        current = screen;
        if (screen === 'start') startHeroCarousel(); else stopHeroCarousel();
        $$('.screen').forEach(el => { el.hidden = el.id !== `screen-${screen}`; });
        arcade?.enter(screen);
        if (screen === 'archive') loadArchive();
        if (screen === 'mypage') loadMyPage();
        document.title = `${({ start:'고민은 가볍게, 여행은 감감으로', preferences:'취향 설정', conditions:'여행 조건', games:'여행 발견하기', dart:'지도 다트', pinball:'마블 룰렛', roulette:'지역 룰렛', mbti:'여행 성향 테스트', tarot:'여행 타로', result:'추천 결과', archive:'나의 보관함', mypage:'마이페이지' })[screen]} · 감감 gogo`;
        window.scrollTo({ top: 0, behavior: 'instant' });
        window.GogoHeader?.reset(screen);
        $(`#screen-${screen} h1`)?.focus({ preventScroll: true });
    }
    function preferences() { return Object.fromEntries(themes.map(([id]) => [id, $(`input[name="preference"][value="${id}"]`).checked ? 2 : 0])); }
    function updatePreferences() {
        const count = $$('input[name="preference"]:checked').length;
        $('#preference-count').textContent = count; $('#preferences-next').disabled = count < 3;
    }
    function condition() {
        const form = new FormData($('#conditions-form'));
        return { ...Object.fromEntries(conditionFields.map(([name]) => [name, form.get(name) || ''])), provinceCode:form.get('provinceCode') || '', excludedProvinceCodes:form.getAll('excludeProvince') };
    }
    function payload() { return { sessionPreference: preferences(), tripCondition: condition() }; }
    function marbleConditionSummary() {
        const c=condition(), parts=[catalog.provinces.find(p=>p.code===c.provinceCode)?.name || '전국'];
        for(const [key,label,options] of conditionFields) parts.push(label+': '+(options.find(([value])=>value===c[key])?.[1] || '전체'));
        const excluded=catalog.provinces.filter(p=>(c.excludedProvinceCodes||[]).includes(p.code)).map(p=>p.name);
        if(excluded.length)parts.push('제외: '+excluded.join(', '));
        const tastes=themes.filter(([id])=>preferences()[id]>0).map(([,name])=>name);
        parts.push('추천 취향: '+(tastes.join(', ')||'미선택'));
        return parts;
    }
    function hasTravelRegion(c) {
        const excluded = new Set(c.excludedProvinceCodes || []);
        if (c.provinceCode) return !excluded.has(c.provinceCode);
        return catalog.provinces.some(p => !excluded.has(p.code));
    }
    function warnEmptyTravelRegion(c) {
        if (hasTravelRegion(c)) return false;
        notify('오늘은 집에 있을까요? 🏠 여행할 지역을 하나 이상 남겨주세요.');
        return true;
    }
    function renderChoices(name, label, options, selected, multiple = false) {
        const fieldset = node('fieldset'); fieldset.append(node('legend', '', label));
        const choices = node('div', `choices${multiple ? ' exclusions' : ''}`);
        for (const [value, text] of options) {
            const labelEl = node('label'); const input = node('input'); input.type = multiple ? 'checkbox' : 'radio'; input.name = name; input.value = value;
            input.checked = multiple ? selected.map(String).includes(String(value)) : value === selected;
            labelEl.append(input, document.createTextNode(text)); choices.append(labelEl);
        }
        fieldset.append(choices); return fieldset;
    }
    function initForms() {
        for (const [id, title, description, glyph, css] of themes) {
            const label = node('label', `preference-card ${css}`), input = node('input'); input.type = 'checkbox'; input.name = 'preference'; input.value = id;
            const copy = node('span', 'card-copy'); copy.append(node('strong', '', title), node('small', '', description));
            const art = node('span', 'preference-art', glyph); art.setAttribute('aria-hidden', 'true'); if (id === 'NATURE' || id === 'SEA') art.append(node('i', '', glyph));
            label.append(input, copy, node('span', 'selection-mark'), art); $('#preference-grid').append(label);
        }
        for (const [name, label, options, selected] of conditionFields) $('#conditions-form').append(renderChoices(name, label, options, selected));
    }
    function restoreForm(session) {
        if (session.preferences) for (const [key, value] of Object.entries(session.preferences)) { const input = $(`input[name="preference"][value="${CSS.escape(key)}"]`); if (input) input.checked = value > 0; }
        if (session.tripCondition) for (const [name, value] of Object.entries(session.tripCondition)) { if (typeof value !== 'string') continue; const input = $(`input[name="${CSS.escape(name)}"][value="${CSS.escape(value)}"]`); if (input) input.checked = true; }
        updatePreferences();
    }
    function updateMapAvailability() { arcade?.refresh(); }
    function renderCatalog(savedCondition={}) {
        $('#exclude-field')?.remove();$('#province-field')?.remove();
        const choices=catalog.provinces.map(p=>[p.code,p.name]);
        const area=renderChoices('provinceCode','여행 지역',[['','전국'],...choices],savedCondition.provinceCode||'');
        area.id='province-field';$('#conditions-form').prepend(area);
        const excludes=renderChoices('excludeProvince','제외 지역 · 이번 여행에서 빼고 싶은 곳',choices,savedCondition.excludedProvinceCodes||[],true);
        excludes.id='exclude-field';$('#conditions-form').append(excludes);
        $('#coverage-summary').textContent='전국 '+catalog.provinces.length+'개 여행 지역 · '+catalog.placeCount+'곳의 발견';
        arcade?.refresh();
    }
    async function initialize() {
        $('#retry-connection').disabled = true;
        try {
            const session = await api('/session'); csrf = session.csrfToken; user = session.user; admin = Boolean(session.admin);
            restoreForm(session); updateAccount();
            if (invitationReturn) {
                if (user) { location.replace(invitationReturn); return; }
                if (!invitationLoginShown) {
                    invitationLoginShown = true;
                    openLogin(() => location.replace(invitationReturn));
                    $('#login-title').textContent = '로그인하고 함께 여행에 참여하세요.';
                }
            }
            catalog = await api('/catalog'); renderCatalog(session.tripCondition || {}); restoreForm(session); updateMapAvailability();
            if (session.lastRecommendation && !result) { result = session.lastRecommendation; renderResult(result); }
            ready = true; $('#connection-error').hidden = true;
            arcade?.refresh();
            if (location.hash === '#result' && result) route();
            if (current === 'archive') await loadArchive();
            if (current === 'mypage') await loadMyPage();
        } catch (error) {
            ready = false; $('#connection-error span').textContent = error.message; $('#connection-error').hidden = false;
        } finally { $('#retry-connection').disabled = false; }
    }
    function updateAccount() {
        window.dispatchEvent(new Event('gogo-session-changed'));
        $('#profile-initial').textContent = user ? user.nickname.slice(0,1) : '손';
        $('#profile-label').textContent = user ? `${user.nickname}님` : '로그인';
        $('#profile-button').setAttribute('aria-label',user ? '내 계정' : '로그인');
        const adminLink = document.getElementById('nav-admin'); if (adminLink) adminLink.hidden = !(user && admin);
        $('#start-login').textContent = user ? '나의 여행 시작하기 →' : '로그인하고 시작하기 →';
        $('#start-guest').hidden = Boolean(user);
        $('#save-result').textContent = savedResultId ? '보관한 여행 보기 →' : user ? '여행 보관하기 ♡' : '로그인하고 보관하기 ♡';
        // 보관함에서 연 결과는 그 보관 항목으로, 방금 받은 결과는 세션의 추천으로 루트를 짠다 (/route JSP).
        $('#result-route').href = `${context}/route${savedResultId ? `?saved=${savedResultId}` : ''}`;
        worldcup?.setResult(result);
    }
    function openLogin(callback) {
        afterLogin = callback; register = false; setAuthMode(); $('#login-dialog').showModal();
    }
    function rememberedLoginId() {
        try {
            const value = localStorage.getItem('gogo-remembered-login-id') || '';
            return /^[a-z0-9_]{3,40}$/.test(value) ? value : '';
        } catch (_) { return ''; }
    }
    function rememberLoginId(loginId, remember) {
        try {
            if (remember && /^[a-z0-9_]{3,40}$/.test(loginId)) localStorage.setItem('gogo-remembered-login-id', loginId);
            else localStorage.removeItem('gogo-remembered-login-id');
        } catch (_) { /* Storage can be disabled; signing in must still work. */ }
    }
    function setAuthMode() {
        $('#login-form').reset(); $('#login-error').textContent = ''; $('#nickname-field').hidden = !register; $('#nickname').required = register;
        const rememberedId = register ? '' : rememberedLoginId();
        $('#login-id').value = rememberedId;
        $('#remember-id').checked = !!rememberedId;
        $('#auto-login').checked = false;
        $('#login-options').hidden = register;
        $('#login-options-note').hidden = register;
        $('#password').autocomplete = register ? 'new-password' : 'current-password';
        $('#login-title').textContent = register ? '반가워요, 새로운 여행자님.' : '다음 여행을, 함께 발견해요.';
        $('#login-submit').textContent = register ? '회원가입하고 시작하기 →' : '로그인 →';
        $('#auth-toggle').textContent = register ? '이미 계정이 있나요? 로그인' : '처음 오셨나요? 회원가입';
    }
    function requestRecommendation(gameType, gamePayload) { return api('/recommendations', { ...payload(), gameType, gamePayload }); }
    function placeLocation(place) {
        const province=place.provinceName||(place.source?.sourceCode==='VISIT_BUSAN'?'부산':place.address?.split(' ')[0])||'국내';
        return place.regionName&&place.regionName!==province?province+' · '+place.regionName:province;
    }
    function art(place, game) {
        const scene = place.themes?.includes('SEA') ? 'SEA' : place.themes?.[0] || 'NATURE';
        const container = node('span',`place-art scene-${scene}`); container.setAttribute('role','img'); container.setAttribute('aria-label','여행 테마 일러스트');
        container.append(node('span','art-sun'),node('span','art-land'),node('span','art-detail'));
        if (typeof place.imageUrl === 'string' && place.imageUrl.length <= 2048) {
            try {
                const url = new URL(place.imageUrl);
                if (url.protocol === 'https:' && !url.username && !url.password) {
                    const photo = node('img','place-photo');
                    photo.alt = ''; photo.loading = 'lazy'; photo.decoding = 'async'; photo.referrerPolicy = 'no-referrer';
                    photo.addEventListener('load',() => { container.classList.add('has-photo'); container.setAttribute('aria-label',`${place.name} 대표 사진`); });
                    photo.addEventListener('error',() => photo.remove());
                    photo.src = url.href;
                    container.append(photo);
                    if (place.imageCopyrightCode === 'Type3') container.classList.add('photo-type3');
                    if (place.source?.sourceCode === 'KTO_TOURAPI') container.append(node('span','photo-credit','사진: 한국관광공사'));
                }
            } catch (_) { /* 잘못된 사진 주소는 기본 일러스트로 표시한다. */ }
        }
        container.append(node('span','place-art-label',`KOREA · ${placeLocation(place)}`));
        if (game) container.append(node('span','card-game-label',gameNames[game] || '여행 추천')); return container;
    }
    function placeCard(place, snapshot, entry) {
        const article = node('article','place-card'), button = node('button','place-card-open'); button.setAttribute('aria-label',`${place.name} 상세 보기`);
        button.append(art(place, snapshot.gameType));
        const info = node('span','place-info'); info.append(node('small','',placeLocation(place)),node('strong','',place.name),node('span','',place.reasons?.[0] || place.address));
        const tags = node('span','place-themes'); (place.themes || []).forEach(t => tags.append(node('i','',`#${themeNames[t] || t}`))); info.append(tags);
        if (entry) {
            const stats=entry.reviewStats;info.append(node('span','archive-rating',stats?.count>0?`★ ${Number(stats.average).toFixed(1)} · 후기 ${stats.count}개`:'☆ 아직 후기가 없어요'));
            info.append(node('span','saved-date',`저장일 ${entry.savedAt.slice(0,10).replaceAll('-','. ')} · ${entry.visitStatus === 'VISITED' ? '다녀왔어요' : '가고 싶어요'}`));
        }
        button.append(info); button.addEventListener('click',() => showPlace(place,snapshot,entry)); article.append(button);
        if (entry) {
            const selectLabel=node('label','archive-route-select'),select=node('input');select.type='checkbox';
            select.checked=archiveSelection.has(String(entry.savedId));select.setAttribute('aria-label',place.name+' 동선에 포함');
            select.addEventListener('change',()=>{
                if(select.checked&&archiveSelection.size>=12){select.checked=false;notify('동선은 최대 12곳까지 선택할 수 있어요.');return;}
                if(select.checked)archiveSelection.add(String(entry.savedId));else archiveSelection.delete(String(entry.savedId));updateArchiveRoute();
            });
            selectLabel.append(select,document.createTextNode('동선에 포함'));article.prepend(selectLabel);
            const actions = node('div','archive-card-actions'), visit = node('button','',entry.visitStatus==='VISITED'?'가고 싶어요로 변경':'다녀왔어요'), remove = node('button','','보관 취소');
            visit.addEventListener('click',() => action(visit,async()=>{ await api('/saved-recommendations',{ savedId:entry.savedId,action:entry.visitStatus==='VISITED'?'WISH':'VISITED' }); await loadArchive(); }));
            remove.setAttribute('aria-label',`${place.name} 보관 취소`);
            remove.addEventListener('click',() => action(remove,async()=>{ await api('/saved-recommendations',{ savedId:entry.savedId,action:'REMOVE' }); if(savedResultId===entry.savedId){savedResultId=null;updateAccount();} await loadArchive(); notify('여행 보관을 취소했어요.'); }));
            const review=node('button','archive-review-button','후기 남기기');review.type='button';review.addEventListener('click',()=>showPlace(place,snapshot,entry,true));
            actions.append(review,visit,remove); article.append(actions);
        }
        return article;
    }
    function showPlace(place,snapshot,entry,openComposer=false) {
        const detail = $('#place-detail'); detail.replaceChildren(art(place,snapshot.gameType));
        detail.append(node('span','eyebrow',`KOREA · ${placeLocation(place)}`)); const title = node('h2','',place.name); title.id='place-dialog-title'; detail.append(title,node('p','',place.address || '주소 정보가 없습니다.'));
        if (place.score !== null) detail.append(node('p','',`추천 점수 ${place.score}/100 · 취향과 게임 테마를 반영한 점수입니다.`));
        const map = node('a','button secondary','지도에서 위치 보기 ↗'); map.href=`https://map.kakao.com/link/map/${encodeURIComponent(place.name)},${place.latitude},${place.longitude}`; map.target='_blank'; map.rel='noopener noreferrer';
        const save=node('button','button primary',entry?'보관함으로 돌아가기':user?'이 여행지 보관하기 ♡':'로그인하고 보관하기 ♡');save.type='button';
        const sourceSavedId=entry?.savedId || (snapshot===result?savedResultId:null);
        let stored=Boolean(entry);
        save.addEventListener('click',()=>{
            if(stored){$('#place-dialog').close();go('archive');return;}
            savePlaceFromDetail(place,snapshot,save,sourceSavedId,()=>{stored=true;save.textContent='보관함에서 보기 →';});
        });
        const detailActions=node('div','place-detail-actions');detailActions.append(map,save);detail.append(detailActions);
        detail.append(node('p','micro','운영 시간·입장료·휴무 여부는 방문 전에 확인해 주세요.'));
        if(place.source?.sourceCode==='VISIT_BUSAN' && /^\d+$/.test(place.source.externalId)) {
            const source=node('a','text-button','부산 공식 관광 안내 보기 ↗');source.href=`https://www.visitbusan.net/index.do?lang_cd=ko&menuCd=DOM_000000201001001000&uc_seq=${place.source.externalId}`;source.target='_blank';source.rel='noopener noreferrer';detail.append(source);
        }
        if(place.source?.sourceCode==='DATA_GO_KR'){
            const source=node('a','text-button','공공데이터 관광지 출처 보기 ↗');source.href='https://www.data.go.kr/data/15021141/standard.do';source.target='_blank';source.rel='noopener noreferrer';detail.append(source);
        }else if(place.source?.sourceCode==='VISIT_KOREA'&&/^[a-f0-9-]{36}$/.test(place.source.externalId)){
            const source=node('a','text-button','한국관광공사 안내 보기 ↗');source.href='https://access.visitkorea.or.kr/ms/detail.do?cotId='+place.source.externalId;source.target='_blank';source.rel='noopener noreferrer';detail.append(source);
        }
        if (place.source?.sourceCode === 'KTO_TOURAPI' && place.imageUrl) {
            const copyright = place.imageCopyrightCode === 'Type3' ? '공공누리 제3유형' : place.imageCopyrightCode === 'Type1' ? '공공누리 제1유형' : '';
            detail.append(node('p','micro',`사진 제공: 한국관광공사${copyright ? ` · ${copyright}` : ''}`));
        }
        window.mountPlaceFoodInfo?.(detail,place.placeId);
        window.mountPlaceReviews?.(detail,place.placeId,{openComposer,onChange:stats=>{
            let changed=false;for(const item of savedItems){if(String(item.snapshot?.candidates?.[0]?.placeId)!==String(place.placeId))continue;
                if(item.reviewStats?.count!==stats.count||item.reviewStats?.average!==stats.average||item.reviewStats?.reviewedByMe!==stats.reviewedByMe){item.reviewStats=stats;changed=true;}}
            if(changed&&current==='archive')renderArchive();
        }});
        $('#place-dialog').showModal();
        detail.scrollTop=0;
    }
    async function savePlaceFromDetail(place,snapshot,button,sourceSavedId,onSaved){
        if(!user){$('#place-dialog').close();openLogin(()=>savePlaceFromDetail(place,snapshot,button,sourceSavedId,onSaved));return;}
        await action(button,async()=>{
            const body={resultToken:snapshot.resultToken,saveKey:snapshot.resultToken+'_pl_'+place.placeId,placeId:place.placeId};
            if(sourceSavedId)body.sourceSavedId=sourceSavedId;
            const response=await api('/saved-recommendations',body);
            onSaved();notify(response.alreadySaved?'이미 보관한 장소예요. 중복 없이 보관함에 유지했어요.':place.name+' 여행지를 보관했어요.');
        });
    }
    function renderResult(value) {
        if (!value?.candidates?.length) return;
        const allCandidates = value.candidates;
        value = { ...value, candidates: window.GogoDemoPhotos?.filter(allCandidates) || allCandidates };
        if (!value.candidates.length) {
            $('#result-title').textContent = '사진 있는 여행지가 없어요.';
            $('#result-description').textContent = '시연용 옵션을 끄거나 다른 조건으로 추천을 받아보세요.';
            $('#result-region').textContent = ''; $('#result-score').textContent = ''; $('#result-tags').replaceChildren();
            $('#result-reason').textContent = '사진 있는 여행지 0곳'; $('#result-places').replaceChildren(); $('#result-tarot-reading').hidden = true;
            updateAccount(); $('#save-result').disabled = true; return;
        }
        $('#save-result').disabled = false;
        const top = value.candidates[0];
        $('#result-region').textContent = placeLocation(top);
        $('#result-title').replaceChildren(document.createTextNode('이번 여행은,'),document.createElement('br'),document.createTextNode(`${top.name} 어때요?`));
        $('#result-description').textContent = top.reasons.join(' ');
        const summary = value.gameSummary;
        const tarot = summary.slm;
        $('#result-tarot-reading').hidden = !tarot;
        $('#result-tarot-overall').textContent = tarot?.overallReading || '';
        $('#result-tarot-cards').replaceChildren(...(tarot?.cardReadings || []).map(reading => {
            const card = node('article','tarot-reading-card');
            const name = summary.spread?.find(item=>item.cardId===reading.cardId)?.name || reading.cardId;
            card.append(node('h3','',`${reading.position} · ${name} ${reading.reversed ? '역방향' : '정방향'}`),node('p','',reading.text));
            return card;
        }));
        const detail = summary.variant === 'MARBLE' ? '마블 룰렛에서 발견한 여행' : summary.variant === 'PINBALL' ? '핀볼 룰렛에서 발견한 여행' : summary.blurb ? summary.blurb : summary.cardName ? `오늘의 카드: ${summary.cardName}` : summary.mbtiType ? `${summary.mbtiType} · ${travelCharacters[summary.mbtiType] || '나만의 여행을 찾는 여행자'}` : summary.landing ? `다트 여행 지도 · ${summary.landing}에서 고른 티켓` : `${gameNames[value.gameType]}에서 발견한 여행`;
        $('#result-reason').textContent = `${detail} · 조건에 맞는 여행지 ${value.candidates.length}곳`;
        $('#result-score').textContent = top.score === null ? '새로운 여행 발견' : `추천 점수 ${top.score}/100`;
        $('#result-tags').replaceChildren();
        const travelArea=catalog.provinces.find(p=>p.code===(value.gameSummary?.provinceCode||value.tripCondition?.provinceCode));
        $('#result-tags').append(node('span','',travelArea?'#'+travelArea.name:'#전국')); 
        for (const [name,,,] of conditionFields) {
            const selected = conditionFields.find(f=>f[0]===name)?.[2].find(([v])=>v===value.tripCondition?.[name]);
            if(selected && name!=='theme') $('#result-tags').append(node('span','',`#${selected[1]}`));
        }
        if (Array.isArray(summary.hashtags)) for (const tag of summary.hashtags) $('#result-tags').append(node('span','',tag));
        $('#result-places').replaceChildren(...value.candidates.map(p=>placeCard(p,value)));
        updateAccount();
    }
    async function saveResult() {
        if (!result) return;
        const visible = window.GogoDemoPhotos?.filter(result.candidates) || result.candidates;
        if (!visible.length) return;
        if (!user) { openLogin(saveResult); return; }
        if (savedResultId) { go('archive'); return; }
        await action($('#save-result'),async()=>{
            const photoMode = window.GogoDemoPhotos?.enabled();
            const response = await api('/saved-recommendations',{ resultToken:result.resultToken,saveKey:photoMode?result.resultToken+'_pl_'+visible[0].placeId:result.resultToken,...(photoMode?{placeId:visible[0].placeId}:{}) });
            savedResultId=response.savedId; updateAccount(); notify(response.alreadySaved?'이미 보관한 장소예요. 보관함에는 하나만 유지했어요.':'나의 보관함에 여행을 저장했어요.');
        });
    }
    async function loadArchive() {
        const requestedUser = user?.userId;
        if (!requestedUser) { savedItems=[]; renderArchive(); return; }
        try { const items=await api('/saved-recommendations'); if(user?.userId!==requestedUser)return; savedItems=uniqueArchivedPlaces(items); renderArchive(); }
        catch(error){savedItems=[];renderArchive();$('#archive-empty h2').textContent='보관함을 불러오지 못했어요.';$('#archive-empty p').textContent=error.message;$('#archive-empty').hidden=false;}
    }
    function uniqueArchivedPlaces(items){
        const seen=new Set();
        return items.filter(e=>{const id=e.snapshot?.candidates?.[0]?.placeId;if(id==null||seen.has(String(id)))return false;seen.add(String(id));return true;});
    }
    async function saveWorldcupWinner(place,snapshot,onSaved) {
        if (!user) {
            $('#worldcup-dialog').close();
            openLogin(() => saveWorldcupWinner(place,snapshot,onSaved));
            return;
        }
        await action($('#worldcup-save'),async()=>{
            await api('/saved-recommendations',{
                resultToken:snapshot.resultToken,
                saveKey:snapshot.resultToken+'_wc_'+place.placeId,
                worldcupWinnerId:place.placeId
            });
            onSaved();
            notify(place.name+' 여행지를 나의 보관함에 저장했어요.');
        });
    }
    function renderArchive() {
        renderArchiveHighlights();
        const available=new Set(savedItems.map(e=>String(e.savedId)));for(const id of archiveSelection)if(!available.has(id))archiveSelection.delete(id);
        const chosenArea=$('#archive-area').value;
        const areaOptions=[...new Map(savedItems.map(e=>{const p=e.snapshot.candidates[0];return[p.provinceCode||p.provinceName,p.provinceName||'기타'];})).entries()].sort((a,b)=>a[1].localeCompare(b[1],'ko'));
        $('#archive-area').replaceChildren(node('option','','전체 지역'),...areaOptions.map(([id,name])=>{const o=node('option','',name);o.value=id;return o;}));
        $('#archive-area').firstElementChild.value='';$('#archive-area').value=areaOptions.some(([id])=>id===chosenArea)?chosenArea:'';
        $('#archive-count').textContent=savedItems.length;
        $('#archive-regions').textContent=new Set(savedItems.map(e=>e.snapshot.candidates[0]?.provinceCode||e.snapshot.candidates[0]?.regionId)).size;
        $('#count-all').textContent=savedItems.length; $('#count-wish').textContent=savedItems.filter(e=>e.visitStatus==='WISH').length; $('#count-visited').textContent=savedItems.filter(e=>e.visitStatus==='VISITED').length;
        const filtered=savedItems.filter(e=>(!window.GogoDemoPhotos?.enabled()||window.GogoDemoPhotos.hasPhoto(e.snapshot.candidates[0]))&&(archiveFilter==='all'||e.visitStatus===archiveFilter)&&(!$('#archive-area').value||(e.snapshot.candidates[0]?.provinceCode||e.snapshot.candidates[0]?.provinceName)===$('#archive-area').value));
        const sort=$('#archive-sort').value;
        if(sort!=='recent')filtered.sort((a,b)=>{
            if(sort==='rating')return archiveRatingCompare(a,b);
            const p=a.snapshot.candidates[0],q=b.snapshot.candidates[0];
            const key=x=>sort==='province'?[x.provinceName,x.regionName,x.name]:sort==='district'?[x.regionName,x.provinceName,x.name]:[x.name];
            return key(p).join(' ').localeCompare(key(q).join(' '),'ko')||Number(b.savedId)-Number(a.savedId);
        });
        const pageKey=[user?.userId,archiveFilter,$('#archive-area').value,sort].join('|');if(pageKey!==archivePageKey){archivePage=0;archivePageKey=pageKey;}
        const page=archivePageSlice(filtered,archivePage);archivePage=page.index;archiveVisible=page.items;updateArchiveRoute();
        $('#archive-places').replaceChildren(...archiveVisible.map(e=>placeCard(e.snapshot.candidates[0],e.snapshot,e)));
        renderArchivePagination(page,filtered.length);
        $('#archive-empty').hidden=filtered.length>0; $('#archive-login').hidden=!!user;
        $('#archive-empty h2').textContent=user?(savedItems.length?'선택한 조건에 맞는 여행지가 없어요.':'아직 펼치지 않은 여행이 기다려요.'):'나만의 여행을 모아보세요.';
        $('#archive-empty p').textContent=user?(savedItems.length?'지역이나 방문 상태 필터를 바꿔보세요.':'마음에 드는 추천 결과를 보관해 보세요.'):'로그인하면 저장한 여행을 언제든 다시 볼 수 있어요.';
    }
    function archivePageSlice(items,index){
        const pages=Math.ceil(items.length/9),safe=Math.max(0,Math.min(index,Math.max(0,pages-1)));
        return {index:safe,pages,items:items.slice(safe*9,safe*9+9)};
    }
    function renderArchivePagination(page,total){
        const nav=$('#archive-pagination');nav.replaceChildren();nav.hidden=page.pages<=1;
        $('#archive-list-count').textContent=total?`${total}곳 중 ${page.index*9+1}–${Math.min(total,(page.index+1)*9)}곳`:'0곳';
        function control(label,target,disabled=false){const button=node('button','',label);button.type='button';button.disabled=disabled;button.addEventListener('click',()=>{archivePage=target;renderArchive();$('#archive-controls').scrollIntoView({behavior:'smooth',block:'start'});});return button;}
        nav.append(control('← 이전',page.index-1,page.index===0));
        const start=Math.max(0,Math.min(page.index-2,page.pages-5));
        for(let i=start;i<Math.min(page.pages,start+5);i++){const button=control(String(i+1),i);button.setAttribute('aria-label',`${i+1}페이지`);if(i===page.index)button.setAttribute('aria-current','page');nav.append(button);}
        nav.append(control('다음 →',page.index+1,page.index>=page.pages-1));
    }
    function selectArchiveHighlight(items){
        const rated=items.filter(e=>e.reviewStats?.count>0&&Number.isFinite(Number(e.reviewStats.average)));
        const wishes=rated.filter(e=>e.visitStatus==='WISH'),candidates=wishes.length?wishes:rated;
        if(!candidates.length)return {entry:items.find(e=>e.visitStatus==='WISH')||items[0],rated:false};
        const total=rated.reduce((sum,e)=>sum+e.reviewStats.count,0);
        const prior=rated.reduce((sum,e)=>sum+Number(e.reviewStats.average)*e.reviewStats.count,0)/total;
        const score=e=>(Number(e.reviewStats.average)*e.reviewStats.count+prior*5)/(e.reviewStats.count+5);
        return {entry:[...candidates].sort((a,b)=>score(b)-score(a)||b.reviewStats.count-a.reviewStats.count||Number(b.savedId)-Number(a.savedId))[0],rated:true};
    }
    function renderArchiveHighlights(){
        const picks=$('#archive-highlight');if(!picks)return;picks.replaceChildren();
        const {entry,rated}=selectArchiveHighlight(savedItems.filter(e=>!window.GogoDemoPhotos?.enabled()||window.GogoDemoPhotos.hasPhoto(e.snapshot.candidates[0])));
        picks.append(node('h2','archive-highlight-title','오늘의 추천 여행지'));
        if(!entry){picks.append(node('p','','마음에 드는 여행지를 보관하면 오늘의 여행을 소개할게요.'));}
        else{const place=entry.snapshot.candidates[0];
            const open=node('button','archive-highlight-open');open.type='button';open.append(art(place,entry.snapshot.gameType));
            const info=node('span','archive-highlight-info');info.append(node('span','',placeLocation(place)),node('strong','',place.name));
            info.append(node('span','archive-rating',rated?`★ ${Number(entry.reviewStats.average).toFixed(1)} · 후기 ${entry.reviewStats.count}개`:'아직 후기가 없어요'),node('span','archive-highlight-link','여행지 둘러보기 ↗'));open.append(info);open.addEventListener('click',()=>showPlace(place,entry.snapshot,entry));picks.append(open);
        }
    }
    function updateArchiveRoute(){
        $('#archive-route').disabled=!user||archiveSelection.size<2;
        $('#archive-route').textContent='동선 만들기 →';
        $('#archive-selected-count').textContent=archiveSelection.size+' / 12곳 선택';
    }
    function archiveRatingCompare(a,b){
        const rating=entry=>entry.reviewStats?.count>0?Number(entry.reviewStats.average):-1;
        return rating(b)-rating(a)||(b.reviewStats?.count||0)-(a.reviewStats?.count||0)||Number(b.savedId)-Number(a.savedId);
    }
    const ratingOption=node('option','','평균 별점 높은순');ratingOption.value='rating';$('#archive-sort').append(ratingOption);
    $('#archive-sort').addEventListener('change',renderArchive);$('#archive-area').addEventListener('change',renderArchive);
    $('#archive-select-all').addEventListener('click',()=>{
        let limited=false;archiveVisible.forEach(e=>{const id=String(e.savedId);if(archiveSelection.has(id))return;if(archiveSelection.size>=12){limited=true;return;}archiveSelection.add(id);});renderArchive();
        if(limited)notify('다른 페이지의 선택을 포함해 최대 12곳까지 선택할 수 있어요.');
    });
    $('#archive-clear-selection').addEventListener('click',()=>{archiveSelection.clear();renderArchive();});
    $('#archive-route').addEventListener('click',()=>{
        if(!user||archiveSelection.size<2){notify('동선에 넣을 여행지를 두 곳 이상 선택해주세요.');return;}
        const ids=savedItems.filter(e=>archiveSelection.has(String(e.savedId))).map(e=>e.savedId);
        const query=new URLSearchParams({savedPlaces:ids.join(','),periodCode:$('#archive-period').value,transportCode:$('#archive-transport').value,fillMode:$('#archive-fill-mode').value});
        location.href=context+'/route?'+query;
    });
    async function loadMyPage() {
        const requestedUser = user?.userId;
        if (!requestedUser) { renderMyPage(null); return; }
        try {
            const profile = await api('/mypage');
            if (user?.userId !== requestedUser || current !== 'mypage') return;
            renderMyPage(profile);
        } catch (error) {
            if (user?.userId !== requestedUser) { renderMyPage(null); return; }
            $('#mypage-content').hidden = true;
            $('#mypage-guest').hidden = false;
            $('#mypage-guest h2').textContent = '마이페이지를 불러오지 못했어요.';
            $('#mypage-guest p').textContent = error.message;
            $('#mypage-login').hidden = !!user;
        }
    }
    function renderMyPage(profile) {
        $('#mypage-content').hidden = !profile;
        $('#mypage-guest').hidden = !!profile;
        if (!profile) {
            $('#mypage-guest h2').textContent = '로그인하고 나의 여행을 만나보세요.';
            $('#mypage-guest p').textContent = '저장한 취향과 여행 보관함을 이곳에서 확인할 수 있어요.';
            $('#mypage-login').hidden = false;
            $('#mypage-nickname').textContent = '';
            $('#mypage-login-id').textContent = '';
            $('#mypage-themes').replaceChildren();
            return;
        }
        $('#mypage-avatar').textContent = profile.user.nickname.slice(0, 1);
        $('#mypage-nickname').textContent = profile.user.nickname;
        $('#mypage-login-id').textContent = `@${profile.user.loginId}`;
        $('#mypage-character').textContent = profile.mbtiType ? travelCharacters[profile.mbtiType] || '나만의 여행을 찾는 여행자' : '아직 여행 성향을 발견하지 않았어요.';
        $('#mypage-mbti').hidden = !profile.mbtiType;
        $('#mypage-mbti').textContent = profile.mbtiType ? `여행 성향 ${profile.mbtiType}` : '';
        $('#mypage-saved-count').textContent = profile.savedCount;
        $('#mypage-visited-count').textContent = profile.visitedCount;
        const selected = themes.filter(([id]) => Number(profile.preferences?.[id]) > 0);
        $('#mypage-themes').replaceChildren(...(selected.length ? selected.map(([id, label]) => node('span', 'mypage-theme', `#${label}`)) : [node('p', 'mypage-empty-taste', '아직 저장된 기본 취향이 없어요. 취향 설정에서 골라보세요.') ]));
    }

    $('#preference-grid').addEventListener('change',updatePreferences);
    $('#preferences-next').addEventListener('click',()=>action($('#preferences-next'),async()=>{await api('/preferences',{preferences:preferences()});go('conditions');}));
    $('#conditions-next').addEventListener('click',()=>action($('#conditions-next'),async()=>{
        const c=condition(); if(warnEmptyTravelRegion(c)) return;
        await api('/preferences',{preferences:preferences(),tripCondition:c,travelStyleCode:c.travelStyleCode,transportCode:c.transportCode});go('games');
    }));
    $('#conditions-form').addEventListener('change',event=>{
        if (['provinceCode','excludeProvince'].includes(event.target.name)) warnEmptyTravelRegion(condition());
    });
    $('#start-guest').addEventListener('click',()=>go('preferences'));
    $('#start-login').addEventListener('click',()=>user?go('preferences'):openLogin(()=>go('preferences')));
    $('#hero-next').addEventListener('click',()=>{stopHeroCarousel();advanceHero();startHeroCarousel();});
    document.addEventListener('visibilitychange',()=>{if(document.hidden)stopHeroCarousel();else startHeroCarousel();});
    reducedMotion.addEventListener('change',()=>{if(reducedMotion.matches)stopHeroCarousel();else startHeroCarousel();});
    $('#profile-button').addEventListener('click',()=>{if(user){$('#account-title').textContent=`${user.nickname}님, 반가워요.`;$('#account-dialog').showModal();}else openLogin(()=>{});});
    $('#mypage-login').addEventListener('click',()=>openLogin(loadMyPage));
    $('#auth-toggle').addEventListener('click',()=>{register=!register;setAuthMode();});
    $('#remember-id').addEventListener('change',event=>{if(!event.currentTarget.checked)rememberLoginId('',false);});
    $('#continue-guest').addEventListener('click',()=>{$('#login-dialog').close();afterLogin=null;if(current==='start')go('preferences');});
    $$('[data-close-dialog]').forEach(button=>button.addEventListener('click',()=>button.closest('dialog').close()));
    $('#login-form').addEventListener('submit',async event=>{
        event.preventDefault(); $('#login-submit').disabled=true; $('#login-error').textContent='';
        try{
            const isRegister=register;
            const data=Object.fromEntries(new FormData(event.currentTarget));
            data.rememberMe=!isRegister&&$('#auto-login').checked;
            const rememberId=!isRegister&&$('#remember-id').checked;
            const response=await api(`/auth/${isRegister?'register':'login'}`,data);
            if(!isRegister)rememberLoginId(response.user.loginId,rememberId);
            user=response.user;csrf=response.csrfToken;admin=Boolean(response.admin);restoreForm(response);updateAccount();$('#login-dialog').close();$('#login-form').reset();
            if (invitationReturn) { afterLogin=null; location.replace(invitationReturn); return; }
            const callback=afterLogin;afterLogin=null;if(callback)await callback();
        }catch(error){$('#login-error').textContent=error.message;}
        finally{$('#login-submit').disabled=false;}
    });
    $('#account-archive').addEventListener('click',()=>{$('#account-dialog').close();go('archive');});
    $('#account-mypage').addEventListener('click',()=>{$('#account-dialog').close();go('mypage');});
    function bindAccountForm(selector, path, validate, onSuccess) {
        const form = $(selector);
        form.addEventListener('submit', async event => {
            event.preventDefault();
            const button = $('button[type="submit"]', form);
            const errorNode = $('.form-error', form);
            const data = Object.fromEntries(new FormData(form));
            errorNode.textContent = validate(data) || '';
            if (errorNode.textContent) return;
            button.disabled = true;
            try {
                const response = await api(path, data);
                form.reset();
                await onSuccess(response);
            } catch (error) { errorNode.textContent = error.message; }
            finally { button.disabled = false; }
        });
    }
    bindAccountForm('#change-id-form', '/auth/change-id', data => data.newLoginId.trim().toLowerCase() === user?.loginId ? '현재 아이디와 다른 아이디를 입력해 주세요.' : '', async response => {
        if(rememberedLoginId()===user?.loginId)rememberLoginId(response.user.loginId,true);
        user = response.user;
        updateAccount();
        await loadMyPage();
        notify('아이디가 변경됐어요. 다음 로그인부터 새 아이디를 사용해 주세요.');
    });
    bindAccountForm('#change-password-form', '/auth/change-password', data => data.newPassword !== data.newPasswordConfirm ? '새 비밀번호 확인이 일치하지 않습니다.' : data.currentPassword === data.newPassword ? '현재와 다른 비밀번호를 입력해 주세요.' : '', async () => {
        sessionStorage.setItem('gogo-account-notice', '비밀번호가 변경됐어요. 새 비밀번호로 다시 로그인해 주세요.');
        location.replace(`${context}/#start`);
    });
    bindAccountForm('#deactivate-account-form', '/auth/deactivate-account', data => data.confirmation !== '탈퇴' ? '확인란에 ‘탈퇴’를 입력해 주세요.' : !window.confirm('정말 계정을 비활성화할까요? 로그인할 수 없게 되지만 저장한 데이터는 DB에 남습니다.') ? '회원 탈퇴를 취소했어요.' : '', async () => {
        rememberLoginId('',false);
        sessionStorage.setItem('gogo-account-notice', '계정이 비활성화됐어요.');
        location.replace(`${context}/#start`);
    });
    $('#logout').addEventListener('click',()=>action($('#logout'),async()=>{
        await api('/auth/logout',{}); user=null;result=null;savedItems=[];savedResultId=null;arcade.reset();
        $('#result-places').replaceChildren();$('#archive-places').replaceChildren();$$('input[name="preference"]').forEach(el=>{el.checked=false;});$('#conditions-form').reset();updatePreferences();updateAccount();$('#account-dialog').close();go('start');await initialize();notify('로그아웃했어요.');
    }));
    $('#conditions-form').addEventListener('change',updateMapAvailability);
    $('#save-result').addEventListener('click',saveResult);$('#archive-login').addEventListener('click',()=>openLogin(loadArchive));
    $$('[data-archive-filter]').forEach(button=>button.addEventListener('click',()=>{archiveFilter=button.dataset.archiveFilter;$$('[data-archive-filter]').forEach(el=>el.setAttribute('aria-pressed',String(el===button)));renderArchive();}));
    $('#retry-connection').addEventListener('click',initialize);
    window.addEventListener('hashchange',route);
    window.addEventListener('gogo-demo-mode-changed',()=>{archivePage=0;if(result)renderResult(result);renderArchive();worldcup?.setResult(result,true);});
    initForms();
    worldcup = window.createGogoWorldcup({ art, location: placeLocation, themeNames, showPlace,
        isLoggedIn:()=>Boolean(user),saveWinner:saveWorldcupWinner,openArchive:()=>go('archive') });
    arcade = window.createGogoArcade({
        getCatalog: () => catalog, getCondition: condition, isReady: () => ready, questions, travelCharacters,
        recommend: requestRecommendation, spin: (style = 'WHEEL') => api('/roulette', { ...payload(), spinScope: 'PROVINCE', style }),
        marbleRace: () => api('/marble-race',payload()), marbleKey: () => JSON.stringify(payload()), marbleConditionSummary,
        onResult: next => { result = next; savedResultId = null; renderResult(next); }, go
    });
    const accountNotice = sessionStorage.getItem('gogo-account-notice');
    if (accountNotice) { sessionStorage.removeItem('gogo-account-notice'); notify(accountNotice); }
    route();initialize();
})();
