'use strict';
(() => {
    const form=document.getElementById('rt-editor-form'),data=document.getElementById('rt-place-data');if(!form||!data)return;
    let places;try{places=JSON.parse(data.textContent);}catch{return;}
    const byId=new Map(places.map(p=>[String(p.placeId),p]));
    const baseIds=new Set(byId.keys());let searchIds=null,searchVersion=0;
    const input=document.getElementById('rt-editor-ids'),pool=document.getElementById('rt-editor-pool'),order=document.getElementById('rt-editor-order'),status=document.getElementById('rt-editor-status');
    let ids=input.value?input.value.split(','):[];
    if(!ids.length){try{ids=JSON.parse(document.getElementById('rt-map-data').textContent).days.flatMap(d=>d.stops.map(s=>String(s.placeId)));}catch{}}
    ids=[...new Set(ids)].filter(id=>byId.has(id)).slice(0,12);
    let dragged=null,map,layer;
    function button(text,fn){const b=document.createElement('button');b.type='button';b.textContent=text;b.addEventListener('click',fn);return b;}
    function add(id){if(ids.includes(id))return;if(ids.length>=12){status.textContent='최대 12곳까지 넣을 수 있어요.';return;}ids.push(id);render();}
    function preview(){if(!map)return;layer.clearLayers();const coords=ids.map(id=>[byId.get(id).latitude,byId.get(id).longitude]);
        coords.forEach((c,i)=>{const tip=document.createElement('span');tip.textContent=byId.get(ids[i]).name;
            const icon=L.divIcon({className:'rt-editor-pin',html:'<span>✓</span>',iconSize:[32,32],iconAnchor:[16,16]});
            L.marker(c,{icon,title:byId.get(ids[i]).name}).bindTooltip(tip).addTo(layer);});
        if(coords.length)map.fitBounds(coords,{padding:[25,25],maxZoom:14});}
    function row(id,index,selected){const p=byId.get(id),r=document.createElement('div');r.className='rt-editor-row';r.draggable=!selected;
        const title=document.createElement('span');title.textContent=p.name;r.append(title);
        if(!selected){r.addEventListener('dragstart',e=>{dragged=id;e.dataTransfer.setData('text/plain',id);});r.addEventListener('dragend',()=>dragged=null);}
        if(selected){const remove=button('빼기',()=>{ids=ids.filter(v=>v!==id);render();});remove.setAttribute('aria-label',p.name+' 선택 해제');r.append(remove);
        }else{
            r.className='rt-editor-candidate';r.replaceChildren();
            const photo=document.createElement('div');photo.className='rt-editor-candidate-photo';photo.textContent='사진 준비 중';
            try{const url=new URL(p.imageUrl);if(['http:','https:'].includes(url.protocol)){const image=document.createElement('img');image.src=url.href;image.alt=p.name;image.loading='lazy';image.referrerPolicy='no-referrer';image.draggable=false;image.addEventListener('error',()=>image.remove(),{once:true});photo.append(image);}}catch{}
            const info=document.createElement('div');info.className='rt-editor-candidate-info';
            const name=document.createElement('strong');name.textContent=p.name;
            const region=document.createElement('small');region.textContent=[p.provinceName,p.regionName].filter(Boolean).join(' · ')||'지역 정보 확인 중';
            const address=document.createElement('p');address.textContent=p.address||'주소 정보가 없어요. 상세보기에서 지도 위치를 확인해주세요.';
            info.append(name,region,address);
            const actions=document.createElement('div');actions.className='rt-editor-candidate-actions';
            actions.append(button('상세보기',()=>document.dispatchEvent(new CustomEvent('route-place-open',{detail:{placeId:id,place:p}}))),button('+ 가고 싶은 곳',()=>add(id)));
            r.append(photo,info,actions);
        }return r;}
    function render(){input.value=ids.join(',');pool.replaceChildren();order.replaceChildren();
        const candidates=(searchIds===null?[...byId.keys()]:searchIds).filter(id=>!ids.includes(id));
        candidates.forEach(id=>pool.append(row(id,0,false)));
        ids.forEach((id,i)=>order.append(row(id,i,true)));const empty=document.getElementById('rt-editor-pool-empty');empty.hidden=candidates.length>0;empty.textContent=searchIds===null?'추천 후보를 모두 넣었어요. 검색해서 다른 장소를 찾아보세요.':'추가할 검색 결과가 없어요. 이미 넣은 장소이거나 다른 검색어가 필요해요.';
        status.textContent=ids.length+' / 12곳 · 방문 순서는 감감이 계산해요.';preview();}
    order.addEventListener('dragover',e=>e.preventDefault());order.addEventListener('drop',e=>{e.preventDefault();if(dragged&&byId.has(dragged))add(dragged);});
    form.addEventListener('submit',e=>{if(e.submitter?.value==='resetEdit')return;if(!ids.length){e.preventDefault();status.textContent='여행지를 하나 이상 넣어주세요.';}});
    const dialog=document.getElementById('rt-editor');
    const query=document.getElementById('rt-editor-query'),searchStatus=document.getElementById('rt-editor-search-status');
    async function search(){const keyword=query.value.trim();const request=++searchVersion;
        if(keyword.length<2){searchStatus.textContent='검색어를 2자 이상 입력해주세요.';return;}
        searchStatus.textContent='여행지를 찾고 있어요.';
        try{const response=await fetch((form.dataset?.searchUrl||'/api/place-search')+'?q='+encodeURIComponent(keyword),{credentials:'same-origin'});const result=await response.json();if(request!==searchVersion)return;if(!response.ok)throw new Error(result.message||'검색하지 못했어요.');
            // Discard previous unselected search results, keeping memory bounded and selected places intact.
            for(const id of byId.keys())if(!baseIds.has(id)&&!ids.includes(id))byId.delete(id);
            searchIds=[];for(const place of result.items){const id=String(place.placeId);byId.set(id,place);searchIds.push(id);}
            searchStatus.textContent=result.items.length?result.items.length+'곳을 찾았어요'+(result.items.length===20?' · 최대 20곳 표시, 지역명을 더해 좁혀보세요.':'.'):'일치하는 등록 여행지가 없어요. 다른 이름이나 지역으로 검색해주세요.';render();
        }catch(e){if(request===searchVersion)searchStatus.textContent=e.message||'검색 중 오류가 발생했어요.';}}
    document.getElementById('rt-editor-search').addEventListener('click',search);
    query.addEventListener('keydown',event=>{if(event.key==='Enter'){event.preventDefault();search();}});
    document.getElementById('rt-editor-search-clear').addEventListener('click',()=>{searchVersion++;query.value='';searchIds=null;searchStatus.textContent='추천 후보와 검색해서 추가한 장소를 표시해요.';render();});
    function initMap(){if(!window.L)return;
        if(!map){map=L.map('rt-editor-map').setView([36,128],7);L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{attribution:'© OpenStreetMap 기여자',maxZoom:18}).addTo(map);layer=L.layerGroup().addTo(map);}
        map.invalidateSize();preview();}
    document.getElementById('rt-editor-open').addEventListener('click',()=>{dialog.showModal();document.body.classList.add('rt-editing');initMap();});
    document.getElementById('rt-editor-close').addEventListener('click',()=>dialog.close());
    dialog.addEventListener('close',()=>{dragged=null;document.body.classList.remove('rt-editing');});
    // Scroll within a panel while dragging, rather than dragging across the whole page.
    [order,document.getElementById('rt-editor-pool-scroll')].forEach(panel=>panel.addEventListener('dragover',e=>{
        if(!dragged)return;e.preventDefault();const rect=panel.getBoundingClientRect();
        if(e.clientY<rect.top+55)panel.scrollTop-=14;else if(e.clientY>rect.bottom-55)panel.scrollTop+=14;
    }));
    render();
})();
