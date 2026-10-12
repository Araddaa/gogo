const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
const begin=source.indexOf('    function placeCard('),end=source.indexOf('    function showPlace(',begin);
function node(tag,cls,text){return {tag,cls,text,children:[],handlers:{},setAttribute(){},append(...children){this.children.push(...children);},prepend(...children){this.children.unshift(...children);},addEventListener(type,fn){this.handlers[type]=fn;}};}
let opened;const existingResult={resultToken:'original'};
const c=vm.createContext({node,art:()=>node('div'),placeLocation:()=>'',themeNames:{},archiveSelection:new Set(),document:{createTextNode:t=>t},
    result:existingResult,savedResultId:99,showPlace:(...args)=>opened=args,go(){throw Error('must not navigate');},renderResult(){throw Error('must not render result');}});
vm.runInContext(source.slice(begin,end),c);
const place={placeId:1,name:'장소',themes:[],address:'주소'},snapshot={resultToken:'saved'},entry={savedId:7,savedAt:'2026-10-01',visitStatus:'WISH',reviewStats:{average:4.5,count:3}};
const card=c.placeCard(place,snapshot,entry);card.children.find(n=>n.cls==='place-card-open').handlers.click();
assert.deepEqual(opened,[place,snapshot,entry]);assert.equal(c.result,existingResult);assert.equal(c.savedResultId,99);
const info=card.children.find(n=>n.cls==='place-card-open').children.find(n=>n.cls==='place-info');assert(info.children.some(n=>n.cls==='archive-rating'&&n.text==='★ 4.5 · 후기 3개'));
card.children.find(n=>n.cls==='archive-card-actions').children.find(n=>n.cls==='archive-review-button').handlers.click();assert.deepEqual(opened,[place,snapshot,entry,true]);
const compareStart=source.indexOf('    function archiveRatingCompare('),compareEnd=source.indexOf('    const ratingOption=',compareStart);vm.runInContext(source.slice(compareStart,compareEnd),c);
const entries=[{savedId:9},{savedId:1,reviewStats:{average:5,count:1}},{savedId:2,reviewStats:{average:4,count:10}},{savedId:3,reviewStats:{average:5,count:4}}];entries.sort(c.archiveRatingCompare);assert.deepEqual(entries.map(e=>e.savedId),[3,1,2,9]);
console.log('Archive card opens detail modal without navigation or replacing active recommendation.');
