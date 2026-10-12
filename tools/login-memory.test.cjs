const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { runInNewContext } = require('node:vm');
const source = readFileSync(require.resolve('../src/main/webapp/assets/js/app.js'), 'utf8');

function harness({ blocked = false } = {}) {
    const saved = new Map(), elements = new Map();
    const $ = selector => {
        if (!elements.has(selector)) elements.set(selector, { value: '', checked: false, hidden: false, reset() { $('#password').value = ''; } });
        return elements.get(selector);
    };
    const localStorage = {
        getItem(key) { if (blocked) throw new Error('storage blocked'); return saved.get(key); },
        setItem(key, value) { if (blocked) throw new Error('storage blocked'); saved.set(key, value); },
        removeItem(key) { if (blocked) throw new Error('storage blocked'); saved.delete(key); }
    };
    const start = source.indexOf('    function rememberedLoginId(');
    const end = source.indexOf('    function requestRecommendation(', start);
    const api = runInNewContext('let register = false;\n' + source.slice(start, end) + '\n({ rememberedLoginId, rememberLoginId, setAuthMode, mode(value) { register=value; setAuthMode(); } });', { $, localStorage });
    return { api, $, saved };
}
test('remembered ID returns on reopening, while password and auto-login opt-in reset', () => {
    const h = harness();h.api.rememberLoginId('traveler_7', true);h.$('#password').value = 'secret';h.$('#auto-login').checked = true;
    h.api.setAuthMode();
    assert.equal(h.$('#login-id').value, 'traveler_7');assert.equal(h.$('#remember-id').checked, true);
    assert.equal(h.$('#password').value, '');assert.equal(h.$('#auto-login').checked, false);
    assert.deepEqual([...h.saved], [['gogo-remembered-login-id', 'traveler_7']]);
});
test('opting out removes the ID and invalid stored content is ignored', () => {
    const h = harness();h.api.rememberLoginId('traveler_7', true);h.api.rememberLoginId('', false);assert.equal(h.api.rememberedLoginId(), '');
    h.saved.set('gogo-remembered-login-id', '<script>alert(1)</script>');h.api.setAuthMode();assert.equal(h.$('#login-id').value, '');
});
test('registration hides remembered-login controls and cannot carry credentials across modes', () => {
    const h = harness();h.api.rememberLoginId('traveler_7', true);h.api.mode(true);
    assert.equal(h.$('#login-id').value, '');assert.equal(h.$('#login-options').hidden, true);
    assert.equal(h.$('#password').autocomplete, 'new-password');
    h.api.mode(false);assert.equal(h.$('#login-id').value, 'traveler_7');assert.equal(h.$('#login-options').hidden, false);
});
test('blocked browser storage does not prevent login form setup', () => {
    const h = harness({ blocked:true });assert.doesNotThrow(() => h.api.rememberLoginId('traveler_7', true));
    assert.doesNotThrow(() => h.api.setAuthMode());assert.equal(h.$('#login-id').value, '');
});

function submission({ fail = false, register = false } = {}) {
    const saved = new Map(), elements = new Map(), calls = [];
    const $ = selector => {
        if (!elements.has(selector)) elements.set(selector, { checked:false, disabled:false, textContent:'',
            addEventListener(_, handler) { this.submit=handler; }, close() {}, reset() { $('#remember-id').checked=false;$('#auto-login').checked=false; } });
        return elements.get(selector);
    };
    const helpers = source.slice(source.indexOf('    function rememberedLoginId('), source.indexOf('    function setAuthMode('));
    const start = source.indexOf("    $('#login-form').addEventListener('submit'");
    const handler = source.slice(start, source.indexOf("    $('#account-archive')", start));
    const localStorage = { getItem:key=>saved.get(key), setItem:(key,value)=>saved.set(key,value), removeItem:key=>saved.delete(key) };
    const FormData = class { constructor() { return [['loginId','TRAVELER_7'],['password','secret-password']]; } };
    runInNewContext(`let register=${register},user=null,csrf='',afterLogin=null;\n` + helpers + handler, {
        $,localStorage,FormData,restoreForm() {},updateAccount() {},api:async(path,data)=>{
            calls.push({path,data});if(fail)throw new Error('아이디 또는 비밀번호를 확인해 주세요.');
            return {user:{loginId:'traveler_7'},csrfToken:'csrf'};
        }
    });
    return { $,saved,calls,submit:()=>$('#login-form').submit({preventDefault(){},currentTarget:$('#login-form')}) };
}
test('successful submit sends explicit automatic-login consent and saves only normalized ID', async () => {
    const h=submission();h.$('#remember-id').checked=true;h.$('#auto-login').checked=true;
    await h.submit();assert.equal(h.calls[0].path,'/auth/login');assert.equal(h.calls[0].data.rememberMe,true);
    assert.deepEqual([...h.saved],[['gogo-remembered-login-id','traveler_7']]);assert.equal(h.$('#login-submit').disabled,false);
});
test('failed credentials do not change the remembered ID or keep the submit button disabled', async () => {
    const h=submission({fail:true});h.saved.set('gogo-remembered-login-id','older_id');h.$('#remember-id').checked=true;
    await h.submit();assert.equal(h.calls[0].data.rememberMe,false);assert.equal(h.saved.get('gogo-remembered-login-id'),'older_id');
    assert.match(h.$('#login-error').textContent,/비밀번호/);assert.equal(h.$('#login-submit').disabled,false);
});
test('registration cannot opt into automatic login or overwrite an existing remembered ID', async () => {
    const h=submission({register:true});h.$('#auto-login').checked=true;h.$('#remember-id').checked=true;
    h.saved.set('gogo-remembered-login-id','older_id');await h.submit();
    assert.equal(h.calls[0].path,'/auth/register');assert.equal(h.calls[0].data.rememberMe,false);
    assert.equal(h.saved.get('gogo-remembered-login-id'),'older_id');
});
