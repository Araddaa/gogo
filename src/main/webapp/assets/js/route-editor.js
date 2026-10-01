'use strict';
(() => {
    const form=document.getElementById('rt-editor-form'),data=document.getElementById('rt-place-data');if(!form||!data)return;
    let places;try{places=JSON.parse(data.textContent);}catch{return;}
    const byId=new Map(places.map(p=>[String(p.placeId),p]));
    const input=document.getElementById('rt-editor-ids'),pool=document.getElementById('rt-editor-pool'),order=document.getElementById('rt-editor-order'),status=document.getElementById('rt-editor-status');
    let ids=input.value?input.value.split(','):[];
    if(!ids.length){try{ids=JSON.parse(document.getElementById('rt-map-data').textContent).days.flatMap(d=>d.stops.map(s=>String(s.placeId)));}catch{}}
    ids=[...new Set(ids)].filter(id=>byId.has(id)).slice(0,12);
    let dragged=null,map,layer;
    function button(text,fn){const b=document.createElement('button');b.type='button';b.textContent=text;b.addEventListener('click',fn);return b;}
    function move(id,index){ids=ids.filter(v=>v!==id);ids.splice(Math.max(0,Math.min(index,ids.length)),0,id);render();}
    function add(id){if(ids.includes(id))return;if(ids.length>=12){status.textContent='최대 12곳까지 넣을 수 있어요.';return;}ids.push(id);render();}
    function preview(){if(!map)return;layer.clearLayers();const coords=ids.map(id=>[byId.get(id).latitude,byId.get(id).longitude]);
        coords.forEach((c,i)=>{const tip=document.createElement('span');tip.textContent=(i+1)+'. '+byId.get(ids[i]).name;
            const icon=L.divIcon({className:'rt-editor-pin',html:'<span>'+(i+1)+'</span>',iconSize:[32,32],iconAnchor:[16,16]});
            L.marker(c,{icon,title:(i+1)+'. '+byId.get(ids[i]).name}).bindTooltip(tip).addTo(layer);});
        if(coords.length>1)L.polyline(coords,{color:'#3866ff',dashArray:'5 7'}).bindTooltip('편집 미리보기 · 실제 경로가 아닌 직선 연결').addTo(layer);
        if(coords.length)map.fitBounds(coords,{padding:[25,25],maxZoom:14});}
    function row(id,index,selected){const p=byId.get(id),r=document.createElement('div');r.className='rt-editor-row';r.draggable=true;
        const title=document.createElement('span');title.textContent=(selected?(index+1)+'. ':'')+p.name;r.append(title);
        r.addEventListener('dragstart',e=>{dragged=id;e.dataTransfer.setData('text/plain',id);});r.addEventListener('dragend',()=>dragged=null);
        if(selected){r.addEventListener('dragover',e=>e.preventDefault());r.addEventListener('drop',e=>{e.preventDefault();e.stopPropagation();if(!dragged||!byId.has(dragged))return;if(!ids.includes(dragged)&&ids.length>=12)return;move(dragged,index);});
            const up=button('↑',()=>move(id,index-1)),down=button('↓',()=>move(id,index+1));up.disabled=index===0;down.disabled=index===ids.length-1;
            up.setAttribute('aria-label',p.name+' 앞으로');down.setAttribute('aria-label',p.name+' 뒤로');r.append(up,down,button('빼기',()=>{ids=ids.filter(v=>v!==id);render();}));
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
            actions.append(button('상세보기',()=>document.dispatchEvent(new CustomEvent('route-place-open',{detail:{placeId:id}}))),button('+ 루트에 추가',()=>add(id)));
            r.append(photo,info,actions);
        }return r;}
    function render(){input.value=ids.join(',');pool.replaceChildren();order.replaceChildren();
        places.filter(p=>!ids.includes(String(p.placeId))).forEach(p=>pool.append(row(String(p.placeId),0,false)));
        ids.forEach((id,i)=>order.append(row(id,i,true)));document.getElementById('rt-editor-pool-empty').hidden=places.some(p=>!ids.includes(String(p.placeId)));
        status.textContent=ids.length+' / 12곳 · 적용하면 이 순서로 계산해요.';preview();}
    order.addEventListener('dragover',e=>e.preventDefault());order.addEventListener('drop',e=>{e.preventDefault();if(dragged&&byId.has(dragged)){if(ids.includes(dragged))move(dragged,ids.length);else add(dragged);}});
    form.addEventListener('submit',e=>{if(e.submitter?.value==='resetEdit')return;if(!ids.length){e.preventDefault();status.textContent='여행지를 하나 이상 넣어주세요.';}});
    const dialog=document.getElementById('rt-editor');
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
