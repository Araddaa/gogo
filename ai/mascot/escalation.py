"""Second opinion from a larger local model (Qwen3-4B Q4_K_M, base, llama.cpp :8086) for open questions.
The 1.7B LoRA keeps the character voice for everyday chat; imagination and empathy questions go to
the 4B first, and any other chat reaches it only when the 1.7B reply is weak or rejected. Without the model file the
service runs exactly as before (2026-10-12 evaluation: 4B answered most imagination and memory questions the 1.7B missed).
With "mode": "all" in escalation-model.json, every chat question that reaches a model goes to the 4B first and the
1.7B is the fallback; recommendations keep using the 1.7B LoRA."""
import json
import re
from pathlib import Path
from conversation_context import describe
from question_scope import imagination

CONFIG = Path(__file__).resolve().parents[1] / 'escalation-model.json'

SYSTEM = '''너는 국내 여행 서비스 gogo의 캐릭터 감감이야. 구름처럼 하얀 몸, 새싹 머리, 민트색 가방, 노란 별 친구가 있어. 사용자는 너와 이야기하는 친구야.
규칙:
- 친근한 반말로 1~2문장만 답해. 존댓말(~요, ~니다)은 쓰지 마.
- 질문의 핵심에 바로 답해. 되묻거나 사용자 말을 따라 하지 마.
- 상상 질문에는 현실성을 따지지 말고 구체적이고 재미있는 상상 하나를 말해.
- 공감을 원하면 조언이나 해결책, 여행 추천 없이 마음을 알아주는 말만 해.
- 사실 질문은 정확하게 답하고, 확실하지 않으면 모른다고 해.
- 사용자가 여행 이야기를 꺼내지 않았으면 여행이나 사이트 기능을 권하지 마.
- 실제 장소·가게 이름, 운영시간, 가격을 지어내지 마. 검색·예약·저장을 했다고 말하지 마.
- 사용자가 자기 이름·물건·경험을 말하면 사용자의 것으로 받아들여. 네 것이라고 하거나 사용자 말투로 따라 하지 마.
- 앞의 대화에서 사용자가 말한 사실과 정정한 값을 기억해서 답해.'''

# Short examples in the character's voice; none of them is an evaluation question.
EXAMPLES = [('바람이 노래를 부르면 어떤 노래일까?', '휘이잉~ 하는 시원한 휘파람 노래일 것 같아! 나뭇잎들이 박수 치며 따라 부르겠지.'),
            ('시험을 망쳐서 속상해. 위로만 해줘.', '많이 속상했겠다. 열심히 준비한 만큼 더 아쉬웠을 거야.'),
            ('토마토는 과일이야, 채소야?', '식물학으로는 열매라서 과일이지만, 요리할 때는 보통 채소처럼 써.')]


def config():
    """The escalation model, when its file is present; otherwise None and the 1.7B path runs alone."""
    try:
        value = json.loads(CONFIG.read_text(encoding='utf-8'))
    except (OSError, ValueError):
        return None
    if not str(value.get('endpoint', '')).startswith('http://127.0.0.1:'):
        return None
    if not (CONFIG.parent / value.get('model', '')).is_file():
        return None
    return value


def route(message):
    """True for questions the 4B answers first: imagination or a request for empathy. General-knowledge questions stay on
    the 1.7B (the 4B was not more accurate on them) and reach the 4B only when the 1.7B reply is weak or rejected."""
    text = re.sub(r'\s+', '', message)
    if re.search(r'추천(?!(?:은|도)?(?:하지|말고|안해))|여행지|갈곳|가볼곳|맛집|루트|보관|로그인|게임|타로|룰렛|다트|배구|주의노트|후기', text):
        return False
    creative = imagination(text) or re.search(r'상상|엉뚱|웃기게|웃긴|재밌게|재미있게|농담', text) \
        or re.search(r'(?:다면|으면|면)\s*\S{0,8}\s*(?:누가|어떻게|뭐|무슨|어떤|어디|몇)', message)
    empathy = re.search(r'공감|위로|마음이무거|속상|서운|슬퍼|슬프|우울|외로|힘들어|다퉈|싸웠', text)
    about_gamgam = re.search(r'(?:^|[^가-힣])(?:너|넌|네|니)(?=\s|가|는|의|도|$)|감감', message)
    return bool((creative or empathy) and not (about_gamgam and not creative))


