const {test} = require('node:test');
const assert = require('node:assert/strict');
const engine = require('../src/main/webapp/assets/js/pinball.js');
const fs = require('node:fs'), vm = require('node:vm');
function rng(seed) {return () => ((seed = (Math.imul(seed,1664525)+1013904223)>>>0) / 4294967296);}

test('canvas uses one scale for both axes across mobile, desktop and high DPI', () => {
    for(const [w,h,dpr] of [[345,520,2],[610,480,1.25],[400,800,1],[800,480,2]]){
        const v=engine.viewport(w,h,dpr);
        assert.ok(Math.abs(v.pixelWidth/v.pixelHeight-w/h)<.002);
        assert.equal(v.scale, v.pixelHeight/v.height);
    }
    assert.throws(()=>engine.create([]));assert.throws(()=>engine.create(Array(65).fill('구슬')));
});

test('camera settles consistently at 30, 60 and 144 FPS without overshoot', () => {
    const results=[];
    for(const fps of [30,60,144]) {
        let camera={position:1000,velocity:0};
        for(let i=0;i<fps;i++) {
            camera=engine.followCamera(camera,1120,1/fps,720);
            assert.ok(camera.position>=1000 && camera.position<=1120);
        }
        results.push(camera.position);
        assert.ok(Math.abs(camera.position-1120)<.1);
    }
    assert.ok(Math.max(...results)-Math.min(...results)<1e-8);
});

test('camera keeps pin bounces still and no longer jumps in half-screen steps', () => {
    for(const reduced of [false,true]) {
        for(const focus of [686,700,714])assert.equal(engine.cameraTarget(focus,480,500,reduced),500);
        let goal=500,previous=500;
        for(let focus=700;focus<1400;focus++) {
            goal=engine.cameraTarget(focus,480,goal,reduced);
            assert.ok(goal-previous>=0 && goal-previous<=1.000001);
            previous=goal;
        }
    }
    assert.equal(engine.cameraTarget(200,8000,0),0);
});

test('a new leader and the finish line are reached by bounded continuous camera movement', () => {
    for(const reduced of [false,true])for(const speed of [1,2,4]) {
        let camera={position:4800,velocity:0};
        for(const target of [2600,engine.finish+210-480]) {
            const first=engine.followCamera(camera,target,1/60,480,speed,reduced);
            assert.ok(Math.abs(first.position-camera.position)<30*speed,'no first-frame teleport');
            for(let i=0;i<600;i++) {
                const next=engine.followCamera(camera,target,1/60,480,speed,reduced);
                assert.ok(Math.abs(next.position-camera.position)<=40*speed);
                assert.ok(next.position>=0 && next.position<=engine.finish+210-480);
                camera=next;
            }
            assert.ok(Math.abs(camera.position-target)<.01,'camera reaches the new focus');
        }
    }
});

test('fast marbles stay within short and tall viewports at every speed and motion setting', () => {
    for(const reduced of [false,true])for(const height of [320,480,720])for(const speed of [1,2,4])for(const fps of [30,60,144]) {
        let camera={position:0,velocity:0},goal=0;
        for(let i=1;i<=fps*2.5;i++) {
            const focus=100+540*speed*i/fps;
            goal=engine.cameraTarget(focus,height,goal,reduced);
            camera=engine.followCamera(camera,goal,1/fps,height,speed,reduced);
            assert.ok(focus-camera.position<height-engine.radius-6,'leading marble remains visible');
            assert.ok(focus-camera.position>=0);
        }
    }
});

test('seeded procedural layouts reproduce independently of entrants and reject invalid seeds', () => {
    for(const seed of [0,1,52,0xffffffff]) {
        assert.deepEqual(engine.generateCourse(seed),engine.generateCourse(seed));
        const a=engine.create(['가'],'random',rng(10),seed),b=engine.create(['나','다','라'],'random',rng(77),seed);
        assert.deepEqual(a.course,b.course);assert.equal(a.course.seed,seed);
    }
    for(const seed of [-1,1.5,NaN,4294967296,'1'])assert.throws(()=>engine.generateCourse(seed));
    assert.throws(()=>engine.create(['구슬'],'unknown'));
    assert.notEqual(engine.create(['가']).course.seed,null);
});

