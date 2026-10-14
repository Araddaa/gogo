'use strict';

// 여행 루트의 상세 지도. 서버(RouteServlet)가 받아 둔 실제 도로·보행 경로를 OpenStreetMap 위에 그린다.
// Leaflet을 못 불러오면 JSP가 그린 SVG 지도가 그대로 보인다.
(() => {
    const box = document.getElementById('rt-leaflet'), dataEl = document.getElementById('rt-map-data');
    if (!box || !dataEl || !window.L) return;
    let data;
    try { data = JSON.parse(dataEl.textContent); } catch { return; }
    if (!data.days?.length) return;

    box.hidden = false;
    document.querySelector('.rt-static')?.setAttribute('hidden', '');
    document.querySelector('.rt-modes')?.removeAttribute('hidden');
    document.querySelector('.rt-map-card')?.classList.add('live');

    const map = L.map(box, { scrollWheelZoom: false, zoomControl: true });
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        maxZoom: 19, attribution: '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a> 기여자 · 길찾기 OSRM'
    }).addTo(map);
    // 지도 위에서 휠을 굴리면 페이지 스크롤 대신 확대되도록, 한 번 누른 뒤부터 휠 확대를 켠다.
    map.on('click', () => map.scrollWheelZoom.enable());
    box.addEventListener('mouseleave', () => map.scrollWheelZoom.disable());

    const road = L.layerGroup(), foot = L.layerGroup(), pins = L.layerGroup().addTo(map);
    const markers = new Map(), bounds = L.latLngBounds([]);
    for(const place of data.pendingPlaces||[]){
        const point=[Number(place.latitude),Number(place.longitude)];if(!point.every(Number.isFinite))continue;
        const icon=L.divIcon({className:'rt-editor-pin',html:'<span style="background:#758276">?</span>',iconSize:[30,30],iconAnchor:[15,15]});
        L.marker(point,{icon,title:'미배정 · '+place.name}).bindPopup('미배정 후보 · '+escape(place.name)).addTo(pins);bounds.extend(point);
    }
    if(data.origin){
        L.marker([data.origin.lat,data.origin.lng],{title:'출발지'})
            .bindPopup('출발지 · '+escape(data.origin.name)).addTo(pins);
        bounds.extend([data.origin.lat,data.origin.lng]);
    }

    function drawLegs(days) {
        for (const day of days) for (const leg of day.legs) {
            const tip = label => `${leg.overnight ? '다음 날 아침 · ' : ''}${label}`;
            if (leg.road) {
                L.polyline(leg.road.coords, { color: day.color, weight: 5, opacity: .9, dashArray: leg.overnight ? '8 8' : null })
                    .bindTooltip(tip(`도로 ${leg.road.km.toFixed(1)}km · 약 ${leg.road.min}분`), { sticky: true }).addTo(road);
                leg.road.coords.forEach(c => bounds.extend(c));
            }
            if (leg.foot) {
                L.polyline(leg.foot.coords, { color: '#1c2924', weight: 4, opacity: .85, dashArray: '2 8', lineCap: 'round' })
                    .bindTooltip(tip(`도보 ${leg.foot.km.toFixed(1)}km · 약 ${leg.foot.min}분`), { sticky: true }).addTo(foot);
                leg.foot.coords.forEach(c => bounds.extend(c));
            }
        }
    }
    drawLegs(data.days);
    for (const day of data.days) {
        for (const stop of day.stops) {
            const icon = L.divIcon({ className: 'rt-pin', html: `<span style="background:${day.color}">${stop.order}</span>`, iconSize: [30, 30], iconAnchor: [15, 15] });
            const marker = L.marker([stop.lat, stop.lng], { icon, title: stop.name, riseOnHover: true })
                .bindPopup(`<strong>${stop.order}. ${escape(stop.name)}</strong><br>${day.number}일차 ${stop.arrive} – ${stop.leave}`)
                .addTo(pins);
            markers.set(stop.order, marker);
            bounds.extend([stop.lat, stop.lng]);
        }
        if (day.lodging) {   // 그날 밤 숙소
            const icon = L.divIcon({ className: 'rt-pin rt-lodging-pin', html: `<span style="border-color:${day.color}">🛏</span>`, iconSize: [30, 30], iconAnchor: [15, 15] });
            L.marker([day.lodging.lat, day.lodging.lng], { icon, title: day.lodging.name })
                .bindPopup(`<strong>🛏 ${escape(day.lodging.name)}</strong><br>${day.number}일차 밤 · ${day.lodging.arrive} 도착 예상`).addTo(pins);
            bounds.extend([day.lodging.lat, day.lodging.lng]);
        }
    }
    map.fitBounds(bounds, { padding: [28, 28], maxZoom: 16 });

    function show(layer) {
        for (const g of [road, foot]) map.removeLayer(g);
        if (layer === 'road' || layer === 'both') road.addTo(map);
        if (layer === 'foot' || layer === 'both') foot.addTo(map);
        // Unqueried straight-line connectors are not navigable routes.
        document.querySelectorAll('[data-layer]').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.layer === layer)));
    }
    document.querySelectorAll('[data-layer]').forEach(b => b.addEventListener('click', () => show(b.dataset.layer)));
    show(document.querySelector('[data-layer][aria-pressed="true"]')?.dataset.layer || 'road');

    // 길찾기 서버를 쉬는 동안 그려진 페이지면, 30초마다 같은 페이지를 다시 받아 도로 경로가 생기면 지도만 바꾼다.
    // 새로고침하지 않으므로 보고 있던 위치와 편집 중인 내용이 그대로 남는다. 5분(10번) 뒤에는 멈춘다.
    const status = document.getElementById('rt-route-status');
    if (status?.dataset?.routingRetry) {
        let tries = 0;
        const retry = async () => {
            if (++tries > 10) return;
            if (document.hidden) { window.setTimeout(retry, 30000); return; }
            try {
                const html = await fetch(location.href, { credentials: 'same-origin' }).then(r => r.ok ? r.text() : '');
                const json = html.match(/<script type="application\/json" id="rt-map-data">([\s\S]*?)<\/script>/)?.[1];
                const fresh = json && JSON.parse(json);
                const legs = fresh?.days?.flatMap(day => day.legs) || [];
                if (legs.some(leg => leg.road)) {
                    road.clearLayers(); foot.clearLayers(); drawLegs(fresh.days);
                    status.textContent = `도로 ${legs.filter(l => l.road).length}구간 · 보행 ${legs.filter(l => l.foot).length}구간. 조회된 경로만 지도에 표시해요.`;
                    delete status.dataset.routingRetry;
                    return;
                }
            } catch { /* 다음 차례에 다시 */ }
            window.setTimeout(retry, 30000);
        };
        window.setTimeout(retry, 30000);
    }

    // 일정표의 번호를 누르면 지도에서 그 장소로 이동한다.
    document.querySelectorAll('[data-focus]').forEach(button => button.addEventListener('click', () => {
        const marker = markers.get(Number(button.dataset.focus));
        if (!marker) return;
        box.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'center' });
        map.setView(marker.getLatLng(), Math.max(map.getZoom(), 15));
        marker.openPopup();
    }));

    function escape(text) {
        return String(text).replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[ch]);
    }
})();
