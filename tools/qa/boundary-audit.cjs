'use strict';
const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const base = 'http://127.0.0.1:8080/gogo';
let cookie = '', csrf = '', count = 0;
const failures = [];
async function request(path, body, options = {}) {
  const response = await fetch(base + path, {method: body === undefined ? 'GET' : 'POST', headers: {Cookie: cookie, 'X-CSRF-Token': csrf, 'Content-Type': 'application/json', ...options.headers}, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(25000)});
  for (const value of response.headers.getSetCookie()) if (value.startsWith('JSESSIONID=')) cookie = value.split(';')[0];
  const text = await response.text(); let data;
  try { data = JSON.parse(text); } catch {}
  if (data?.csrfToken) csrf = data.csrfToken;
  return {status: response.status, data, text};
}
async function check(path, body) {
  const result = await request(path, body); count++;
  if (result.status >= 500) failures.push({path, body, status: result.status, response: result.data});
}
(async () => {
  await request('/api/session');
  const loginId = 'boundary_' + randomUUID().replaceAll('-', '').slice(0,24), password = 'QA-' + randomUUID();
  assert.equal((await request('/api/auth/register', {loginId, password, nickname: 'QA boundary'})).status, 201);
  try {
    const invalid = [null, [], {}, true, false, 0, -1, 1.5, 'NaN', 'Infinity', '9'.repeat(80)];
    const scenarios = [
      ['/api/preferences', {}, ['preferences','tripCondition','travelStyleCode','transportCode']],
      ['/api/roulette', {}, ['tripCondition','spinScope']],
      ['/api/slot', {}, ['tripCondition','provinceCode','theme']],
      ['/api/marble-race', {}, ['tripCondition','spinScope']],
      ['/api/recommendations', {gameType:'DART',gamePayload:{mode:'PROVINCE',provinceCode:'11'}}, ['gameType','gamePayload','tripCondition','sessionPreference']],
      ['/api/place-reviews', {placeId:100,rating:5,title:'QA',content:'QA'}, ['action','placeId','rating','title','content','tip']],
      ['/api/travel-notes', {action:'CREATE'}, ['action','placeId','title','warning','tip','tags','visitDate']],
      ['/api/visit-map', {action:'ADD'}, ['action','districtCode']],
      ['/api/shared-trips', {action:'CREATE'}, ['action','fromRoute','room','revision']],
      ['/api/saved-recommendations', {action:'REMOVE'}, ['action','savedId']],
      ['/api/mascot/chat', {}, ['message','history','conversationState']]
    ];
    for (const [path, body, fields] of scenarios) for (const field of fields) for (const value of invalid) await check(path, {...body, [field]:value});
    for (const path of ['/api/place-search?q=', '/api/lodgings?lat=NaN&lng=127','/api/lodgings?lat=37&lng=Infinity','/api/lodgings?q=x','/api/place-info?placeId=1.5','/api/place-reviews?placeId=100&page=2147483648','/api/shared-trip-paths?room=not-a-uuid','/api/travel-notes?action=DETAIL&id=1.5','/api/visit-map?districtCode=bad']) await check(path);
    console.log(JSON.stringify({requests:count, serverErrors:failures.length, failures}, null, 2));
  } finally {
    const result = await request('/api/auth/deactivate-account',{currentPassword:password,confirmation:'탈퇴'});
    assert.equal(result.status,200);
  }
})().catch(error=>{console.error(error);process.exitCode=1;});
