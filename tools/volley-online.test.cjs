'use strict';
// 실행 중인 서버에서 온라인 대전(서버 호스팅)을 확인한다: GOGO_VOLLEY_INTEGRATION=true node --test tools/volley-online.test.cjs
const test = require('node:test');
const assert = require('node:assert/strict');

class Client {
    constructor(url) {
        this.ws = new WebSocket(url);
        this.messages = [];
        this.waiters = [];
        this.ws.addEventListener('message', event => {
            const message = JSON.parse(event.data);
            const waiter = this.waiters.find(w => w.type === message.type && w.predicate(message));
            if (waiter) { this.waiters.splice(this.waiters.indexOf(waiter), 1); clearTimeout(waiter.timer); waiter.resolve(message); }
            else { this.messages.push(message); if (this.messages.length > 500) this.messages.shift(); }
        });
    }
    async open() {
        if (this.ws.readyState !== WebSocket.OPEN) await new Promise((resolve, reject) => {
            this.ws.addEventListener('open', resolve, { once: true });
            this.ws.addEventListener('error', reject, { once: true });
        });
        await this.next('rooms');
    }
    send(type, fields = {}) { this.ws.send(JSON.stringify({ type, ...fields })); }
    next(type, predicate = () => true, wait = 5000) {
        const index = this.messages.findIndex(m => m.type === type && predicate(m));
        if (index >= 0) return Promise.resolve(this.messages.splice(index, 1)[0]);
        return new Promise((resolve, reject) => {
            const waiter = { type, predicate, resolve, timer: setTimeout(() => { this.waiters.splice(this.waiters.indexOf(waiter), 1); reject(new Error(`Timed out waiting for ${type}`)); }, wait) };
            this.waiters.push(waiter);
        });
    }
    drop(type) { this.messages = this.messages.filter(m => m.type !== type); }
    close() { this.ws.close(); }
}
const url = process.env.GOGO_VOLLEY_WS_URL || 'ws://127.0.0.1:8080/gogo/ws/volley';
const sleep = ms => new Promise(r => setTimeout(r, ms));

test('the server runs the match: both players send input, both receive the same states, and play survives a silent host',
    { skip: process.env.GOGO_VOLLEY_INTEGRATION !== 'true' }, async () => {
        const host = new Client(url), guest = new Client(url), lobby = new Client(url);
        try {
            await Promise.all([host.open(), guest.open(), lobby.open()]);
            host.send('hello', { name: '감' });
            host.send('create', { target: 7 });
            const created = await host.next('created');
            assert.match(created.code, /^[A-HJ-NP-Z2-9]{4}$/);
            await lobby.next('rooms', m => m.rooms.some(r => r.code === created.code));

            guest.send('hello', { name: '귤' });
            guest.send('join', { code: created.code.toLowerCase() });
            assert.equal((await guest.next('joined')).opponent, '감');
            assert.equal((await host.next('peer-joined')).opponent, '귤');
            await lobby.next('rooms', m => m.rooms.every(r => r.code !== created.code));

            // 서버가 경기를 시작해 두 사람에게 상태를 보낸다. 방장이 아무것도 보내지 않아도 경기는 흘러간다.
            const first = await guest.next('state'), firstHost = await host.next('state');
            assert.equal(first.game.target, 7);
            assert.equal(first.game.players.length, 2);
            assert.ok(firstHost.game);
            guest.drop('state'); host.drop('state');
            await sleep(1000);
            const counted = guest.messages.filter(m => m.type === 'state');
            assert.ok(counted.length >= 20 && counted.length <= 40, '초당 약 30번: ' + counted.length);
            assert.ok(counted.every((m, i) => i === 0 || m.tick > counted[i - 1].tick), '번호가 늘어난다');

            // 각자 입력은 자기 선수에게만 들어간다.
            guest.send('input', { left: true, right: false, up: false, down: false, power: false });
            host.send('input', { left: false, right: true, up: false, down: false, power: false });
            const moved = await guest.next('state', m => m.game.players[1].keys.left && m.game.players[0].keys.right);
            assert.equal(moved.game.players[1].keys.right, false);
            assert.equal(moved.game.players[0].keys.left, false);

            // 브라우저는 경기 상태를 보낼 수 없다(점수 조작 불가).
            guest.send('state', { game: { score: [7, 0] } });
            assert.match((await guest.next('error')).message, /알 수 없는/);
            host.drop('state');
            const later = await host.next('state');
            assert.ok(later.game.score[0] < 7, '점수가 바뀌지 않는다');

            // 누구든 일시정지하면 서버가 멈추고, 다시 누르면 이어간다.
            guest.send('pause');
            await host.next('state', m => m.paused === true);
            host.send('pause');
            await guest.next('state', m => m.paused === false);

            guest.send('leave');
            assert.equal((await host.next('peer-left')).type, 'peer-left');
            await lobby.next('rooms', m => m.rooms.some(r => r.code === created.code));
            host.drop('state'); await sleep(300);
            assert.equal(host.messages.filter(m => m.type === 'state').length, 0, '상대가 나가면 경기가 멈춘다');
            host.send('leave');
            await lobby.next('rooms', m => m.rooms.every(r => r.code !== created.code));
        } finally { host.close(); guest.close(); lobby.close(); }
    });
