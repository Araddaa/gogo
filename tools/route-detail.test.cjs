const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class Element{
    constructor(){this.listeners={};this.children=[];this.dataset={};}
    addEventListener(name,fn){this.listeners[name]=fn;}
    append(...children){this.children.push(...children);}
    replaceChildren(){this.children=[];}
    remove(){this.removed=true;}
    showModal(){this.open=true;}
    close(){this.open=false;}
    closest(){return {querySelector:()=>({textContent:'10:00 – 11:30'})};}
}
const data=new Element(),dialog=new Element(),content=new Element(),close=new Element(),button=new Element();
button.dataset.placeId='3';
data.textContent=JSON.stringify([{placeId:3,name:'<script>安全</script>',address:'주소',latitude:35.1,longitude:129.1,themes:['SEA'],imageUrl:'javascript:alert(1)',reasons:['추천 이유'],autoAdded:true}]);
const elements={'rt-place-data':data,'rt-place-dialog':dialog,'rt-detail-content':content,'rt-detail-close':close};
vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/route-detail.js','utf8'),{
    URL,window:{},document:{addEventListener:(name,fn)=>elements[name]=fn,getElementById:id=>elements[id],querySelectorAll:()=>[button],createElement:tag=>{const e=new Element();e.tag=tag;return e;}}
});
button.listeners.click();assert.equal(dialog.open,true);
assert.equal(content.children.find(e=>e.id==='rt-detail-title').textContent,'<script>安全</script>');
assert(!content.children.some(e=>e.tag==='img'));
assert(!content.children.some(e=>e.className==='rt-detail-reasons'));
assert.equal(content.children.find(e=>e.tag==='a').rel,'noopener noreferrer');
assert(content.children.some(e=>e.textContent?.includes('예정 방문시간')));
close.listeners.click();assert.equal(dialog.open,false);
elements['route-place-open']({detail:{placeId:'3'}});assert(dialog.open);assert(!content.children.some(e=>e.textContent?.includes('예정 방문시간')));
console.log('Route detail: opens selected place, safe text/image URLs, schedule, map link and close passed.');
