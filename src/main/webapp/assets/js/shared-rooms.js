'use strict';
(() => {
    if(document.getElementById('shared-rooms-widget'))return;
    const ctx=document.body.dataset.context||'';
    const style=document.createElement('link');style.rel='stylesheet';style.href=ctx+'/assets/css/shared-rooms.css?v=2';document.head.append(style);
    const widget=document.createElement('aside');widget.id='shared-rooms-widget';widget.hidden=true;widget.setAttribute('aria-label','참여 중인 공유 여행방');
    const toggle=document.createElement('button');toggle.type='button';toggle.className='shared-rooms-bubble';toggle.setAttribute('aria-expanded','false');toggle.setAttribute('aria-controls','shared-rooms-list-panel');
    const panel=document.createElement('section');panel.id='shared-rooms-list-panel';panel.hidden=true;
    const head=document.createElement('div');head.className='shared-rooms-heading';const title=document.createElement('strong');title.textContent='내 공유방 · 종료 결과';const close=document.createElement('button');close.type='button';close.textContent='×';close.setAttribute('aria-label','공유방 목록 닫기');head.append(title,close);
    const notice=document.createElement('p');notice.className='shared-rooms-notice';notice.setAttribute('role','status');
    const list=document.createElement('div');list.className='shared-rooms-list';panel.append(head,notice,list);widget.append(panel,toggle);document.body.append(widget);
    let items=[],opened=false,pending=false,version=0;
    function show(open){opened=open;panel.hidden=!open;toggle.setAttribute('aria-expanded',String(open));widget.hidden=!items.length&&!open;}
    async function refresh(){if(pending)return;const current=++version;try{const response=await fetch(ctx+'/api/shared-trips',{credentials:'same-origin'});if(current!==version)return;if(response.status===401){items=[];opened=false;widget.hidden=true;return;}if(!response.ok)throw new Error('공유방 목록을 불러오지 못했어요.');const data=await response.json();if(current!==version)return;items=data.items||[];render();}catch(e){if(opened)notice.textContent=e.message;}}
    function render(){const finished=items.filter(room=>room.closed).length;toggle.textContent='💬 공유방'+(items.length?' · 진행 '+(items.length-finished)+(finished?' / 종료 '+finished:''):'');list.replaceChildren();widget.hidden=!items.length&&!opened;
        if(!items.length){const empty=document.createElement('p');empty.textContent='참여 중인 공유방이 없어요.';list.append(empty);}
        for(const room of items){const card=document.createElement('div');card.className='shared-rooms-card'+(room.closed?' is-finished':'');const link=document.createElement('a');link.href=ctx+'/shared-trip?room='+encodeURIComponent(room.roomId);const name=document.createElement('strong');name.textContent=room.title;const meta=document.createElement('small');meta.textContent=room.dayCount+'일 · '+(room.closed?'종료됨 · 결과 보기 →':({OWNER:'방장',EDITOR:'편집 가능',VIEWER:'열람 전용'}[room.role]||'참여자'));link.append(name,meta);card.append(link);if(!room.closed){const exit=document.createElement('button');exit.type='button';exit.className='shared-rooms-exit';exit.textContent=room.role==='OWNER'?'방 종료':'나가기';exit.addEventListener('click',()=>depart(room));card.append(exit);}list.append(card);}
    }
    async function depart(room){if(pending||room.closed)return;const ending=room.role==='OWNER';if(!confirm(ending?'편집과 실시간 공유를 마치고 최종 결과를 저장할까요? 기존 참여자들은 결과를 계속 볼 수 있어요.':'이 방에서 나갈까요? 내 공유방 목록에서 사라져요. 다시 참여하려면 초대 링크가 필요해요.'))return;
        pending=true;list.querySelectorAll('button').forEach(b=>b.disabled=true);notice.textContent='처리 중…';
        try{const response=await fetch(ctx+'/api/session',{credentials:'same-origin'});if(!response.ok)throw new Error('다시 로그인해주세요.');const session=await response.json();const result=await fetch(ctx+'/api/shared-trips',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/json','X-CSRF-Token':session.csrfToken},body:JSON.stringify({action:ending?'CLOSE':'LEAVE',room:room.roomId})});const data=await result.json();if(!result.ok)throw new Error(data.message||'처리하지 못했어요.');notice.textContent=ending?'공유방을 종료했어요.':'공유방에서 나갔어요.';window.dispatchEvent(new CustomEvent('gogo-room-ended',{detail:{roomId:room.roomId,ended:ending,message:notice.textContent}}));}
        catch(e){notice.textContent=e.message;}finally{pending=false;await refresh();list.querySelectorAll('button').forEach(b=>b.disabled=false);}
    }
    toggle.addEventListener('click',()=>{show(!opened);if(opened){notice.textContent='';refresh();}});close.addEventListener('click',()=>show(false));
    document.addEventListener('keydown',e=>{if(e.key==='Escape'&&opened){show(false);toggle.focus();}});
    window.addEventListener('focus',refresh);window.addEventListener('gogo-session-changed',refresh);window.addEventListener('gogo-rooms-changed',refresh);
    setInterval(()=>{if(!document.hidden)refresh();},20000);refresh();
})();
