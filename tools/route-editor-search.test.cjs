const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class El{constructor(){this.value='';this.children=[];this.events={};this.dataset={};}append(...nodes){this.children.push(...nodes);}replaceChildren(){this.children=[];}setAttribute(){}addEventListener(type,fn){this.events[type]=fn;}}
const els={},get=id=>els[id]||(els[id]=new El());
get('rt-place-data').textContent=JSON.stringify([{placeId:1,name:'기존 장소',latitude:37,longitude:127}]);get('rt-map-data').textContent=JSON.stringify({days:[{stops:[{placeId:1}]}]});get('rt-editor-form').dataset.searchUrl='/gogo/api/place-search';
const tick=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{let calls=0,opened;const window={};
vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/route-editor.js','utf8'),{URL,window,CustomEvent:class{constructor(t,init){this.detail=init.detail;}},document:{getElementById:get,createElement:()=>new El(),dispatchEvent:e=>opened=e.detail},fetch:async url=>{calls++;assert(url.includes('/gogo/api/place-search?q='));return {ok:true,json:async()=>({items:[{placeId:2,name:'검색한 남산',latitude:37.56,longitude:126.98,address:'서울'}]})};}});
get('rt-editor-query').value='남';await get('rt-editor-search').events.click();assert.equal(calls,0);
get('rt-editor-query').value='남산';get('rt-editor-query').events.keydown({key:'Enter',preventDefault(){}});await tick();assert.equal(calls,1);
const card=get('rt-editor-pool').children[0];card.children[2].children[0].events.click();assert.equal(opened.place.name,'검색한 남산');card.children[2].children[1].events.click();assert.equal(get('rt-editor-ids').value,'1,2');
get('rt-editor-search-clear').events.click();assert.equal(get('rt-editor-ids').value,'1,2');
console.log('Route search: context-aware API, minimum keyword, Enter handling, detail data and selected-place preservation passed.');
})().catch(e=>{console.error(e);process.exitCode=1;});
