"""Facts the user tells Gamgam in this conversation ("내 이름은 …야", "좋아하는 간식은 …야", "우리 고양이 이름은 …야")
and their corrections, kept in the server-side conversation state like the trip conditions. Recall questions are
answered from these slots, so the answer does not depend on the 1.7B model repeating the right word.
Slots are "키=값" strings in state['기억']; the first value of a changed slot is kept in state['처음기억']."""
import re
from skills import final, copula, topic

VALUE = r'([가-힣A-Za-z0-9]{1,12}?)'
END = r'(?:이야|야|이에요|예요|이예요|입니다|이고|고|이었어|였어|이었지|였지|이라고해|라고해|이라고|라고)(?=[\s.,!?~]|$)'
ANIMALS = {'고양이': '고양이', '반려묘': '고양이', '강아지': '반려견', '반려견': '반려견', '개': '반려견', '햄스터': '햄스터', '토끼': '토끼',
           '앵무새': '앵무새', '거북이': '거북이', '물고기': '물고기'}
ANIMAL = '(' + '|'.join(sorted(ANIMALS, key=len, reverse=True)) + ')'
NOT_VALUES = {'뭐', '무엇', '누구', '어디', '그거', '이거', '저거', '뭔데', '감감', '감감이'}
LIMIT = 8


def slots(state, key='기억'):
    return dict(entry.split('=', 1) for entry in state.get(key, []) if '=' in entry)


def store(state, key, value):
    """Sets one slot; the most recently changed slot moves to the end. Returns True when something changed."""
    value = value.strip()
    if not value or value in NOT_VALUES or len(key) + len(value) > 39:
        return False
    current = slots(state)
    if current.get(key) == value:
        return False
    if key in current:
        first = slots(state, '처음기억')
        if key not in first:
            state['처음기억'] = (state.get('처음기억', []) + [f'{key}={current[key]}'])[-LIMIT:]
    state['기억'] = ([f'{k}={v}' for k, v in current.items() if k != key] + [f'{key}={value}'])[-LIMIT:]
    return True