test('200 procedural maps have diverse modules and open pin and wall passages', () => {
    const layouts=new Set(),routes=new Set(),counts=new Set(),turnPatterns=new Set();let nearbyRooms=0,firstWithoutPins=0;
    for(let seed=0;seed<200;seed++) {
        const course=engine.generateCourse(seed);layouts.add(JSON.stringify(course.pins));
        // Coarse geometry signatures check visible differences, not only tiny jitter.
        routes.add(course.path.filter((_,i)=>i%20===0).map(p=>[Math.round((p.left+p.right)/80),Math.round((p.right-p.left)/40)]).join(';'));
        assert.ok(course.sections.length>=6 && course.sections.length<=8);counts.add(course.sections.length);
        assert.equal(new Set(course.sections.map(s=>s.type)).size,5);
        const rooms=course.sections.map(s=>engine.trackAt(course,s.y));
        const centers=rooms.map(b=>(b.left+b.right)/2);
        turnPatterns.add(centers.slice(1).map((x,i)=>Math.sign(x-centers[i])).join(','));
        if(centers.slice(1).some((x,i)=>Math.abs(x-centers[i])<80))nearbyRooms++;
        if(course.sections[0].type!=='pins')firstWithoutPins++;
        assert.ok(Math.max(...rooms.map(b=>b.left))>Math.min(...rooms.map(b=>b.right)),'no straight lane through all rooms');
        assert.ok(course.path.some(p=>p.right-p.left<240),'connecting chutes narrower than obstacle rooms');
        for(let i=0;i<course.path.length;i++) {
            const p=course.path[i];assert.ok(p.left>=28 && p.right<=612 && p.right-p.left>=176);
            if(i) {
                const previous=course.path[i-1];assert.ok(p.y>previous.y);
                for(const side of ['left','right'])assert.ok(Math.abs(p[side]-previous[side])/(p.y-previous.y)<2,'downhill traversable wall slope');
            }
        }
        for(const pin of course.pins) {
            const band=engine.trackAt(course,pin.y);
            assert.ok(pin.x-pin.r-band.left>=engine.radius*2+6);
            assert.ok(band.right-pin.x-pin.r>=engine.radius*2+6);
            assert.ok(pin.y-pin.r>290+engine.radius,'clear initial spawn');
            assert.ok(pin.y+pin.r<engine.finish-150);
        }
        for(let i=0;i<course.pins.length;i++)for(let j=i+1;j<course.pins.length;j++) {
            const a=course.pins[i],b=course.pins[j];
            assert.ok(Math.hypot(a.x-b.x,a.y-b.y)-a.r-b.r>=engine.radius*2+6);
        }
        for(const ramp of course.rails) {
            assert.ok(ramp.by>ramp.ay,'no upward-facing dead end');
            const band=engine.trackAt(course,ramp.by);
            assert.ok(ramp.bx-band.left-ramp.r>engine.radius*2 && band.right-ramp.bx-ramp.r>engine.radius*2,'open exit');
        }
        for(const rotor of course.rotors) {
            for(let angle=0;angle<Math.PI*2;angle+=.1) {
                const x=rotor.x+Math.cos(angle)*rotor.length,y=rotor.y+Math.sin(angle)*rotor.length,band=engine.trackAt(course,y);
                assert.ok(x-9-band.left>engine.radius*2 && band.right-x-9>engine.radius*2,'entire rotor sweep clears curved walls');
            }
            assert.ok(Math.abs(rotor.speed)>=.6);
        }
    }
    assert.equal(layouts.size,200);
    assert.ok(routes.size>180,'visibly different silhouettes across seeds');
    assert.deepEqual([...counts].sort(),[6,7,8]);assert.ok(turnPatterns.size>40,'varied turn sequences instead of alternating sides');
    assert.ok(nearbyRooms>100,'gentle bends and consecutive rooms on the same side');assert.ok(firstWithoutPins>100,'no fixed opening obstacle');
});

