'use strict';

// Shared, deterministic game geometry. Also exercised by the Node test runner.
const GogoGameMath = (() => {
    const mod = value => ((value % 360) + 360) % 360;
    function wheelTarget(rotation, index, count) {
        if (count < 1 || index < 0 || index >= count) throw new RangeError('Invalid wheel sector');
        return rotation + 1440 + mod(360 - (index + .5) * 360 / count - mod(rotation));
    }
    function shuffle(values, random = Math.random) {
        const copy = [...values];
        for (let i = copy.length - 1; i > 0; i--) {
            const j = Math.floor(random() * (i + 1));
            [copy[i], copy[j]] = [copy[j], copy[i]];
        }
        return copy;
    }
    return { mod, wheelTarget, shuffle };
})();
if (typeof module !== 'undefined' && module.exports) module.exports = GogoGameMath;

if (typeof window !== 'undefined') window.createGogoArcade = function (bridge) {
    const $ = selector => document.querySelector(selector);
    const $$ = selector => [...document.querySelectorAll(selector)];
    const games = ['roulette', 'mbti', 'tarot']; // 다트는 서버 렌더링 페이지(/dart)
    const colors = ['#e6ee94','#f6ab8e','#acbddf','#f4d27c','#a0c7ab','#d9b3d4'];
    const cardArt = {
        WIND_PATH: ['≋','바람을 따라 새로운 길로'], BLUE_REST: ['☾','파도처럼 느긋한 하루'],
        CITY_AFTERNOON: ['▥','도시의 리듬 속으로'], MARKET_STORY: ['✺','골목에서 만나는 이야기'],
        BRIGHT_STEPS: ['☀','가볍게, 더 멀리'], WARM_TABLE: ['◉','마음을 채우는 한 끼'],
        GREEN_CUP: ['♧','초록빛 쉼표 한 잔'], OLD_SEA: ['≈','오래 기억할 바다']
    };
    const chapters = ['여행의 시작', '새로운 발견', '뜻밖의 갈림길', '나만의 여행법'];
    const scenes = ['낯선 곳으로 떠난 첫날','주말 여행의 초대장','처음 만난 동네','다음 목적지를 고르는 시간','집으로 보내는 엽서','우연히 발견한 장소','예상 밖의 소나기','친구에게 보내는 여행 편지','두 갈래 길 앞에서','출발 전날, 가방 앞에서','계획에 없던 골목 입구','마지막 페이지를 채울 시간'];
    const glyphs = [['☀','☾'],['✺','♧'],['▥','⌁'],['⌖','✧'],['◉','✎'],['▤','✦'],['↗','♡'],['▦','✉'],['⌚','♡'],['▣','✺'],['→','⌁'],['▤','≋']];
    let current = '', epoch = 0, lifetime = new AbortController(), frame = 0;
    let locked = false, sound = false, calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
    let audio = null, lastTone = 0, lastWheelIndex = -1, completed = null;
    let wheelPhase = 'idle', rotation = 0, wheelAreas = [];
    let selectedCard = null, tarotRevealed = false, answers = [], quizIndex = 0;
    const dialog = $('#game-reveal');

    function element(tag, className, text) {
        const el = document.createElement(tag); el.className = className;
        if (text !== undefined) el.textContent = text; return el;
    }
    function areas() {
        const c = bridge.getCondition();
        return bridge.getCatalog().provinces.filter(p => (!c.provinceCode || c.provinceCode === p.code) && !(c.excludedProvinceCodes || []).includes(p.code));
    }
    function tone(frequency = 520, length = .055) {
        if (!sound || document.hidden) return;
        try {
            audio ||= new (window.AudioContext || window.webkitAudioContext)();
            if (audio.state === 'suspended') audio.resume().catch(() => {});
            const osc = audio.createOscillator(), gain = audio.createGain();
            osc.type = 'sine'; osc.frequency.value = frequency;
            gain.gain.setValueAtTime(.045, audio.currentTime);
            gain.gain.exponentialRampToValueAtTime(.001, audio.currentTime + length);
            osc.connect(gain); gain.connect(audio.destination); osc.start(); osc.stop(audio.currentTime + length);
            osc.onended = () => { osc.disconnect(); gain.disconnect(); };
        } catch { /* Sound is optional; gameplay remains available without Web Audio. */ }
    }
    function pause(ms, signal = lifetime.signal) {
        return new Promise((resolve, reject) => {
            if (signal.aborted) { reject(new DOMException('Cancelled', 'AbortError')); return; }
            const abort = () => { clearTimeout(timer); reject(new DOMException('Cancelled', 'AbortError')); };
            const timer = setTimeout(() => { signal.removeEventListener('abort', abort); resolve(); }, calm ? 0 : ms);
            signal.addEventListener('abort', abort, { once: true });
        });
    }
    function animate(el, keyframes, options, signal = lifetime.signal) {
        if (calm) return Promise.resolve();
        const animation = el.animate(keyframes, options);
        const cancel = () => animation.cancel(); signal.addEventListener('abort', cancel, { once: true });
        return animation.finished.finally(() => { signal.removeEventListener('abort', cancel); animation.cancel(); });
    }
    function stopFrame() { cancelAnimationFrame(frame); frame = 0; }
    function settings() {
        document.body.classList.toggle('calm-games', calm);
        $$('[data-sound]').forEach(b => { b.textContent = sound ? '소리 ON' : '소리 OFF'; b.setAttribute('aria-pressed', sound); });
        $$('[data-calm]').forEach(b => { b.setAttribute('aria-pressed', calm); b.textContent = calm ? '동작 줄임 ON' : '동작 줄이기'; b.disabled = locked || wheelPhase === 'spinning'; });
    }
    function sync() {
        const allowed = areas(), loaded = bridge.isReady();
        $('#spin-wheel').disabled = locked || !loaded || !allowed.length;
        $('#shuffle-tarot').disabled = locked || !loaded;
        $('#reveal-tarot').disabled = locked || !loaded || !selectedCard;
        $$('.tarot-pick').forEach(b => { b.disabled = locked || tarotRevealed; });
        $$('.story-answer').forEach(b => { b.disabled = locked; });
        $('#quiz-back').disabled = locked || quizIndex === 0;
        $('#quiz-next').disabled = locked || !answers[quizIndex] || !loaded;
        settings();
    }
    function available(feedback) {
        if (!bridge.isReady()) { $(feedback).textContent = '서버에 연결 중이에요. 잠시 후 다시 시도해 주세요.'; return false; }
        if (!areas().length) { $(feedback).textContent = '남아 있는 지역이 없어요. 여행 조건에서 제외 지역을 바꿔주세요.'; return false; }
        return true;
    }
    async function play(feedback, task) {
        if (locked || !available(feedback)) return;
        locked = true; const version = epoch, signal = lifetime.signal; sync();
        try {
            const next = await task(signal);
            signal.throwIfAborted();
            if (!next.candidates.length) throw new Error(next.emptyReason || '이 조건에 맞는 여행지가 없어요. 조건을 바꿔 다시 플레이해 주세요.');
            bridge.onResult(next); completed = next; reveal(next); tone(880, .25);
        } catch (error) {
            if (signal.aborted || version !== epoch) return;
            stopFrame(); wheelPhase = 'idle'; $('.wheel-machine').classList.remove('spinning');
            $('#roulette-phase').textContent = 'TRY AGAIN';
            $('#spin-wheel').textContent = '다시 돌리기 ↻';
            $('#reveal-tarot').textContent = '추천 다시 불러오기 →';
            $(feedback).textContent = error.message;
        } finally { if (version === epoch) { locked = false; sync(); } }
    }
    function reveal(next) {
        const summary = next.gameSummary, top = next.candidates[0];
        const province = summary.provinceName || top.provinceName || '새로운 여행';
        let title = province + ', 도착!', description = '당신의 다음 목적지가 정해졌어요.', symbol = '↗';
        if (next.gameType === 'TAROT') { title = summary.cardName; description = cardArt[summary.cardId]?.[1] || '오늘의 카드가 이끄는 여행'; symbol = cardArt[summary.cardId]?.[0] || '✧'; }
        if (next.gameType === 'MBTI') { title = summary.mbtiType + ' 여행자'; description = '열두 번의 선택으로 나만의 여행 이야기를 완성했어요.'; symbol = '✳'; }
        $('#game-reveal-title').textContent = title;
        $('#game-reveal-description').textContent = description;
        $('#game-reveal-symbol').textContent = symbol;
        $('#game-reveal-eyebrow').textContent = next.gameType === 'MBTI' ? 'YOUR TRAVEL CHARACTER' : next.gameType === 'TAROT' ? 'YOUR TRAVEL CARD' : 'DESTINATION UNLOCKED';
        $('#game-reveal-detail').textContent = next.candidates.length > 1 ? top.name + ' 외 ' + (next.candidates.length - 1) + '곳의 여행지를 확인해 보세요.' : top.name + ' 여행지를 확인해 보세요.';
        if (!dialog.open) dialog.showModal();
        $('#game-reveal-go').focus();
    }
    function renderWheel(provinces) {
        wheelAreas = provinces; const total = provinces.length, wheel = $('#wheel'); wheel.replaceChildren();
        provinces.forEach((p, i) => {
            const label = element('span', 'wheel-label', p.name); label.style.setProperty('--angle', ((i + .5) * 360 / total) + 'deg'); wheel.append(label);
        });
        wheel.style.background = total ? 'conic-gradient(' + provinces.map((_, i) => colors[i % colors.length] + ' ' + i * 360 / total + 'deg ' + (i + 1) * 360 / total + 'deg').join(',') + ')' : '#e6ded0';
        wheel.classList.toggle('many-regions', total > 10);
        $('#wheel-count').textContent = total + ' DESTINATIONS';
        $('#wheel-regions').textContent = total ? provinces.map(p => p.name).join(' · ') : '여행 조건에서 지역을 다시 선택해 주세요.';
    }
    function paintWheel() {
        $('#wheel').style.transform = 'rotate(' + rotation + 'deg)';
        const index = Math.floor(GogoGameMath.mod(-rotation) / 360 * wheelAreas.length);
        const active = wheelAreas[index];
        if (active) $('#roulette-destination').textContent = active.name;
        if (index !== lastWheelIndex && performance.now() - lastTone > 70 && wheelPhase !== 'idle') { tone(350 + index * 12, .025); lastTone = performance.now(); }
        lastWheelIndex = index;
    }
    function resetWheel() {
        stopFrame(); wheelPhase = 'idle'; completed = null; rotation = 0; renderWheel(areas()); paintWheel();
        $('#roulette-destination').textContent = '어디든 좋아!'; $('#roulette-phase').textContent = 'FEELING LUCKY?';
        $('#roulette-feedback').textContent = '행운의 여행 티켓이 기다리고 있어요.'; $('#spin-wheel').textContent = '룰렛 돌리기 ↻';
        $('.wheel-machine').classList.remove('spinning'); sync();
    }
    function spin() {
        if (locked || !available('#roulette-feedback')) return;
        if (completed) { reveal(completed); return; }
        tone();
        if (wheelPhase === 'idle') {
            wheelPhase = 'spinning'; let last = performance.now();
            $('#spin-wheel').textContent = 'STOP! 여기서 멈추기 ■'; $('#roulette-phase').textContent = 'SPINNING · GOOD LUCK';
            $('#roulette-feedback').textContent = '마음이 가는 순간 STOP을 눌러주세요.'; $('.wheel-machine').classList.add('spinning');
            const tick = now => { rotation += Math.min(now - last, 50) * .55; last = now; if (!calm) paintWheel(); frame = requestAnimationFrame(tick); };
            if (!calm) frame = requestAnimationFrame(tick); sync();
        } else if (wheelPhase === 'spinning') {
            play('#roulette-feedback', async signal => {
                $('#spin-wheel').textContent = '행운의 티켓을 뽑고 있어요…'; $('#roulette-feedback').textContent = '잠시만요, 여행지를 확인하고 있어요.';
                const outcome = await bridge.spin(); signal.throwIfAborted();
                const eligible = bridge.getCatalog().provinces.filter(p => outcome.candidateProvinceCodes.includes(p.code));
                const index = eligible.findIndex(p => p.code === outcome.provinceCode);
                if (index < 0) throw new Error('지역 정보가 바뀌었어요. 새로고침 후 다시 시도해 주세요.');
                renderWheel(eligible); stopFrame(); wheelPhase = 'stopping'; $('#roulette-phase').textContent = 'SLOWING DOWN…';
                $('#roulette-feedback').textContent = '두근두근… 바늘이 멈추는 곳은?';
                const start = rotation, end = GogoGameMath.wheelTarget(start, index, eligible.length), started = performance.now();
                if (!calm) await new Promise((resolve, reject) => {
                    const abort = () => { stopFrame(); reject(new DOMException('Cancelled', 'AbortError')); };
                    signal.addEventListener('abort', abort, { once: true });
                    const decelerate = time => {
                        const t = Math.min((time - started) / 3600, 1); rotation = start + (end - start) * (1 - (1 - t) ** 4); paintWheel();
                        if (t < 1) frame = requestAnimationFrame(decelerate);
                        else { signal.removeEventListener('abort', abort); resolve(); }
                    }; frame = requestAnimationFrame(decelerate);
                });
                rotation = end; paintWheel(); wheelPhase = 'done'; $('.wheel-machine').classList.remove('spinning');
                $('#roulette-phase').textContent = 'YOUR TICKET IS READY'; $('#roulette-feedback').textContent = outcome.provinceName + ' 당첨! 여행지를 연결하고 있어요.';
                const next = await bridge.recommend('ROULETTE', { rouletteToken: outcome.rouletteToken }); signal.throwIfAborted();
                await pause(650, signal); $('#spin-wheel').textContent = '게임 결과 다시 보기 →'; return next;
            });
        }
    }
    function renderDeck() {
        selectedCard = null; tarotRevealed = false; completed = null;
        const random = () => crypto.getRandomValues(new Uint32Array(1))[0] / 4294967296;
        const cards = GogoGameMath.shuffle(Object.keys(bridge.getCatalog().cards), random);
        $('#tarot-deck').replaceChildren();
        cards.forEach((id, i) => {
            const card = element('button', 'tarot-pick'); card.dataset.card = id; card.style.setProperty('--slot', i); card.style.setProperty('--tilt', (i - 3.5) * 3 + 'deg');
            card.setAttribute('aria-label', (i + 1) + '번째 타로 카드 선택'); card.setAttribute('aria-pressed', 'false');
            const inner = element('span', 'tarot-inner'), back = element('span', 'tarot-back'), front = element('span', 'tarot-front');
            back.append(element('small', '', 'GOGO ORACLE'), element('b', '', '✧'), element('i', '', String(i + 1).padStart(2, '0')));
            front.append(element('small', '', 'YOUR JOURNEY'), element('b', '', cardArt[id]?.[0] || '✧'), element('strong', '', bridge.getCatalog().cards[id]));
            front.setAttribute('aria-hidden', 'true'); back.setAttribute('aria-hidden', 'true'); inner.append(back, front); card.append(inner); $('#tarot-deck').append(card);
        });
        $('#tarot-deck').classList.remove('has-choice');
        $('#reveal-tarot').textContent = '한 장을 골라주세요 ✧'; $('#tarot-feedback').textContent = '카드를 섞거나, 지금 마음이 가는 한 장을 골라주세요.';
        $('#tarot-step').textContent = '01 SHUFFLE — 02 PICK — 03 REVEAL'; sync();
    }
    async function shuffleDeck() {
        if (locked || !bridge.isReady()) return;
        locked = true; const signal = lifetime.signal, version = epoch; sync(); tone(420, .12);
        $('#tarot-feedback').textContent = '여덟 가지 여행의 운명을 섞는 중…';
        try {
            await Promise.all($$('.tarot-pick').map((card, i) => animate(card, [{ transform: 'rotate(0)' }, { transform: 'translateX(' + (3.5 - i) * 70 + 'px) rotate(' + i * 5 + 'deg) scale(.85)' }, { transform: 'rotate(0)' }], { duration: 700, easing: 'ease-in-out' }, signal)));
            signal.throwIfAborted(); renderDeck(); $('#tarot-feedback').textContent = '새롭게 섞었어요. 당신을 부르는 카드는 어떤 건가요?';
        } catch (error) { if (!signal.aborted) $('#tarot-feedback').textContent = '다시 섞어주세요.'; }
        finally { if (version === epoch) { locked = false; sync(); } }
    }
    function pickCard(card) {
        if (locked || tarotRevealed) return;
        selectedCard = card.dataset.card; tone(620, .08);
        $$('.tarot-pick').forEach(b => { b.classList.toggle('selected', b === card); b.setAttribute('aria-pressed', b === card); });
        $('#tarot-deck').classList.add('has-choice'); $('#reveal-tarot').textContent = '이 카드 펼치기 ✧';
        $('#tarot-feedback').textContent = '한 장을 골랐어요. 준비되면 카드를 펼쳐보세요.'; $('#tarot-step').textContent = '✓ SHUFFLE — ✓ PICK — 03 REVEAL'; sync();
    }
    function revealCard() {
        if (!selectedCard || locked) return;
        if (completed) { reveal(completed); return; }
        play('#tarot-feedback', async signal => {
            const card = $$('.tarot-pick').find(b => b.dataset.card === selectedCard); tarotRevealed = true;
            card.classList.add('flipped'); card.setAttribute('aria-label', bridge.getCatalog().cards[selectedCard] + ' 카드');
            $('#tarot-feedback').textContent = bridge.getCatalog().cards[selectedCard] + ' · ' + cardArt[selectedCard]?.[1];
            $('#tarot-step').textContent = '✓ SHUFFLE — ✓ PICK — ✓ REVEAL'; tone(740, .2);
            await pause(1400, signal);
            const next = await bridge.recommend('TAROT', { cardId: selectedCard }); signal.throwIfAborted();
            $('#reveal-tarot').textContent = '카드 결과 다시 보기 →'; return next;
        });
    }
    function renderQuiz() {
        const [question, a, b] = bridge.questions[quizIndex];
        $('#quiz-title').textContent = question; $('#answer-a').textContent = a; $('#answer-b').textContent = b;
        $('#quiz-scene').textContent = scenes[quizIndex]; $('#quiz-chapter').textContent = 'CHAPTER 0' + (Math.floor(quizIndex / 3) + 1) + ' · ' + chapters[Math.floor(quizIndex / 3)];
        $('#quiz-progress-text').textContent = (quizIndex + 1) + ' / 12'; $('#quiz-progress').value = answers.filter(Boolean).length;
        $('#choice-art-a').textContent = glyphs[quizIndex][0]; $('#choice-art-b').textContent = glyphs[quizIndex][1];
        $('#story-traveler').style.left = (5 + quizIndex / 11 * 82) + '%';
        $('#story-trail').replaceChildren(...Array.from({ length: 12 }, (_, i) => element('i', i < quizIndex ? 'passed' : i === quizIndex ? 'here' : '')));
        $$('.story-answer').forEach(button => {
            const checked = button.dataset.answer === answers[quizIndex]; button.setAttribute('aria-pressed', checked);
            button.querySelector('.choice-check').textContent = checked ? '선택했어요 ✓' : '선택하기 ↗';
        });
        $('#quiz-next').textContent = quizIndex === 11 ? '나의 여행 캐릭터 만나기 ✳' : '다음 장면으로 →';
        $('#quiz-feedback').textContent = answers[quizIndex] ? '이 선택으로 이야기를 이어갈까요?' : '더 마음이 가는 이야기를 골라주세요.'; sync();
    }
    function answerQuiz(value) {
        if (locked) return; completed = null; answers[quizIndex] = value; tone(520 + quizIndex * 24); renderQuiz();
    }
    function nextQuiz() {
        if (locked || !answers[quizIndex]) return;
        if (quizIndex < 11) { quizIndex++; renderQuiz(); $('#quiz-title').focus({ preventScroll: true }); }
        else if (completed) reveal(completed);
        else play('#quiz-feedback', async signal => {
            $('#quiz-feedback').textContent = '열두 번의 선택을 모아 여행 캐릭터를 완성하고 있어요…';
            const next = await bridge.recommend('MBTI', { answers: [...answers] }); signal.throwIfAborted();
            await pause(700, signal); return next;
        });
    }
    function refresh() {
        if (wheelPhase === 'idle') renderWheel(areas());
        if (!$('#tarot-deck').childElementCount) renderDeck(); sync();
    }
    function resetCurrent() {
        completed = null;
        if (current === 'roulette') resetWheel();
        if (current === 'tarot') renderDeck();
        if (current === 'mbti') { answers = []; quizIndex = 0; renderQuiz(); }
    }
    function enter(screen) {
        if (screen === current) return;
        epoch++; lifetime.abort(); lifetime = new AbortController(); stopFrame(); locked = false; completed = null;
        if (dialog.open) dialog.close(); current = screen;
        wheelPhase = 'idle';
        if (screen === 'roulette') resetWheel();
        if (screen === 'tarot') renderDeck();
        if (screen === 'mbti') renderQuiz();
        sync();
    }
    $('#spin-wheel').addEventListener('click', spin);
    $('#shuffle-tarot').addEventListener('click', shuffleDeck);
    $('#tarot-deck').addEventListener('click', event => { const card = event.target.closest('[data-card]'); if (card) pickCard(card); });
    $('#reveal-tarot').addEventListener('click', revealCard);
    $$('.story-answer').forEach(button => button.addEventListener('click', () => answerQuiz(button.dataset.answer)));
    $('#quiz-back').addEventListener('click', () => { if (!locked && quizIndex > 0) { quizIndex--; completed = null; renderQuiz(); } });
    $('#quiz-next').addEventListener('click', nextQuiz);
    $('#game-reveal-go').addEventListener('click', () => { dialog.close(); bridge.go('result'); });
    $('#game-reveal-close').addEventListener('click', () => dialog.close());
    $('#game-reveal-replay').addEventListener('click', () => { dialog.close(); resetCurrent(); });
    $$('[data-sound]').forEach(button => button.addEventListener('click', () => { sound = !sound; tone(); settings(); }));
    $$('[data-calm]').forEach(button => button.addEventListener('click', () => { calm = !calm; settings(); }));
    document.addEventListener('keydown', event => {
        if (event.repeat || event.ctrlKey || event.altKey || event.metaKey || dialog.open || !games.includes(current)) return;
        if (event.target.closest('button, a, input, select, textarea, [contenteditable]')) return;
        if (event.code === 'Space' && current === 'roulette') { event.preventDefault(); spin(); }
        if (current === 'mbti' && ['1','2'].includes(event.key)) { event.preventDefault(); answerQuiz(event.key === '1' ? 'A' : 'B'); }
    });
    const confetti = $('.reveal-confetti');
    for (let i = 0; i < 16; i++) { const piece = element('i', ''); piece.style.setProperty('--i', i); confetti.append(piece); }
    settings();
    return { enter, refresh, reset: () => { answers = []; quizIndex = 0; resetCurrent(); } };
};
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              
