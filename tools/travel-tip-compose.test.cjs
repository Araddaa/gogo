const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class Element{constructor(){this.children=[];this.events={};this.value='';this.dataset={};}append(...nodes){this.children.push(...nodes);}replaceChildren(){this.children=[];}addEventListener(name,callback){this.events[name]=callback;}}
(async()=>{
 const ids=Object.fromEntries(['tn-review-picker','tn-review-query','tn-review-results','tn-review-status','tn-review-host','tn-review-selected','tn-review-place-name','tn-review-search'].map(id=>[id,new Element()]));
 ids['tn-review-picker'].dataset={placeId:'100',compose:'true'};ids['tn-review-query'].value='경복궁 · 서울';const mounted=[],requests=[];
 const document={body:{dataset:{noteContext:'/gogo'}},getElementById:id=>ids[id],createElement:()=>new Element()};
 vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/travel-tip-compose.js','utf8'),{document,window:{mountPlaceReviews:(host,id,options)=>mounted.push({id,options})},fetch:url=>new Promise(resolve=>requests.push({url,resolve}))});
 assert.equal(mounted[0].id,100);assert.equal(mounted[0].options.openComposer,true);assert.equal(ids['tn-review-selected'].hidden,false);
 ids['tn-review-query'].value='서울';const old=ids['tn-review-search'].events.click();ids['tn-review-query'].value='제주';ids['tn-review-query'].events.input();const fresh=ids['tn-review-search'].events.click();
 assert(requests[0].url.includes('action=PLACES'));requests[1].resolve({ok:true,json:async()=>({items:[{placeId:200,name:'<script>제주</script>',region:'제주'}]})});await fresh;
 requests[0].resolve({ok:true,json:async()=>({items:[{placeId:100,name:'오래된 결과',region:'서울'}]})});await old;assert.equal(ids['tn-review-results'].children.length,1);assert.equal(ids['tn-review-results'].children[0].textContent,'<script>제주</script> · 제주');ids['tn-review-results'].children[0].events.click();assert.equal(mounted.at(-1).id,200);
 console.log('Unified composer: preselected place, shared review editor, search endpoint, stale results and text-safe names passed.');
})().catch(error=>{console.error(error);process.exitCode=1;});
