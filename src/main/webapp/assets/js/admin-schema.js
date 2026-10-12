'use strict';
// 관리자 콘솔 "DB 구조": 카탈로그 JSON(#schema-data)으로 관계도를 그리고, 테이블을 고르면 상세 설명을 보여 준다.
// 외부 라이브러리 없이 계층 배치를 쓴다: 참조되는 테이블은 왼쪽, 참조하는 테이블은 오른쪽 열에 놓는다.
(() => {
    const source = document.getElementById('schema-data');
    const canvas = document.getElementById('erd-canvas');
    if (!source || !canvas) return;
    const { catalog, live } = JSON.parse(source.textContent);
    const $ = id => document.getElementById(id);
    const esc = value => String(value ?? '').replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[ch]);
    const number = n => Number(n).toLocaleString('ko-KR');
    const size = bytes => {
        if (bytes < 1024) return `${bytes} B`;
        const units = ['KB', 'MB', 'GB', 'TB'];
        let value = bytes, unit = -1;
        do { value /= 1024; unit++; } while (value >= 1024 && unit < units.length - 1);
        return `${value >= 100 ? value.toFixed(0) : value.toFixed(1)} ${units[unit]}`;
    };
    const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');

    const tables = new Map(catalog.tables.map(t => [t.name, t]));
    const domains = new Map(catalog.domains.map(d => [d.key, d]));
    const domainOrder = catalog.domains.map(d => d.key);
    const liveOf = name => live?.tables?.[name] ?? null;
    const edges = [];
    for (const t of catalog.tables) for (const col of t.columns) {
        if (col.references && tables.has(col.references)) {
            edges.push({ from: col.references, to: t.name, col: col.name, one: Boolean(col.oneToOne), logical: Boolean(col.logical), id: `${t.name}.${col.name}` });
        }
    }

    // ----- 테이블 카드 -----
    const view = $('erd-view'), sizer = $('erd-sizer');
    const NS = 'http://www.w3.org/2000/svg';
    const svg = document.createElementNS(NS, 'svg');
    svg.classList.add('adm-erd-edges');
    svg.setAttribute('aria-hidden', 'true');
    svg.innerHTML = '<defs>'
        + '<marker id="erd-many" viewBox="0 0 14 14" refX="14" refY="7" markerWidth="14" markerHeight="14" markerUnits="userSpaceOnUse" orient="auto"><path d="M2 7L14 1M2 7H14M2 7L14 13M3 1V13"/></marker>'
        + '<marker id="erd-one" viewBox="0 0 14 14" refX="14" refY="7" markerWidth="14" markerHeight="14" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M7 1V13M11 1V13"/></marker>'
        + '</defs>';
    canvas.append(svg);
    const nodes = new Map();
    for (const t of catalog.tables) {
        const node = document.createElement('button');
        node.type = 'button';
        node.className = 'adm-erd-node';
        node.dataset.domain = t.domain;
        node.dataset.table = t.name;
        const state = liveOf(t.name);
        if (state && !state.exists) node.classList.add('is-missing');
        const keys = t.columns.filter(col => col.pk || col.references);
        const rest = t.columns.length - keys.length;
        const badge = !state ? '' : state.exists ? `<em>${number(state.rows)}행</em>` : '<em class="is-warn">DB에 없음</em>';
        node.innerHTML = `<span class="hd"><b>${esc(t.name)}</b><span>${esc(t.label)}${badge}</span></span>`
            + `<span class="rows">${keys.map(col => `<span class="r"><span>${col.pk ? '<i class="adm-colkey is-pk">PK</i>' : '<i class="adm-colkey is-fk">FK</i>'}</span>`
                + `<span>${esc(col.name)}${col.pk && col.references ? ' <small>FK</small>' : ''}</span><span class="t">${esc(col.type.split(' ')[0])}</span></span>`).join('')}</span>`
            + (rest ? `<span class="more">+ 컬럼 ${rest}개</span>` : '');
        node.setAttribute('aria-label', `${t.name}, ${t.label}, 컬럼 ${t.columns.length}개`);
        node.addEventListener('click', () => select(t.name, false));
        canvas.append(node);
        nodes.set(t.name, node);
    }

    // ----- 배치 -----
    const parents = new Map(catalog.tables.map(t => [t.name, []]));
    const children = new Map(catalog.tables.map(t => [t.name, []]));
    for (const e of edges) { parents.get(e.to).push(e.from); children.get(e.from).push(e.to); }
    const rankOf = new Map();
    const rank = (name, path = new Set()) => {
        if (rankOf.has(name)) return rankOf.get(name);
        if (path.has(name)) return 0;
        path.add(name);
        const r = parents.get(name).reduce((max, p) => p === name ? max : Math.max(max, rank(p, path) + 1), 0);
        path.delete(name);
        rankOf.set(name, r);
        return r;
    };
    catalog.tables.forEach(t => rank(t.name));
    const linked = name => parents.get(name).length || children.get(name).length;
    const lastRank = Math.max(0, ...[...rankOf.entries()].filter(([name]) => linked(name)).map(([, r]) => r));
    // Tables without any relation get their own column at the end instead of crowding the first one.
    for (const t of catalog.tables) if (!linked(t.name)) rankOf.set(t.name, lastRank + 1);
    const columnCount = Math.max(...rankOf.values()) + 1;
    const columns = Array.from({ length: columnCount }, () => []);
    const catalogIndex = new Map(catalog.tables.map((t, i) => [t.name, i]));
    [...catalog.tables].sort((a, b) => domainOrder.indexOf(a.domain) - domainOrder.indexOf(b.domain) || catalogIndex.get(a.name) - catalogIndex.get(b.name))
        .forEach(t => columns[rankOf.get(t.name)].push(t.name));
    // Barycenter sweeps: order each column by where its neighbours sit, to cut down crossings.
    const order = () => new Map(columns.flatMap(col => col.map((name, i) => [name, i])));
    for (let pass = 0; pass < 6; pass++) {
        const forward = pass % 2 === 0;
        const range = forward ? [...columns.keys()].slice(1) : [...columns.keys()].reverse().slice(1);
        for (const r of range) {
            const pos = order();
            const neighbours = name => (forward ? parents : children).get(name).filter(n => rankOf.get(n) === r + (forward ? -1 : 1));
            const key = name => { const ns = neighbours(name); return ns.length ? ns.reduce((s, n) => s + pos.get(n), 0) / ns.length : pos.get(name); };
            columns[r] = columns[r].map(name => [name, key(name)]).sort((a, b) => a[1] - b[1]).map(([name]) => name);
        }
    }
    const MARGIN = 28, GAP_Y = 22, GAP_X = 76;
    const width = nodes.values().next().value.offsetWidth;
    // Each column is stacked in its sorted order and centred against the tallest column, so the diagram stays compact.
    const heightOf = col => col.reduce((sum, name) => sum + nodes.get(name).offsetHeight, 0) + GAP_Y * Math.max(0, col.length - 1);
    const tallest = Math.max(...columns.map(heightOf));
    const box = new Map();
    columns.forEach((col, r) => {
        let y = MARGIN + (tallest - heightOf(col)) / 2;
        for (const name of col) {
            const h = nodes.get(name).offsetHeight;
            box.set(name, { x: MARGIN + r * (width + GAP_X), y, w: width, h });
            y += h + GAP_Y;
        }
    });
    const W = MARGIN * 2 + columnCount * width + (columnCount - 1) * GAP_X;
    const H = MARGIN * 2 + tallest;
    for (const [name, b] of box) { const n = nodes.get(name); n.style.left = `${b.x}px`; n.style.top = `${b.y}px`; }
    canvas.style.width = `${W}px`;
    canvas.style.height = `${H}px`;
    svg.setAttribute('width', W);
    svg.setAttribute('height', H);

    // ----- 관계선 -----
    const paths = [];
    const pairCount = new Map();
    for (const e of edges) {
        const pair = `${e.from}>${e.to}`, index = pairCount.get(pair) ?? 0;
        pairCount.set(pair, index + 1);
        const a = box.get(e.from), b = box.get(e.to);
        const shift = index * 9;
        let d;
        if (a.x < b.x) {
            const x1 = a.x + a.w, y1 = a.y + a.h / 2 + shift, x2 = b.x, y2 = b.y + Math.min(b.h - 12, 24 + shift);
            const dx = Math.max(40, (x2 - x1) / 2);
            d = `M${x1},${y1} C${x1 + dx},${y1} ${x2 - dx},${y2} ${x2},${y2}`;
        } else {
            // Same column (not expected with this layout): loop out to the right.
            const x1 = a.x + a.w, y1 = a.y + a.h / 2, x2 = b.x + b.w, y2 = b.y + b.h / 2;
            d = `M${x1},${y1} C${x1 + 60},${y1} ${x2 + 60},${y2} ${x2},${y2}`;
        }
        const path = document.createElementNS(NS, 'path');
        path.setAttribute('d', d);
        if (e.logical) path.classList.add('is-logical');
        else { path.setAttribute('marker-start', 'url(#erd-one)'); path.setAttribute('marker-end', e.one ? 'url(#erd-one)' : 'url(#erd-many)'); }
        const title = document.createElementNS(NS, 'title');
        title.textContent = `${e.to}.${e.col} → ${e.from}${e.logical ? ' (외래 키 없음)' : e.one ? ' (1:1)' : ''}`;
        path.append(title);
        svg.append(path);
        paths.push({ path, e });
    }

    // ----- 확대·이동 -----
    let scale = 1;
    const zoomLabel = $('erd-zoom-fit');
    const setScale = (next, keepCenter = true) => {
        const cx = (view.scrollLeft + view.clientWidth / 2) / scale, cy = (view.scrollTop + view.clientHeight / 2) / scale;
        scale = Math.min(1.6, Math.max(0.35, next));
        canvas.style.transform = `scale(${scale})`;
        sizer.style.width = `${W * scale}px`;
        sizer.style.height = `${H * scale}px`;
        zoomLabel.textContent = `${Math.round(scale * 100)}%`;
        if (keepCenter) { view.scrollLeft = cx * scale - view.clientWidth / 2; view.scrollTop = cy * scale - view.clientHeight / 2; }
    };
    const widthScale = () => Math.min(1, (view.clientWidth - 4) / W);
    // The fit button shows the whole width; the first view keeps the text readable and scrolls instead.
    const fit = () => setScale(widthScale(), false);
    const start = () => setScale(Math.max(0.7, widthScale()), false);
    $('erd-zoom-in').addEventListener('click', () => setScale(scale * 1.2));
    $('erd-zoom-out').addEventListener('click', () => setScale(scale / 1.2));
    zoomLabel.addEventListener('click', fit);
    start();
    let pan = null;
    view.addEventListener('pointerdown', event => {
        if (event.button !== 0 || event.target.closest('.adm-erd-node')) return;
        pan = { x: event.clientX, y: event.clientY, left: view.scrollLeft, top: view.scrollTop };
        view.classList.add('is-panning');
        view.setPointerCapture(event.pointerId);
    });
    view.addEventListener('pointermove', event => {
        if (!pan) return;
        view.scrollLeft = pan.left - (event.clientX - pan.x);
        view.scrollTop = pan.top - (event.clientY - pan.y);
    });
    const endPan = () => { pan = null; view.classList.remove('is-panning'); };
    view.addEventListener('pointerup', endPan);
    view.addEventListener('pointercancel', endPan);
    let lastWidth = view.clientWidth;
    addEventListener('resize', () => { if (view.clientWidth !== lastWidth) { lastWidth = view.clientWidth; start(); } });

    // ----- 영역 필터·검색·선택 -----
    let selected = null, query = '', domainFilter = null;
    const domainBox = $('erd-domains');
    for (const d of catalog.domains) {
        const chip = document.createElement('button');
        chip.type = 'button';
        chip.className = 'adm-erd-chip';
        chip.dataset.domain = d.key;
        chip.setAttribute('aria-pressed', 'false');
        chip.innerHTML = `<i aria-hidden="true"></i>${esc(d.name)} <span>${catalog.tables.filter(t => t.domain === d.key).length}</span>`;
        chip.addEventListener('click', () => {
            domainFilter = domainFilter === d.key ? null : d.key;
            for (const other of domainBox.children) other.setAttribute('aria-pressed', String(other.dataset.domain === domainFilter));
            highlight();
        });
        domainBox.append(chip);
    }
    const matches = t => {
        if (!query) return false;
        const upper = query.toUpperCase();
        return t.name.includes(upper) || t.label.includes(query) || t.columns.some(col => col.name.includes(upper));
    };
    function highlight() {
        const related = new Set(selected ? [selected] : []);
        if (selected) for (const e of edges) if (e.from === selected || e.to === selected) { related.add(e.from); related.add(e.to); }
        for (const [name, node] of nodes) {
            const t = tables.get(name), hit = matches(t);
            node.classList.toggle('is-dim', Boolean((domainFilter && t.domain !== domainFilter) || (selected && !related.has(name)) || (query && !hit)));
            node.classList.toggle('is-selected', name === selected);
            node.classList.toggle('is-match', hit);
            node.setAttribute('aria-pressed', String(name === selected));
        }
        for (const { path, e } of paths) {
            const hot = selected && (e.from === selected || e.to === selected);
            const outside = domainFilter && tables.get(e.from).domain !== domainFilter && tables.get(e.to).domain !== domainFilter;
            const missed = query && !matches(tables.get(e.from)) && !matches(tables.get(e.to));
            path.classList.toggle('is-hot', Boolean(hot));
            path.classList.toggle('is-dim', Boolean((selected && !hot) || outside || missed));
        }
    }
    const scrollToTable = name => {
        const b = box.get(name);
        view.scrollTo({ left: (b.x + b.w / 2) * scale - view.clientWidth / 2, top: (b.y + b.h / 2) * scale - view.clientHeight / 2, behavior: reduceMotion.matches ? 'auto' : 'smooth' });
    };
    $('erd-search').addEventListener('input', event => {
        query = event.target.value.trim();
        highlight();
        const first = query && catalog.tables.find(matches);
        if (first) scrollToTable(first.name);
    });

    // ----- 상세 설명 -----
    const detail = $('erd-detail');
    const relation = e => e.logical ? ' · 외래 키 없음' : e.one ? ' · 1:1' : '';
    function render(name) {
        const t = tables.get(name), d = domains.get(t.domain), state = liveOf(name);
        const out = edges.filter(e => e.to === name), into = edges.filter(e => e.from === name);
        let stats = '<p class="adm-erd-stat">실제 DB 정보를 읽지 못했어요.</p>';
        if (state && !state.exists) stats = `<p class="adm-erd-stat is-warn">실제 DB에 이 테이블이 없어요.${t.domain === 'note' ? ' 여행 팁 게시판 마이그레이션을 적용하면 생겨요.' : ''}</p>`;
        else if (state) {
            const drift = [...state.missingColumns.map(c => `<li><b>${esc(c)}</b> 컬럼이 DB에 없어요.</li>`), ...state.extraColumns.map(c => `<li><b>${esc(c)}</b> 컬럼은 DB에만 있어요(설명 없음).</li>`)];
            stats = `<p class="adm-erd-stat">약 ${number(state.rows)}행 · ${size(state.bytes)}</p>${drift.length ? `<ul class="adm-erd-drift">${drift.join('')}</ul>` : ''}`;
        }
        detail.innerHTML = `
            <div class="adm-erd-detail-head" data-domain="${esc(t.domain)}">
                <span class="adm-erd-domain"><i aria-hidden="true"></i>${esc(d?.name ?? t.domain)}</span>
                <h3>${esc(t.name)}</h3>
                <p>${esc(t.label)} · 컬럼 ${t.columns.length}개</p>
                ${stats}
            </div>
            <p class="adm-erd-summary">${esc(t.summary)}</p>
            ${t.features.length ? `<div><h4>쓰이는 곳</h4><ul class="adm-erd-list">${t.features.map(f => `<li>${esc(f)}</li>`).join('')}</ul></div>` : ''}
            ${t.code.length ? `<div><h4>읽고 쓰는 코드</h4><p class="adm-erd-code">${t.code.map(c => `<code>${esc(c)}</code>`).join(' ')}</p></div>` : ''}
            <div><h4>컬럼</h4><div class="adm-table-wrap"><table class="adm-erd-cols"><tbody>${t.columns.map(col => `<tr>
                <td><span class="adm-erd-colname">${col.pk ? '<i class="adm-colkey is-pk">PK</i>' : ''}${col.references ? '<i class="adm-colkey is-fk">FK</i>' : ''}${esc(col.name)}</span>
                    <span class="adm-erd-coltype">${esc(col.type)}${col.notNull ? ' · NOT NULL' : ''}${col.unique ? ' · UNIQUE 구성' : ''}</span></td>
                <td>${col.references ? `<button type="button" class="adm-erd-link" data-go="${esc(col.references)}">→ ${esc(col.references)}</button>${col.oneToOne ? ' (1:1)' : ''}${col.logical ? ' (외래 키 없음)' : ''}<br>` : ''}${esc(col.description)}</td>
            </tr>`).join('')}</tbody></table></div></div>
            ${out.length ? `<div><h4>이 테이블이 참조하는 테이블</h4><ul class="adm-erd-list">${out.map(e => `<li><button type="button" class="adm-erd-link" data-go="${esc(e.from)}">${esc(e.from)}</button> ← ${esc(e.col)}${relation(e)}</li>`).join('')}</ul></div>` : ''}
            ${into.length ? `<div><h4>이 테이블을 참조하는 테이블</h4><ul class="adm-erd-list">${into.map(e => `<li><button type="button" class="adm-erd-link" data-go="${esc(e.to)}">${esc(e.to)}</button>.${esc(e.col)}${relation(e)}</li>`).join('')}</ul></div>` : ''}
            ${t.notes.length ? `<div><h4>키·제약·메모</h4><ul class="adm-erd-list is-muted">${t.notes.map(n => `<li>${esc(n)}</li>`).join('')}</ul></div>` : ''}
            <p class="adm-erd-file">정의된 파일 <code>${esc(t.file)}</code> · <a href="#table-${esc(t.name)}" data-open="${esc(t.name)}">아래 설명으로</a></p>`;
    }
    detail.addEventListener('click', event => {
        const go = event.target.closest('[data-go]');
        if (go) { select(go.dataset.go); return; }
        const open = event.target.closest('[data-open]');
        if (open) { const item = $(`table-${open.dataset.open}`); if (item) item.open = true; }
    });
    function select(name, scroll = true) {
        if (!tables.has(name)) return;
        selected = name;
        highlight();
        render(name);
        if (scroll) scrollToTable(name);
    }

    // 아래 "테이블 설명"의 "관계도에서 보기": 펼침을 바꾸지 않고 관계도로 올라간다.
    for (const button of document.querySelectorAll('[data-erd-show]')) {
        button.addEventListener('click', event => {
            event.preventDefault();
            event.stopPropagation();
            select(button.dataset.erdShow);
            view.closest('.adm-erd')?.scrollIntoView({ block: 'start', behavior: reduceMotion.matches ? 'auto' : 'smooth' });
        });
    }
    const fromHash = decodeURIComponent(location.hash.replace(/^#table-/, ''));
    if (tables.has(fromHash)) { const item = $(`table-${fromHash}`); if (item) item.open = true; select(fromHash); }
    else highlight();
})();
