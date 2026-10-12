const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
class El{
    constructor(tag='',text=''){this.tag=tag;this.textContent=text;this.value='';this.children=[];this.events={};this.attrs={};}
    append(...nodes){this.children.push(...nodes);}replaceChildren(...nodes){this.children=nodes;}
    get firstElementChild(){return this.children[0];}setAttribute(k,v){this.attrs[k]=v;}
    addEventListener(k,fn){this.events[k]=fn;}scrollIntoView(){this.scrolled=true;}
}
const elements={},get=id=>elements[id]||(elements[id]=new El());get('#archive-sort').value='recent';
const items=Array.from({length:20},(_,i)=>({savedId:i+1,visitStatus:'WISH',snapshot:{candidates:[{placeId:i+1,name:'장소'+i,provinceCode:'11',provinceName:'서울'}]}}));
const context=vm.createContext({window:{},$:get,node:(tag,cls,text)=>new El(tag,text),renderArchiveHighlights(){},updateArchiveRoute(){},placeCard:p=>p,user:{userId:1},savedItems:items,archiveFilter:'all',archiveSelection:new Set(['1']),archivePage:0,archivePageKey:'',archiveVisible:[]});
vm.runInContext(source.slice(source.indexOf('    function renderArchive()'),source.indexOf('    function selectArchiveHighlight(')),context);
context.renderArchive();assert.equal(get('#archive-places').children.length,9);assert.equal(context.archiveVisible[0].savedId,1);
get('#archive-pagination').children.find(n=>n.textContent==='다음 →').events.click();assert.equal(context.archivePage,1);assert.equal(context.archiveVisible[0].savedId,10);assert(context.archiveSelection.has('1'));assert(get('#archive-controls').scrolled);
get('#archive-pagination').children.find(n=>n.textContent==='다음 →').events.click();assert.equal(get('#archive-places').children.length,2);assert.equal(context.archivePage,2);
context.savedItems=items.slice(0,18);context.renderArchive();assert.equal(context.archivePage,1);assert.equal(get('#archive-places').children.length,9);
get('#archive-sort').value='name';context.renderArchive();assert.equal(context.archivePage,0,'changing sort resets page');
context.archiveFilter='VISITED';context.renderArchive();assert.equal(get('#archive-places').children.length,0);assert(get('#archive-pagination').hidden);assert.equal(context.archivePage,0);
console.log('Archive pagination: 9-card pages, selection preservation, filter/sort reset, page clamping and empty state passed.');
