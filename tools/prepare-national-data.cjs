// Node 22+. Run after downloading the official JSON to tmp/national-tourism-full.json.
// Only names, addresses, source dates and coordinates are redistributed, not descriptions/photos.
const fs = require('node:fs');
const crypto = require('node:crypto');
const raw = JSON.parse(fs.readFileSync('tmp/national-tourism-full.json','utf8').replace(/^\uFEFF/,''));
const provinces = JSON.parse(fs.readFileSync('src/main/resources/mapping/provinces.json','utf8'));
const aliases = {'서울':'11','부산':'26','대구':'27','인천':'28','광주':'29','대전':'30','울산':'31','세종':'36','경기':'41','강원':'51','충청북':'43','충청남':'44','전북':'52','전라북':'52','전라남':'46','전남':'46','경상북':'47','경상남':'48','제주':'50'};
const patterns = {
 NATURE:/자연|생태|수목|숲|정원|계곡|폭포|산림|습지|호수|동굴|국립공원|봉우리|기암|지질|산$/,
 CITY:/거리|타워|광장|쇼핑|도심|야경|도시|전망대/,
 SEA:/해변|해수욕|해안|바다|갯벌|해양|등대|해상|항구|해협/,
 FOOD:/시장|먹거리|음식|맛집|미식|향토음식/,
 CAFE:/카페|커피|찻집|다원/,
 CULTURE:/문화|역사|박물관|미술관|사찰|유적|고택|한옥|고궁|왕릉|궁궐|성당|교회|서원|유산|전시|기념관|읍성|산성|고분|향교|불교|선사|고인돌|사당|정자|누각/,
 ACTIVITY:/체험|놀이|레일|케이블|스키|스포츠|집라인|출렁|스카이|캠핑|등산|트레킹|유원지|동물원|오.?월드/,
 RELAX:/휴양|온천|산책|휴식|힐링|공원|정원|숲|수목/
};
const clean = x => String(x || '').replace(/\s+/g,' ').trim();
const keyName = n => n.replace(/[\s·ㆍ\-()]/g,'').replace(/관광지$/,'');
const byIdentity = new Map();
const report = {downloaded:raw.length,invalid:[],untagged:[],duplicates:0,byProvince:{},byTheme:{}};
for (const r of raw.sort((a,b)=>String(b.REFERENCE_DATE).localeCompare(String(a.REFERENCE_DATE)))) {
 const name=clean(r.TRRSRT_NM), address=clean(r.RDNMADR || r.LNMADR), latitude=Number(r.LATITUDE), longitude=Number(r.LONGITUDE);
 let provinceCode=Object.entries(aliases).find(([prefix])=>address.startsWith(prefix))?.[1];
 if(address.startsWith('전남광주통합특별시') && /^전남광주통합특별시 (동구|서구|남구|북구|광산구)/.test(address)) provinceCode='29';
 if(!name || !provinceCode || !r.LATITUDE || !r.LONGITUDE || !Number.isFinite(latitude) || !Number.isFinite(longitude) || latitude<33 || latitude>38.7 || longitude<124.5 || longitude>132) {report.invalid.push(name);continue;}
 const district=(address.split(' ')[1]||'').replace(/\(.*/, '');
 const identity=provinceCode+'|'+district+'|'+keyName(name);
 if(byIdentity.has(identity)){report.duplicates++;continue;}
 const description=clean(r.TRRSRT_INTRCN);
 const themes=Object.entries(patterns).map(([code,re])=>({code,score:(re.test(name)?5:0)+(re.test(description)?1:0)})).filter(x=>x.score>0).sort((a,b)=>b.score-a.score).slice(0,3).map(x=>x.code);
 if(!themes.length){report.untagged.push(name);continue;}
 const externalId='15021141-'+crypto.createHash('sha256').update(identity).digest('hex').slice(0,24);
 byIdentity.set(identity,{sourceCode:'DATA_GO_KR',externalId,provinceCode,name,address,latitude,longitude,themes,tagSource:'AUTO',sourceDate:clean(r.REFERENCE_DATE)});
}
const places=[...byIdentity.values()];
places.push({sourceCode:'VISIT_KOREA',externalId:'a1bda4c2-5a7c-480a-96cd-c002dc49989f',provinceCode:'36',name:'국립세종수목원',address:'세종특별자치시 수목원로 136 (세종동)',latitude:36.49861085602118,longitude:127.28569163132947,themes:['NATURE','RELAX','ACTIVITY'],tagSource:'MANUAL',sourceDate:'2026-09-17'});
for(const p of places){report.byProvince[p.provinceCode]=(report.byProvince[p.provinceCode]||0)+1;p.themes.forEach(t=>report.byTheme[t]=(report.byTheme[t]||0)+1);}
if(provinces.some(p=>!report.byProvince[p.code])) throw Error('Missing travel area');
const output={datasetVersion:'KR-2026-09-28',sourceUrl:'https://www.data.go.kr/data/15021141/standard.do',tagMappingVersion:'TAG-KR-V1',places};
fs.writeFileSync('src/main/resources/db/national-places.json',JSON.stringify(output,null,2)+'\n');
fs.writeFileSync('tmp/national-import-report.json',JSON.stringify(report,null,2));
console.log(JSON.stringify({accepted:places.length,...report,invalid:report.invalid.length,untagged:report.untagged.length},null,2));
// Public-domain Natural Earth outline, projected only for the selection illustration.
const world=JSON.parse(fs.readFileSync('tmp/countries.geojson','utf8'));
const korea=world.features.find(f=>f.properties.ADM0_A3==='KOR');
if(!korea)throw Error('Korea outline missing');
const project=([lon,lat])=>[((lon-124.5)/6.8*520).toFixed(2),((38.9-lat)/6.2*580).toFixed(2)];
const polygons=korea.geometry.type==='MultiPolygon'?korea.geometry.coordinates:[korea.geometry.coordinates];
const path=polygons.flatMap(p=>p.map(ring=>ring.map((p,i)=>(i?'L':'M')+project(p).join(',')).join(' ')+'Z')).join(' ');
fs.writeFileSync('src/main/webapp/assets/images/korea-outline.svg',`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 520 580"><title>대한민국 지역 선택용 윤곽</title><path d="${path}" fill="#fcfff8" stroke="#aec6ad" stroke-width="1.5" fill-rule="evenodd"/></svg>`);