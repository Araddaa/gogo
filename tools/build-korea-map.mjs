// Builds src/main/resources/mapping/korea-map.json, which com.gogo.service.DartBoard loads on the server.
//
//   npm install --prefix <임시폴더> hyparquet@1
//   HYPARQUET=<임시폴더>/node_modules/hyparquet node tools/build-korea-map.mjs [cacheDir]
//
// Sources (downloaded into cacheDir, default: OS temp directory)
// - 시·군·구 경계: 통계청 SGIS 행정동 경계(공공누리 제1유형)를 vuski/admdongkor가 가공한 데이터(CC BY 4.0).
//   2026-04-01 판을 씁니다. 이후 판은 광주·전남을 통합해 서비스의 17개 시·도 코드와 맞지 않습니다.
// - 북한·일본 윤곽: Natural Earth 1:10m Admin 0 (Public domain). 흐린 배경과 "갈 수 없는 곳" 판정에만 씁니다.
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const SGG_URL = 'https://raw.githubusercontent.com/vuski/admdongkor/master/parquet/simplified/sgg_20260401_light.parquet';
const NE_URL = 'https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_10m_admin_0_countries.geojson';
const Q = 10000;                 // 0.0001° 단위 정수 (약 10m)
const SGG_TOLERANCE = 0.0007;    // 약 70m. 지역 확대 화면에서도 각지지 않는 수준
const FOREIGN_TOLERANCE = 0.006;
const MIN_ISLAND = 0.012;        // 이보다 작은 섬(외곽 대각선, °)은 지도·판정에서 뺀다
const VIEW = [123.6, 32.6, 132.4, 39.6];
// 울릉군은 본토에서 130km 떨어져 있어 전국 지도 폭을 크게 넓힌다. 교과서 지도처럼 서쪽으로 당겨 인셋에 그린다.
const INSETS = { 47940: [-1.05, 0.05] };

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const cache = process.argv[2] || tmpdir();

async function download(url, name) {
    const path = join(cache, name);
    if (!existsSync(path)) {
        const response = await fetch(url);
        if (!response.ok) throw new Error(`${url} → ${response.status}`);
        writeFileSync(path, Buffer.from(await response.arrayBuffer()));
    }
    return readFileSync(path);
}

function simplify(points, tolerance) {
    if (points.length < 4) return points;
    const keep = new Uint8Array(points.length); keep[0] = keep[points.length - 1] = 1;
    const stack = [[0, points.length - 1]];
    while (stack.length) {
        const [first, last] = stack.pop();
        const [ax, ay] = points[first], [bx, by] = points[last];
        const dx = bx - ax, dy = by - ay, length = Math.hypot(dx, dy);
        let index = -1, max = tolerance;
        for (let i = first + 1; i < last; i++) {
            const [px, py] = points[i];
            const distance = length ? Math.abs(dy * px - dx * py + bx * ay - by * ax) / length : Math.hypot(px - ax, py - ay);
            if (distance > max) { max = distance; index = i; }
        }
        if (index > 0) { keep[index] = 1; stack.push([first, index], [index, last]); }
    }
    return points.filter((_, i) => keep[i]);
}

const diagonal = ring => {
    const xs = ring.map(p => p[0]), ys = ring.map(p => p[1]);
    return Math.hypot(Math.max(...xs) - Math.min(...xs), Math.max(...ys) - Math.min(...ys));
};

function encode(ring) {
    const out = []; let px = 0, py = 0;
    for (const [lon, lat] of ring) {
        const x = Math.round(lon * Q), y = Math.round(lat * Q);
        if (out.length && x === px && y === py) continue;
        out.push(out.length ? x - px : x, out.length ? y - py : y); px = x; py = y;
    }
    return out;
}

function polygons(geometry) {
    if (geometry.type === 'Polygon') return [geometry.coordinates];
    if (geometry.type === 'MultiPolygon') return geometry.coordinates;
    throw new Error('Unsupported geometry ' + geometry.type);
}

function rings(geometry, tolerance, minIsland) {
    const polys = polygons(geometry).filter(poly => diagonal(poly[0]) >= minIsland);
    const kept = polys.length ? polys : polygons(geometry).sort((a, b) => diagonal(b[0]) - diagonal(a[0])).slice(0, 1);
    return kept.flatMap(poly => poly.filter((ring, i) => i === 0 || diagonal(ring) >= minIsland))
        .map(ring => simplify(ring, tolerance)).filter(ring => ring.length >= 4).map(encode);
}

// HYPARQUET: 저장소 밖에 설치한 hyparquet 패키지 폴더 (저장소에 node_modules를 만들지 않을 때)
const { parquetReadObjects } = await import(process.env.HYPARQUET ? pathToFileURL(join(process.env.HYPARQUET, 'src/index.js')).href : 'hyparquet');
const sggBuffer = await download(SGG_URL, 'sgg_20260401_light.parquet');
const sggRows = await parquetReadObjects({ file: sggBuffer.buffer.slice(sggBuffer.byteOffset, sggBuffer.byteOffset + sggBuffer.byteLength) });
const provinces = JSON.parse(readFileSync(join(root, 'src/main/resources/mapping/provinces.json'), 'utf8'));
const codes = new Set(provinces.map(p => p.code));

const sgg = sggRows.map(row => {
    if (!codes.has(row.sidocd)) throw new Error(`Unknown province ${row.sidocd} ${row.sidonm}`);
    const geometry = typeof row.geometry === 'string' ? JSON.parse(row.geometry) : row.geometry;
    // 독도(폭 약 0.005°)는 작은 섬 기준에 걸리지만 반드시 남긴다.
    const minIsland = INSETS[row.sggcd] ? 0.002 : MIN_ISLAND;
    const entry = [row.sggcd, row.sggnm, row.sidocd, rings(geometry, INSETS[row.sggcd] ? 0.0002 : SGG_TOLERANCE, minIsland)];
    if (INSETS[row.sggcd]) entry.push(INSETS[row.sggcd]);
    return entry;
}).sort((a, b) => a[0].localeCompare(b[0]));

const world = JSON.parse((await download(NE_URL, 'ne_10m_admin_0_countries.geojson')).toString('utf8'));
const inView = ring => ring.some(([x, y]) => x >= VIEW[0] && x <= VIEW[2] && y >= VIEW[1] && y <= VIEW[3]);
const foreign = world.features.filter(f => ['PRK', 'JPN', 'CHN'].includes(f.properties.ADM0_A3)).map(f => {
    const kept = polygons(f.geometry).map(poly => poly[0]).filter(ring => diagonal(ring) >= MIN_ISLAND && inView(ring));
    return [f.properties.ADM0_A3, kept.map(ring => simplify(ring, FOREIGN_TOLERANCE)).filter(r => r.length >= 4).map(encode)];
}).filter(([, list]) => list.length);

const output = {
    version: '2026-04-01',
    q: Q,
    attribution: '통계청 SGIS 행정구역 경계(공공누리 제1유형) · 가공 vuski/admdongkor (CC BY 4.0) · 주변국 Natural Earth',
    provinces: Object.fromEntries(provinces.map(p => [p.code, p.name])),
    sgg,
    foreign
};
const target = join(root, 'src/main/resources/mapping/korea-map.json');
writeFileSync(target, JSON.stringify(output));
console.log(`${sgg.length} 시·군·구, ${foreign.length} foreign, ${(readFileSync(target).length / 1024).toFixed(0)} KB → ${target}`);
