const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
const begin=source.indexOf('    function placeCard('),end=source.indexOf('    function showPlace(',begin);
function node(tag,cls,text){return {tag,cls,text,children:[],handlers:{},setAttribute(){},append(...children){this.children.push(...children);},prepend(...children){this.children.unshift(...children);},addEventListener(type,fn){this.handlers[type]=fn;}};}
let opened;const existingResult={resultToken:'original'};
const c=vm.createContext({node,art:()=>node('div'),placeLocation:()=>'',themeNames:{},archiveSelection:new Set(),document:{createTextNode:t=>t},
    result:existingResult,savedResultId:99,showPlace:(...args)=>opened=args,go(){throw Error('must not navigate');},renderResult(){throw Error('must not render result');}});
vm.runInContext(source.slice(begin,end),c);
const place={placeId:1,name:'장소',themes:[],address:'주소'},snapshot={resultToken:'saved'},entry={savedId:7,savedAt:'2026-10-01',visitStatus:'WISH'};
const card=c.placeCard(place,snapshot,entry);card.children.find(n=>n.cls==='place-card-open').handlers.click();
assert.deepEqual(opened,[place,snapshot,entry]);assert.equal(c.result,existingResult);assert.equal(c.savedResultId,99);
console.log('Archive card opens detail modal without navigation or replacing active recommendation.');