def learn(sentence, state):
    """Reads facts and corrections from one user sentence into state. Returns the keys that changed."""
    text = re.sub(r'\s+', ' ', sentence).strip()
    compact = re.sub(r'\s+', '', text)
    if re.search(r'(?:너|네|넌|니|감감)(?:의)?이름', compact):
        return []
    changed = []

    def put(key, value):
        if store(state, key, value):
            changed.append(key)

    for m in re.finditer(r'(?:내|제|나의)\s*이름(?:은|는)\s*' + VALUE + END, text):
        put('이름', m.group(1))
    for m in re.finditer(r'(?:내가\s*|제가\s*)?(?:제일\s*|가장\s*)?좋아하는\s*([가-힣]{1,5}?)(?:은|는)\s*' + VALUE + END, text):
        if m.group(1) not in ('것', '거', '건', '사람'):
            put('좋아하는 ' + m.group(1), m.group(2))
    # "식혜가 세상에서 제일 맛있는 음료야", "내가 제일 좋아하는 과일은 귤".
    for m in re.finditer(VALUE + r'(?:이|가)\s*(?:세상에서\s*)?(?:제일|가장)\s*(?:맛있는|좋은|좋아하는)\s*([가-힣]{1,4})' + END, text):
        put('좋아하는 ' + m.group(2), m.group(1))
    # "생일은 5월 14일이야" and a corrected day or month ("14일이 아니라 24일이었어").
    birthday = re.search(r'(?:내|제|나의)?\s*생일(?:은|는|이)\s*(?:(\d{1,2})\s*월\s*)?(\d{1,2})\s*일', text)
    if birthday:
        put('생일', (f'{int(birthday.group(1))}월 ' if birthday.group(1) else '') + f'{int(birthday.group(2))}일')
    elif '생일' in slots(state):
        day = re.search(r'(\d{1,2})\s*일(?:이|가)?\s*(?:아니라|말고)\s*(\d{1,2})\s*일', text)
        month = re.search(r'(\d{1,2})\s*월(?:이|가)?\s*(?:아니라|말고)\s*(\d{1,2})\s*월', text)
        value = slots(state)['생일']
        if day:
            put('생일', re.sub(r'\d{1,2}일$', f'{int(day.group(2))}일', value))
        if month:
            put('생일', re.sub(r'^\d{1,2}월', f'{int(month.group(2))}월', slots(state)['생일']))
    # "우리 집 강아지는 보리라고 불러", "고양이 이름이 나비라고 해".
    for m in re.finditer(r'(?:우리|내|제|나의)\s*(?:집\s*)?' + ANIMAL + r'\s*(?:이름)?(?:은|는|이|가)?\s*(?:이름이\s*)?' + VALUE + r'(?:이)?라고\s*(?:불러|부르|해|했)', text):
        animal = ANIMALS[m.group(1)]
        put('반려동물', animal)
        put(animal + ' 이름', m.group(2))
    for m in re.finditer(r'(?:우리|내|제|나의)\s*(?:집\s*)?' + ANIMAL + r'\s*이름(?:은|는|이)\s*' + VALUE + END, text):
        animal = ANIMALS[m.group(1)]
        put('반려동물', animal)
        put(animal + ' 이름', m.group(2))
    # Corrections of a remembered value: "붕어빵 말고 호떡으로 바꿀게", "두부가 아니라 만두였어", "모카가 아니라 코코로 정정할게".
    current = slots(state)
    for m in re.finditer(VALUE + r'(?:이|가|은|는)?\s*(?:말고|아니라|대신)\s*' + VALUE + r'(?:으로|로|였어|이었어|이야|야|가|이)(?=[\s.,!?~]|$|\s*(?:바꿀|바꿔|변경|정정|고칠|할게))', text):
        old, new = m.group(1), m.group(2)
        for key, value in current.items():
            if value == old and key != '반려동물':
                put(key, new)
    for m in re.finditer(VALUE + r'보다\s*(?:는\s*)?' + VALUE + r'(?:이|가)\s*(?:더|훨씬)\s*(?:좋|맛있|끌)', text):
        old, new = m.group(1), m.group(2)
        for key, value in current.items():
            if value == old and key.startswith('좋아하는 '):
                put(key, new)
    # "내가 식혜 좋아하는 거 기억해줘": a favourite without a category.
    liked = re.search(r'(?:내가|나는|난)\s*' + VALUE + r'(?:을|를)?\s*좋아하는\s*(?:거|것)', text)
    if liked and not any(v == liked.group(1) for k, v in slots(state).items()):
        put('좋아하는 것', liked.group(1))
    # "좋아하는 음료를 커피로 바꿔줘", "고양이 이름을 코코로 바꿀게".
    for m in re.finditer(r'좋아하는\s*([가-힣]{1,5}?)(?:을|를)\s*' + VALUE + r'(?:으로|로)\s*(?:바꿔|바꿀|변경|정정|고쳐)', text):
        put('좋아하는 ' + m.group(1), m.group(2))
    for m in re.finditer(ANIMAL + r'\s*이름(?:을|를)\s*' + VALUE + r'(?:으로|로)\s*(?:바꿔|바꿀|변경|정정|고쳐)', text):
        put(ANIMALS[m.group(1)] + ' 이름', m.group(2))
    return changed


def asked_keys(message, state):
    """Remembered slots this message asks about, most specific first."""
    compact = re.sub(r'\s+', '', message)
    if re.search(r'(?:너|네|넌|니|감감)(?:의)?(?:이름|좋아하는)', compact):
        return []
    remembered = slots(state)
    keys = []
    for key in remembered:
        if key.startswith('좋아하는 ') and key[5:] in compact:
            keys.append(key)
    animal_word = re.search(ANIMAL + '|반려동물', compact)
    if animal_word or re.search(r'정정한이름|바꾼이름|고친이름', compact):
        if re.search(r'종류|어떤동물|무슨동물', compact) and '반려동물' in remembered:
            keys.append('반려동물')
        if '이름' in compact:
            names = [k for k in remembered if k.endswith(' 이름') and (not animal_word or animal_word.group() == '반려동물' or k.startswith(ANIMALS.get(animal_word.group(), '')))]
            keys += names[-1:]
    elif re.search(r'(?:내|제|나의)이름', compact) and '이름' in remembered:
        keys.append('이름')
    if '생일' in compact and '생일' in remembered:
        keys.append('생일')
    if not keys and re.search(r'좋아(?:한다고|하는)', compact) and '좋아하는 것' in remembered:
        keys.append('좋아하는 것')
    elif re.search(r'(?:지금|현재)?이름(?:은|이)?(?:뭐|무엇)', compact):
        names = [k for k in remembered if k == '이름' or k.endswith(' 이름')]
        keys += names[-1:]
    term = lambda k: '종류' if k == '반려동물' and '종류' in compact else '이름' if k.endswith('이름') else k[5:] if k.startswith('좋아하는 ') and k != '좋아하는 것' else '좋아' if k == '좋아하는 것' else k
    return sorted(dict.fromkeys(keys), key=lambda k: compact.find(term(k)) % 10000)


