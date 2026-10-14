"""Explicit output formats ("정확히 세 개만 번호 목록으로", "두 줄짜리 시", "한 문장으로", "바나나라는 단어만").
The model writes only the content as JSON with exactly the requested number of items (llama.cpp json_schema),
and this module lays it out, so a 1.7B model cannot break the format (2026-10-12 evaluation)."""
import json
import re

COUNT = {'한': 1, '하나': 1, '두': 2, '둘': 2, '세': 3, '셋': 3, '네': 4, '넷': 4, '다섯': 5}
COUNT_WORD = r'(\d|한|하나|두|둘|세|셋|네|넷|다섯)'


def count(token):
    return int(token) if token.isdigit() else COUNT[token]


SEPARATORS = ((r'띄어쓰기|공백|빈칸|띄어서', ' '), (r'쉼표|콤마', ', '), (r'슬래시|/', '/'), (r'줄바꿈|한줄에하나|줄마다|한줄씩', '\n'))


def literal_reply(message):
    """Output the user asked for word for word: "'고마워'라는 말만 그대로 출력해", "숫자 7만 출력해", "1부터 5까지 띄어서 써"."""
    text = re.sub(r'\s+', '', message)
    quoted = re.search(r"[‘'\"“]([^‘’'\"“”]{1,20})[’'\"”]\s*(?:이)?라는\s*(?:말|단어|글자|문장)?\s*(?:만|을|를)?\s*(?:그대로\s*)?(?:출력|써|적어|말해|대답|보여)", message)
    if quoted:
        return quoted.group(1).strip()
    number = re.search(r'(?:숫자|글자|단어)\s*([0-9A-Za-z가-힣]{1,10}?)\s*만\s*(?:그대로\s*)?(?:출력|써|적어|말해|보여)', message)
    if number and re.search(r'다른말없이|그것만|만출력|만써|만적어', text):
        return number.group(1)
    span = re.search(r'(\d{1,3})부터(\d{1,3})까지', text)
    if span and not re.search(r'번호|개만|가지', text) and re.search(r'써|적어|출력|나열|세어|말해', text):
        start, end = int(span.group(1)), int(span.group(2))
        if 0 < abs(end - start) < 30:
            step = 1 if end >= start else -1
            sep = next((s for pattern, s in SEPARATORS if re.search(pattern, text)), ' ')
            return sep.join(str(n) for n in range(start, end + step, step))
    return None


def spec(message):
    """The requested layout, or None. kind: word, list, sentences, lines, english."""
    text = re.sub(r'\s+', '', message)
    # The word right before 라는, read with the original spacing ("다른 말 없이 바나나라는 단어만").
    word = re.search(r'(?:^|\s)["“\']?([가-힣A-Za-z0-9]{1,12}?)["”\']?(?:이)?라는\s*(?:단어|말)만\s*(?:출력|써|말|보여)', message)
    if word:
        return {'kind': 'word', 'word': word.group(1)}
    # "인사말 안녕 두 글자만 출력해": the named word, when its length matches the requested letter count.
    letters = re.search(r'(?:^|\s)["“\']?([가-힣A-Za-z0-9]{1,8})["”\']?\s*' + COUNT_WORD + r'\s*글자만\s*(?:출력|써|말|보여)', message)
    if letters and len(letters.group(1)) == count(letters.group(2)):
        return {'kind': 'word', 'word': letters.group(1)}
    if re.search(r'영어단어하나(?:로|만)', text):
        return {'kind': 'english'}
    numbered = re.search(r'번호', text) and not re.search(r'번호(?:는|도|를)?(?:쓰지|붙이지|넣지|없이|빼)', text)
    style = ('json' if re.search(r'json|제이슨', text, re.I) else 'comma' if re.search(r'쉼표|콤마', text) else 'hyphen' if re.search(r'하이픈|대시', text) else 'slash' if re.search(r'슬래시|/', text)
             else 'star' if re.search(r'별표|\*', text) else 'number' if numbered else None)
    items = re.search(COUNT_WORD + r'(?:개|가지)(?:만)?', text)
    if items and (style or re.search(r'목록|리스트', text)):
        # "예시 과일은 쓰지 말고": the quoted examples are excluded from the answer.
        banned = re.findall(r'["“\'‘]([^"”\'’]{1,12})["”\'’]', message) if re.search(r'예시.{0,8}(?:쓰지|빼|말고|제외|말아)', text) else []
        return {'kind': 'list', 'n': count(items.group(1)), 'style': style or 'number', 'no_question': True, **({'banned': banned} if banned else {})}
    no_exclaim = bool(re.search(r'느낌표(?:는|를|도)?(?:쓰지|빼|없이|넣지|붙이지)', text))
    lines = re.search(COUNT_WORD + r'줄(?:짜리|만|로|으로)?', text)
    if lines and re.search(r'시|노래|문구|글|써', text):
        return {'kind': 'lines', 'n': count(lines.group(1)), 'no_question': True, **({'no_exclaim': True} if no_exclaim else {})}
    sentences = re.search(COUNT_WORD + r'문장(?:으로|만|로)?', text)
    if sentences:
        return {'kind': 'sentences', 'n': count(sentences.group(1)), 'no_question': bool(re.search(r'질문(?:은|도)?(?:하지|말|없이)|묻지', text)), **({'no_exclaim': True} if no_exclaim else {})}
    return None


