const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'), vm=require('node:vm');
const source=fs.readFileSync('src/main/webapp/assets/js/mascot-chat.js','utf8');
class Element {
  constructor(){this.children=[];this.listeners={};this.value='';this.dataset={};this.classList={add(){},remove(){}};}
  requestSubmit(){return this.listeners.submit({preventDefault(){}});}
  setAttribute(){}
  addEventListener(name,fn){this.listeners[name]=fn;}
  append(...items){for(const item of items){this.children.push(item);item.parent=this;}}
  remove(){if(this.parent)this.parent.children=this.parent.children.filter(child=>child!==this);}
  get firstElementChild(){return this.children[0];}
  focus(){}
}
function setup(respond,pathname='/gogo/'){
  const elements=[],requests=[],events={};
  const document={body:new Element(),currentScript:{dataset:{context:'/gogo'}},getElementById:()=>null,querySelector:()=>null,
    createElement(){const element=new Element();elements.push(element);return element;},addEventListener(name,fn){events[name]=fn;},dispatchEvent(){}};
  vm.runInNewContext(source,{document,location:{pathname,hash:''},URL,AbortController,CustomEvent:class{},addEventListener(){},setTimeout:()=>1,clearTimeout(){},
    fetch:async(url,options)=>url.endsWith('/api/session')?{ok:true,json:async()=>({csrfToken:'test'})}:(requests.push(JSON.parse(options.body)),respond(options))});
  const find=name=>elements.find(e=>e.className===name);
  return {elements,events,input:find('gm-chat-input'),send:find('gm-chat-send'),feed:find('gm-chat-feed'),status:find('gm-chat-status'),requests,
    submit:()=>find('gm-chat-form').listeners.submit({preventDefault(){}}),close:()=>find('gm-chat-close').listeners.click()};
}
const answer=(extra={})=>({ok:true,json:async()=>({reply:'네 마음을 듣고 있어.',generationMode:'MODEL',recommendations:[],...extra})});
test('failed request preserves the draft and retry adds no duplicate unanswered turn',async()=>{
  let fail=true;const env=setup(async()=>{if(fail)throw new Error('offline');return answer();});
  env.input.value='오늘 좀 힘들었어';await env.submit();
  assert.equal(env.input.value,'오늘 좀 힘들었어');assert.equal(env.feed.children.length,1);assert.equal(env.send.disabled,false);
  fail=false;await env.submit();assert.equal(env.input.value,'');assert.equal(env.feed.children.length,3);
  assert.deepEqual(env.requests[1].history,[]);
});
test('closing an in-flight request preserves the question for reopening',async()=>{
  let started;const entered=new Promise(resolve=>started=resolve);
  const env=setup(options=>new Promise((resolve,reject)=>{options.signal.addEventListener('abort',()=>reject(Object.assign(new Error(),{name:'AbortError'})));started();}));
  env.input.value='내 이야기를 들어줘';const pending=env.submit();await entered;env.close();await pending;
  assert.equal(env.input.value,'내 이야기를 들어줘');assert.equal(env.feed.children.length,1);assert.equal(env.send.disabled,false);
});
test('busy or unavailable model responses keep the draft without polluting history',async()=>{
  for(const reason of ['BUSY','QUEUE_FULL','MODEL_UNAVAILABLE']){
    const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:reason}));
    env.input.value='질문';await env.submit();assert.equal(env.input.value,'질문');assert.equal(env.feed.children.length,1);
  }
});
test('a rejected model reply is an answered turn, so what the user said in it stays in the history',async()=>{
  let reason='MODEL_REPLY_REJECTED';
  const env=setup(async()=>answer({generationMode:'RULES',modelVersion:'none',fallbackReason:reason,reply:'질문에 맞는 답을 제대로 만들지 못했어.'}));
  env.input.value='좋아하는 음료를 커피로 바꿔줘';await env.submit();
  assert.equal(env.input.value,'');assert.equal(env.feed.children.length,3);
  reason=undefined;env.input.value='지금 좋아하는 음료는?';await env.submit();
  assert.equal(env.requests[1].history[0].content,'좋아하는 음료를 커피로 바꿔줘');assert.equal(env.requests[1].history.length,2);
});
test('rule notices stay in the history, privacy turns do not',async()=>{
  let reason='UNVERIFIED_FACT_GUIDANCE';
  const env=setup(async()=>answer({generationMode:'RULES',modelVersion:'none',fallbackReason:reason}));
  env.input.value='우리 반려견 이름은 두부야';await env.submit();
  reason='PRIVACY_GUIDANCE';env.input.value='비밀번호 기억해줘';await env.submit();
  env.input.value='반려견 이름이 뭐였지?';await env.submit();
  assert.deepEqual(env.requests[2].history.map(row=>row.content).filter((_,i)=>i%2===0),['우리 반려견 이름은 두부야']);
});
test('labelled conversation guidance is retained for follow-up questions',async()=>{
  const env=setup(async()=>answer({generationMode:'RULES',modelVersion:'none',fallbackReason:'CONVERSATION_GUIDANCE'}));
  env.input.value='여행 조건을 정리해줘';await env.submit();env.input.value='그럼 기간은?';await env.submit();
  assert.equal(env.requests[1].history[0].content,'여행 조건을 정리해줘');assert.equal(env.requests[1].history.length,2);
});

test('notes and shared trip pages send the correct screen context',async()=>{
  for(const [path,page] of [['/gogo/travel-notes/new','notes'],['/gogo/shared-trip','shared']]){
    const env=setup(async()=>answer(),path);env.input.value='사용 방법';await env.submit();assert.equal(env.requests[0].page,page);
  }
});

