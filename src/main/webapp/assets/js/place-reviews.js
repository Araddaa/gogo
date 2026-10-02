'use strict';
(() => {
    const context=document.currentScript?.dataset.context||'';
    const el=(tag,cls,text)=>{const n=document.createElement(tag);n.className=cls||'';if(text!=null)n.textContent=text;return n;};
    const button=(text,fn)=>{const n=el('button','review-text-button',text);n.type='button';n.addEventListener('click',fn);return n;};
    window.mountPlaceReviews=function(host,placeId,options={}){
        const root=el('section','place-reviews');host.append(root);
        const head=el('div','reviews-head'),summary=el('h3','','여행자 후기'),sort=el('select','reviews-sort');sort.setAttribute('aria-label','후기 정렬');
        [['latest','최신순'],['high','높은 별점순'],['low','낮은 별점순']].forEach(([value,label])=>{const opt=el('option','',label);opt.value=value;sort.append(opt);});sort.value='latest';head.append(summary,sort);
        const status=el('p','reviews-status','후기를 불러오는 중이에요.');status.setAttribute('role','status');
        const formHost=el('div','review-form-host'),list=el('div','review-list'),pagination=el('nav','reviews-pagination');pagination.setAttribute('aria-label','후기 페이지');
        const previous=button('← 이전',()=>load(page-1)),pageLabel=el('span'),next=button('다음 →',()=>load(page+1));pagination.append(previous,pageLabel,next);pagination.hidden=true;
        root.append(head,status,list,pagination,formHost);let session=null,page=0,version=0,busy=false,openRequested=Boolean(options.openComposer);
        async function api(path,body){const response=await fetch(context+'/api'+path,{credentials:'same-origin',method:body?'POST':'GET',headers:body?{'Content-Type':'application/json','X-CSRF-Token':session?.csrfToken||''}:{},body:body?JSON.stringify(body):undefined});let data;try{data=await response.json();}catch{throw new Error('서버 응답을 확인할 수 없어요. 새로고침해주세요.');}if(!response.ok)throw new Error(data.message||'후기 요청에 실패했어요.');return data;}
        async function mutate(body,message){if(busy)return;busy=true;root.setAttribute('aria-busy','true');try{await api('/place-reviews',{placeId,...body});await load(0);if(root.isConnected)status.textContent=message;}catch(e){status.textContent=e.message;}finally{busy=false;root.setAttribute('aria-busy','false');}}
        function renderForm(mine,open=false){formHost.replaceChildren();
            if(!session?.user){formHost.append(el('p','reviews-login','로그인하면 별점과 후기를 남길 수 있어요.'));return;}
            const disclosure=el('details','review-compose');disclosure.open=open;disclosure.append(el('summary','',mine?'내 후기 수정':'후기 남기기'));
            const form=el('form','review-form');
            const ratingLabel=el('label','','별점'),rating=el('select','review-rating');rating.setAttribute('aria-label','별점');
            for(let i=5;i>=1;i--){const option=el('option','','★'.repeat(i)+' · '+i+'점');option.value=String(i);rating.append(option);}rating.value=String(mine?.rating||5);ratingLabel.append(rating);
            const content=el('textarea');content.setAttribute('aria-label','여행 후기');content.maxLength=1000;content.required=true;content.rows=2;content.placeholder='어떤 점이 좋았나요? 짧게 남겨주세요.';content.value=mine?.content||'';
            const save=el('button','button primary',mine?'수정 저장':'등록');save.type='submit';
            const actions=el('div','review-compose-actions');actions.append(ratingLabel,save);form.append(content,actions);
            form.addEventListener('submit',event=>{event.preventDefault();if(!form.reportValidity())return;const text=content.value.trim();if(!text){status.textContent='후기를 입력해주세요.';return;}mutate({action:'SAVE',rating:Number(rating.value),title:text.split('\n')[0].slice(0,80),content:text},'후기가 저장됐어요.');});disclosure.append(form);formHost.append(disclosure);
        }
        function renderItem(review){const item=el('article','review-item');
            const meta=el('div','review-meta');meta.append(el('strong','review-stars','★'.repeat(review.rating)+'☆'.repeat(5-review.rating)),el('span','',review.nickname+(review.mine?' · 내 후기':'')),el('time','',review.updatedAt.slice(0,10)));item.append(meta);if(!review.content.startsWith(review.title))item.append(el('h4','',review.title));item.append(el('p','review-content',review.content));
            const actions=el('div','review-actions');
            if(review.mine){actions.append(button('수정',()=>{renderForm(review,true);formHost.scrollIntoView({behavior:'smooth',block:'nearest'});formHost.querySelector('textarea').focus();}),button('삭제',()=>{if(confirm('이 후기를 삭제할까요? 삭제한 후기는 복구할 수 없어요.'))mutate({action:'DELETE',reviewId:review.reviewId},'후기를 삭제했어요.');}));}
            else if(session?.user)actions.append(button('신고',()=>{const reason=prompt('신고 사유를 입력해주세요 (최대 300자).');if(reason===null)return;if(!reason.trim()||reason.trim().length>300){status.textContent='신고 사유를 1~300자로 입력해주세요.';return;}mutate({action:'REPORT',reviewId:review.reviewId,reason:reason.trim()},'신고가 접수됐어요. 신고만으로 후기가 자동 삭제되지는 않아요.');}));
            item.append(actions);return item;
        }
        async function load(targetPage=0){const request=++version;previous.disabled=true;next.disabled=true;try{
            const data=await api('/place-reviews?placeId='+encodeURIComponent(placeId)+'&sort='+sort.value+'&page='+targetPage);
            if(request!==version||!root.isConnected)return;page=targetPage;
            summary.textContent=data.count?'★ '+data.average+' · 후기 '+data.count+'개':'여행자 후기 · 아직 후기가 없어요';
            list.replaceChildren();renderForm(data.mine,openRequested);data.items.forEach(review=>list.append(renderItem(review)));const totalPages=data.totalPages||Math.ceil(data.count/5);pagination.hidden=totalPages<=1;pageLabel.textContent=(page+1)+' / '+totalPages;previous.disabled=page===0;next.disabled=!data.hasMore;status.textContent=data.count?'':'첫 여행 후기를 남겨보세요.';
            options.onChange?.({count:data.count,average:data.average,reviewedByMe:Boolean(data.mine)});
            if(openRequested){openRequested=false;formHost.scrollIntoView({behavior:'smooth',block:'nearest'});formHost.querySelector('textarea')?.focus();}
        }catch(e){if(request===version&&root.isConnected){status.textContent=e.message;previous.disabled=page===0;next.disabled=false;}}}
        sort.addEventListener('change',()=>load(0));
        api('/session').then(value=>{session=value;return load(0);}).catch(e=>{if(root.isConnected)status.textContent=e.message;});
    };
})();