def schema(request):
    if request['kind'] == 'english':
        return {'type': 'object', 'properties': {'word': {'type': 'string', 'pattern': '^[A-Za-z]{1,20}$'}}, 'required': ['word'], 'additionalProperties': False}
    n = request['n']
    longest = 30 if request['kind'] == 'list' else 70
    return {'type': 'object', 'properties': {'items': {'type': 'array', 'minItems': n, 'maxItems': n,
            'items': {'type': 'string', 'minLength': 1, 'maxLength': longest}}}, 'required': ['items'], 'additionalProperties': False}


def instruction(request):
    if request['kind'] == 'english':
        return '사용자가 말한 낱말을 영어 단어 하나로만 답해. JSON의 word에 영어 알파벳 단어 하나만 넣어.'
    n = request['n']
    what = {'list': f'요청한 항목을 정확히 {n}개, 각각 짧은 명사구로', 'lines': f'요청한 글을 정확히 {n}줄로, 줄마다 하나씩',
            'sentences': f'요청한 말을 정확히 {n}문장으로, 문장마다 하나씩'}[request['kind']]
    rules = ' 번호·기호·따옴표는 넣지 마.'
    if request['kind'] == 'list':
        rules += ' 실제 이름을 구체적으로 써. "과일1", "준비물 2" 같은 자리표시는 쓰지 마. 예: 동물 두 개 → {"items":["고양이","토끼"]}'
    else:
        rules += (' 너는 감감이고 사용자에게 직접 말해. 사용자 말을 따라 하거나 "~라고 말해", "~해줘"처럼 지시를 되풀이하지 말고, 질문하지 마.'
                  ' 예: "잘했다고 한 문장으로 말해줘" → {"items":["오늘 정말 잘했어!"]}')
    return f'{what} JSON 배열 items에 넣어.{rules}'


def clean(item):
    item = re.sub(r'^\s*(?:\d+[.)]|[-•*·])\s*', '', item).strip().strip('"“”\'')
    return re.sub(r'\s+', ' ', item)


def render(request, value, message):
    """The final reply, or None when the content is unusable (echo, a question, an instruction)."""
    if request['kind'] == 'english':
        word = value.get('word', '')
        return word.lower() if re.fullmatch(r'[A-Za-z]{1,20}', word) else None
    items = [clean(re.sub(r'[\U0001F300-\U0001FAFF☀-➿]', '', x)) for x in value.get('items', []) if isinstance(x, str)]
    if request.get('no_exclaim'):
        items = [re.sub(r'!+', '.', x) for x in items]
    if request['kind'] == 'sentences':
        # "안녕하세요! 감감이야!" in one slot: keep its first sentence so the total stays at n.
        items = [re.match(r'.+?[.!?~]+(?=\s|$)|.+', x).group().strip() for x in items]
    if len(items) != request['n'] or any(not x for x in items) or len(set(items)) != len(items):
        return None
    if any(x in request.get('banned', []) for x in items):
        return None
    # The 4B sometimes slips into Chinese or Japanese ("가을 여행, 따뜻한 커피, 落叶").
    if not re.search(r'한자|일본어|중국어|번역', message) and any(re.search(r'[぀-ヿ㐀-鿿]', x) for x in items):
        return None
    asked = re.sub(r'[\s.,!?~]', '', message)
    # The user's own clauses ("취업에 성공했어"): repeating one is speaking in the user's voice.
    clauses = [re.sub(r'[\s,~]', '', c) for c in re.split(r'[.!?]', message) if len(re.sub(r'\s', '', c)) >= 5]
    for x in items:
        said = re.sub(r'[\s.,!?~]', '', x)
        if len(said) >= 6 and (said in asked or asked in said):
            return None  # repeated the request
        if any(clause in said for clause in clauses):
            return None
        if re.search(r'\d$', said) or re.fullmatch(r'(?:항목|예시|내용|단어|과일|준비물|취미)\s*\d*', x):
            return None  # a placeholder, not content
        if request['kind'] == 'sentences' and len(re.findall(r'[.!?]', x.rstrip('.!?~ 🌟✨😊'))) > 0:
            return None  # several sentences in one item: the count would be wrong
        if request['kind'] == 'sentences' and re.search(r'(?:해|말해|인사해|알려)\s*(?:주세요|줘)', x):
            return None  # asks the user to do something instead of saying it
    # The reply must do what was asked: congratulate, comfort, greet.
    for asked_for, words in ((r'축하', r'축하|잘됐|잘했|해냈|대단|멋져|멋있|기뻐|최고'), (r'위로|응원|수고', r'괜찮|힘내|수고|잘했|응원|애썼|고생|쉬어'),
                             (r'인사', r'안녕|반가|좋은|만나')):
        if re.search(asked_for, asked) and request['kind'] == 'sentences' and not re.search(words, ''.join(items)):
            return None
        if request.get('no_question') and re.search(r'[?？]', x):
            return None
        if request['kind'] != 'list' and re.search(r'(?:라고|다고)\s*(?:말해|해)|(?:해|써|말해)\s*줘|하자고$', x):
            return None  # an instruction instead of Gamgam's own words
    if request['kind'] == 'list':
        style = request['style']
        if style == 'number':
            return '\n'.join(f'{i}. {x}' for i, x in enumerate(items, 1))
        if style == 'hyphen':
            return '\n'.join(f'- {x}' for x in items)
        if style == 'json':
            return json.dumps(items, ensure_ascii=False)
        if style == 'star':
            return '\n'.join(f'* {x}' for x in items)
        if style == 'slash':
            return '/'.join(items)
        return ', '.join(items)
    if request['kind'] == 'lines':
        return '\n'.join(x.rstrip('.') for x in items)
    return ' '.join(x if re.search(r'[.!?~]$', x) else x + '.' for x in items)