test('note summary renders hostile text as text with local source links and visit dates',async()=>{
  const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:'VERIFIED_NOTE_SUMMARY',noteSummary:{placeName:'경복궁',region:'서울',topics:[{label:'주차 불편',count:1}],sources:[{postId:7,title:'<img onerror=evil()>',visitDate:'2026-10-01',warning:'<script>evil()</script>',tip:'동쪽 입구'}]}}));
  env.input.value='경복궁 주의사항';await env.submit();
  assert.ok(env.elements.some(e=>e.textContent==='방문일 2026-10-01'));
  assert.ok(env.elements.some(e=>e.textContent==='주의할 점 (원문 발췌)\n<script>evil()</script>'));
  assert.equal(env.elements.find(e=>e.className==='gm-chat-note-link').href,'/gogo/travel-notes/view?id=7');
  assert.ok(env.elements.every(e=>e.innerHTML===undefined));assert.match(env.status.textContent,/원문 발췌/);
  env.input.value='출처는?';await env.submit();assert.equal(env.requests[1].history.length,2);
});

test('note selection submits the selected id and editing the draft clears the selected action',async()=>{
  let fail=false;
  const env=setup(async()=>fail?{ok:false,json:async()=>({message:'retry'})}:answer({generationMode:'RULES',fallbackReason:'NOTE_PLACE_REQUIRED',notePlaces:[{placeId:12,name:'경복궁',region:'서울'}]}));
  env.input.value='주의사항';await env.submit();fail=true;
  env.elements.find(e=>e.className==='gm-chat-note-button').listeners.click();
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(env.requests[1].placeId,12);assert.equal(env.requests[1].action,'NOTE_SUMMARY');
  env.input.value='다른 질문';env.input.listeners.input();await env.submit();assert.equal(env.requests[2].action,undefined);
});

test('note database failure preserves retry draft',async()=>{
  const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:'NOTE_DATABASE_UNAVAILABLE'}));
  env.input.value='경복궁 주의사항';await env.submit();assert.equal(env.input.value,'경복궁 주의사항');assert.equal(env.feed.children.length,1);
});
test('empty notes do not claim that source excerpts were summarized',async()=>{
  const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:'VERIFIED_NOTE_SUMMARY',noteSummary:{placeName:'경복궁',region:'서울',sampledPosts:0,topics:[],sources:[]}}));
  env.input.value='경복궁 주의사항';await env.submit();assert.equal(env.status.textContent,'이 여행지의 공개 주의노트가 아직 없어요.');
});

const webData={provider:'네이버 공개 검색',query:'성심당',searchedAt:'2026-10-08T02:00:00Z',cached:true,
  searchUrl:'https://search.naver.com/search.naver?query=%EC%84%B1%EC%8B%AC%EB%8B%B9',
  sources:[{title:'<img onerror=evil()> 성심당',url:'https://example.org/place',excerpt:'<script>evil()</script> 원문 발췌'}]};
test('web excerpts render as text with safe external links and labelled original search time',async()=>{
  const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:'WEB_SEARCH_RESULTS',webSearch:webData}));
  env.input.value='성심당 검색해줘';await env.submit();
  assert.ok(env.elements.some(e=>e.textContent===webData.sources[0].excerpt));
  const link=env.elements.find(e=>e.className==='gm-chat-web-link');assert.equal(link.href,'https://example.org/place');assert.equal(link.target,'_blank');assert.equal(link.rel,'noopener noreferrer');
  assert.ok(env.elements.some(e=>e.className==='gm-chat-web-meta'&&e.textContent.includes('한국 시간')&&e.textContent.includes('저장된 검색 결과')));
  assert.ok(env.elements.every(e=>e.innerHTML===undefined));assert.match(env.status.textContent,/웹 검색 자료/);
  env.input.value='거기 주차 괜찮아?';await env.submit();assert.equal(env.requests[1].history.length,2);
});
test('unsafe web links are excluded while an allowed search fallback remains visible',async()=>{
  const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:'WEB_SEARCH_RESULTS',webSearch:{...webData,sources:[
    {title:'evil',url:'javascript:alert(1)',excerpt:'evil'}, {title:'private',url:'http://127.0.0.1/a',excerpt:'private'},
    {title:'credentials',url:'https://user:secret@example.org/',excerpt:'secret'}]}}));
  env.input.value='검색해줘';await env.submit();
  assert.equal(env.elements.filter(e=>e.className==='gm-chat-web-source').length,0);
  assert.equal(env.elements.filter(e=>e.className==='gm-chat-web-link').length,1);
});
test('blocked empty or unavailable search keeps a retry draft and direct search link without claiming success',async()=>{
  for(const reason of ['WEB_SEARCH_BLOCKED','WEB_SEARCH_EMPTY','WEB_SEARCH_UNAVAILABLE']) {
    const env=setup(async()=>answer({generationMode:'RULES',fallbackReason:reason,reply:'검색하지 못했어.',webSearch:{...webData,sources:[]}}));
    env.input.value='성심당 검색해줘';await env.submit();assert.equal(env.input.value,'성심당 검색해줘');
    assert.equal(env.elements.filter(e=>e.className==='gm-chat-web-link').length,1);assert.equal(env.status.textContent,'검색하지 못했어.');
    await env.submit();assert.equal(env.requests[1].history.length,0);
  }
});
