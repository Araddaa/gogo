const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync('src/main/webapp/assets/js/travel-notes.js', 'utf8');

class Element {
  constructor(name = '') { this.name = name; this.value = ''; this.textContent = ''; this.dataset = {}; this.attributes = {}; this.listeners = {}; this.children = []; this.disabled = false; }
  setAttribute(name, value) { this.attributes[name] = value; }
  removeAttribute(name) { delete this.attributes[name]; }
  hasAttribute(name) { return name in this.attributes; }
  addEventListener(name, callback) { this.listeners[name] = callback; }
  focus() { this.focused = true; }
  replaceChildren() { this.children = []; this.textContent = ''; }
  append(child) { this.children.push(child); }
  click() { return this.listeners.click?.(); }
}
function setup(action = 'HELPFUL', fetch = async () => ({ok: true, json: async () => ({helped: true, helpfulCount: 1})})) {
  const form = new Element();
  const button = new Element(), count = new Element(), box = new Element(), error = new Element();
  error.dataset.error = 'visitDate';
  const fields = ['action', 'postId', 'placeId', 'helpful', 'q', 'tag', 'sort', 'page', 'title', 'visitDate', 'warning', 'tip', 'tags'].map(name => new Element(name));
  const field = name => fields.find(input => input.name === name);
  Object.assign(field('action'), {value: action}); field('postId').value = '17'; field('placeId').value = '100'; field('helpful').value = 'true';
  field('q').value = '입구 & 주차'; field('tag').value = 'WAIT'; field('sort').value = 'visited'; field('page').value = '2';
  field('title').value = '<b>보존할 제목</b>'; field('visitDate').value = '2999-01-01'; field('warning').value = '불편 내용'; field('tip').value = '해결 방법'; field('tags').value = 'WAIT';
  form.elements = Object.fromEntries(fields.map(input => [input.name, input]));
  form.reportValidity = () => true;
  form.querySelectorAll = selector => selector === 'button[type=submit]' ? [button] : selector === '[data-error]' ? [error] : fields;
  form.querySelector = selector => selector === '[data-message]' ? box : null;
  button.querySelector = () => count;
  const place = new Element(), placeId = new Element(), search = new Element(), results = new Element(), placeError = new Element();
  const elements = {'#tn-place': place, '#tn-place-id': placeId, '#tn-place-search': search, '#tn-place-results': results, '[data-error=placeId]': placeError};
  const document = {body: {dataset: {noteContext: '/gogo', csrf: 'token'}}, querySelectorAll: selector => selector === '.tn-tip-media>img' ? [] : [form], querySelector: selector => elements[selector] || box, createElement: () => new Element()};
  const calls = [], redirects = [];
  class FormData {
    constructor(form) { this.entries = Object.values(form.elements).map(input => [input.name, input.value]); }
    [Symbol.iterator]() { return this.entries[Symbol.iterator](); }
    get(key) { return this.entries.find(entry => entry[0] === key)?.[1] || null; }
    getAll(key) { return this.entries.filter(entry => entry[0] === key).map(entry => entry[1]); }
  }
  vm.runInNewContext(source, {document, FormData, URLSearchParams, WeakSet, console, window: {confirm: () => true, location: {assign: url => redirects.push(url), reload: () => redirects.push('reload')}}, fetch: async (url, options) => { calls.push({url, options}); return fetch(url, options); }});
  const submit = () => form.listeners.submit({preventDefault() {}});
  return {form, field, button, count, box, error, calls, redirects, place, placeId, search, results, submit};
}

test('failed tip photo switches to placeholder, including an already failed lazy image', () => {
  for(const complete of [false,true]){
    const image=new Element(),placeholder=new Element(),badge=new Element();image.complete=complete;image.naturalWidth=0;placeholder.setAttribute('hidden','');image.parentElement={querySelector:selector=>selector==='.tn-tip-photo-empty'?placeholder:badge};
    const document={body:{dataset:{}},querySelectorAll:selector=>selector==='.tn-tip-media>img'?[image]:[],querySelector:()=>null};
    vm.runInNewContext(source,{document,window:{}});if(!complete)image.listeners.error();assert.equal(image.hidden,true);assert.equal(placeholder.hasAttribute('hidden'),false);assert.equal(badge.hasAttribute('hidden'),true);
  }
});

