// Two-client, in-memory WebSocket integration test; no production server or DB writes.
const assert=require('node:assert/strict'),{spawn}=require('node:child_process'),{once}=require('node:events'),path=require('node:path');
(async()=>{
 const server=spawn(process.execPath,[path.join(__dirname,'shared-trip-preview.cjs')],{stdio:['ignore','pipe','pipe'],windowsHide:true}),clients=[];
 try{
  await new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(new Error('Fixture startup timed out')),5000);server.stdout.once('data',()=>{clearTimeout(timer);resolve();});server.once('exit',code=>{clearTimeout(timer);reject(new Error('Fixture exited: '+code));});server.once('error',reject);});
  const room='12345678-1234-1234-1234-123456789abc',url='http://localhost:3088/api/shared-trips?room='+room;
  const before=await(await fetch(url)).json();
  const a=new WebSocket('ws://localhost:3088/ws/shared-trip/'+room),b=new WebSocket('ws://localhost:3088/ws/shared-trip/'+room);clients.push(a,b);await Promise.all([once(a,'open'),once(b,'open')]);
  const next=type=>new Promise((resolve,reject)=>{const timer=setTimeout(()=>{b.removeEventListener('message',listener);reject(new Error('No '+type+' received'));},3000);const listener=event=>{const value=JSON.parse(event.data);if(value.type===type){clearTimeout(timer);b.removeEventListener('message',listener);resolve(value);}};b.addEventListener('message',listener);});
  const layout={x:.7,y:.6,width:460,height:350,open:true,topAnchored:true,gripAnchored:true};
  const preview=next('panel-preview');a.send(JSON.stringify({type:'panel-preview',panel:'SEARCH',revision:before.revision,layout}));
  assert.deepEqual((await preview).layout,layout);
  const during=await(await fetch(url)).json();assert.equal(during.revision,before.revision);assert.equal(during.state.panels,undefined);
  const changed=next('changed');await fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({action:'PANEL_LAYOUT',revision:before.revision,panel:'SEARCH',...layout})});await changed;
  const after=await(await fetch(url)).json();assert.equal(after.revision,before.revision+1);assert.deepEqual(after.state.panels.SEARCH,layout);
  console.log('Two clients: live panel frame received before save; final layout persisted and broadcast.');
 }finally{for(const client of clients)client.close();server.kill();}
})().catch(error=>{console.error(error);process.exitCode=1;});
