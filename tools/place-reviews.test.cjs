const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class Element{
    constructor(tag){this.tag=tag;this.children=[];this.events={};this.value='';this.isConnected=true;}
    append(...nodes){this.children.push(...nodes);}
    replaceChildren(){this.children=[];}
    setAttribute(name,value){this[name]=value;}
    addEventListener(type,fn){this.events[type]=fn;}
    reportValidity(){return true;}
    scrollIntoView(){} focus(){}
    querySelector(tag){return find(this,n=>n.tag===tag);}
}
function find(root,predicate){if(predicate(root))return root;for(const child of root.children){const found=find(child,predicate);if(found)return found;}}
const tick=()=>new Promise(resolve=>setImmediate(resolve));
class FormDataMock{constructor(){this.entries=[];}append(key,value){this.entries.push([key,value]);}get(key){return this.entries.find(e=>e[0]===key)?.[1];}getAll(key){return this.entries.filter(e=>e[0]===key).map(e=>e[1]);}}
class ReaderMock{readAsDataURL(){this.result='data:image/png;base64,preview';this.onload();}}
(async()=>{
    const user={userId:7},calls=[],window={};let mine=null,paginated=false;
    const other={reviewId:9,nickname:'다른 여행자',rating:4,title:'<script>텍스트</script>',content:'좋았어요',updatedAt:'2026-10-02T10:00:00',mine:false};
    vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/place-reviews.js','utf8'),{FormData:FormDataMock,FileReader:ReaderMock,window,confirm:()=>true,prompt:()=> '광고',document:{currentScript:{dataset:{context:'/gogo'}},createElement:tag=>new Element(tag)},fetch:async(url,options)=>{
        calls.push({url,options});if(url.endsWith('/session'))return {ok:true,json:async()=>({user,csrfToken:'token'})};
        if(options.method==='POST'){const multipart=options.body instanceof FormDataMock;const body=JSON.parse(multipart?options.body.get('body'):options.body);assert.equal(body.placeId,3);assert.equal(options.headers['X-CSRF-Token'],'token');
            if(multipart)assert.equal(options.headers['Content-Type'],undefined);
            if(body.action==='SAVE')mine={...body,photoIds:multipart?[...body.keepPhotoIds,...options.body.getAll('photos').map((_,i)=>100+i)]:mine?.photoIds||[],reviewId:10,nickname:'나',mine:true,updatedAt:'2026-10-02T11:00:00'};
            if(body.action==='DELETE')mine=null;return {ok:true,json:async()=>({ok:true})};}
        if(paginated){const page=Number(new URL(url,'http://localhost').searchParams.get('page'));return {ok:true,json:async()=>({count:6,average:4,items:Array.from({length:page===0?5:1},(_,i)=>({...other,reviewId:page*5+i+1})),mine,hasMore:page===0,totalPages:2})};}
        return {ok:true,json:async()=>({count:mine?2:1,average:4,items:mine?[mine,other]:[other],mine,hasMore:false})};
    }});
    let summary;const host=new Element('div');window.mountPlaceReviews(host,3,{openComposer:true,onChange:stats=>summary=stats});await tick();assert(find(host,n=>n.className==='review-compose').open);assert.equal(summary.count,1);
    assert(calls.some(c=>c.url==='/gogo/api/place-reviews?placeId=3&sort=latest&page=0'));
    assert(find(host,n=>n.textContent==='<script>텍스트</script>'),'user title is plain text');
    const root=host.children[0];assert(root.children.indexOf(find(host,n=>n.className==='review-list'))<root.children.indexOf(find(host,n=>n.className==='review-form-host')));
    const form=find(host,n=>n.tag==='form');find(form,n=>n.tag==='textarea').value='다시 가고 싶어요';form.events.submit({preventDefault(){}});await tick();
    assert.equal(mine.rating,5);assert(find(host,n=>n.textContent==='내 후기 수정'));
    const photoForm=find(host,n=>n.tag==='form'),picker=find(photoForm,n=>n.type==='file');
    picker.files=Array.from({length:4},()=>({type:'image/png',size:10}));await picker.events.change();assert.match(find(host,n=>n.className==='reviews-status').textContent,/최대 3장/);
    picker.files=[{type:'image/png',size:2*1024*1024+1}];await picker.events.change();assert.match(find(host,n=>n.className==='reviews-status').textContent,/2MB/);
    picker.files=[{type:'image/png',size:10,name:'trip.png'}];await picker.events.change();assert.equal(find(host,n=>n.className==='review-photo-previews').children.length,1);
    photoForm.events.submit({preventDefault(){}});await tick();assert.equal(mine.photoIds.length,1);assert(find(host,n=>n.className==='review-photo-gallery'));
    const existing=find(host,n=>n.className==='review-photo-previews');find(existing,n=>n.textContent==='삭제').events.click();find(host,n=>n.tag==='form').events.submit({preventDefault(){}});await tick();assert.equal(mine.photoIds.length,0);
    find(host,n=>n.textContent==='삭제').events.click();await tick();assert.equal(mine,null);
    find(host,n=>n.textContent==='신고').events.click();await tick();assert(calls.some(c=>typeof c.options.body==='string'&&JSON.parse(c.options.body).action==='REPORT'));
    paginated=true;const sort=find(host,n=>n.className==='reviews-sort');sort.value='low';sort.events.change();await tick();assert(calls.some(c=>c.url.includes('sort=low')));
    assert.equal(find(host,n=>n.className==='review-list').children.length,5);assert(find(host,n=>n.textContent==='← 이전').disabled);
    find(host,n=>n.textContent==='다음 →').events.click();await tick();assert.equal(find(host,n=>n.className==='review-list').children.length,1);assert(find(host,n=>n.textContent==='다음 →').disabled);assert(find(host,n=>n.textContent==='2 / 2'));
    find(host,n=>n.textContent==='← 이전').events.click();await tick();assert.equal(find(host,n=>n.className==='review-list').children.length,5);
    user.userId=null;console.log('Reviews: loading, text-safe display, CSRF writes, save/edit, delete, reporting and sorting passed.');
})().catch(e=>{console.error(e);process.exitCode=1;});
