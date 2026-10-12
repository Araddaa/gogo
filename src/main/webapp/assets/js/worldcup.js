'use strict';

// Recommendations remain server-owned; this tournament only chooses between them.
class GogoTravelTournament {
    constructor(candidates, limit = 8, random = Math.random) {
        const unique = [...new Map(candidates.filter(p => p && p.placeId != null).map(p => [String(p.placeId), p])).values()];
        if (!Number.isInteger(limit) || limit < 2 || unique.length < 2) throw new RangeError('At least two places are required');
        this.roster = unique.slice(0, limit);
        this.round = [...this.roster];
        for (let i = this.round.length - 1; i > 0; i--) {
            const j = Math.floor(random() * (i + 1));
            [this.round[i], this.round[j]] = [this.round[j], this.round[i]];
        }
        this.next = []; this.index = 0; this.history = []; this.winner = null;
    }
    get pair() { return this.winner ? [] : this.round.slice(this.index, this.index + 2); }
    get totalMatches() { return this.roster.length - 1; }
    choose(placeId) {
        const selected = this.pair.find(p => String(p.placeId) === String(placeId));
        if (!selected || this.winner) throw new RangeError('Choose a place in the current match');
        this.history.push({ round: [...this.round], next: [...this.next], index: this.index, winner: this.winner });
        this.next.push(selected); this.index += 2;
        if (this.index === this.round.length - 1) { this.next.push(this.round[this.index]); this.index++; }
        if (this.index >= this.round.length) {
            this.round = this.next; this.next = []; this.index = 0;
            if (this.round.length === 1) this.winner = this.round[0];
        }
        return this.winner;
    }
    undo() {
        const previous = this.history.pop();
        if (!previous) return false;
        Object.assign(this, previous); return true;
    }
}
if (typeof module !== 'undefined' && module.exports) module.exports = { GogoTravelTournament };

