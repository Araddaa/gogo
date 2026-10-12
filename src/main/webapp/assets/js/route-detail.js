'use strict';
(() => {
    const data=document.getElementById('rt-place-data'),dialog=document.getElementById('rt-place-dialog');
    if(!data||!dialog)return;
    let places;try{places=JSON.parse(data.textContent);}catch{return;}
    if(!Array.isArray(places))return;
    const content=document.getElementById('rt-detail-content');
    const labels={NATURE:'자연',CITY:'도시',SEA:'바다',FOOD:'음식',CAFE:'카페',CULTURE:'문화',ACTIVITY:'활동',RELAX:'휴식'};
    const node=(tag,cls,text)=>{const el=document.createElement(tag);el.className=cls||'';if(text!=null)el.textContent=text;return el;};
    const httpUrl=value=>{try{const u=new URL(value);return ['http:','https:'].includes(u.protocol)?u.href:null;}catch{return null;}};
    function showPlace(placeId,button,extra){
        const place=places.find(p=>String(p.placeId)===String(placeId))||(extra&&String(extra.placeId)===String(placeId)?extra:null);if(!place)return;
        content.replaceChildren();
        const imageUrl=typeof place.imageUrl==='string'?httpUrl(place.imageUrl):null;
        if(imageUrl){
            const image=node('img','rt-detail-image');image.src=imageUrl;image.alt=place.name||'여행지';image.referrerPolicy='no-referrer';
            image.addEventListener('error',()=>image.remove(),{once:true});content.append(image);
            if(place.source?.sourceCode==='KTO'||place.sourceCode==='KTO')content.append(node('small','rt-detail-credit','사진: 한국관광공사'));
        }
        content.append(node('p','eyebrow','YOUR TRAVEL SPOT'));
        const title=node('h2','',place.name||'여행지');title.id='rt-detail-title';content.append(title);
        content.append(node('p','rt-detail-address',place.address||[place.provinceName,place.regionName].filter(Boolean).join(' · ')));
        const time=button?.closest('.rt-stop')?.querySelector('time')?.textContent;
        if(time)content.append(node('p','rt-detail-time','예정 방문시간 '+time));
        const tags=node('div','rt-tags');(place.themes||[]).forEach(t=>tags.append(node('i','','#'+(labels[t]||t))));content.append(tags);
        if(place.autoAdded)content.append(node('p','rt-detail-time','동선을 고려해 자동 추가한 관광지예요.'));
        const lat=Number(place.latitude),lng=Number(place.longitude);
        if(Number.isFinite(lat)&&Number.isFinite(lng)&&Math.abs(lat)<=90&&Math.abs(lng)<=180){
            const link=node('a','button primary','지도에서 보기 ↗');link.href='https://map.kakao.com/link/map/'+encodeURIComponent(place.name||'여행지')+','+lat+','+lng;
            link.target='_blank';link.rel='noopener noreferrer';content.append(link);
        }
        content.append(node('p','rt-detail-time','운영시간·요금은 방문 전 확인해주세요.'));
        window.mountPlaceFoodInfo?.(content,place.placeId);
        window.mountPlaceReviews?.(content,place.placeId);
        dialog.showModal();
        content.scrollTop=0;
    }
    document.querySelectorAll('[data-place-id]').forEach(button=>button.addEventListener('click',()=>showPlace(button.dataset.placeId,button)));
    document.addEventListener('route-place-open',event=>showPlace(event.detail?.placeId,null,event.detail?.place));
    document.getElementById('rt-detail-close').addEventListener('click',()=>dialog.close());
    dialog.addEventListener('click',event=>{if(event.target!==dialog)return;const r=dialog.getBoundingClientRect();if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)dialog.close();});
})();
