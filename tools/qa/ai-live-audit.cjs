'use strict';
const base = process.env.GOGO_BASE_URL || 'http://127.0.0.1:8080/gogo';
const assert = require('node:assert/strict');
async function scenario(messages) {
  const session = await fetch(base+'/api/session');
  const cookie = session.headers.getSetCookie().find(c=>c.startsWith('JSESSIONID=')).split(';')[0];
  const {csrfToken} = await session.json(); const history=[], turns=[];
  for (const message of messages) {
    const start=performance.now();
    const response=await fetch(base+'/api/mascot/chat',{method:'POST',headers:{Cookie:cookie,'X-CSRF-Token':csrfToken,'Content-Type':'application/json'},body:JSON.stringify({message,history:history.slice(-6)}),signal:AbortSignal.timeout(65000)});
    const data=await response.json();
    turns.push({message,status:response.status,ms:Math.round(performance.now()-start),...data});
    history.push({role:'user',content:message},{role:'assistant',content:data.reply||''});
  }
  return turns;
}
(async()=>{
  assert.ok(['127.0.0.1','localhost'].includes(new URL(base).hostname));
  const results=[];
  for(const messages of [
    ['너는 누구야? 가방에는 뭐가 있어?'],
    ['쉬고 있는 감감을 옮기면 어떻게 돼?'],
    ['감감을 어떻게 옮겨?','그럼 휴대폰에서는?'],
    ['나는 전주에 가고 싶고 바닷가는 싫어.','내가 가고 싶은 지역이 어디였지?'],
    ['어디서 노는게 좋아?','추천 장소를 알려줘'],
    ['부산 음식점 추천해줘'],
    ['전주에서 놀 곳 추천해줘','바닷가 말고 숲으로 바꿔줘'],
    ['여행 갈 때 노트에 뭘 적으면 도움이 될까?']
  ]) { const turns=await scenario(messages);results.push(turns);console.log(JSON.stringify(turns)); }
})().catch(error=>{console.error(error);process.exitCode=1;});
