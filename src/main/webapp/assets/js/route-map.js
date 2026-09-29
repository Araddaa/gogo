'use strict';

// 여행 루트의 상세 지도. 서버(RouteServlet)가 받아 둔 실제 도로·보행 경로를 OpenStreetMap 위에 그린다.
// Leaflet이나 타일을 못 불러오면 아무것도 바꾸지 않아 JSP가 그린 SVG 지도가 그대로 보인다.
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

    const road = L.layerGroup(), foot = L.layerGroup(), straight = L.layerGroup(), pins = L.layerGroup().addTo(map);
    const markers = new Map(), bounds = L.latLngBounds([]);

    for (const day of data.days) {
        for (const leg of day.legs) {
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
            if (!leg.road) {
                L.polyline([leg.from, leg.to], { color: day.color, weight: 3, opacity: .7, dashArray: '4 6' })
                    .bindTooltip(tip('실제 도로를 받지 못해 직선으로 표시'), { sticky: true }).addTo(straight);
            }
        }
        for (const stop of day.stops) {
            const icon = L.divIcon({ className: 'rt-pin', html: `<span style="background:${day.color}">${stop.order}</span>`, iconSize: [30, 30], iconAnchor: [15, 15] });
            const marker = L.marker([stop.lat, stop.lng], { icon, title: stop.name, riseOnHover: true })
                .bindPopup(`<strong>${stop.order}. ${escape(stop.name)}</strong><br>${day.number}일차 ${stop.arrive} – ${stop.leave}`)
                .addTo(pins);
            markers.set(stop.order, marker);
            bounds.extend([stop.lat, stop.lng]);
        }
    }
    map.fitBounds(bounds, { padding: [28, 28] });

    function show(layer) {
        for (const g of [road, foot, straight]) map.removeLayer(g);
        if (layer === 'road' || layer === 'both') { road.addTo(map); straight.addTo(map); }
        if (layer === 'foot' || layer === 'both') foot.addTo(map);
        if (layer === 'foot') straight.addTo(map); // 도보 경로가 없는 긴 구간은 직선으로라도 순서를 보인다
        document.querySelectorAll('[data-layer]').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.layer === layer)));
    }
    document.querySelectorAll('[data-layer]').forEach(b => b.addEventListener('click', () => show(b.dataset.layer)));
    show(document.querySelector('[data-layer][aria-pressed="true"]')?.dataset.layer || 'road');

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
