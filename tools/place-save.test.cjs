const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
const start=source.indexOf('    async function savePlaceFromDetail('),end=source.indexOf('    function renderResult(',start);
let sent,callback,closed=0,saved=0;
const c=vm.createContext({user:{userId:1},api:async(url,body)=>{sent={url,body};return{alreadySaved:true};},action:async(b,fn)=>fn(),notify(){},$:()=>({close:()=>closed++}),openLogin:fn=>callback=fn});
vm.runInContext(source.slice(start,end),c);
(async()=>{
    await c.savePlaceFromDetail({placeId:5,name:'여행지'},{resultToken:'token12345'},{},7,()=>saved++);
    assert.equal(sent.body.placeId,5);assert.equal(sent.body.sourceSavedId,7);assert.equal(saved,1);
    assert.equal(sent.body.worldcupWinnerId,undefined);
    c.user=null;sent=null;await c.savePlaceFromDetail({placeId:6,name:'다른 여행지'},{resultToken:'token12345'},{},null,()=>saved++);
    assert.equal(sent,null);assert.equal(closed,1);c.user={userId:1};await callback();assert.equal(sent.body.placeId,6);assert.equal(saved,2);
    console.log('Individual place save and guest login continuation passed.');
})().catch(e=>{console.error(e);process.exitCode=1;});
