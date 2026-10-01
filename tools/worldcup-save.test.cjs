const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
const fn=source.slice(source.indexOf('    async function saveWorldcupWinner('),source.indexOf('    function renderArchive(',source.indexOf('    async function saveWorldcupWinner(')));
(async()=>{
    let request, saved=0, loginCallback, closed=0;
    const button={disabled:false};
    const context=vm.createContext({user:{userId:1}, $:s=>s==='#worldcup-dialog'?{close:()=>closed++}:button,
        action:async(b,cb)=>cb(), api:async(url,body)=>{request={url,body};return{savedId:1};},notify:()=>{},openLogin:cb=>{loginCallback=cb;}});
    vm.runInContext(fn,context);
    const place={placeId:123,name:'여행지'}, snapshot={resultToken:'token-12345678'};
    await context.saveWorldcupWinner(place,snapshot,()=>saved++);
    assert.equal(request.url,'/saved-recommendations');
    assert.equal(request.body.worldcupWinnerId,123);
    assert.equal(request.body.saveKey,'token-12345678_wc_123');
    assert.equal(saved,1);
    context.user=null;request=null;
    await context.saveWorldcupWinner(place,snapshot,()=>saved++);
    assert.equal(closed,1);assert.equal(request,null);
    context.user={userId:1};await loginCallback();
    assert.equal(saved,2);assert.equal(request.body.worldcupWinnerId,123);
    console.log('Worldcup save: winner-only request and guest login continuation passed.');
})().catch(e=>{console.error(e);process.exitCode=1;});
