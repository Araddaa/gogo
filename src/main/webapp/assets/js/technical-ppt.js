(() => {
    'use strict';
    if (document.getElementById('tech-ppt-trigger')) return;
    const context = document.currentScript?.dataset.context || '';
    const base = `${context}/assets/presentation/`;
    const topics = {
        home:{title:'서비스 구조',slides:[9]},
        preferences:{title:'취향과 여행 조건',slides:[7]},
        games:{title:'게임 결과 처리',slides:[10]},
        result:{title:'여행지 추천 알고리즘',slides:[11]},
        archive:{title:'보관함에서 동선 만들기',slides:[14,18,19]},
        route:{title:'동선 계산',slides:[14,15,16,17,18,19,20]},
        shared:{title:'실시간 공유와 동선 계산',slides:[22,23,'shared-flow',15,16,17,20]},
        reviews:{title:'후기와 여행 기록',slides:[26]}
    };
    const titles={7:'취향과 여행 조건',9:'서버 요청 처리 구조',10:'게임 결과 검증',11:'후보 필터와 추천 점수',14:'동선 계산 처리 순서',15:'방문 순서와 날짜 배정',16:'2-opt 방문 순서 개선',17:'날짜별 부담 배분',18:'자동 채우기 후보 평가',19:'후보 채택과 일정 검증',20:'길찾기 조회와 캐시',22:'웹소켓으로 변경 전달',23:'버전으로 동시 수정 충돌 방지',26:'후기와 여행 기록','shared-flow':'함께 여행 동선 계산 처리 순서'};
    function currentTopic() {
        const path = location.pathname.slice(context.length);
        if (path.startsWith('/shared-trip')) return topics.shared;
        if (path.startsWith('/route')) return topics.route;
        if (path.startsWith('/travel-notes') || path.startsWith('/visit')) return topics.reviews;
        if (/^\/(dart|tarot|slot|volley)/.test(path)) return topics.games;
        const visibleScreen = document.querySelector('.screen:not([hidden])');
        const hash = visibleScreen?.id.replace(/^screen-/, '') || location.hash.slice(1).split('?')[0];
        if (hash === 'archive') {
            return topics.archive;
        }
        if (hash === 'mypage') return topics.reviews;
        if (hash === 'preferences' || hash === 'conditions') return topics.preferences;
        if (hash === 'result' || /worldcup/.test(hash)) return topics.result;
        if (hash === 'games' || /roulette|tarot|pinball|marble|dart|slot|mbti/.test(hash)) return topics.games;
        return topics.home;
    }
    const trigger = document.createElement('button');
    trigger.id = 'tech-ppt-trigger'; trigger.type = 'button';
    trigger.className = 'tech-ppt-trigger';
    trigger.textContent = 'PPT';
    trigger.setAttribute('aria-expanded', 'false');
    trigger.setAttribute('aria-haspopup', 'dialog');
    trigger.setAttribute('aria-controls', 'tech-ppt-dialog');
    const anchor = document.querySelector('.shared-head-actions') || document.querySelector('.topbar');
    if (anchor) anchor.append(trigger);
    else { trigger.classList.add('is-floating'); document.body.append(trigger); }
    const dialog = document.createElement('dialog');
    dialog.id = 'tech-ppt-dialog'; dialog.className = 'tech-ppt-dialog';
    dialog.setAttribute('aria-labelledby', 'tech-ppt-title');
    dialog.innerHTML = `<header class="tech-ppt-head"><h2 id="tech-ppt-title"></h2><select aria-label="기술 설명 주제 선택"></select><div class="tech-ppt-head-actions"><button type="button" data-tech-return>시연으로 돌아가기</button><button type="button" class="tech-ppt-close" aria-label="기술 PPT 닫기">×</button></div></header><div class="tech-ppt-content"><div class="tech-ppt-stage"><img alt=""><p class="tech-ppt-status" role="status"></p></div></div><footer class="tech-ppt-footer"><span class="tech-ppt-page" aria-live="polite"></span><div class="tech-ppt-footer-group"><button type="button" data-tech-prev aria-label="이전 기술 슬라이드">← 이전</button><button type="button" data-tech-next aria-label="다음 기술 슬라이드">다음 →</button></div></footer>`;
    document.body.append(dialog);
    const image = dialog.querySelector('img');
    const status = dialog.querySelector('.tech-ppt-status');
    const previous = dialog.querySelector('[data-tech-prev]');
    const next = dialog.querySelector('[data-tech-next]');
    const page = dialog.querySelector('.tech-ppt-page');
    const jump = dialog.querySelector('select');
    let topic = topics.home, index = 0;
    const positions = new Map();
    function positionKey() {
        const name = Object.keys(topics).find(key => topics[key] === topic);
        return `gogo-tech-ppt:last-slide:${context}:${name}`;
    }
    function restorePosition() {
        const key = positionKey();
        let saved = positions.get(key);
        try { saved = sessionStorage.getItem(key) ?? saved; } catch (_) { /* Storage may be unavailable. */ }
        const savedIndex = topic.slides.findIndex(slide => String(slide) === saved);
        return savedIndex < 0 ? 0 : savedIndex;
    }
    function savePosition() {
        const key = positionKey(), slide = String(topic.slides[index]);
        positions.set(key, slide);
        try { sessionStorage.setItem(key, slide); } catch (_) { /* Keep the in-page fallback. */ }
    }
    function render() {
        savePosition();
        const slide = topic.slides[index];
        const title = titles[slide];
        dialog.querySelector('h2').textContent = topic.title;
        page.textContent = `${index + 1} / ${topic.slides.length}`;
        jump.replaceChildren(...topic.slides.map((slide,i)=>{const option=document.createElement('option');option.value=i;option.textContent=`${i+1}. ${titles[slide]}`;return option;}));
        jump.value=index;
        dialog.querySelector('.tech-ppt-content').scrollTop=0;
        previous.disabled = index === 0; next.disabled = index === topic.slides.length - 1;
        status.textContent = '그림을 불러오는 중이에요.'; status.hidden = false;
        image.alt = `${topic.title}: ${title}`;
        image.src = `${base}slide-${String(slide).padStart(2, '0')}.png`;
        if (image.complete && image.naturalWidth) status.hidden = true;
    }
    image.addEventListener('load', () => { status.hidden = true; });
    image.addEventListener('error', () => { status.textContent = '슬라이드를 불러오지 못했어요. 페이지를 새로고침해 주세요.'; status.hidden = false; });
    trigger.addEventListener('click', () => {
        if(dialog.open){close();return;}
        topic = currentTopic(); index = restorePosition(); render(); dialog.showModal(); document.documentElement.classList.add('tech-ppt-open');trigger.setAttribute('aria-expanded','true');
    });
    function close() { dialog.close(); }
    dialog.addEventListener('close',()=>{document.documentElement.classList.remove('tech-ppt-open');trigger.setAttribute('aria-expanded','false');trigger.focus({preventScroll:true});});
    dialog.addEventListener('cancel',event=>{event.preventDefault();close();});
    dialog.querySelector('.tech-ppt-close').addEventListener('click', close);
    dialog.querySelector('[data-tech-return]').addEventListener('click', close);
    jump.addEventListener('change',()=>{index=Number(jump.value);render();});
    previous.addEventListener('click', () => { if (index > 0) { index--; render(); } });
    next.addEventListener('click', () => { if (index < topic.slides.length - 1) { index++; render(); } });
    dialog.addEventListener('keydown', event => {
        if(event.target.matches('input,select,textarea'))return;
        if(event.key==='Escape'){event.preventDefault();close();}
        if (event.key === 'ArrowLeft') { event.preventDefault(); previous.click(); }
        if (event.key === 'ArrowRight') { event.preventDefault(); next.click(); }
    });
    function label() { const current=currentTopic();trigger.title = `${current.title} 기술 PPT`; trigger.setAttribute('aria-label', `${current.title} 기술 PPT 열기`);if(dialog.open&&current!==topic){topic=current;index=restorePosition();render();} }
    new MutationObserver(label).observe(document.querySelector('main')||document.body,{subtree:true,attributes:true,attributeFilter:['hidden']});
    window.addEventListener('hashchange', label); label();
})();
