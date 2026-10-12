'use strict';
(() => {
    const context=document.currentScript?.dataset.context||'';
    const el=(tag,cls,text)=>{const n=document.createElement(tag);n.className=cls||'';if(text!=null)n.textContent=text;return n;};
    const rows=[['firstMenu','대표 메뉴'],['treatMenu','취급 메뉴'],['openTime','영업시간'],['restDate','휴무일'],['phone','문의'],['packing','포장'],['reservation','예약'],['parking','주차']];
    /* 관광공사 음식점이면 메뉴·영업 정보를 보여준다. 음식점이 아니거나 정보가 없으면 아무것도 그리지 않는다. */
    window.mountPlaceFoodInfo=function(host,placeId){
        const root=el('section','place-food-info');root.hidden=true;root.setAttribute('aria-label','메뉴·영업 정보');host.append(root);
        fetch(context+'/api/place-info?placeId='+encodeURIComponent(placeId),{credentials:'same-origin'})
            .then(response=>response.ok?response.json():null)
            .then(data=>{
                if(!data?.available||!root.isConnected)return;
                root.append(el('h3','','메뉴·영업 정보'));
                const list=el('dl','food-info-list');
                rows.forEach(([key,label])=>{if(!data[key])return;const row=el('div',key==='firstMenu'?'food-info-row is-main':'food-info-row');row.append(el('dt','',label),el('dd','',data[key]));list.append(row);});
                root.append(list,el('p','food-info-source','한국관광공사 제공 · '+data.checkedOn+' 확인 · 메뉴와 영업시간은 바뀔 수 있어요.'));
                root.hidden=false;
            })
            .catch(()=>{});
        return root;
    };
})();