test('rapid helpful clicks send one desired-state request and next click cancels', async () => {
  let release;
  const env = setup('HELPFUL', () => new Promise(resolve => { release = resolve; }));
  const first = env.submit(); await env.submit();
  assert.equal(env.calls.length, 1); assert.equal(env.button.disabled, true);
  const sent = JSON.parse(env.calls[0].options.body); assert.equal(sent.helpful, true); assert.equal(sent.postId, 17);
  assert.equal(env.calls[0].options.headers['X-CSRF-Token'], 'token');
  release({ok: true, json: async () => ({helped: true, helpfulCount: 1})}); await first;
  assert.equal(env.button.attributes['aria-pressed'], 'true'); assert.equal(env.count.textContent, 1); assert.equal(env.field('helpful').value, 'false');
  const second = env.submit(); assert.equal(JSON.parse(env.calls[1].options.body).helpful, false);
  release({ok: true, json: async () => ({helped: false, helpfulCount: 0})}); await second; assert.equal(env.count.textContent, 0);
});
test('server field errors keep every typed value and show safe error text', async () => {
  const env = setup('CREATE', async () => ({ok: false, json: async () => ({message: '입력 확인', fields: {visitDate: '<b>날짜 오류</b>'}})}));
  await env.submit(); assert.equal(env.field('title').value, '<b>보존할 제목</b>'); assert.equal(env.field('warning').value, '불편 내용');
  assert.equal(env.error.textContent, '<b>날짜 오류</b>'); assert.equal(env.field('visitDate').attributes['aria-invalid'], 'true'); assert.equal(env.box.textContent, '입력 확인'); assert.equal(env.button.disabled, false);
});
test('network errors preserve fields and allow retry', async () => {
  const env = setup('CREATE', async () => { throw new Error('오프라인'); }); await env.submit();
  assert.equal(env.field('title').value, '<b>보존할 제목</b>'); assert.equal(env.button.disabled, false); assert.equal(env.box.textContent, '오프라인');
});
test('successful editor preserves search, tag, sort, and page in its destination', async () => {
  const env = setup('CREATE', async () => ({ok: true, json: async () => ({postId: 18})})); await env.submit();
  const url = new URL(env.redirects[0], 'http://local'); assert.equal(url.pathname, '/gogo/travel-notes/view');
  assert.equal(url.searchParams.get('q'), '입구 & 주차'); assert.equal(url.searchParams.get('tag'), 'WAIT'); assert.equal(url.searchParams.get('sort'), 'visited'); assert.equal(url.searchParams.get('page'), '2'); assert.equal(url.searchParams.get('id'), '18');
});
test('report replay completion stays disabled without clearing the explanation', async () => {
  const env = setup('REPORT', async () => ({ok: true, json: async () => ({created: false})})); await env.submit();
  assert.equal(env.button.disabled, true); assert.match(env.box.textContent, /이미 신고/); assert.equal(env.field('warning').value, '불편 내용');
});
test('catalog labels are text and editing selection invalidates the trusted place ID', async () => {
  const env = setup('CREATE', async () => ({ok: true, json: async () => ({items: [{placeId: 100, name: '<img src=x>', region: '서울'}]})}));
  env.place.value = '서울'; await env.search.click(); assert.equal(env.results.children.length, 1);
  const choice = env.results.children[0]; assert.equal(choice.textContent, '<img src=x> · 서울'); await choice.click(); assert.equal(env.placeId.value, 100);
  env.place.listeners.input(); assert.equal(env.placeId.value, ''); assert.equal(env.results.children.length, 0);
});
test('stale place-search responses do not replace results after input changed', async () => {
  let release;
  const env = setup('CREATE', () => new Promise(resolve => { release = resolve; })); env.place.value = '서울'; const search = env.search.click();
  env.place.value = '제주'; env.place.listeners.input(); release({ok: true, json: async () => ({items: [{placeId: 100, name: '서울', region: '서울'}]})}); await search;
  assert.equal(env.results.children.length, 0); assert.equal(env.placeId.value, '');
});
