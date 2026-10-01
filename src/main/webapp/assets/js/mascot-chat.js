'use strict';
// Explicit questions only. Conversation stays in page memory and never enters localStorage.
(() => {
    if (document.getElementById('gm-chat')) return;
    const context = document.currentScript?.dataset.context ?? '';
    function node(tag, className, text) {
        const element = document.createElement(tag); element.className = className;
        if (text !== undefined) element.textContent = text;
        return element;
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
    input.required = true; input.autocomplete = 'off'; input.placeholder = '감감아, 너는 누구야?';
    const submit = node('button', 'gm-chat-send', '보내기'); submit.type = 'submit';
    form.append(label, input, submit);
    panel.append(header, feed, status, form); document.body.append(panel);
    let history = [], pending = false, controller = null, returnFocus = null;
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
        for (const name of ['tarot', 'dart', 'route']) if (path.endsWith('/' + name)) return name;
        return ['games','result','archive','mypage'].includes(location.hash.slice(1)) ? location.hash.slice(1) : 'home';
    }
    form.addEventListener('submit', async event => {
        event.preventDefault(); const question = input.value.trim(); if (!question || pending) return;
        pending = true; input.disabled = true; submit.disabled = true;
        append(question, 'user'); input.value = ''; status.textContent = '감감이 생각하고 있어요…';
        controller = new AbortController(); const timer = setTimeout(() => controller.abort(), 62000);
        // The server answers one question at a time; a long wait usually means another visitor asked first.
        const waiting = setTimeout(() => { if (pending) status.textContent = '앞에 물어본 친구가 있으면 차례를 기다려요. 조금만 기다려 줘요…'; }, 8000);
        try {
            const sessionResponse = await fetch(context + '/api/session', { credentials: 'same-origin', cache: 'no-store', signal: controller.signal });
            if (!sessionResponse.ok) throw new Error('세션을 확인할 수 없어요. 잠시 후 다시 물어봐 주세요.');
            const { csrfToken } = await sessionResponse.json();
            const response = await fetch(context + '/api/mascot/chat', { method: 'POST', credentials: 'same-origin', signal: controller.signal,
                headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrfToken },
                body: JSON.stringify({ message: question, page: page(), history: history.slice(-6) }) });
            const result = await response.json();
            if (!response.ok) throw new Error(result.message || '잠시 후 다시 물어봐 주세요.');
            if (typeof result.reply !== 'string' || result.reply.length > 361) throw new Error('답변을 확인할 수 없어요. 다시 물어봐 주세요.');
            const turn=append(result.reply, 'assistant');
            const suggestions=Array.isArray(result.recommendations)?result.recommendations:[];
            if(suggestions.length>3)throw new Error('추천 장소 목록을 확인할 수 없어요.');
            for(const place of suggestions){
                if(!Number.isSafeInteger(place.placeId)||typeof place.name!=='string'||typeof place.reason!=='string')throw new Error('추천 장소 정보를 확인할 수 없어요.');
                const card=node('p','gm-chat-place');card.dataset.placeId=String(place.placeId);
                card.append(node('strong','',place.name),node('span','',` (${place.provinceName}${place.provinceName===place.regionName?'':' '+place.regionName})`),node('span','gm-chat-place-reason','\n'+place.reason));
                turn.append(card);
            }
            feed.scrollTop=feed.scrollHeight;
            const checked = typeof result.postprocessing === 'string' && result.postprocessing.includes('checked');
            status.textContent = result.fallbackReason === 'VERIFIED_PLACES' ? 'DB에서 확인한 장소 추천이에요.' :
                result.generationMode === 'MODEL' ? (suggestions.length ? (checked ? '감감의 SLM이 고른 장소예요. 말투가 어긋난 문장은 DB 정보로 고쳐 적었어요.' : '감감의 SLM이 고른 장소와 추천 이유예요.') : '감감의 로컬 AI 답변이에요.') : '지금은 기본 안내로 이야기하고 있어요.';
            if (result.generationMode === 'MODEL' || ['UI_GUIDANCE','VERIFIED_PLACES','NO_MATCHING_PLACES'].includes(result.fallbackReason)) {
                const answerContext=(result.reply+suggestions.map(place=>`\n${place.name}: ${place.reason}`).join('')).slice(0,361);
                history = [...history, { role: 'user', content: question }, { role: 'assistant', content: answerContext }].slice(-6);
            }
        } catch (error) {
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
    addEventListener('pagehide', () => controller?.abort());
    addEventListener('hashchange', () => { if (!panel.hidden) dismiss(); });
})();
