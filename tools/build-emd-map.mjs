// Builds src/main/resources/mapping/korea-emd.json: 읍면동(행정동) 경계. 보관함 '나의 여행 지도'의 확대 지도와
// "이 여행지는 어느 동인가" 판정에 쓴다. 시·군·구 지도(tools/build-korea-map.mjs)와 같은 출처·같은 판(2026-04-01)이다.
//
//   npm install --prefix %TEMP%\hyparquet hyparquet@1
//   set HYPARQUET=%TEMP%\hyparquet\node_modules\hyparquet
//   node tools\build-emd-map.mjs
//
// Source: 통계청 SGIS 행정동 경계(공공누리 제1유형)를 vuski/admdongkor가 가공한 데이터(CC BY 4.0).
// 파일 이름이 바뀌어 내려받기가 실패하면 EMD_URL 환경 변수로 주소를 직접 넘긴다.
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const EMD_URL = process.env.EMD_URL || 'https://raw.githubusercontent.com/vuski/admdongkor/master/parquet/simplified/emd_20260401_light.parquet';
const Q = 10000;                 // 0.0001° 단위 정수 (약 10m). 시·군·구 지도와 같다.
const TOLERANCE = 0.0003;        // 약 30m. 시·군·구 하나를 크게 확대해 보여줄 거라 시·군·구 지도(70m)보다 촘촘하게
const MIN_ISLAND = 0.004;        // 이보다 작은 섬(외곽 대각선, °)은 뺀다. 동 하나가 통째로 섬이면 가장 큰 섬은 남긴다.

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const cache = process.argv[2] || tmpdir();

async function download(url) {
    const path = join(cache, url.split('/').pop());
    if (!existsSync(path)) {
        const response = await fetch(url);
        if (!response.ok) throw new Error(`${url} → ${response.status}\n` +
            'https://github.com/vuski/admdongkor/tree/master/parquet/simplified 에서 읍면동(emd) light parquet 파일 이름을 확인하고\n' +
            'set EMD_URL=https://raw.githubusercontent.com/vuski/admdongkor/master/parquet/simplified/<파일이름> 로 다시 실행해 주세요.');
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
function rings(geometry) {
    const all = polygons(geometry);
    const polys = all.filter(poly => diagonal(poly[0]) >= MIN_ISLAND);
    const kept = polys.length ? polys : all.sort((a, b) => diagonal(b[0]) - diagonal(a[0])).slice(0, 1);
    // 바깥 테두리만 쓴다(구멍은 판정·그림에 큰 차이가 없고, 동 안의 구멍은 대개 다른 동이 채운다).
    return kept.map(poly => simplify(poly[0], TOLERANCE)).filter(ring => ring.length >= 4).map(encode);
}
// 데이터 판마다 열 이름이 조금씩 달라 후보 중 있는 것을 쓴다.
const pick = (row, names) => { for (const n of names) if (row[n] != null && row[n] !== '') return row[n]; return null; };

const { parquetReadObjects } = await import(process.env.HYPARQUET ? pathToFileURL(join(process.env.HYPARQUET, 'src/index.js')).href : 'hyparquet');
const buffer = await download(EMD_URL);
const rows = await parquetReadObjects({ file: buffer.buffer.slice(buffer.byteOffset, buffer.byteOffset + buffer.byteLength) });
console.log(`읍면동 ${rows.length}행, 열: ${Object.keys(rows[0]).filter(k => k !== 'geometry').join(', ')}`);

// 시·군·구 코드는 지금 지도(korea-map.json)와 같아야 확대 지도·판정이 맞물린다.
const sggCodes = new Set(JSON.parse(readFileSync(join(root, 'src/main/resources/mapping/korea-map.json'), 'utf8')).sgg.map(s => s[0]));
const unknown = new Map();
const emd = [];
for (const row of rows) {
    const code = String(pick(row, ['adm_cd', 'emdcd', 'emd_cd', 'adm_cd8']) ?? '');
    const fullName = String(pick(row, ['adm_nm', 'emdnm', 'emd_nm']) ?? '');
    const name = fullName.trim().split(/\s+/).pop();      // "강원특별자치도 강릉시 경포동" → "경포동"
    const sgg = String(pick(row, ['sggcd', 'sgg_cd']) ?? code.slice(0, 5));
    if (!code || !name) throw new Error('읍면동 코드·이름 열을 찾지 못했어요: ' + JSON.stringify(Object.keys(row)));
    if (!sggCodes.has(sgg)) { unknown.set(sgg, (unknown.get(sgg) || 0) + 1); continue; }
    const geometry = typeof row.geometry === 'string' ? JSON.parse(row.geometry) : row.geometry;
    const list = rings(geometry);
    if (list.length) emd.push([code, name, sgg, list]);
}
if (unknown.size) console.warn('시·군·구 지도에 없는 코드라 뺀 곳:', [...unknown].map(([c, n]) => `${c}(${n})`).join(', '));
emd.sort((a, b) => a[0].localeCompare(b[0]));

const output = {
    version: '2026-04-01',
    q: Q,
    attribution: '통계청 SGIS 행정동 경계(공공누리 제1유형) · 가공 vuski/admdongkor (CC BY 4.0)',
    emd
};
const target = join(root, 'src/main/resources/mapping/korea-emd.json');
writeFileSync(target, JSON.stringify(output));
const covered = new Set(emd.map(e => e[2])).size;
console.log(`${emd.length} 읍면동 (시·군·구 ${covered} / ${sggCodes.size}곳), ${(readFileSync(target).length / 1024).toFixed(0)} KB → ${target}`);