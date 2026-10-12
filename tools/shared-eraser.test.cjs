const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync('src/main/webapp/assets/js/shared-trip.js','utf8');
const helpers=source.slice(source.indexOf(' function segmentDistance('),source.indexOf(' function bindDrawing('));
const calls=[],context={erasing:true,editable:()=>true,session:{user:{userId:1}},data:{state:{strokes:[
 {id:'mine',userId:1,points:[[0,0],[100,0]]},
 {id:'theirs',userId:2,points:[[0,1],[100,1]]}
]}},map:{mouseEventToLatLng:e=>[e.x,e.y],latLngToContainerPoint:p=>({x:p[0],y:p[1]})},change:op=>calls.push(op)};
vm.createContext(context);vm.runInContext(helpers,context);
context.eraseAt({x:50,y:1});assert.equal(calls.length,1);assert.equal(calls[0].strokeId,'mine');
context.eraseAt({x:50,y:30});assert.equal(calls.length,1);
context.editable=()=>false;context.eraseAt({x:50,y:0});assert.equal(calls.length,1);
context.editable=()=>true;context.erasing=false;context.eraseAt({x:50,y:0});assert.equal(calls.length,1);
assert.equal(context.segmentDistance({x:3,y:4},{x:0,y:0},{x:0,y:0}),5);
console.log('Eraser: segment hit detection, own-stroke selection, distant misses and permission guards passed.');
