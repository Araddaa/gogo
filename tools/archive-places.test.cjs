const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
const begin=source.indexOf('    function uniqueArchivedPlaces('),end=source.indexOf('    function renderArchive(',begin);
const context=vm.createContext({});vm.runInContext(source.slice(begin,end),context);
const entry=(savedId,placeId)=>({savedId,snapshot:{candidates:[{placeId}]}});
const sourceItems=[entry(7,100),entry(6,100),entry(5,200),{savedId:4,snapshot:{candidates:[]}},entry(3,'200')];
assert.deepEqual(Array.from(context.uniqueArchivedPlaces(sourceItems),e=>e.savedId),[7,5]);
assert.equal(sourceItems.length,5);
assert.match(source,/archiveSelection\.size>=12/);
assert.match(source,/savedPlaces:ids\.join\(','\)/);
console.log('Archive: unique place IDs, latest item kept, original records preserved, route selection limit verified.');
const controls=new Map();
function element(text=''){
    return {value:'',textContent:text,children:[],
        addEventListener(){},setAttribute(){},
        append(...children){this.children.push(...children);},
        replaceChildren(...children){this.children=children;},
        get firstElementChild(){return this.children[0];}};
}
const get=selector=>{if(!controls.has(selector))controls.set(selector,element());return controls.get(selector);};
get('#archive-sort').value='province';
const row=(savedId,name,provinceName,provinceCode,regionName)=>({savedId,visitStatus:'WISH',snapshot:{candidates:[{placeId:savedId,name,provinceName,provinceCode,regionName}]}});
const selection=new Set(['999','1']);
const ui=vm.createContext({window:{},$:get,node:(tag,cls,text)=>element(text),placeCard:p=>p.name,user:{userId:1},renderArchiveHighlights(){},
    savedItems:[row(1,'B','부산','26','해운대구'),row(2,'A','부산','26','수영구'),row(3,'C','서울','11','강남구')],archiveFilter:'all',archiveSelection:selection,archiveVisible:[],archivePage:0,archivePageKey:''});
// Highlight rendering has its own test; exercise sorting, paging and selection together here.
const renderStart=source.indexOf('    function renderArchive('),renderEnd=source.indexOf('    function selectArchiveHighlight(',renderStart);
vm.runInContext(source.slice(renderStart,renderEnd),ui);
const routeStart=source.indexOf('    function updateArchiveRoute('),routeEnd=source.indexOf('    const ratingOption=',routeStart);
vm.runInContext(source.slice(routeStart,routeEnd),ui);
ui.renderArchive();assert.deepEqual(get('#archive-places').children,['A','B','C']);assert(!selection.has('999'));
get('#archive-sort').value='district';ui.renderArchive();assert.deepEqual(get('#archive-places').children,['C','A','B']);
get('#archive-sort').value='name';get('#archive-area').value='26';ui.renderArchive();assert.deepEqual(get('#archive-places').children,['A','B']);
assert.equal(get('#archive-route').disabled,true);
selection.add('2');ui.updateArchiveRoute();assert.equal(get('#archive-route').disabled,false);
get('#archive-area').value='';get('#archive-sort').value='rating';
ui.savedItems[0].reviewStats={count:10,average:3};ui.savedItems[1].reviewStats={count:5,average:4};
ui.renderArchive();assert.deepEqual(get('#archive-places').children,['A','B','C']);
console.log('Archive UI: province/district sorting, area filter, stale selection cleanup and route enablement passed.');
