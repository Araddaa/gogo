'use strict';
(() => {
    const form=document.getElementById('rt-origin-form');if(!form)return;
    const lat=document.getElementById('rt-origin-lat'),lng=document.getElementById('rt-origin-lng'),status=document.getElementById('rt-origin-status');
    const dialog=document.getElementById('rt-origin-dialog');
    const permissionBox=document.getElementById('rt-location-permission'),permissionHelp=document.getElementById('rt-location-help'),requestButton=document.getElementById('rt-location-request');
    function showPermission(state){
        permissionBox.hidden=state==='granted';permissionBox.dataset.state=state;
        permissionHelp.textContent=state==='denied'
            ? '이미 차단되어 브라우저 요청창을 다시 띄울 수 없어요. 주소창 왼쪽 사이트 설정 아이콘 → 위치 → 허용으로 바꾼 뒤 다시 시도해주세요. Windows 위치 서비스도 켜져 있어야 해요.'
            : '버튼을 누른 뒤 브라우저의 위치 요청에서 ‘허용’을 선택해주세요. 요청창 위치는 브라우저마다 달라요.';
        requestButton.textContent=state==='denied'?'허용 변경 후 다시 시도':'위치 권한 요청하기';
    }
    async function checkPermission(){
        if(!navigator.permissions?.query)return;
        try{const permission=await navigator.permissions.query({name:'geolocation'});showPermission(permission.state);permission.onchange=()=>showPermission(permission.state);}catch(_){/* Unsupported permission query: keep the user-triggered request available. */}
    }
    let map,marker;
    function select(latitude,longitude){
        if(!Number.isFinite(latitude)||!Number.isFinite(longitude)||latitude<33||latitude>38.7||longitude<124.5||longitude>132){status.textContent='현재 지원 범위는 국내예요. 국내 출발지를 선택해주세요.';return false;}
        lat.value=latitude.toFixed(7);lng.value=longitude.toFixed(7);
        if(map){if(marker)marker.setLatLng([latitude,longitude]);else marker=L.marker([latitude,longitude]).addTo(map);}
        status.textContent='출발지 선택 완료 ('+lat.value+', '+lng.value+'). 지도 위치를 확인한 뒤 다시 계산을 눌러주세요.';return true;
    }
    function open(){
        dialog.showModal();
        checkPermission();
        if(!window.L){status.textContent='지도를 불러오지 못했어요. 현재 위치를 이용하거나 새로고침해주세요.';return;}
        if(!map){map=L.map('rt-origin-map').setView([36,128],7);L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap 기여자'}).addTo(map);
            map.on('click',e=>select(e.latlng.lat,e.latlng.lng));}
        map.invalidateSize();if(lat.value&&lng.value){select(Number(lat.value),Number(lng.value));map.setView([Number(lat.value),Number(lng.value)],12);}
    }
    document.querySelectorAll('[data-open-origin]').forEach(button=>button.addEventListener('click',open));
    document.getElementById('rt-origin-close').addEventListener('click',()=>dialog.close());
    form.addEventListener('submit',e=>{if(e.submitter?.value==='true')return;if(!lat.value||!lng.value){e.preventDefault();status.textContent='지도에서 출발지를 선택하거나 현재 위치를 사용해주세요.';}});
    const current=document.getElementById('rt-origin-current');
    function requestLocation(){
        if(window.isSecureContext===false){status.textContent='현재 위치는 HTTPS 또는 localhost에서만 사용할 수 있어요. 접속 주소를 확인하거나 지도에서 선택해주세요.';return;}
        if(!navigator.geolocation){status.textContent='현재 위치 기능을 지원하지 않아요. 지도로 선택해주세요.';return;}
        current.disabled=true;requestButton.disabled=true;
        status.textContent='위치 권한을 허용하면 현재 위치를 가져와요.';
        navigator.geolocation.getCurrentPosition(p=>{current.disabled=false;requestButton.disabled=false;showPermission('granted');if(select(p.coords.latitude,p.coords.longitude)){
            if(map)map.setView([Number(lat.value),Number(lng.value)],13);
            if(Number.isFinite(p.coords.accuracy))status.textContent+=' 기기 위치 오차 약 '+Math.round(p.coords.accuracy)+'m. 정확하지 않으면 지도에서 수정해주세요.';
        }},error=>{current.disabled=false;requestButton.disabled=false;const messages={1:'위치 권한이 차단됐어요. 브라우저 사이트 설정에서 위치를 허용해주세요.',2:'기기가 위치를 확인하지 못했어요. Windows 위치 서비스·네트워크를 확인하거나 지도에서 선택해주세요.',3:'위치 확인 시간이 초과됐어요. 다시 시도하거나 지도에서 선택해주세요.'};status.textContent=messages[error.code]||'위치를 가져오지 못했어요. 지도에서 선택해주세요.';if(error.code===1){showPermission('denied');permissionBox.scrollIntoView({behavior:'smooth',block:'start'});}},{enableHighAccuracy:true,timeout:20000,maximumAge:0});
    }
    current.addEventListener('click',requestLocation);
    requestButton.addEventListener('click',requestLocation);
})();
