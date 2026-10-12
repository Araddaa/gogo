const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class El{
    constructor(){this.value='';this.children=[];this.events={};}
    append(...els){this.children.push(...els);}
    replaceChildren(){this.children=[];}
    setAttribute(){}
    addEventListener(n,fn){this.events[n]=fn;}
    showModal(){this.open=true;}
    close(){this.open=false;this.events.close?.();}
}
const els={};const get=id=>els[id]||(els[id]=new El());
get('rt-place-data').textContent=JSON.stringify([1,2,3].map(placeId=>({placeId,name:'場所'+placeId,latitude:35,longitude:129})));
get('rt-map-data').textContent=JSON.stringify({days:[{stops:[{placeId:2},{placeId:1}]}]});
let detailId;const bodyClasses=new Set();vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/route-editor.js','utf8'),{URL,CustomEvent:class{constructor(type,init){this.detail=init.detail;}},document:{body:{classList:{add:c=>bodyClasses.add(c),remove:c=>bodyClasses.delete(c)}},getElementById:get,createElement:()=>new El(),dispatchEvent:e=>detailId=e.detail.placeId},window:{}});
get('rt-editor-open').events.click();assert(get('rt-editor').open);assert(bodyClasses.has('rt-editing'));
get('rt-editor-close').events.click();assert(!get('rt-editor').open);assert(!bodyClasses.has('rt-editing'));
assert.equal(get('rt-editor-ids').value,'2,1');
const card=get('rt-editor-pool').children[0];assert.equal(card.className,'rt-editor-candidate');card.children[2].children[0].events.click();assert.equal(detailId,'3');assert.equal(get('rt-editor-ids').value,'2,1');card.children[2].children[1].events.click();assert.equal(get('rt-editor-ids').value,'2,1,3');
const selected=get('rt-editor-order').children[0];assert.equal(selected.draggable,false);assert.equal(selected.children.length,2);assert.equal(selected.children[0].textContent,'場所2');assert.equal(selected.children[1].textContent,'빼기');
selected.children[1].events.click();assert.equal(get('rt-editor-ids').value,'1,3');
const r=get('rt-editor-pool').children[0];r.events.dragstart({dataTransfer:{setData(){}}});
get('rt-editor-order').getBoundingClientRect=()=>({top:0,bottom:200});get('rt-editor-order').scrollTop=100;
get('rt-editor-order').events.dragover({clientY:195,preventDefault(){}});assert.equal(get('rt-editor-order').scrollTop,114);
get('rt-editor-order').events.drop({preventDefault(){}});assert.equal(get('rt-editor-ids').value,'1,3,2');
get('rt-editor-order').events.drop({preventDefault(){}});assert.equal(get('rt-editor-ids').value,'1,3,2');
assert.match(get('rt-editor-status').textContent,/방문 순서는 감감이 계산/);
console.log('Route editor: unordered selection, addition, removal and duplicate-safe drag insertion passed.');