for (const map of ['random','orbit','cascade']) test(map + ': 60 seeded races finish with unique ordered arrivals and finite bounded physics', () => {
    for (let seed = 1; seed <= 60; seed++) {
        const n = [1,17,40,64][seed % 4], race = engine.create(Array(n).fill('구슬'), map, rng(seed),seed);
        while (!race.done) {
            engine.step(race);
            for (const b of race.balls) {
                assert.ok(Number.isFinite(b.x) && Number.isFinite(b.y));assert.ok(b.x>=39 && b.x<=601);
                const band=engine.trackAt(race.course,b.y);
                assert.ok(b.x>=band.left+engine.radius-1e-8 && b.x<=band.right-engine.radius+1e-8,'marble stays inside actual curved track');
            }
        }
        assert.equal(race.timedOut, false, 'seed ' + seed); assert.equal(race.arrivals.length, n); assert.ok(race.contacts > 0);
        assert.equal(new Set(race.arrivals.map(b => b.id)).size, n);
        assert.deepEqual(race.arrivals.map(b=>b.time), race.arrivals.map(b=>b.time).sort((a,b)=>a-b));
        assert.equal(engine.winner(race,'first'), race.arrivals[0]); assert.equal(engine.winner(race,'last'), race.arrivals.at(-1));
        const snapshot = JSON.stringify(race); engine.step(race); assert.equal(JSON.stringify(race), snapshot);
    }
});

test('marbles traverse every room and move laterally in irregular courses',()=>{
    for(let seed=0;seed<20;seed++) {
        const race=engine.create(['구슬'],'random',rng(seed+100),seed),visited=new Map();
        while(!race.done) {
            engine.step(race);const ball=race.balls[0];
            race.course.sections.forEach((section,index)=>{
                if(ball.y>=section.y+180 && ball.y<section.y+210)visited.set(index,ball.x);
            });
        }
        assert.equal(race.timedOut,false);assert.equal(visited.size,race.course.sections.length);
        assert.ok(Math.max(...visited.values())-Math.min(...visited.values())>60,'real lateral traversal, not only decorative bends');
    }
});

test('sloped boundary reflects velocity along its normal after pair separation',()=>{
    const race=engine.create(['가','나'],'random',rng(2),9);
    race.course.pins=[];race.course.rails=[];race.course.rotors=[];
    const point=race.course.path.find(p=>engine.trackAt(race.course,p.y).leftSlope>.5),band=engine.trackAt(race.course,point.y);
    race.balls.forEach((b,i)=>{b.x=band.left+12+i;b.y=point.y;b.vx=-80;b.vy=300;});
    engine.step(race);
    for(const ball of race.balls) {
        const wall=engine.trackAt(race.course,ball.y);
        assert.ok(ball.x>=wall.left+engine.radius);assert.ok(ball.vx>0,'wall redirects the marble into the bend');
        assert.ok(ball.vy>0,'downhill motion is retained');
    }
});

test('last winner waits for everyone; unfinished races never invent a last winner', () => {
    const race = engine.create(['가','나'], 'orbit', rng(3));
    race.arrivals.push(race.balls[0]); assert.equal(engine.winner(race,'last'), null);
    race.time = 180; engine.step(race); assert.equal(race.timedOut, true); assert.equal(engine.winner(race,'last'), null);
});

test('crossing time within one step determines order, not the array order', () => {
    const race = engine.create(['늦음','빠름'], 'orbit', rng(1));
    race.balls.forEach((b,i)=>{b.x=100+i*100;b.y=engine.finish-(i?1:2);b.vx=0;b.vy=500;});
    engine.step(race); assert.equal(race.arrivals[0],race.balls[1]);
});

test('fixed simulation gives identical results regardless of rendering batches', () => {
    const a = engine.create(['가','나','다','라'],'orbit',rng(12)), b = engine.create(['가','나','다','라'],'orbit',rng(12));
    while (!a.done) engine.step(a);
    while (!b.done) for(let i=0;i<8;i++) engine.step(b);
    assert.deepEqual(a.arrivals,b.arrivals);
});