def label(key):
    return '네 이름' if key == '이름' else '네 반려동물' if key == '반려동물' else '네 생일' if key == '생일' else key


def ro(word):
    """으로/로: 받침이 없거나 ㄹ 받침이면 로."""
    last = word[-1:]
    jong = (ord(last) - 0xAC00) % 28 if '가' <= last <= '힣' else (0 if not last.isdigit() else (8 if last in '178' else 4 if last in '036' else 0))
    return '로' if jong in (0, 8) else '으로'


def describe_slot(key, value, now=False):
    if key == '이름':
        return f'네 이름은 {copula(value)}'
    if key == '반려동물':
        return f'네 반려동물은 {copula(value)}'
    if key == '생일':
        return f'네 생일은 {copula(value)}'
    if key == '좋아하는 것':
        return f'{"지금 " if now else ""}네가 좋아하는 건 {copula(value)}'
    if key.endswith(' 이름'):
        return f'{key[:-3]} 이름은 {copula(value)}'
    thing = key[5:]
    return f'{"지금 " if now else ""}네가 좋아하는 {thing}{"은" if final(thing) else "는"} {copula(value)}'


def join(parts):
    """'네 이름은 질문테스터야', '간식은 호떡이야' → '네 이름은 질문테스터이고, 간식은 호떡이야.'"""
    if not parts:
        return ''
    out = []
    for i, part in enumerate(parts):
        if i < len(parts) - 1:
            part = re.sub(r'이야$', '이고', part)
            part = re.sub(r'(?<!이)야$', '고', part)
        out.append(part)
    return ', '.join(out) + '.'


def reply(message, state, changed):
    """Gamgam's answer about remembered facts, or None when the message is not about them."""
    compact = re.sub(r'\s+', '', message)
    remembered, first = slots(state), slots(state, '처음기억')
    question = bool(re.search(r'[?？]|뭐였|뭐라고|뭐야|뭐지|무엇|언제|말해|알려|각각|기억나|기억하', compact)) and not re.search(r'기억해줘|기억해둬|기억해$', compact)
    keys = asked_keys(message, state) if question else []
    if changed and not keys:
        shown = [k for k in changed if k != '반려동물']
        corrected = [k for k in shown if k in first]
        if corrected:
            return '알겠어. ' + ', '.join(f'{label(k)}{"을" if final(label(k)) else "를"} {remembered[k]}{ro(remembered[k])}' for k in corrected) + ' 고쳐서 기억할게.'
        if shown:
            return '알겠어. 이 대화에서 ' + ', '.join(f'{topic(label(k))} {remembered[k]}' for k in shown) + ro(remembered[shown[-1]]) + ' 기억할게.'
        return None
    if not keys:
        return None
    parts = []
    if re.search(r'처음|그전|전에|이전|원래|예전|바꾸기전', compact) and any(k in first for k in keys):
        for k in keys:
            if k in first:
                parts.append(describe_slot(k, first[k]).replace('네가 좋아하는', '처음 좋아한다고 한').replace('네 이름은', '처음 말한 이름은'))
                parts.append(describe_slot(k, remembered[k], now=True))
            else:
                parts.append(describe_slot(k, remembered[k]))
    else:
        parts = [describe_slot(k, remembered[k], now=bool(re.search(r'지금|현재', compact)) and k in first) for k in keys]
    answer = join(parts)
    corrected = [k for k in changed if k in first and k != '반려동물']
    if corrected:
        return '알겠어, ' + ', '.join(f'{label(k)}{"을" if final(label(k)) else "를"} {remembered[k]}{ro(remembered[k])}' for k in corrected) + ' 고쳤어. ' + answer
    return answer
