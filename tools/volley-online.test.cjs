'use strict';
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
            else this.messages.push(message);
        });
    }
    async open() {
        if (this.ws.readyState === WebSocket.OPEN) return;
        await new Promise((resolve, reject) => {
            this.ws.addEventListener('open', resolve, { once: true });
            this.ws.addEventListener('error', reject, { once: true });
        });
        await this.next('rooms');
    }
    send(type, fields = {}) { this.ws.send(JSON.stringify({ type, ...fields })); }
    next(type, predicate = () => true) {
        const index = this.messages.findIndex(m => m.type === type && predicate(m));
        if (index >= 0) return Promise.resolve(this.messages.splice(index, 1)[0]);
        return new Promise((resolve, reject) => {
            const waiter = { type, predicate, resolve, timer: setTimeout(() => { this.waiters.splice(this.waiters.indexOf(waiter), 1); reject(new Error(`Timed out waiting for ${type}`)); }, 5000) };
            this.waiters.push(waiter);
        });
    }
    close() { this.ws.close(); }
}

test('two browsers can create a room, exchange only role-appropriate game messages, and recover after leaving',
    { skip: process.env.GOGO_VOLLEY_INTEGRATION !== 'true' }, async () => {
        const url = process.env.GOGO_VOLLEY_WS_URL || 'ws://127.0.0.1:8080/gogo/ws/volley';
        const host = new Client(url), guest = new Client(url), lobby = new Client(url);
        try {
            await Promise.all([host.open(), guest.open(), lobby.open()]);
            host.send('hello', { name: '감' });
            host.send('create', { target: 7 });
            const created = await host.next('created');
            assert.match(created.code, /^[A-HJ-NP-Z2-9]{4}$/);
            assert.equal(created.target, 7);
            const listed = await lobby.next('rooms', message => message.rooms.some(room => room.code === created.code));
            assert.ok(listed.rooms.some(room => room.code === created.code));

            guest.send('hello', { name: '귤' });
            guest.send('join', { code: created.code.toLowerCase() });
            assert.equal((await guest.next('joined')).opponent, '감');
            assert.equal((await host.next('peer-joined')).opponent, '귤');
            await lobby.next('rooms', message => message.rooms.every(room => room.code !== created.code));

            guest.send('state', { game: { score: [7, 0] } });
            host.send('input', { left: true, right: false, up: false, down: false, power: false });
            await new Promise(resolve => setTimeout(resolve, 100));
            assert.equal(host.messages.some(message => message.type === 'state'), false, '참가자는 경기 상태를 보낼 수 없다');
            assert.equal(guest.messages.some(message => message.type === 'input'), false, '방장은 참가자 입력을 가장할 수 없다');

            guest.send('input', { left: true, right: false, up: false, down: false, power: true });
            const input = await host.next('input');
            assert.equal(input.left, true);
            assert.equal(input.power, true);

            const game = { players: [{ x: 64, y: 230 }, { x: 368, y: 230 }], ball: { x: 64, y: 40 }, score: [0, 0], target: 7, phase: 'play' };
            host.send('state', { game, paused: false, events: [] });
            assert.deepEqual((await guest.next('state')).game.score, [0, 0]);
            guest.send('pause'); assert.equal((await host.next('pause')).type, 'pause');
            guest.send('ready'); assert.equal((await host.next('ready')).type, 'ready');
            host.send('ready'); assert.equal((await guest.next('ready')).type, 'ready');

            guest.send('leave');
            assert.equal((await host.next('peer-left')).type, 'peer-left');
            const reopened = await lobby.next('rooms', message => message.rooms.some(room => room.code === created.code));
            assert.ok(reopened.rooms.some(room => room.code === created.code));
            host.send('leave');
            const closed = await lobby.next('rooms', message => message.rooms.every(room => room.code !== created.code));
            assert.ok(closed.rooms.every(room => room.code !== created.code));
        } finally { host.close(); guest.close(); lobby.close(); }
    });