const tick=()=>new Promise(resolve=>setImmediate(resolve));
const ticket=()=>({marbleToken:'test-ticket',entrants:[{name:'서울',code:'11'},{name:'부산',code:'26'},{name:'제주',code:'50'}],expiresAt:Date.now()+600000});
function setup(load=async()=>ticket(),recommend=async()=>({candidates:[{}]}),map='random') {
    const elements = new Map(), callbacks = new Map(), documentEvents = {}, windowEvents = {}, cameras=[]; let nextId = 0, draws = 0;
    const context = new Proxy({}, {get:(_,key)=>key==='translate'?((x,y)=>cameras.push(-y)):(()=>{})});
    class Element {
        constructor(){this.listeners={};this.children=[];this.value='';this.attrs={};this.hidden=false;}
        addEventListener(name,fn){this.listeners[name]=fn;}
        setAttribute(k,v){this.attrs[k]=v;} removeAttribute(k){delete this.attrs[k];}
        replaceChildren(...children){this.children=children;} append(...children){this.children.push(...children);}
        getContext(){return context;} focus(){} scrollIntoView(){}
        getBoundingClientRect(){return {width:640,height:480};}
    }
    const get = s => {if(!elements.has(s))elements.set(s,new Element());return elements.get(s);};
    get('#pb-map').value=map; get('#pb-rule').value='first';
    const document={querySelector:get,createElement:()=>new Element(),addEventListener:(k,fn)=>documentEvents[k]=fn};
    const window={addEventListener:(k,fn)=>windowEvents[k]=fn};
    const source=fs.readFileSync('src/main/webapp/assets/js/pinball.js','utf8');
    vm.runInNewContext(source,{window,document,ResizeObserver:class{constructor(fn){this.fn=fn;}observe(){this.fn();}},matchMedia:()=>({matches:false}),crypto:{getRandomValues:a=>{a[0]=rng(++draws)()*4294967296;}},Uint32Array,
        requestAnimationFrame:fn=>{callbacks.set(++nextId,fn);return nextId;},cancelAnimationFrame:id=>callbacks.delete(id)});
    let key='initial',requests=0,result=null,navigated=null;
    const controller=window.createGogoPinball({isReady:()=>true,marbleKey:()=>key,marbleConditionSummary:()=>['전국','자연'],marbleRace:()=>{requests++;return load();},recommend,onResult:r=>result=r,go:s=>navigated=s});controller.enter(true);
    const click=s=>get(s).listeners.click();
    function advance(now){const pending=[...callbacks.values()];callbacks.clear();pending.forEach(fn=>fn(now));}
    return {get,click,advance,controller,callbacks,cameras,document,documentEvents,draws:()=>draws,change:()=>{key+='changed';controller.refresh();},requests:()=>requests,result:()=>result,navigated:()=>navigated};
}

test('automatic candidates, stable preview, double click protection, pause and navigation', async () => {
    const env=setup();await tick();const before=env.draws(); env.click('#pb-launch');env.click('#pb-launch');
    assert.equal(env.draws(),before);assert.equal(env.callbacks.size,1);assert.equal(env.get('#pb-map').disabled,true);assert.equal(env.get('#pb-entrants').children.length,3);
    env.advance(100);const time=env.get('#pb-timer').textContent;
    env.click('#pb-pause');assert.equal(env.callbacks.size,0);env.advance(5000);assert.equal(env.get('#pb-timer').textContent,time);
    env.click('#pb-pause');assert.equal(env.callbacks.size,1);
    env.controller.enter(false);assert.equal(env.callbacks.size,0);env.controller.enter(true);assert.equal(env.get('#pb-pause').textContent,'계속하기 ▶');
    env.click('#pb-reset');assert.equal(env.get('#pb-launch').disabled,false);assert.equal(env.get('#pb-result').hidden,true);
});

