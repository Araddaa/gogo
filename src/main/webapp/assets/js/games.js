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
    function quizQuestionIndices(poolSize, random = Math.random) {
        if (!Number.isInteger(poolSize) || poolSize < 12 || poolSize % 4 !== 0) throw new RangeError('Invalid quiz question pool');
        const perAxis = poolSize / 4;
        return Array.from({ length: 4 }, (_, axis) => shuffle(Array.from({ length: perAxis }, (_, offset) => axis * perAxis + offset), random).slice(0, 3)).flat();
    }
    function characterSpritePosition(type) {
        const order = ['ESTJ','ESTP','ESFJ','ESFP','ENTJ','ENTP','ENFJ','ENFP','ISTJ','ISTP','ISFJ','ISFP','INTJ','INTP','INFJ','INFP'];
        const index = order.indexOf(type);
        // Generated sheet has taller gaps after labels; offset each row to avoid the previous row's label.
        return index < 0 ? null : `${(index % 4) * 100 / 3}% ${[0,37,74,105][Math.floor(index / 4)]}%`;
    }
    return { mod, wheelTarget, shuffle, quizQuestionIndices, characterSpritePosition };
})();
if (typeof module !== 'undefined' && module.exports) module.exports = GogoGameMath;

if (typeof window !== 'undefined') window.createGogoArcade = function (bridge) {
    const $ = selector => document.querySelector(selector);
    const $$ = selector => [...document.querySelectorAll(selector)];
    const games = ['roulette', 'mbti']; // 다트·타로는 서버 렌더링 페이지(/dart, /tarot)
    const colors = ['#e6ee94','#f6ab8e','#acbddf','#f4d27c','#a0c7ab','#d9b3d4'];
    const chapters = ['여행의 시작', '새로운 발견', '뜻밖의 갈림길', '나만의 여행법'];
    const scenes = ['낯선 곳으로 떠난 첫날','주말 여행의 초대장','처음 만난 동네','여행자들의 저녁','함께 혹은 혼자 보는 풍경','다음 목적지를 고르는 시간','집으로 보내는 엽서','우연히 발견한 장소','오래된 건물 앞에서','기억을 남기는 한 페이지','예상 밖의 소나기','친구에게 보내는 여행 편지','두 갈래 길 앞에서','서로 다른 목적지','친구의 마음이 흐린 날','출발 전날, 가방 앞에서','계획에 없던 골목 입구','나에게 편안한 하루','한 끼를 기다리는 시간','여행의 마지막 두 시간'];
    const glyphs = [['☀','☾'],['✺','♧'],['▥','⌁'],['☕','☾'],['♡','✧'],['⌖','✧'],['◉','✎'],['▤','✦'],['▥','✧'],['▤','✎'],['↗','♡'],['▦','✉'],['⌚','♡'],['⌖','♡'],['↗','♡'],['▣','✺'],['→','⌁'],['▤','≋'],['⌚','☕'],['▣','⌁']];
    const questionCount = 12, questionsPerChapter = 3;
    let quizQuestionIndices = GogoGameMath.quizQuestionIndices(bridge.questions.length);
    const characterNotes = {
        ESTJ: '차근차근 걸은 거리 끝에서, 도시가 품은 이야기를 발견해요.',
        ESTP: '일단 걸어볼까요? 뜻밖의 골목과 시원한 바다가 당신을 기다려요.',
        ESFJ: '함께 먹은 한 끼와 나눈 웃음이, 그 도시를 오래 기억하게 해요.',
        ESFP: '좋은 사람, 맛있는 한 입, 우연히 만난 풍경. 오늘을 가득 즐겨요.',
        ENTJ: '보고 싶었던 풍경을 하나씩 만나며, 나만의 여행 지도를 완성해요.',
        ENTP: '익숙한 길 너머가 궁금한 당신. 새로운 풍경이 다음 이야기가 돼요.',
        ENFJ: '함께 걷고 함께 맛보는 순간, 평범한 하루도 특별한 여행이 돼요.',
        ENFP: '마음에 드는 카페 하나로도 충분해요. 그 길에서 또 다른 설렘을 찾아요.',
        ISTJ: '오래된 거리와 조용한 이야기 사이, 나의 속도로 쉬어 가요.',
        ISTP: '파도 소리에 귀 기울이며, 오늘은 조금 느슨하게 흘러가도 좋아요.',
        ISFJ: '따뜻한 한 끼와 익숙한 다정함. 여행에서도 작은 안심을 발견해요.',
        ISFP: '작은 카페의 창가처럼, 마음이 머무는 곳이 오늘의 목적지예요.',
        INTJ: '숲길을 따라 천천히 읽어 내려가는 풍경. 깊이 남는 여행을 좋아해요.',
        INTP: '숲과 바다 사이에서 잠깐 길을 벗어나도 좋아요. 새로운 생각이 기다려요.',
        INFJ: '아름다운 풍경과 정성스러운 한 끼. 마음에 남을 장면을 모아가요.',
        INFP: '서두르지 않아도 괜찮아요. 초록빛 풍경 속에서 나만의 쉼표를 찾아요.'
    };
    const characterTraits = { E: '함께하는 활기', I: '나만의 여유', S: '눈앞의 발견', N: '새로운 상상', T: '차분한 판단', F: '마음의 울림', J: '계획의 편안함', P: '우연의 즐거움' };
    let current = '', epoch = 0, lifetime = new AbortController(), frame = 0;
    let locked = false, sound = false, calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
    let audio = null, lastTone = 0, lastWheelIndex = -1, completed = null;
    let wheelPhase = 'idle', rotation = 0, wheelAreas = [];
    let answers = [], quizIndex = 0, paintedQuizIndex = -1, quizAnimation = null;
    const dialog = $('#game-reveal');

    function element(tag, className, text) {
        const el = document.createElement(tag); el.className = className;
        if (text !== undefined) el.textContent = text; return el;
    }
    function provinces() {
        const c = bridge.getCondition();
        return bridge.getCatalog().provinces.filter(p => (!c.provinceCode || c.provinceCode === p.code) && !(c.excludedProvinceCodes || []).includes(p.code));
    }
    function districtMode() { return Boolean(bridge.getCondition().provinceCode); }
    function wheelSlices() {
        if (!districtMode()) return provinces();
        const province = bridge.getCondition().provinceCode;
        return (bridge.getCatalog().districts || []).filter(d => d.provinceCode === province).slice().sort((a, b) => a.code.localeCompare(b.code));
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
        if (calm) quizAnimation?.cancel();
        $$('[data-sound]').forEach(b => { b.textContent = sound ? '소리 ON' : '소리 OFF'; b.setAttribute('aria-pressed', sound); });
        $$('[data-calm]').forEach(b => { b.setAttribute('aria-pressed', calm); b.textContent = calm ? '동작 줄임 ON' : '동작 줄이기'; b.disabled = locked || wheelPhase === 'spinning'; });
    }
    function sync() {
        const allowed = current === 'roulette' ? wheelSlices() : provinces(), loaded = bridge.isReady();
        $('#spin-wheel').disabled = locked || !loaded || !allowed.length;
        $$('.story-answer').forEach(b => { b.disabled = locked; });
        $('#quiz-back').disabled = locked || quizIndex === 0;
        $('#quiz-next').disabled = locked || !answers[quizIndex] || !loaded;
        $('#quiz-next').textContent = locked && current === 'mbti' ? '여행 캐릭터를 찾고 있어요…' : quizIndex === questionCount - 1 ? '나의 여행 캐릭터 만나기 ✳' : '다음 장면으로 →';
        $('.story-shell').setAttribute('aria-busy', locked && current === 'mbti');
        settings();
    }
    function available(feedback) {
        if (!bridge.isReady()) { $(feedback).textContent = '서버에 연결 중이에요. 잠시 후 다시 시도해 주세요.'; return false; }
        const slices = current === 'roulette' ? wheelSlices() : provinces();
        if (!slices.length) { $(feedback).textContent = current === 'roulette' && districtMode() ? '이 시·도에서 돌릴 시·군·구가 없어요. 여행 조건을 바꿔주세요.' : '남아 있는 지역이 없어요. 여행 조건에서 제외 지역을 바꿔주세요.'; return false; }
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
            $(feedback).textContent = error.message;
        } finally { if (version === epoch) { locked = false; sync(); } }
    }
    function reveal(next) {
        const summary = next.gameSummary, top = next.candidates[0];
        const province = summary.districtName || summary.provinceName || top.provinceName || '새로운 여행';
        let title = province + ', 도착!', description = '당신의 다음 목적지가 정해졌어요.', symbol = '↗';
        if (next.gameType === 'TAROT') { title = summary.cardName; description = cardArt[summary.cardId]?.[1] || '오늘의 카드가 이끄는 여행'; symbol = cardArt[summary.cardId]?.[0] || '✧'; }
        const isMbti = next.gameType === 'MBTI';
        dialog.classList.toggle('is-mbti-reveal', isMbti);
        $('#mbti-character-detail').hidden = !isMbti;
        $('#mbti-character-traits').replaceChildren();
        if (isMbti) {
            title = bridge.travelCharacters[summary.mbtiType] || '나만의 여행을 찾는 여행자';
            description = characterNotes[summary.mbtiType] || '당신의 선택이 가리킨 풍경이에요. 그 분위기를 닮은 여행지를 만나보세요.';
            symbol = { S: '☀', N: '✳' }[summary.mbtiType?.[1]] || '✳';
            if (/^[EI][SN][TF][JP]$/.test(summary.mbtiType || '')) {
                $('#mbti-character-traits').replaceChildren(...[...summary.mbtiType].map(letter => element('span', 'character-trait', characterTraits[letter])));
            }
        }
        $('#game-reveal-title').textContent = title;
        $('#game-reveal-description').textContent = description;
        $('#game-reveal-symbol').textContent = symbol;
        const characterArt = $('#game-reveal-symbol');
        const spritePosition = isMbti ? GogoGameMath.characterSpritePosition(summary.mbtiType) : null;
        characterArt.classList.toggle('has-character-image', Boolean(spritePosition));
        characterArt.style.backgroundPosition = spritePosition || '';
        if (spritePosition) {
            characterArt.textContent = '';
            characterArt.removeAttribute('aria-hidden');
            characterArt.setAttribute('role','img');
            characterArt.setAttribute('aria-label',summary.mbtiType+' · '+title+' 캐릭터');
        } else {
            characterArt.setAttribute('aria-hidden','true');
            characterArt.removeAttribute('role');
            characterArt.removeAttribute('aria-label');
        }
        $('#game-reveal-eyebrow').textContent = next.gameType === 'MBTI' ? summary.mbtiType + ' · YOUR TRAVEL CHARACTER' : next.gameType === 'TAROT' ? 'YOUR TRAVEL CARD' : 'DESTINATION UNLOCKED';
        $('#game-reveal-detail').textContent = next.candidates.length > 1 ? top.name + ' 외 ' + (next.candidates.length - 1) + '곳의 여행지를 확인해 보세요.' : top.name + ' 여행지를 확인해 보세요.';
        if (!dialog.open) dialog.showModal();
        $('#game-reveal-go').focus();
    }
    function sliceName(name) {
        const local = String(name).replace(/^.+시\s+/, '');
        return local || name;
    }
    function renderWheel(provinces) {
        wheelAreas = provinces; const total = provinces.length, wheel = $('#wheel'); wheel.replaceChildren();
        const spoke = districtMode();
        wheel.classList.toggle('spoke-labels', spoke);
        wheel.style.setProperty('--count', total || 1);
        provinces.forEach((p, i) => {
            const label = element('span', 'wheel-label');
            label.style.setProperty('--angle', ((i + .5) * 360 / total) + 'deg');
            label.setAttribute('aria-label', p.name);
            if (spoke) label.append(element('b', '', sliceName(p.name)));
            else label.textContent = p.name;
            wheel.append(label);
        });
        wheel.style.background = total ? 'conic-gradient(' + provinces.map((_, i) => colors[i % colors.length] + ' ' + i * 360 / total + 'deg ' + (i + 1) * 360 / total + 'deg').join(',') + ')' : '#e6ded0';
        wheel.classList.toggle('many-regions', total > 10);
        wheel.classList.toggle('dense-regions', total > 22);
        $('#wheel-count').textContent = total + (districtMode() ? ' DISTRICTS' : ' DESTINATIONS');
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
        stopFrame(); wheelPhase = 'idle'; completed = null; rotation = 0; renderWheel(wheelSlices()); paintWheel();
        $('#roulette-destination').textContent = districtMode() ? '어디로 갈까!' : '어디든 좋아!'; $('#roulette-phase').textContent = 'FEELING LUCKY?';
        $('#roulette-feedback').textContent = districtMode() ? '고른 시·도 안의 시·군·구를 돌립니다. 추천은 당첨 지역과 인접한 곳까지예요.' : '행운의 여행 티켓이 기다리고 있어요.';
        const disclaimer = $('#screen-roulette .arcade-disclaimer');
        if (disclaimer) disclaimer.innerHTML = districtMode() ? '고른 시·도 안의 시·군·구를 같은 확률로 추첨해요.<br>추천은 당첨 지역과 맞닿은 곳까지예요.' : '지역은 같은 확률로 무작위 추첨해요.<br>STOP 버튼은 감속을 시작합니다.';
        $('#spin-wheel').textContent = '룰렛 돌리기 ↻';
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
                const local = Array.isArray(outcome.candidateDistricts);
                const eligible = local ? outcome.candidateDistricts : bridge.getCatalog().provinces.filter(p => outcome.candidateProvinceCodes.includes(p.code));
                const index = eligible.findIndex(p => p.code === (local ? outcome.districtCode : outcome.provinceCode));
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
                const won = outcome.districtName || outcome.provinceName;
                $('#roulette-phase').textContent = 'YOUR TICKET IS READY';
                $('#roulette-feedback').textContent = local ? won + ' 당첨! 인접한 곳까지 여행지를 연결하고 있어요.' : won + ' 당첨! 여행지를 연결하고 있어요.';
                const next = await bridge.recommend('ROULETTE', { rouletteToken: outcome.rouletteToken }); signal.throwIfAborted();
                await pause(650, signal); $('#spin-wheel').textContent = '게임 결과 다시 보기 →'; return next;
            });
        }
    }
    function renderQuiz() {
        const poolIndex = quizQuestionIndices[quizIndex];
        const [question, a, b] = bridge.questions[poolIndex];
        $('#quiz-title').textContent = question; $('#answer-a').textContent = a; $('#answer-b').textContent = b;
        const chapterIndex = Math.floor(quizIndex / questionsPerChapter);
        $('#quiz-scene').textContent = scenes[poolIndex]; $('#quiz-chapter').textContent = 'CHAPTER 0' + (chapterIndex + 1) + ' · ' + chapters[chapterIndex];
        $('#quiz-progress-text').textContent = (quizIndex + 1) + ' / ' + questionCount; $('#quiz-progress').max = questionCount; $('#quiz-progress').value = answers.filter(Boolean).length;
        $('#quiz-answered').textContent = answers.filter(Boolean).length + '장면 기록';
        $('#quiz-number').textContent = String(quizIndex + 1).padStart(2, '0');
        $('#screen-mbti').dataset.chapter = chapterIndex;
        $$('.journal-chapters [data-chapter]').forEach(item => {
            const chapter = Number(item.dataset.chapter), active = chapter === chapterIndex;
            item.classList.toggle('is-current', active);
            item.classList.toggle('is-complete', Array.from({ length: questionsPerChapter }, (_, offset) => Boolean(answers[chapter * questionsPerChapter + offset])).every(Boolean));
            if (active) item.setAttribute('aria-current', 'step'); else item.removeAttribute('aria-current');
        });
        if (paintedQuizIndex !== quizIndex) {
            quizAnimation?.cancel();
            if (!calm) quizAnimation = $('#quiz-page').animate([{ opacity: 0, transform: 'translateY(12px)' }, { opacity: 1, transform: 'translateY(0)' }], { duration: 320, easing: 'ease-out' });
            paintedQuizIndex = quizIndex;
        }
        $('#choice-art-a').textContent = glyphs[poolIndex][0]; $('#choice-art-b').textContent = glyphs[poolIndex][1];
        $('#story-traveler').style.left = (5 + quizIndex / (questionCount - 1) * 82) + '%';
        $('#story-trail').replaceChildren(...Array.from({ length: questionCount }, (_, i) => element('i', i < quizIndex ? 'passed' : i === quizIndex ? 'here' : '')));
        $$('.story-answer').forEach(button => {
            const checked = button.dataset.answer === answers[quizIndex]; button.setAttribute('aria-pressed', checked);
            button.querySelector('.choice-check').textContent = checked ? '선택했어요 ✓' : '선택하기 ↗';
        });
        $('#quiz-next').textContent = quizIndex === questionCount - 1 ? '나의 여행 캐릭터 만나기 ✳' : '다음 장면으로 →';
        $('#quiz-feedback').textContent = answers[quizIndex] ? '이 선택으로 이야기를 이어갈까요?' : '더 마음이 가는 이야기를 골라주세요.'; sync();
    }
    function answerQuiz(value) {
        if (locked) return; completed = null; answers[quizIndex] = value; tone(520 + quizIndex * 24); renderQuiz();
    }
    function nextQuiz() {
        if (locked || !answers[quizIndex]) return;
        if (quizIndex < questionCount - 1) { quizIndex++; renderQuiz(); $('#quiz-title').focus({ preventScroll: true }); }
        else if (completed) reveal(completed);
        else play('#quiz-feedback', async signal => {
            $('#quiz-feedback').textContent = questionCount + '번의 선택을 모아 여행 캐릭터를 완성하고 있어요…';
            const next = await bridge.recommend('MBTI', { answers: [...answers] }); signal.throwIfAborted();
            await pause(700, signal); return next;
        });
    }
    function refresh() {
        if (wheelPhase === 'idle') renderWheel(wheelSlices()); sync();
    }
    function resetCurrent() {
        completed = null;
        if (current === 'roulette') resetWheel();
        if (current === 'mbti') { resetQuiz(); renderQuiz(); }
    }
    function resetQuiz() {
        answers = []; quizIndex = 0; paintedQuizIndex = -1;
        quizQuestionIndices = GogoGameMath.quizQuestionIndices(bridge.questions.length);
    }
    function enter(screen) {
        if (screen === current) return;
        epoch++; lifetime.abort(); lifetime = new AbortController(); stopFrame(); locked = false; completed = null;
        quizAnimation?.cancel(); paintedQuizIndex = -1;
        if (dialog.open) dialog.close(); current = screen;
        wheelPhase = 'idle';
        if (screen === 'roulette') resetWheel();
        if (screen === 'mbti') renderQuiz();
        sync();
    }
    $('#spin-wheel').addEventListener('click', spin);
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
    return { enter, refresh, reset: () => { if (current === 'mbti') resetCurrent(); else { resetQuiz(); resetCurrent(); } } };
};