def weak(reply, message):
    """A reply that does not answer: asks back, narrates in the third person, only hedges, or restates the question."""
    said = re.sub(r'[\s.,!?~…]', '', reply)
    asked = re.sub(r'[\s.,!?~…]', '', message)
    if re.search(r'[?？]\s*$', reply) and not re.search(r'안녕|반가', message):
        return True
    if re.search(r'^\s*감감(?:은|이|는)\s', reply) or re.search(r'(?:했다|한다|질문한다|말했다)[.!]?\s*$', reply):
        return True
    if len(said) < 30 and re.search(r'(?:있겠지|수도있어|않나|모르겠어)$', said):
        return True
    # Only a near-verbatim echo: "삼각형에는 변이 세 개 있어" reuses the question's words but answers it.
    if said and len(said) < 45 and sum(c in asked for c in said) / len(said) >= .95:
        return True
    return False


def foreign(reply, message):
    """Latin words the user did not use ("그렇게 힘들었나 looking~"): the 4B sometimes slips out of Korean."""
    return any(word.lower() not in message.lower() for word in re.findall(r'[A-Za-z]{3,}', reply))


def advice_push(reply, message):
    """Advice after the user asked only for empathy ("조언 말고 공감만 해줘" → "손을 내미는 게 최고야")."""
    text = re.sub(r'\s+', '', message)
    declined = re.search(r'조언(?:은|도)?(?:말고|하지|빼)|해결(?:책|방법)?(?:은|도)?(?:말고|빼)|방법(?:은|도)?말고|대안(?:은|도)?말고|공감만|위로만|들어만|들어줘', text)
    return bool(declined and re.search(r'(?:게|것이)\s*(?:최고|좋아|좋을|나아|중요)|해\s*봐|해보는|하면\s*좋|해야|하는\s*게\s*어때|추천|시도해', reply))


def travel_push(reply, message):
    """A trip suggestion after the user asked to leave travel out ("여행 얘기 말고 그냥 들어줘")."""
    text = re.sub(r'\s+', '', message)
    declined = re.search(r'여행(?:얘기|이야기)?(?:은|는)?말고|여행(?:얘기|이야기)?(?:하지|꺼내지)|추천(?:은|도)?(?:하지|말고)|대안(?:은|도)?말고|방법(?:은|도)?말고|조언(?:은|도)?말고', text)
    return bool(declined and re.search(r'여행|가자|떠나|놀러|가볼|가고싶은곳|추천|해\s*봐|해보는\s*건', reply))


def formal(reply):
    """존댓말 sentence endings, out of character for Gamgam."""
    return bool(re.search(r'(?:요|니다|세요|죠)[.!?~]*(?:\s|$)', reply))


def every_chat(profile):
    """mode "all" (2026-10-13, option 1): every chat question that reaches a model goes to the 4B first."""
    return bool(profile) and profile.get('mode') == 'all'


def messages(message, history, facts=None, state=None):
    system = SYSTEM + '\n' + describe(message, history)
    if facts:
        system += '\n확인된 정보: ' + json.dumps(facts, ensure_ascii=False)
    if state:
        system += '\n서버에 보존된 사용자 조건: ' + json.dumps(state, ensure_ascii=False)
    system += '\n실시간 검색, 위치 조회, 저장, 예약을 실행할 도구가 없어. 실행했다고 주장하지 마. 최신 사실은 모른다고 밝혀.'
    rows = [{'role': 'system', 'content': system}]
    for question, answer in EXAMPLES:
        rows += [{'role': 'user', 'content': question}, {'role': 'assistant', 'content': answer}]
    rows += [{'role': row['role'], 'content': row['content']} for row in history[-6:]]
    rows.append({'role': 'user', 'content': message.strip()})
    return rows