test('preview keeps its map when starting, resetting and shuffling; explicit reroll keeps eligible regions',async()=>{
    const env=setup();await tick();const first=env.get('#pb-map-description').textContent;
    assert.match(first,/랜덤 맵 #[0-9A-F]{8}/);assert.equal(env.get('#pb-new-map').disabled,false);
    env.click('#pb-shuffle');assert.equal(env.get('#pb-map-description').textContent,first);
    env.click('#pb-launch');assert.equal(env.get('#pb-new-map').disabled,true);
    env.click('#pb-new-map');assert.equal(env.get('#pb-map-description').textContent,first);
    env.click('#pb-reset');assert.equal(env.get('#pb-map-description').textContent,first);
    const requests=env.requests();env.click('#pb-new-map');
    assert.notEqual(env.get('#pb-map-description').textContent,first);
    assert.equal(env.requests(),requests);assert.equal(env.get('#pb-entrants').children.length,3);
    env.get('#pb-map').value='orbit';env.get('#pb-map').listeners.change();
    assert.equal(env.get('#pb-new-map').disabled,true);assert.match(env.get('#pb-map-description').textContent,/고정 코스/);
});

test('a completed random race can replay its map or regenerate with a fresh ticket',async()=>{
    const env=setup();await tick();const first=env.get('#pb-map-description').textContent;
    env.get('#pb-speed').value='4';env.get('#pb-speed').listeners.change();env.click('#pb-launch');
    for(let i=1;i<4000&&env.callbacks.size;i++)env.advance(i*16.667);
    assert.equal(env.get('#pb-phase').textContent,'FINISH LINE');assert.equal(env.get('#pb-new-map').disabled,false);
    const requests=env.requests();env.click('#pb-reset');await tick();
    assert.equal(env.get('#pb-map-description').textContent,first);assert.equal(env.requests(),requests+1);
    env.click('#pb-launch');for(let i=1;i<4000&&env.callbacks.size;i++)env.advance(i*16.667);
    env.click('#pb-new-map');await tick();
    assert.notEqual(env.get('#pb-map-description').textContent,first);
    assert.equal(env.get('#pb-phase').textContent,'READY TO ROLL');assert.equal(env.get('#pb-launch').disabled,false);
});

test('empty candidates disable launch and allow manual retry', async () => {
    let attempt=0;const env=setup(async()=>{if(!attempt++)throw Error('후보 없음');return ticket();});await tick();
    assert.equal(env.callbacks.size,0);assert.equal(env.get('#pb-error').textContent,'후보 없음');assert.equal(env.get('#pb-launch').disabled,true);
    env.click('#pb-reload');await tick();assert.equal(env.get('#pb-launch').disabled,false);
});

test('hidden tab pauses instead of advancing an unseen race', async () => {
    const env=setup();await tick();env.click('#pb-launch');env.document.hidden=true;env.documentEvents.visibilitychange();
    assert.equal(env.callbacks.size,0);assert.equal(env.get('#pb-pause').textContent,'계속하기 ▶');
});

test('paused redraws do not move the camera; completion settles without a snap or an endless loop',async()=>{
    const env=setup();await tick();env.get('#pb-speed').value='4';env.get('#pb-speed').listeners.change();env.click('#pb-launch');
    for(let i=1;i<=60;i++)env.advance(i*16.667);
    const paused=env.cameras.at(-1);assert.ok(paused>0);env.click('#pb-pause');
    env.get('#pb-calm').checked=true;env.get('#pb-calm').listeners.change();
    env.get('#pb-calm').checked=false;env.get('#pb-calm').listeners.change();
    assert.equal(env.cameras.at(-1),paused);env.click('#pb-pause');
    let finishedAt=-1,doneAt=-1;
    for(let i=61;i<4000&&env.callbacks.size;i++) {
        const before=env.cameras.at(-1);env.advance(i*16.667);
        assert.ok(Math.abs(env.cameras.at(-1)-before)<41,'no discontinuity when a racer finishes');
        if(finishedAt<0&&env.get('#pb-phase').textContent==='FINISH LINE')finishedAt=i;
        doneAt=i;
    }
    assert.ok(finishedAt>0);assert.ok(doneAt>finishedAt,'camera eases into the finish view');
    assert.equal(env.callbacks.size,0);assert.ok(Math.abs(env.cameras.at(-1)-(engine.finish+210-480))<.25);
    const time=env.get('#pb-timer').textContent;env.advance(100000);assert.equal(env.get('#pb-timer').textContent,time);
});

test('changed conditions and navigation discard stale candidate responses',async()=>{
    let first;let calls=0;const env=setup(()=>++calls===1?new Promise(r=>first=r):Promise.resolve(ticket()));
    env.change();await tick();assert.equal(env.requests(),2);first({...ticket(),entrants:[{name:'오래된 후보',code:'old'}]});await tick();
    assert.equal(env.get('#pb-entrants').children.length,3);
    let late;const left=setup(()=>new Promise(r=>late=r));left.controller.enter(false);late(ticket());await tick();assert.equal(left.get('#pb-entrants').children.length,0);
});

test('recommendation retries keep the actual winning code and ticket',async()=>{
    const requests=[];const env=setup(undefined,async(type,body)=>{requests.push({...body});if(requests.length===1)throw Error('offline');return {candidates:[{}]};});await tick();
    env.get('#pb-speed').value='4';env.get('#pb-speed').listeners.change();env.click('#pb-launch');
    for(let i=1;i<4000&&env.callbacks.size;i++)env.advance(i*16.667);
    assert.equal(env.get('#pb-recommend').hidden,false);
    await env.click('#pb-recommend');assert.equal(env.get('#pb-error').textContent,'offline');
    await env.click('#pb-recommend');assert.deepEqual(requests[0],requests[1]);assert.equal(requests[0].marbleToken,'test-ticket');assert.ok(['11','26','50'].includes(requests[0].winnerCode));assert.equal(env.navigated(),'result');
    assert.match(env.get('#pb-status').textContent,/준비됐어요/);
});
