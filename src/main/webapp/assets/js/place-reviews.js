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
        const filters=el('div','review-filters'),all=button('전체 후기',()=>{tipsOnly=false;load(0);}),tips=button('여행 팁 있는 후기',()=>{tipsOnly=true;load(0);});filters.append(all,tips);
        const legacyHost=el('section','review-legacy-tips');
        root.append(head,filters,status,list,pagination,legacyHost,formHost);let session=null,page=0,version=0,busy=false,openRequested=Boolean(options.openComposer),tipsOnly=false,tipTags={};
        async function api(path,body,photos){let payload=body?JSON.stringify(body):undefined;const headers=body?{'Content-Type':'application/json','X-CSRF-Token':session?.csrfToken||''}:{};
            if(photos){payload=new FormData();payload.append('body',JSON.stringify({...body,keepPhotoIds:photos.keep}));photos.files.forEach(file=>payload.append('photos',file));delete headers['Content-Type'];}
            const response=await fetch(context+'/api'+path,{credentials:'same-origin',method:body?'POST':'GET',headers,body:payload});let data;try{data=await response.json();}catch{throw new Error('서버 응답을 확인할 수 없어요. 새로고침해주세요.');}if(!response.ok)throw new Error(data.message||'후기 요청에 실패했어요.');return data;}
        async function mutate(body,message,photos){if(busy)return;busy=true;root.setAttribute('aria-busy','true');try{await api('/place-reviews',{placeId,...body},photos);await load(0);if(root.isConnected)status.textContent=message;}catch(e){status.textContent=e.message;}finally{busy=false;root.setAttribute('aria-busy','false');}}
        function renderForm(mine,open=false){formHost.replaceChildren();
            if(!session?.user){formHost.append(el('p','reviews-login','로그인하면 별점과 후기를 남길 수 있어요.'));return;}
            const disclosure=el('details','review-compose');disclosure.open=open;disclosure.append(el('summary','',mine?'내 후기 수정':'후기 남기기'));
            const form=el('form','review-form');
            const ratingLabel=el('label','review-rating-field','이 여행은 어땠나요?'),rating=el('select','review-rating');rating.setAttribute('aria-label','별점');
            for(let i=5;i>=1;i--){const option=el('option','','★'.repeat(i)+' · '+i+'점');option.value=String(i);rating.append(option);}rating.value=String(mine?.rating||5);ratingLabel.append(rating);
            const contentLabel=el('label','review-content-field','여행 후기'),content=el('textarea');content.setAttribute('aria-label','여행 후기');content.maxLength=1000;content.required=true;content.rows=3;content.placeholder='어떤 점이 좋았나요? 짧게 남겨주세요.';content.value=mine?.content||'';
            contentLabel.append(content);
            const counter=el('small','review-character-count');const updateCount=()=>{counter.textContent=content.value.length+' / 1,000';};content.addEventListener('input',updateCount);updateCount();
            const save=el('button','button primary review-save',mine?'수정 저장':'후기 등록');save.type='submit';
            let keep=[...(mine?.photoIds||[])],files=[],reading=false;
            const photoBox=el('div','review-photo-picker'),photoLabel=el('label','review-photo-trigger','＋ 사진 첨부'),picker=el('input','review-file-input');picker.type='file';picker.accept='image/jpeg,image/png';picker.multiple=true;photoLabel.append(picker);
            picker.setAttribute('aria-label','후기 사진 첨부');
            const preview=el('div','review-photo-previews'),hint=el('small','review-photo-hint','최대 3장 · JPG/PNG · 장당 2MB'),photoCount=el('span','review-photo-count');const photoToolbar=el('div','review-photo-toolbar');photoToolbar.append(photoLabel,photoCount,hint);photoBox.append(photoToolbar,preview);
            function drawPhotos(){photoCount.textContent=(keep.length+files.length)+' / 3';preview.hidden=keep.length+files.length===0;preview.replaceChildren();const tile=(src,remove)=>{const box=el('div','review-photo-preview'),image=el('img');image.src=src;image.alt='첨부할 후기 사진';const removeButton=button('삭제',remove);removeButton.setAttribute('aria-label','첨부 사진 삭제');box.append(image,removeButton);preview.append(box);};
                keep.forEach(id=>tile(context+'/review-photos/'+id,()=>{keep=keep.filter(v=>v!==id);drawPhotos();}));files.forEach(entry=>tile(entry.src,()=>{files=files.filter(v=>v!==entry);drawPhotos();}));}
            picker.addEventListener('change',async()=>{if(reading||busy)return;const chosen=Array.from(picker.files||[]);picker.value='';if(keep.length+files.length+chosen.length>3){status.textContent='사진은 최대 3장까지 첨부할 수 있어요.';return;}if(chosen.some(file=>!['image/jpeg','image/png'].includes(file.type)||file.size>2*1024*1024)){status.textContent='2MB 이하 JPG 또는 PNG 사진을 선택해주세요.';return;}
                reading=true;save.disabled=true;try{const entries=await Promise.all(chosen.map(file=>new Promise((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve({file,src:reader.result});reader.onerror=()=>reject(new Error('사진을 읽지 못했어요.'));reader.readAsDataURL(file);})));files.push(...entries);drawPhotos();status.textContent='';}catch(e){status.textContent=e.message;}finally{reading=false;save.disabled=false;}});drawPhotos();
            const tipDetails=el('details','review-tip-compose');tipDetails.open=false;const tipSummary=el('summary','','여행 팁'),tipBadge=el('span','review-optional',mine?.tip?'작성됨':'선택');tipSummary.append(tipBadge);tipDetails.append(tipSummary);
            const tipFields=el('div','review-tip-fields'),enableLabel=el('label','review-tip-enable'),enable=el('input');enable.type='checkbox';enable.checked=Boolean(mine?.tip);enableLabel.append(enable,el('span','','여행 팁 함께 남기기'));
            const tipText=el('textarea');tipText.maxLength=2000;tipText.rows=3;tipText.setAttribute('aria-label','여행 팁');tipText.placeholder='주차 방법, 덜 붐비는 시간, 사진 찍기 좋은 곳 등을 알려주세요.';tipText.value=mine?.tip?.content||'';
            const dateLabel=el('label','','방문일 (선택)'),date=el('input');date.type='date';date.min='1900-01-01';date.max=new Date().toLocaleDateString('sv-SE',{timeZone:'Asia/Seoul'});date.value=mine?.tip?.visitDate||'';dateLabel.append(date);
            const choices=el('div','review-tip-tags'),checks=[];for(const [code,label]of Object.entries(tipTags)){const labelEl=el('label'),check=el('input');check.type='checkbox';check.value=code;check.checked=Boolean(mine?.tip?.tags?.includes(code));labelEl.append(check,el('span','',label));checks.push(check);choices.append(labelEl);}
            function toggleTip(){tipBadge.textContent=enable.checked?'작성 중':'선택';tipText.disabled=date.disabled=!enable.checked;tipText.required=enable.checked;checks.forEach(check=>check.disabled=!enable.checked);}enable.addEventListener('change',toggleTip);toggleTip();
            tipFields.append(enableLabel,tipText,dateLabel,choices,el('small','','방문일과 태그는 선택이에요. 팁을 해제하면 저장 시 제거돼요.'));tipDetails.append(tipFields);
            const actions=el('div','review-compose-actions');actions.append(counter,save);form.append(ratingLabel,contentLabel,photoBox,tipDetails,actions);
            form.addEventListener('submit',event=>{event.preventDefault();if(reading||!form.reportValidity())return;const text=content.value.trim();if(!text){status.textContent='후기를 입력해주세요.';return;}const photos=files.length||(mine?.photoIds||[]).length?{keep,files:files.map(entry=>entry.file)}:undefined;mutate({action:'SAVE',rating:Number(rating.value),title:text.split('\n')[0].slice(0,80),content:text,tip:enable.checked?{content:tipText.value.trim(),visitDate:date.value,tags:checks.filter(check=>check.checked).map(check=>check.value)}:null},'후기가 저장됐어요.',photos);});disclosure.append(form);formHost.append(disclosure);
        }
        function renderItem(review){const item=el('article','review-item');
            const meta=el('div','review-meta');meta.append(el('strong','review-stars','★'.repeat(review.rating)+'☆'.repeat(5-review.rating)),el('span','',review.nickname+(review.mine?' · 내 후기':'')),el('time','',review.updatedAt.slice(0,10)));item.append(meta);if(!review.content.startsWith(review.title))item.append(el('h4','',review.title));item.append(el('p','review-content',review.content));
            if(review.photoIds?.length){const gallery=el('div','review-photo-gallery');review.photoIds.forEach(id=>{if(!/^\d+$/.test(String(id)))return;const link=el('a');link.href=context+'/review-photos/'+id;link.target='_blank';link.rel='noopener';link.setAttribute('aria-label','후기 사진 크게 보기');const image=el('img');image.src=link.href;image.alt='여행자가 첨부한 후기 사진';image.loading='lazy';link.append(image);gallery.append(link);});item.append(gallery);}
            if(review.tip){const box=el('aside','review-tip-card');box.append(el('strong','','가기 전에 알아두면 좋아요'),el('p','',review.tip.content));const labels=el('div','review-tip-badges');for(const code of review.tip.tags||[])labels.append(el('span','',tipTags[code]||code));if(review.tip.visitDate)labels.append(el('time','','방문 '+review.tip.visitDate));box.append(labels);item.append(box);}
            const actions=el('div','review-actions');
            if(review.mine){actions.append(button('수정',()=>{renderForm(review,true);formHost.scrollIntoView({behavior:'smooth',block:'nearest'});formHost.querySelector('textarea').focus();}),button('삭제',()=>{if(confirm('이 후기와 함께 저장한 여행 팁·사진을 삭제할까요? 삭제한 내용은 복구할 수 없어요.'))mutate({action:'DELETE',reviewId:review.reviewId},'후기를 삭제했어요.');}));}
            else if(session?.user)actions.append(button('신고',()=>{const reason=prompt('신고 사유를 입력해주세요 (최대 300자).');if(reason===null)return;if(!reason.trim()||reason.trim().length>300){status.textContent='신고 사유를 1~300자로 입력해주세요.';return;}mutate({action:'REPORT',reviewId:review.reviewId,reason:reason.trim()},'신고가 접수됐어요. 신고만으로 후기가 자동 삭제되지는 않아요.');}));
            item.append(actions);return item;
        }
        async function load(targetPage=0){const request=++version;previous.disabled=true;next.disabled=true;try{
            const data=await api('/place-reviews?placeId='+encodeURIComponent(placeId)+'&sort='+sort.value+'&page='+targetPage+(tipsOnly?'&filter=tips':''));
            if(request!==version||!root.isConnected)return;page=targetPage;
            summary.textContent=tipsOnly?'여행 팁 있는 후기 · '+data.count+'개':data.count?'★ '+data.average+' · 후기 '+data.count+'개':'여행자 후기 · 아직 후기가 없어요';
            tipTags=data.tipTags||{};all.setAttribute('aria-pressed',String(!tipsOnly));tips.setAttribute('aria-pressed',String(tipsOnly));list.replaceChildren();renderForm(data.mine,openRequested);data.items.forEach(review=>list.append(renderItem(review)));const totalPages=data.totalPages||Math.ceil(data.count/5);pagination.hidden=totalPages<=1;pageLabel.textContent=(page+1)+' / '+totalPages;previous.disabled=page===0;next.disabled=!data.hasMore;status.textContent=data.count?'':tipsOnly?'여행 팁이 있는 후기가 아직 없어요.':'첫 여행 후기를 남겨보세요.';
            if(!tipsOnly)options.onChange?.({count:data.count,average:data.average,reviewedByMe:Boolean(data.mine)});
            legacyHost.replaceChildren();legacyHost.hidden=!data.legacyTips?.length;if(data.legacyTips?.length){legacyHost.append(el('h4','','이 장소의 여행 팁 · 기존 여행자 메모'));for(const note of data.legacyTips){const card=el('article','review-tip-card');card.append(el('strong','',note.title),el('p','',note.tip));const link=el('a','','경험과 팁 자세히 보기 ↗');link.href=context+'/travel-notes/view?id='+encodeURIComponent(note.postId);card.append(link);legacyHost.append(card);}}
            if(openRequested){openRequested=false;formHost.scrollIntoView({behavior:'smooth',block:'nearest'});formHost.querySelector('textarea')?.focus();}
        }catch(e){if(request===version&&root.isConnected){status.textContent=e.message;previous.disabled=page===0;next.disabled=false;}}}
        sort.addEventListener('change',()=>load(0));
        api('/session').then(value=>{session=value;return load(0);}).catch(e=>{if(root.isConnected)status.textContent=e.message;});
    };
})();
