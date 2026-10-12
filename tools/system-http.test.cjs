'use strict';
// Opt in only against a local server with a disposable QA database.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:8080/gogo';
const enabled = process.env.GOGO_SYSTEM_INTEGRATION === 'true';

class Client {
    cookie = ''; csrf = ''; password = 'QA-only-' + randomUUID(); loginId='qa_'+randomUUID().replaceAll('-','');
    async request(path, body, options = {}) {
        const response = await fetch(base + path, {
            method: options.method || (body === undefined ? 'GET' : 'POST'),
            headers: {Cookie:this.cookie, 'X-CSRF-Token':this.csrf, 'Content-Type':'application/json', ...options.headers},
            body: body === undefined ? undefined : (options.raw ? body : JSON.stringify(body)),
            signal:AbortSignal.timeout(25000), redirect:'manual'
        });
        for (const cookie of response.headers.getSetCookie()) if(cookie.startsWith('JSESSIONID=')) this.cookie=cookie.split(';')[0];
        const text=await response.text();let data;
        if(response.headers.get('content-type')?.startsWith('application/json')) data=JSON.parse(text);
        if(data?.csrfToken) this.csrf=data.csrfToken;
        return {status:response.status, data, text, headers:response.headers};
    }
    async expect(path, body, status=200, options={}) {
        const r=await this.request(path,body,options);
        assert.equal(r.status,status,`${path}: ${r.text.slice(0,400)}`);
        return r;
    }
    async register() {
        await this.expect('/api/session');
        await this.expect('/api/auth/register',{loginId:this.loginId,password:this.password,nickname:'<script>alert(1)</script>'},201);
    }
    async deactivate() {
        await this.expect('/api/auth/deactivate-account',{currentPassword:this.password,confirmation:'탈퇴'});
    }
}

