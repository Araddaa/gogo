const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync('src/main/webapp/assets/js/app.js','utf8');
function node(tag,cls,text){return {tag,cls,text,children:[],handlers:{},append(...children){this.children.push(...children);},replaceChildren(){this.children=[];},addEventListener(type,fn){this.handlers[type]=fn;}};}
const roots={'#archive-highlight':node('section'),'#archive-review-nudge':node('section')};let opened;
const c=vm.createContext({window:{},node,$:id=>roots[id],art:()=>node('span'),placeLocation:()=> '부산',showPlace:(...args)=>opened=args,savedItems:[]});
vm.runInContext(source.slice(source.indexOf('    function selectArchiveHighlight('),source.indexOf('    function updateArchiveRoute(')),c);
const entry=(id,average,count,status='WISH',reviewedByMe=false)=>({savedId:id,visitStatus:status,reviewStats:{average,count,reviewedByMe},snapshot:{candidates:[{placeId:id,name:'장소'+id}]}});
assert.equal(c.selectArchiveHighlight([]).entry,undefined);
assert.equal(c.selectArchiveHighlight([entry(1,null,0)]).rated,false);
assert.equal(c.selectArchiveHighlight([entry(1,5,1),entry(2,4.5,10),entry(3,3,100)]).entry.savedId,2,'small samples are regularized');
assert.equal(c.selectArchiveHighlight([entry(1,5,10,'VISITED'),entry(2,4,10)]).entry.savedId,2,'wish places take priority');
c.savedItems=[entry(1,4,10),entry(2,5,1,'VISITED')];c.renderArchiveHighlights();
roots['#archive-highlight'].children.find(n=>n.cls==='archive-highlight-open').handlers.click();assert.equal(opened[0].placeId,1);
assert(roots['#archive-highlight'].children.some(n=>n.text==='오늘의 추천 여행지'));assert.equal(roots['#archive-review-nudge'].children.length,0);
c.savedItems=[];c.renderArchiveHighlights();assert(roots['#archive-highlight'].children.some(n=>n.text?.includes('여행지를 보관하면')));
console.log('Archive daily card: weighted ranking, wish priority, empty state, detail action and simplified copy passed.');
