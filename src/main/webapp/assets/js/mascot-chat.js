'use strict';
// Recent turns stay in page memory; bounded travel conditions live in the HTTP session, never localStorage.
(() => {
    if (document.getElementById('gm-chat')) return;
    const context = document.currentScript?.dataset.context ?? '';
    function node(tag, className, text) {
        const element = document.createElement(tag); element.className = className;
        if (text !== undefined) element.textContent = text;
        return element;
    }
    function externalLink(url, text, search = false) {
        try {
            const parsed = new URL(url);
            if (!['http:', 'https:'].includes(parsed.protocol) || parsed.username || parsed.password || parsed.port ||
                !parsed.hostname.includes('.') || parsed.hostname.includes(':') || /^[\d.]+$/.test(parsed.hostname) || parsed.hostname.endsWith('.local') ||
                (search && (parsed.origin !== 'https://search.naver.com' || parsed.pathname !== '/search.naver'))) return null;
            const link = node('a', 'gm-chat-web-link', text); link.href = parsed.href;
            link.target = '_blank'; link.rel = 'noopener noreferrer'; return link;
        } catch { return null; }
    }
    const panel = node('section', 'gm-chat-panel'); panel.id = 'gm-chat'; panel.hidden = true;
    panel.setAttribute('role', 'dialog'); panel.setAttribute('aria-label', '감감과 여행 이야기');
    const header = node('div', 'gm-chat-header'), title = node('h2', '', '감감과 여행 이야기');
    const close = node('button', 'gm-chat-close', '×'); close.type = 'button'; close.setAttribute('aria-label', '감감 대화 닫기');
    header.append(title, close);
    const feed = node('div', 'gm-chat-feed'); feed.setAttribute('role', 'log'); feed.setAttribute('aria-live', 'polite');
    feed.setAttribute('aria-label', '대화 내용');
    const status = node('p', 'gm-chat-status', '감감에게 여행이나 게임 이용법을 물어봐요.'); status.setAttribute('role', 'status');
    const form = node('form', 'gm-chat-form'), label = node('label', 'gm-chat-label', '감감에게 질문');
    label.htmlFor = 'gm-chat-input';
    const input = node('textarea', 'gm-chat-input'); input.id = 'gm-chat-input'; input.rows = 2; input.maxLength = 240;
    input.required = true; input.autocomplete = 'off'; input.placeholder = '경복궁 방문 전 주의사항 알려줘';
    const submit = node('button', 'gm-chat-send', '보내기'); submit.type = 'submit';
    form.append(label, input, submit);
    panel.append(header, feed, status, form); document.body.append(panel);
    let history = [], pending = false, controller = null, returnFocus = null, noteRequest = null;
    function askNotes(place) {
        if (pending) return;
        open(); input.value = `${place.name} 방문 전 주의사항 알려줘`;
        noteRequest = {action:'NOTE_SUMMARY',placeId:place.placeId}; form.requestSubmit();
    }
    function noteButton(place) {
        const button=node('button','gm-chat-note-button','방문 전 주의사항');button.type='button';
        button.addEventListener('click',()=>askNotes(place));return button;
    }
    input.addEventListener('input',()=>{noteRequest=null;});
    function append(text, who) {
        const row = node('div', `gm-chat-turn gm-chat-${who}`);
        row.append(node('span', 'gm-chat-speaker', who === 'user' ? '나' : '감감'), node('p', '', text));
        feed.append(row); feed.scrollTop = feed.scrollHeight;
        while (feed.children.length > 20) feed.firstElementChild.remove();
        return row;
    }
    append('안녕, 나는 감감이야! 별 친구와 같이 여행 이야기를 해볼까?', 'assistant');
    function open() {
        if (document.querySelector('dialog[open]')) return;
        returnFocus = document.activeElement; panel.hidden = false; document.body.classList.add('gm-chat-open');
        document.dispatchEvent(new CustomEvent('gogo:mascot-chat-state', { detail: { open: true } })); input.focus();
    }
    function dismiss() {
        panel.hidden = true; document.body.classList.remove('gm-chat-open'); controller?.abort();
        document.dispatchEvent(new CustomEvent('gogo:mascot-chat-state', { detail: { open: false } }));
        if (returnFocus?.isConnected) returnFocus.focus({ preventScroll: true });
    }
    function page() {
        const path = location.pathname;
        if (path.includes('/travel-notes')) return 'notes';
        if (path.includes('/shared-trip')) return 'shared';
        for (const name of ['tarot', 'dart', 'route']) if (path.endsWith('/' + name)) return name;
        return ['games','result','archive','mypage'].includes(location.hash.slice(1)) ? location.hash.slice(1) : 'home';
    }
    form.addEventListener('submit', async event => {
        event.preventDefault(); const question = input.value.trim(); if (!question || pending) return;
        pending = true; input.disabled = true; submit.disabled = true;
        const questionTurn=append(question, 'user');
        status.textContent = '감감이 생각하고 있어요…';
        controller = new AbortController(); const timer = setTimeout(() => controller.abort(), 62000);
        // The server answers one question at a time; a long wait usually means another visitor asked first.
        const waiting = setTimeout(() => { if (pending) status.textContent = '앞에 물어본 친구가 있으면 차례를 기다려요. 조금만 기다려 줘요…'; }, 8000);
        try {
            const sessionResponse = await fetch(context + '/api/session', { credentials: 'same-origin', cache: 'no-store', signal: controller.signal });
            if (!sessionResponse.ok) throw new Error('세션을 확인할 수 없어요. 잠시 후 다시 물어봐 주세요.');
            const { csrfToken } = await sessionResponse.json();
            const response = await fetch(context + '/api/mascot/chat', { method: 'POST', credentials: 'same-origin', signal: controller.signal,
                headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrfToken },
                body: JSON.stringify({ message: question, page: page(), history: history.slice(-6), ...noteRequest }) });
            const result = await response.json();
            if (!response.ok) throw new Error(result.message || '잠시 후 다시 물어봐 주세요.');
            if (typeof result.reply !== 'string' || result.reply.length > 361) throw new Error('답변을 확인할 수 없어요. 다시 물어봐 주세요.');
            const suggestions=Array.isArray(result.recommendations)?result.recommendations:[];
            if(suggestions.length>3)throw new Error('추천 장소 목록을 확인할 수 없어요.');
            for(const place of suggestions){
                if(!Number.isSafeInteger(place.placeId)||typeof place.name!=='string'||typeof place.reason!=='string')throw new Error('추천 장소 정보를 확인할 수 없어요.');
            }
            // Temporary outages keep the draft for a retry. A rejected model reply is an answered turn: what the user said
            // in it (e.g. "커피로 바꿔줘") must stay in the conversation for the next questions.
            if(['BUSY','QUEUE_FULL','MODEL_UNAVAILABLE','PLACE_DATABASE_UNAVAILABLE','NOTE_DATABASE_UNAVAILABLE'].includes(result.fallbackReason))throw new Error(result.reply);
            if(['WEB_SEARCH_BUSY','WEB_SEARCH_LIMIT'].includes(result.fallbackReason))throw new Error(result.reply);
            const turn=append(result.reply, 'assistant');
            for(const place of suggestions){
                const card=node('p','gm-chat-place');card.dataset.placeId=String(place.placeId);
                card.append(node('strong','',place.name),node('span','',` (${place.provinceName}${place.provinceName===place.regionName?'':' '+place.regionName})`),node('span','gm-chat-place-reason','\n'+place.reason));
                card.append(noteButton(place));turn.append(card);
            }
            for(const place of (result.notePlaces || [])) {
                const button=node('button','gm-chat-note-button',`${place.name} · ${place.region}`);button.type='button';
                button.addEventListener('click',()=>askNotes(place));turn.append(button);
            }
            const summary=result.noteSummary;
            if(summary) {
                turn.append(node('strong','gm-chat-note-heading',`${summary.placeName} · ${summary.region}`));
                if(summary.topics.length)turn.append(node('p','gm-chat-note-tags',summary.topics.map(t=>`${t.label} ${t.count}건`).join(' · ')));
                for(const source of summary.sources) {
                    const card=node('section','gm-chat-note-source');
                    card.append(node('strong','','방문일 '+source.visitDate),node('p','','주의할 점 (원문 발췌)\n'+source.warning),node('p','','이렇게 해결했어요 (원문 발췌)\n'+source.tip));
                    const link=node('a','gm-chat-note-link',source.title+' · 원문 보기');
                    link.href=context+'/travel-notes/view?id='+encodeURIComponent(source.postId);card.append(link);turn.append(card);
                }
            }
            const web=result.webSearch;
            if(web) {
                const date=new Date(web.searchedAt);
                const when=Number.isNaN(date.getTime())?'시점 확인 불가':date.toLocaleString('ko-KR',{timeZone:'Asia/Seoul'});
                turn.append(node('p','gm-chat-web-meta',`${web.provider} · 검색 시점 ${when} (한국 시간)${web.cached?' · 저장된 검색 결과':''}`));
                for(const source of (Array.isArray(web.sources)?web.sources.slice(0,3):[])) {
                    const link=externalLink(source.url,source.title);
                    if(!link)continue;
                    const card=node('section','gm-chat-web-source');
                    card.append(link,node('small','gm-chat-web-domain',new URL(source.url).hostname),node('p','',source.excerpt));turn.append(card);
                }
                const searchLink=externalLink(web.searchUrl,'네이버에서 직접 검색하기',true);
                if(searchLink)turn.append(searchLink);
            }
            feed.scrollTop=feed.scrollHeight;
            const checked = typeof result.postprocessing === 'string' && result.postprocessing.includes('checked');
            status.textContent = result.fallbackReason?.startsWith('WEB_SEARCH_') ? (result.fallbackReason==='WEB_SEARCH_RESULTS'?'웹 검색 자료의 발췌예요. 최신 정보는 출처에서 확인해 주세요.':result.reply) :
                result.fallbackReason === 'VERIFIED_NOTE_SUMMARY' ? (summary?.sampledPosts===0 ? '이 여행지의 공개 주의노트가 아직 없어요.' : '공개 주의노트의 태그와 원문 발췌를 정리했어요. 최신 사실의 확인 결과는 아니에요.') :
                result.fallbackReason === 'VERIFIED_PLACES' ? 'DB에서 확인한 장소 추천이에요.' :
                result.fallbackReason === 'PLACE_LOCATION' ? '여행지 DB에 등록된 주소로 답했어요.' :
                result.generationMode === 'MODEL' ? (suggestions.length ? (checked ? '감감의 SLM이 고른 장소예요. 말투가 어긋난 문장은 DB 정보로 고쳐 적었어요.' : '감감의 SLM이 고른 장소와 추천 이유예요.') : '감감의 로컬 AI 답변이에요.') : '지금은 기본 안내로 이야기하고 있어요.';
            // Every answered turn is context, rule notices included ("우리 반려견 이름은 두부야" answered by a notice is still
            // something the user said). Not kept: privacy turns, and web-search prompts that keep the draft for editing.
            const keep = result.fallbackReason !== 'PRIVACY_GUIDANCE' && (!result.fallbackReason?.startsWith('WEB_SEARCH_') || result.fallbackReason === 'WEB_SEARCH_RESULTS');
            if (keep) {
                const answerContext=(result.reply+suggestions.map(place=>`\n${place.name}: ${place.reason}`).join('')).slice(0,361);
                history = [...history, { role: 'user', content: question }, { role: 'assistant', content: answerContext }].slice(-6);
            }
            if(!result.fallbackReason?.startsWith('WEB_SEARCH_')||result.fallbackReason==='WEB_SEARCH_RESULTS')input.value = '';
            noteRequest=null;
        } catch (error) {
            questionTurn.remove(); // The preserved draft can be retried without duplicate unanswered turns.
            status.textContent = error.name === 'AbortError' ? '대화를 잠시 멈췄어요. 다시 물어봐 주세요.' : error.message;
        } finally {
            clearTimeout(timer); clearTimeout(waiting); controller = null; pending = false; input.disabled = false; submit.disabled = false;
            if (!panel.hidden) input.focus();
        }
    });
    input.addEventListener('keydown', event => { if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) { event.preventDefault(); form.requestSubmit(); } });
    close.addEventListener('click', dismiss);
    panel.addEventListener('keydown', event => { if (event.key === 'Escape') { event.preventDefault(); dismiss(); } });
    document.addEventListener('gogo:mascot-chat', open);
    document.addEventListener('click',event=>{
        const button=event.target.closest?.('[data-mascot-notes]');
        if(button)askNotes({placeId:Number(button.dataset.placeId),name:button.dataset.placeName});
    });
    addEventListener('pagehide', () => controller?.abort());
    addEventListener('hashchange', () => { if (!panel.hidden) dismiss(); });
})();