test('local HTTP system audit: real sessions, database, validation and ownership', {skip:!enabled}, async t=>{
    assert.ok(['127.0.0.1','localhost','[::1]'].includes(new URL(base).hostname),'Use a disposable localhost QA deployment');
    const guest=new Client(),owner=new Client(),other=new Client();
    await guest.expect('/api/session');
    await owner.register(); await other.register();
    let result, savedId, room;
    try {
        await t.test('health, catalogue and response security headers',async()=>{
            const health=await guest.expect('/api/health');assert.equal(health.data.status,'ok');
            assert.equal((await guest.expect('/api/health/db')).data.database,'connected');
            const catalog=await guest.expect('/api/catalog');assert.ok(catalog.data.placeCount>0);
            assert.equal(catalog.headers.get('cache-control'),'no-store');
            assert.equal(catalog.headers.get('x-content-type-options'),'nosniff');
            assert.equal((await guest.expect('/api/unknown-qa-endpoint',undefined,404)).data.code,'HTTP_404');
        });
        await t.test('anonymous access and forged CSRF tokens',async()=>{
            for(const path of ['/api/mypage','/api/saved-recommendations','/api/shared-trips']) await guest.expect(path,undefined,401);
            for(const token of ['', 'forged'])await owner.expect('/api/preferences',{},403,{headers:{'X-CSRF-Token':token}});
        });
        await t.test('strict JSON, exact media types, byte bounds and invalid UTF-8',async()=>{
            for(const type of ['application/jsonp','application/json-invalid','text/plain'])await guest.expect('/api/preferences','{}',415,{raw:true,headers:{'Content-Type':type}});
            for(const body of ['','null','[]','true','{} {}','{preferences:{}}','{/*comment*/"preferences":{}}',"{'preferences':{}}"])
                await guest.expect('/api/preferences',body,400,{raw:true});
            await guest.expect('/api/preferences',JSON.stringify({padding:'가'.repeat(12000)}),413,{raw:true});
            await guest.expect('/api/preferences',' '.repeat(32767)+'{}',413,{raw:true});
            await guest.expect('/api/preferences',' '.repeat(32766)+'{}',200,{raw:true});
            await guest.expect('/api/preferences',Buffer.from([123,34,120,34,58,34,195,40,34,125]),400,{raw:true});
        });
        await t.test('condition, ID and game payload boundaries never become HTTP 500',async()=>{
            for(const body of [
                {preferences:[]},{preferences:{NATURE:-1}},{preferences:{NATURE:2.5}},
                {tripCondition:{provinceCode:'99'}},{tripCondition:{excludedRegionIds:[1.5]}},
                {tripCondition:{excludedProvinceCodes:[null]}},{tripCondition:{transportCode:'FLY'}},
                {tripCondition:{unknown:true}}
            ])await guest.expect('/api/preferences',body,400);
            for(const body of [
                {gameType:'FAKE'}, {gameType:[]}, {gameType:'MBTI',gamePayload:{answers:['A']}},
                {gameType:'DART',gamePayload:{mode:'DISTRICT',regionId:1.5}},
                {gameType:'DART',gamePayload:{mode:'POINT',latitude:'NaN',longitude:127}},
                {gameType:'TAROT',gamePayload:{cardId:'fake'}}
            ])await guest.expect('/api/recommendations',body,400);
            for(const id of ['0','-1','1.5','abc','9223372036854775808'])await owner.expect('/api/saved-recommendations?savedId='+id,undefined,400);
            for(const fromRoute of [null,[],{},'true',1])await owner.expect('/api/shared-trips',{action:'CREATE',fromRoute},400);
        });
        await t.test('recommendations honor exclusions, reject forged results and build a route',async()=>{
            const catalog=(await owner.expect('/api/catalog')).data;
            const province=catalog.provinces[0].code;
            result=(await owner.expect('/api/recommendations',{gameType:'DART',gamePayload:{mode:'PROVINCE',provinceCode:province},tripCondition:{periodCode:'DAY_TRIP',transportCode:'CAR'}})).data;
            assert.ok(result.candidates.length>0&&result.candidates.length<=12);
            assert.ok(result.candidates.every(p=>p.provinceCode===province));
            const route=await owner.expect('/route');assert.match(route.text,/id="rt-map-data"/);
            await owner.expect('/api/recommendations',{gameType:'ROULETTE',gamePayload:{rouletteToken:'forged'}},409);
            const excluded=catalog.provinces.map(p=>p.code);
            await guest.expect('/api/roulette',{tripCondition:{excludedProvinceCodes:excluded}},422);
            const empty=(await guest.expect('/api/recommendations',{gameType:'DART',gamePayload:{mode:'PROVINCE',provinceCode:province},tripCondition:{excludedProvinceCodes:excluded}})).data;
            assert.equal(empty.candidates.length,0);
        });
        await t.test('archive saves are idempotent, owner scoped, and support visit and removal',async()=>{
            const body={resultToken:result.resultToken,saveKey:randomUUID()};
            savedId=(await owner.expect('/api/saved-recommendations',body)).data.savedId;
            assert.equal((await owner.expect('/api/saved-recommendations',body)).data.savedId,savedId);
            assert.equal((await other.expect('/api/saved-recommendations?savedId='+savedId)).data.length,0);
            await other.expect('/api/saved-recommendations',{action:'REMOVE',savedId},404);
            await owner.expect('/api/saved-recommendations',{action:'VISITED',savedId});
            assert.equal((await owner.expect('/api/saved-recommendations?savedId='+savedId)).data[0].visitStatus,'VISITED');
            await owner.expect('/api/saved-recommendations',{action:'WISH',savedId});
            await owner.expect('/api/saved-recommendations',{action:'REMOVE',savedId});
            assert.equal((await owner.expect('/api/saved-recommendations?savedId='+savedId)).data.length,0);
        });
        await t.test('shared rooms reject outsiders and stale revisions',async()=>{
            room=(await owner.expect('/api/shared-trips',{action:'CREATE',fromRoute:false})).data.roomId;
            const view=(await owner.expect('/api/shared-trips?room='+room)).data;
            for(const value of [null,[],{},1,'true']) {
                await owner.expect('/api/shared-trips',{action:'PANEL_VISIBILITY',room,revision:view.revision,hidden:value},400);
                await owner.expect('/api/shared-trips',{action:'PANEL_LAYOUT',room,revision:view.revision,panel:'SEARCH',x:.2,y:.3,width:340,height:220,open:value},400);
            }
            const outsider=await other.request('/api/shared-trips?room='+room);assert.ok([403,404].includes(outsider.status));
            await owner.expect('/api/shared-trips',{action:'ADD',room,revision:view.revision,day:1,placeId:result.candidates[0].placeId});
            await owner.expect('/api/shared-trips',{action:'ADD',room,revision:view.revision,placeId:result.candidates[1].placeId},409);
            await owner.expect('/api/shared-trips',{action:'CLOSE',room});room=null;
        });
        await t.test('AI unavailable, privacy responses and review parameter errors',async()=>{
            const answer=(await guest.expect('/api/mascot/chat',{message:'안녕 감감아'})).data;
            assert.equal(answer.generationMode,'RULES');assert.equal(answer.fallbackReason,'DISABLED');
            const privacy=(await guest.expect('/api/mascot/chat',{message:'비밀번호 알려줄까?'})).data;
            assert.equal(privacy.fallbackReason,'PRIVACY_GUIDANCE');
            for(const query of ['placeId=0','placeId=1&page=-1','placeId=1&sort=forged'])await guest.expect('/api/place-reviews?'+query,undefined,400);
        });
        await t.test('reviews save, update, report and enforce author-only deletion',async()=>{
            const placeId=result.candidates[0].placeId;
            const draft={placeId,rating:5,title:'QA <b>review</b>',content:'Disposable review',tip:{content:'QA travel tip',visitDate:'2026-10-01',tags:['WAIT']}};
            await owner.expect('/api/place-reviews',draft);
            let review=(await owner.expect('/api/place-reviews?placeId='+placeId)).data.mine;
            assert.equal(review.title,draft.title);assert.equal(review.tip.content,draft.tip.content);
            await owner.expect('/api/place-reviews',{...draft,rating:4});
            assert.equal((await owner.expect('/api/place-reviews?placeId='+placeId)).data.mine.reviewId,review.reviewId);
            const forbidden=await other.request('/api/place-reviews',{action:'DELETE',placeId,reviewId:review.reviewId});assert.ok([403,404].includes(forbidden.status));
            await other.expect('/api/place-reviews',{action:'REPORT',placeId,reviewId:review.reviewId,reason:'QA duplicate-safe report'});
            await other.expect('/api/place-reviews',{action:'REPORT',placeId,reviewId:review.reviewId,reason:'QA duplicate-safe report'});
            await owner.expect('/api/place-reviews',{action:'DELETE',placeId,reviewId:review.reviewId});
            assert.equal((await owner.expect('/api/place-reviews?placeId='+placeId)).data.mine,null);
        });
        await t.test('travel notes validate future dates and protect author and admin actions',async()=>{
            const draft={action:'CREATE',placeId:result.candidates[0].placeId,title:'QA note <b>safe</b>',visitDate:'2026-10-01',warning:'QA warning',tip:'QA tip',tags:['WAIT']};
            const invalid=await owner.expect('/api/travel-notes',{...draft,visitDate:'2999-01-01'},422);assert.ok(invalid.data.fields.visitDate);
            const postId=(await owner.expect('/api/travel-notes',draft)).data.postId;
            const detail=await guest.expect('/api/travel-notes?action=DETAIL&id='+postId);assert.match(JSON.stringify(detail.data),/QA note/);
            const page=await guest.expect('/travel-notes/view?id='+postId);assert.ok(page.text.includes('&lt;b&gt;safe&lt;/b&gt;'));
            await other.expect('/api/travel-notes',{action:'DELETE',postId},403);
            await other.expect('/api/travel-notes?action=REPORTS',undefined,403);
            await owner.expect('/api/travel-notes',{...draft,action:'UPDATE',postId,title:'QA updated'});
            await owner.expect('/api/travel-notes',{action:'DELETE',postId});
            await guest.expect('/api/travel-notes?action=DETAIL&id='+postId,undefined,404);
        });
        await t.test('visit map markers are idempotent and isolated per account',async()=>{
            await guest.expect('/api/visit-map',undefined,401);
            for(let i=0;i<2;i++)await owner.expect('/api/visit-map',{action:'ADD',districtCode:'11110'});
            const mine=(await owner.expect('/api/visit-map')).data;
            assert.ok(JSON.stringify(mine).includes('11110'));
            assert.ok(!JSON.stringify((await other.expect('/api/visit-map')).data).includes('11110'));
            await owner.expect('/api/visit-map',{action:'REMOVE',districtCode:'11110'});
            await owner.expect('/api/visit-map',{action:'ADD',districtCode:'forged'},400);
        });
        await t.test('all JSP pages and their local static resources are available',async()=>{
            const assets=new Set();
            for(const path of ['/','/dart','/tarot','/slot','/route','/volley','/shared-trip','/travel-notes','/visit-map','/visit-map/emd?sgg=11110']){
                const response=await guest.expect(path);assert.ok(!response.text.includes('Exception:'),path);
                for(const match of response.text.matchAll(/(?:src|href)="(\/gogo\/assets\/[^"#]+)"/g))assets.add(match[1].slice('/gogo'.length));
            }
            for(const path of assets)await guest.expect(path);
            t.diagnostic(`${assets.size} distinct local assets returned HTTP 200`);
        });
        await t.test('concurrent session and catalogue reads remain valid',async()=>{
            const durations=[];
            for(let batch=0;batch<5;batch++)await Promise.all(Array.from({length:10},async(_,i)=>{
                const start=performance.now();const r=await guest.expect(i%2?'/api/catalog':'/api/session');
                if(i%2)assert.ok(r.data.placeCount>0);else assert.equal(r.data.user,null);
                durations.push(performance.now()-start);
            }));
            durations.sort((a,b)=>a-b);t.diagnostic(`50 reads, concurrency 10, local p95 ${durations[47].toFixed(1)} ms; not a production capacity claim`);
        });
        await t.test('logout invalidates the session and old CSRF token',async()=>{
            const token=other.csrf,cookie=other.cookie;
            await other.expect('/api/auth/logout',{});
            await other.expect('/api/preferences',{},403,{headers:{Cookie:cookie,'X-CSRF-Token':token}});
        });
    } finally {
        if(room)await owner.request('/api/shared-trips',{action:'CLOSE',room});
        await owner.deactivate();
        // The second account was logged out; sign in again only for test cleanup.
        await other.expect('/api/session');
        await other.expect('/api/auth/login',{loginId:other.loginId,password:other.password});
        await other.deactivate();
    }
});
