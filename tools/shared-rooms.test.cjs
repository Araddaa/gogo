const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
class El{
 constructor(tag){this.tag=tag;this.children=[];this.events={};this.hidden=false;}
 append(...children){this.children.push(...children);}setAttribute(key,value){this[key]=value;}addEventListener(type,callback){this.events[type]=callback;}replaceChildren(){this.children=[];}focus(){this.focused=true;}
 querySelectorAll(tag){return this.children.flatMap(child=>[...(child.tag===tag?[child]:[]),...child.querySelectorAll(tag)]);}
}
const tick=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
 const body=new El('body');body.dataset={context:'/gogo'};const head=new El('head');const find=(root,id)=>root.id===id?root:root.children.map(child=>find(child,id)).find(Boolean);
 for(const id of ['shared-hub-active','shared-hub-finished','shared-hub-active-count','shared-hub-finished-count','shared-hub-pages','shared-hub-notice']){const el=new El('div');el.id=id;body.append(el);}
 const document={body,head,hidden:false,createElement:tag=>new El(tag),getElementById:id=>find(body,id),events:{},addEventListener(type,callback){this.events[type]=callback;}};
 const window={events:{},sent:[],addEventListener(type,callback){this.events[type]=callback;},dispatchEvent(event){this.sent.push(event);this.events[event.type]?.(event);}};
 const rooms=[{roomId:'owner-room',title:'내 방 <script>',dayCount:2,role:'OWNER'},{roomId:'joined-room',title:'초대받은 방',dayCount:3,role:'VIEWER'}];
 const calls=[],timers=[];let unauthorized=false,failMutation=false,confirmed=true;
 vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/shared-rooms.js','utf8'),{document,window,confirm:()=>confirmed,CustomEvent:class{constructor(type,options){this.type=type;this.detail=options.detail;}},setInterval(fn){timers.push(fn);},fetch:async(path,options={})=>{
  calls.push({path,options});if(unauthorized)return{ok:false,status:401};if(path.endsWith('/session'))return{ok:true,json:async()=>({csrfToken:'csrf',user:{userId:1}})};
  if(options.method==='POST'){assert.equal(options.headers['X-CSRF-Token'],'csrf');if(failMutation)return{ok:false,json:async()=>({message:'권한이 없어요.'})};const op=JSON.parse(options.body);const index=rooms.findIndex(room=>room.roomId===op.room);assert.equal(op.action,rooms[index].closed?'REMOVE_ARCHIVE':rooms[index].role==='OWNER'?'CLOSE':'LEAVE');if(op.action==='CLOSE')rooms[index].closed=true;else rooms.splice(index,1);return{ok:true,json:async()=>({ok:true})};}
  return{ok:true,status:200,json:async()=>({items:rooms.map(room=>({...room}))})};
 }});
 await tick();const widget=find(body,'shared-rooms-widget'),panel=find(body,'shared-rooms-list-panel'),toggle=widget.children[1],list=panel.children[2];
 assert.equal(widget.hidden,false);assert.match(toggle.textContent,/2/);toggle.events.click();await tick();assert.equal(panel.hidden,false);
 assert.equal(list.children[0].children[0].href,'/gogo/shared-trip?room=owner-room');assert.equal(list.children[0].children[0].children[0].textContent,'내 방 <script>');assert.equal(list.children[0].children[1].textContent,'방 종료');assert.equal(list.children[1].children[1].textContent,'나가기');
 failMutation=true;await list.children[1].children[1].events.click();assert.equal(rooms.length,2);assert.equal(panel.children[1].textContent,'권한이 없어요.');
 failMutation=false;await list.children[1].children[1].events.click();assert.equal(rooms.length,1);assert.equal(window.sent.at(-1).detail.roomId,'joined-room');
 await list.children[0].children[1].events.click();assert.equal(rooms.length,1);assert(rooms[0].closed);assert.equal(window.sent.at(-1).detail.roomId,'owner-room');assert(window.sent.at(-1).detail.ended);assert.match(list.children[0].textContent,/없어요/);assert.equal(list.children[1].href,'/gogo/shared-trip');
 const finished=find(body,'shared-hub-finished');assert.equal(finished.children.length,1);assert.equal(finished.children[0].children[0].href,'/gogo/shared-trip?room=owner-room');assert.equal(finished.children[0].children[0].children[0].textContent,'✓ 완성된 여행');assert.match(finished.children[0].children[0].children[3].textContent,/최종 일정/);assert(!toggle.textContent.includes('종료'));
 for(let i=0;i<9;i++)rooms.push({roomId:'closed-'+i,title:'완성 '+i,dayCount:2,role:'EDITOR',closed:true});await window.events.focus();assert.equal(finished.children.length,9);const pages=find(body,'shared-hub-pages');assert.equal(pages.children[1].textContent,'1 / 2');pages.children[2].events.click();assert.equal(finished.children.length,1);assert.equal(pages.children[1].textContent,'2 / 2');
 assert.equal(finished.children[0].children[1].textContent,'다녀왔어요 ✓');
 confirmed=false;const before=calls.length;await finished.children[0].children[1].events.click();assert.equal(calls.length,before);assert.equal(rooms.length,10);
 confirmed=true;failMutation=true;await finished.children[0].children[1].events.click();assert.equal(rooms.length,10);assert.equal(find(body,'shared-hub-notice').textContent,'권한이 없어요.');assert.equal(finished.children[0].children[1].disabled,false);
 failMutation=false;await finished.children[0].children[1].events.click();assert.equal(rooms.length,9);assert.equal(pages.children.length,0);assert.equal(finished.children.length,9);assert.match(find(body,'shared-hub-notice').textContent,/정리했어요/);
 const ownerCard=finished.children.find(card=>card.children[0].href.endsWith('owner-room'));await ownerCard.children[1].events.click();assert.equal(rooms.length,8);assert(!rooms.some(room=>room.roomId==='owner-room'));
 rooms.length=0;await window.events.focus();panel.children[0].children[1].events.click();assert.equal(widget.hidden,true);
 rooms.push({roomId:'new-room',title:'새 방',dayCount:1,role:'EDITOR'});timers[0]();await tick();assert.equal(widget.hidden,false);
 unauthorized=true;await window.events.focus();assert.equal(widget.hidden,true);
 console.log('Shared rooms: account list, reentry links, owner close, viewer leave, CSRF, errors and logout passed.');
})().then(async()=>{
 // tarot.jsp, route.jsp and error.jsp have no <body data-context>: the context path comes from the script URL.
 const body=new El('body');body.dataset={};const head=new El('head');const calls=[];
 const document={body,head,hidden:false,currentScript:{src:'/gogo/assets/js/shared-rooms.js?v=6'},createElement:tag=>new El(tag),getElementById:()=>null,addEventListener(){}};
 vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/shared-rooms.js','utf8'),{document,URL,location:{href:'http://localhost:8090/gogo/tarot'},window:{addEventListener(){}},setInterval(){},
  fetch:async path=>{calls.push(path);if(path.endsWith('/session'))return{ok:true,json:async()=>({user:{userId:1}})};return{ok:true,status:200,json:async()=>({items:[{roomId:'r1',title:'방',dayCount:1,role:'OWNER'}]})};}});
 await tick();
 assert.equal(head.children[0].href,'/gogo/assets/css/shared-rooms.css?v=4');
 assert.deepEqual(calls,['/gogo/api/session','/gogo/api/shared-trips']);
 const link=body.children[0].children.find(child=>child.id==='shared-rooms-list-panel').children[2].children[0].children[0];
 assert.equal(link.href,'/gogo/shared-trip?room=r1');
 console.log('Shared rooms: pages without <body data-context> use the script context path.');
}).then(async()=>{
 // A signed-out visitor: one /api/session check, no /api/shared-trips polling (each poll used to log a 401).
 const body=new El('body');body.dataset={context:'/gogo'};const head=new El('head');const calls=[],timers=[],windowEvents={};let user=null;
 const document={body,head,hidden:false,createElement:tag=>new El(tag),getElementById:()=>null,addEventListener(){}};
 vm.runInNewContext(fs.readFileSync('src/main/webapp/assets/js/shared-rooms.js','utf8'),{document,window:{addEventListener(type,callback){windowEvents[type]=callback;}},setInterval(fn){timers.push(fn);},
  fetch:async path=>{calls.push(path);if(path.endsWith('/session'))return{ok:true,json:async()=>(user?{user}:{csrfToken:'csrf'})};return{ok:true,status:200,json:async()=>({items:[]})};}});
 await tick();timers[0]();await tick();await windowEvents.focus();await tick();
 assert.deepEqual(calls,['/gogo/api/session']);
 user={userId:7};windowEvents['gogo-session-changed']();await tick();await tick();
 assert.deepEqual(calls,['/gogo/api/session','/gogo/api/session','/gogo/api/shared-trips']);
 console.log('Shared rooms: signed-out visitors are not polled; signing in starts the room list.');
}).catch(error=>{console.error(error);process.exitCode=1;});