if (typeof window !== 'undefined') window.createGogoWorldcup = function (bridge) {
    const $ = selector => document.querySelector(selector);
    const dialog = $('#worldcup-dialog'), panel = $('#worldcup-panel'), stage = $('#worldcup-stage');
    let snapshot = null, tournament = null, locked = false, timer = null;
    const savedWinners = new Map();
    const node = (tag, className, text) => { const el = document.createElement(tag); el.className = className; if (text != null) el.textContent = text; return el; };
    const candidates = () => [...new Map((snapshot?.worldcupCandidates || snapshot?.candidates || []).filter(p => p && p.placeId != null && (!window.GogoDemoPhotos?.enabled() || window.GogoDemoPhotos.hasPhoto(p))).map(p => [String(p.placeId), p])).values()];
    function resetLock() { clearTimeout(timer); locked = false; }
    function renderCard(place, winner = false) {
        const card = node(winner ? 'div' : 'button', 'worldcup-card' + (winner ? ' is-winner' : ''));
        if (!winner) { card.type = 'button'; card.setAttribute('aria-label', place.name + ' 선택'); }
        card.append(bridge.art(place, snapshot.gameType));
        const body = node('span', 'worldcup-card-body');
        body.append(node('small', '', bridge.location(place)), node('strong', '', place.name), node('span', 'worldcup-reason', place.reasons?.[0] || place.address || '마음이 가는 여행지를 골라보세요.'));
        const tags = node('span', 'worldcup-tags');
        (place.themes || []).slice(0, 3).forEach(t => tags.append(node('span', '', '#' + (bridge.themeNames[t] || t))));
        body.append(tags, node('b', 'worldcup-pick', winner ? '나의 최종 목적지 ✳' : '이곳으로 떠날래요 →')); card.append(body);
        if (!winner) card.addEventListener('click', () => {
            if (locked || !card.isConnected) return;
            tournament.choose(place.placeId); locked = true; render();
            stage.querySelectorAll('button').forEach(b => { b.disabled = true; });
            $('#worldcup-undo').disabled = true;
            timer = setTimeout(() => { locked = false; stage.querySelectorAll('button').forEach(b => { b.disabled = false; }); $('#worldcup-undo').disabled = !tournament.history.length; }, 250);
        });
        return card;
    }
    function render() {
        const winner = tournament.winner, played = tournament.history.length;
        $('#worldcup-progress').max = tournament.totalMatches; $('#worldcup-progress').value = played;
        $('#worldcup-match-count').textContent = played + ' / ' + tournament.totalMatches + '번 선택';
        $('#worldcup-undo').disabled = !played || locked;
        $('#worldcup-details').hidden = !winner;
        $('#worldcup-save').hidden = !winner;
        $('#worldcup-save').textContent = winner && savedWinners.has(String(winner.placeId)) ? '보관함에서 보기 →' : bridge.isLoggedIn() ? '우승 여행지 보관하기 ♡' : '로그인하고 보관하기 ♡';
        $('#worldcup-restart').textContent = winner ? '다른 선택으로 다시 시작 ↻' : '처음부터 다시 ↻';
        stage.classList.toggle('has-winner', Boolean(winner));
        if (winner) {
            $('#worldcup-title').textContent = '마음이 고른 최종 목적지';
            $('#worldcup-status').textContent = winner.name + ', 이번 여행은 여기로 떠나볼까요?';
            stage.replaceChildren(renderCard(winner, true));
            $('#worldcup-panel-description').textContent = '월드컵에서 고른 여행지: ' + winner.name;
            $('#worldcup-open').textContent = '월드컵 다시 보기 →';
        } else {
            const count = tournament.round.length;
            const round = count === 2 ? '결승' : count === 4 ? '준결승' : count + '강';
            $('#worldcup-title').textContent = round + ' · 더 가고 싶은 곳은?';
            $('#worldcup-status').textContent = Math.floor(tournament.index / 2) + 1 + ' / ' + Math.floor(count / 2) + '경기' + (count % 2 ? ' · 홀수 후보 1곳은 부전승' : '');
            stage.replaceChildren(renderCard(tournament.pair[0]), node('span', 'worldcup-vs', 'VS'), renderCard(tournament.pair[1]));
            $('#worldcup-panel-description').textContent = '두 곳씩 비교하고, 마음이 가장 끌리는 목적지를 골라보세요.';
            $('#worldcup-open').textContent = '여행지 월드컵 시작 →';
        }
        $('#worldcup-title').focus({ preventScroll: true });
    }
    function start() {
        resetLock(); tournament = new GogoTravelTournament(candidates(), Number($('#worldcup-size').value)); render();
    }
    $('#worldcup-open').addEventListener('click', () => { if (candidates().length < 2) return; if (!tournament) start(); dialog.showModal(); $('#worldcup-title').focus(); });
    $('#worldcup-close').addEventListener('click', () => dialog.close());
    $('#worldcup-restart').addEventListener('click', start);
    $('#worldcup-size').addEventListener('change', () => {
        tournament = null; resetLock();
        $('#worldcup-panel-description').textContent = '두 곳씩 비교하고, 마음이 가장 끌리는 목적지를 골라보세요.';
        $('#worldcup-open').textContent = '여행지 월드컵 시작 →';
    });
    $('#worldcup-undo').addEventListener('click', () => { if (!locked && tournament?.undo()) render(); });
    $('#worldcup-details').addEventListener('click', () => { const winner = tournament?.winner; if (winner) { dialog.close(); bridge.showPlace(winner, snapshot); } });
    $('#worldcup-save').addEventListener('click', () => {
        const winner = tournament?.winner, savedSnapshot = snapshot;
        if (!winner) return;
        if (savedWinners.has(String(winner.placeId))) { dialog.close(); bridge.openArchive(); return; }
        bridge.saveWinner(winner,savedSnapshot,() => {
            if (snapshot !== savedSnapshot) return;
            savedWinners.set(String(winner.placeId),true);
            render();
        });
    });
    return {
        setResult(value, force = false) {
            if (value === snapshot && !force) return;
            snapshot = value; tournament = null; savedWinners.clear(); resetLock(); if (dialog.open) dialog.close();
            const available = candidates(), count = available.length;
            panel.hidden = count < 2;
            $('#worldcup-panel-description').textContent = count < 2 ? '두 곳 이상의 추천 여행지가 필요해요.' : '두 곳씩 비교하고, 마음이 가장 끌리는 목적지를 골라보세요.';
            $('#worldcup-open').textContent = '여행지 월드컵 시작 →';
            const sizes = [4, 8, 16, 32];
            const options = sizes.map(n => {
                const option = node('option', '', n + '강 · ' + n + '곳' + (n > count ? ' (후보 ' + count + '곳으로 부족)' : ''));
                option.value = n; option.disabled = n > count; return option;
            });
            if (count >= 2 && !sizes.includes(count)) {
                const option = node('option', '', '전체 ' + count + '곳' + (count % 2 ? ' · 부전승 포함' : ''));
                option.value = count; options.push(option);
            }
            $('#worldcup-size').replaceChildren(...options);
            $('#worldcup-size').value = count >= 8 ? '8' : count >= 4 ? '4' : String(count);
        }
    };
};
