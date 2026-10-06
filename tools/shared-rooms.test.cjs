const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class El{
 constructor(tag){this.tag=tag;this.children=[];this.events={};this.hidden=false;}
 append(...children){this.children.push(...children);}setAttribute(key,value){this[key]=value;}addEventListener(type,callback){this.events[type]=callback;}replaceChildren(){this.children=[];}focus(){this.focused=true;}
 querySelectorAll(tag){return this.children.flatMap(child=>[...(child.tag===tag?[child]:[]),...child.querySelectorAll(tag)]);}
}
const tick=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
 const body=new El('body');body.dataset={context:'/gogo'};const head=new El('head');const find=(root,id)=>root.id===id?root:root.children.map(child=>find(child,id)).find(Boolean);
 const document={body,head,hidden:false,createElement:tag=>new El(tag),getElementById:id=>find(body,id),events:{},addEventListener(type,callback){this.events[type]=callback;}};
 const window={events:{},sent:[],addEventListener(type,callback){this.events[type]=callback;},dispatchEvent(event){this.sent.push(event);this.events[event.type]?.(event);}};
 const rooms=[{roomId:'owner-room',title:'내 방 <script>',dayCount:2,role:'OWNER'},{roomId:'joined-room',title:'초대받은 방',dayCount:3,role:'VIEWER'}];
 const calls=[],timers=[];let unauthorized=false,failMutation=false;
 vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/shared-rooms.js','utf8'),{document,window,confirm:()=>true,CustomEvent:class{constructor(type,options){this.type=type;this.detail=options.detail;}},setInterval(fn){timers.push(fn);},fetch:async(path,options={})=>{
  calls.push({path,options});if(unauthorized)return{ok:false,status:401};if(path.endsWith('/session'))return{ok:true,json:async()=>({csrfToken:'csrf'})};
  if(options.method==='POST'){assert.equal(options.headers['X-CSRF-Token'],'csrf');if(failMutation)return{ok:false,json:async()=>({message:'권한이 없어요.'})};const op=JSON.parse(options.body);const index=rooms.findIndex(room=>room.roomId===op.room);assert.equal(op.action,rooms[index].role==='OWNER'?'CLOSE':'LEAVE');if(op.action==='CLOSE')rooms[index].closed=true;else rooms.splice(index,1);return{ok:true,json:async()=>({ok:true})};}
  return{ok:true,status:200,json:async()=>({items:rooms.map(room=>({...room}))})};
 }});
 await tick();const widget=find(body,'shared-rooms-widget'),panel=find(body,'shared-rooms-list-panel'),toggle=widget.children[1],list=panel.children[2];
 assert.equal(widget.hidden,false);assert.match(toggle.textContent,/2/);toggle.events.click();await tick();assert.equal(panel.hidden,false);
 assert.equal(list.children[0].children[0].href,'/gogo/shared-trip?room=owner-room');assert.equal(list.children[0].children[0].children[0].textContent,'내 방 <script>');assert.equal(list.children[0].children[1].textContent,'방 종료');assert.equal(list.children[1].children[1].textContent,'나가기');
 failMutation=true;await list.children[1].children[1].events.click();assert.equal(rooms.length,2);assert.equal(panel.children[1].textContent,'권한이 없어요.');
 failMutation=false;await list.children[1].children[1].events.click();assert.equal(rooms.length,1);assert.equal(window.sent.at(-1).detail.roomId,'joined-room');
 await list.children[0].children[1].events.click();assert.equal(rooms.length,1);assert(rooms[0].closed);assert.equal(window.sent.at(-1).detail.roomId,'owner-room');assert(window.sent.at(-1).detail.ended);assert.equal(list.children[0].children.length,1);assert.match(list.children[0].children[0].children[1].textContent,/結果|결과 보기/);assert.match(toggle.textContent,/종료 1/);
 rooms.length=0;await window.events.focus();panel.children[0].children[1].events.click();assert.equal(widget.hidden,true);
 rooms.push({roomId:'new-room',title:'새 방',dayCount:1,role:'EDITOR'});timers[0]();await tick();assert.equal(widget.hidden,false);
 unauthorized=true;await window.events.focus();assert.equal(widget.hidden,true);
 console.log('Shared rooms: account list, reentry links, owner close, viewer leave, CSRF, errors and logout passed.');
})().catch(error=>{console.error(error);process.exitCode=1;});
