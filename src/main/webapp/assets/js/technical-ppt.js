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
        reviews:{title:'후기와 여행 기록',slides:[26]},
        ending:{title:'마무리와 향후 개선',slides:['next-steps','closing']}
    };
    const titles={7:'취향과 여행 조건',9:'서버 요청 처리 구조',10:'게임 결과 검증',11:'후보 필터와 추천 점수',14:'동선 계산 처리 순서',15:'방문 순서와 날짜 배정',16:'2-opt 방문 순서 개선',17:'날짜별 부담 배분',18:'자동 채우기 후보 평가',19:'후보 채택과 일정 검증',20:'길찾기 조회와 캐시',22:'웹소켓으로 변경 전달',23:'버전으로 동시 수정 충돌 방지',26:'후기와 여행 기록','shared-flow':'함께 여행 동선 계산 처리 순서'};
    titles['next-steps']='향후 개선 방향';titles.closing='여행 준비부터 즐겁게';
    const endingSlides={
        'next-steps':`<div class="tech-ending-kicker">감감의 다음 단계</div><h3>향후 <mark>개선 방향</mark></h3><dl class="tech-ending-rows"><div><dt>01</dt><dd><strong>예약 서비스 연계</strong><span>숙박·교통 제휴, 예약·결제 연결</span></dd></div><div><dt>02</dt><dd><strong>일정 계산 고도화</strong><span>환승·운행 시간, 장소 운영시간 반영</span></dd></div><div><dt>03</dt><dd><strong>개인화 추천 개선</strong><span>후기·이용 기록, 변화하는 취향 반영</span></dd></div><div><dt>04</dt><dd><strong>사용자 검증</strong><span>사용성 테스트, 추천·동선 품질 점검</span></dd></div></dl><div class="tech-ending-foot">감감 (gogo)　 향후 개선</div>`,
        closing:`<div class="tech-ending-kicker">국내 여행 서비스 감감</div><div class="tech-ending-close"><h3>여행 준비부터 즐겁게,<br><mark>함께 완성하는 여행</mark></h3><ul><li>여행지 발견</li><li>동선 만들기</li><li>함께 계획</li><li>경험 공유</li></ul><p>감사합니다</p></div><div class="tech-ending-foot">감감 (gogo)</div>`
    };
    // Short speaking cues from the demo script, paired with the current slide.
    const keywords={
        7:['8가지 여행 테마','취향 3가지 이상','지역·기간·이동 조건','회원 취향 DB','여행 조건 세션'],
        9:['회원·비회원 시작','가입 전 체험','로그인 후 보관함','친구와 함께 여행'],
        10:['다트·지역 룰렛','MBTI·여행 타로','슬롯머신·마블룰렛','게임 결과와 취향'],
        11:['조건 필터','취향 70% + 게임 30%','추천 12곳','상세·후기·보관','월드컵','추천 점수와 별점 구분'],
        14:['가고 싶은 장소 선택','여행 기간·이동 방식','방문 순서·날짜 계산','커스텀 장소 추가'],
        15:['장소 위치 확인','가까운 곳부터 연결','시작 장소 비교','방문 순서 결정'],
        16:['일부 구간 뒤집기','전체 이동거리 비교','짧아지면 채택','돌아가는 구간 감소'],
        17:['여행 기간','방문 시간과 이동 부담','날짜별 일정 분산','선택 장소 유지'],
        18:['기본 동선 10km 이내','선호 테마','추가 이동 부담','빈 일정 보충'],
        19:['후보 추가 후 재계산','기존 장소 유지','하루 여유 시간','채택 또는 제외'],
        20:['방문 순서대로 경로 조회','날짜별 지도 색상','같은 경로 캐시','늦은 경로 자동 갱신'],
        22:['초대 링크','참여자 권한','웹소켓 연결','새로고침 없이 반영'],
        23:['일정 버전 revision','버전 7에서 8로 갱신','이전 버전 요청 거절','최신 일정 다시 확인'],
        26:['지역·장소 검색','주차·대기·사진 태그','후기와 사진','다음 여행자에게 공유'],
        'shared-flow':['가고 싶은 곳 검색','투표·지도 메모','날짜·동선 자동 짜기','직접 일정 조정']
    };
    const topicKeywords={
        archive:{14:['오늘의 추천 여행지','여행지도 스탬프','동선에 포함','자동 동선 만들기']},
        shared:{19:['선택 장소·숙소 유지','주변 여행지 자동 채우기','하루 여유 시간','참여자 모두에게 반영']}
    };
    function currentTopic() {
        const path = location.pathname.slice(context.length);
        if (path.startsWith('/shared-trip')) return topics.shared;
        if (path.startsWith('/route')) return topics.route;
        if (path.startsWith('/travel-notes')) return topics.ending;
        if (path.startsWith('/visit')) return topics.reviews;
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
    const canvas=document.createElement('figure');canvas.className='tech-ppt-canvas';
    image.before(canvas);canvas.append(image);
    const ending=document.createElement('section');ending.className='tech-ending-slide';ending.hidden=true;canvas.append(ending);
    const cues=document.createElement('ul');
    cues.className='tech-ppt-keywords';cues.setAttribute('aria-label','현재 슬라이드 발표 핵심');
    canvas.append(cues);
    const cueLayouts={
        9:{top:79.17,height:7.4,plain:true},
        15:{top:83.3,height:3.5,plain:true,small:true},
        22:{top:84.6,height:3,plain:true,small:true},
        26:{top:72.2,height:5,left:5.73,width:52.5,plain:true,small:true},
        'shared-flow':{top:79.17,height:7.4,plain:true}
    };
    function fitCanvas(){
        const stage=canvas.parentElement;
        const width=Math.min(stage.clientWidth,stage.clientHeight*16/9);
        canvas.style.width=width+'px';canvas.style.height=width*9/16+'px';
    }
    new ResizeObserver(fitCanvas).observe(canvas.parentElement);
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
        const endingContent=endingSlides[slide];
        ending.hidden=!endingContent;image.hidden=Boolean(endingContent);
        if(endingContent){ending.innerHTML=endingContent;ending.setAttribute('aria-label',title);}
        const topicName=Object.keys(topics).find(key=>topics[key]===topic);
        const words=topicKeywords[topicName]?.[slide]||keywords[slide]||[];
        cues.replaceChildren(...words.map(word=>{const item=document.createElement('li');item.textContent=word;return item;}));
        cues.hidden=words.length===0;
        const layout=cueLayouts[slide]||{top:79.17,height:7.4};
        cues.classList.toggle('is-plain',Boolean(layout.plain));cues.classList.toggle('is-small',Boolean(layout.small));
        cues.style.top=layout.top+'%';cues.style.height=layout.height+'%';
        cues.style.left=(layout.left??5.73)+'%';cues.style.width=(layout.width??88.44)+'%';
        dialog.querySelector('h2').textContent = topic.title;
        page.textContent = `${index + 1} / ${topic.slides.length}`;
        jump.replaceChildren(...topic.slides.map((slide,i)=>{const option=document.createElement('option');option.value=i;option.textContent=`${i+1}. ${titles[slide]}`;return option;}));
        jump.value=index;
        dialog.querySelector('.tech-ppt-content').scrollTop=0;
        previous.disabled = index === 0; next.disabled = index === topic.slides.length - 1;
        if(endingContent){status.hidden=true;fitCanvas();return;}
        status.textContent = '그림을 불러오는 중이에요.'; status.hidden = false;
        image.alt = `${topic.title}: ${title}`;
        image.src = `${base}slide-${String(slide).padStart(2, '0')}.png`;
        if (image.complete && image.naturalWidth) status.hidden = true;
    }
    image.addEventListener('load', () => { status.hidden = true;fitCanvas(); });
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
    function label() { const current=currentTopic(),kind=current===topics.ending?'발표 PPT':'기술 PPT';trigger.title = `${current.title} ${kind}`; trigger.setAttribute('aria-label', `${current.title} ${kind} 열기`);if(dialog.open&&current!==topic){topic=current;index=restorePosition();render();} }
    new MutationObserver(label).observe(document.querySelector('main')||document.body,{subtree:true,attributes:true,attributeFilter:['hidden']});
    window.addEventListener('hashchange', label); label();
})();
