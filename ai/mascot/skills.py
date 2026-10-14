"""Questions with one checkable answer (arithmetic, units, weekdays, comparisons) are computed here, not generated.
The 1.7B model answered "사흘은 24시간", "목요일에서 사흘 뒤는 금요일", "10의 5분의 2는 25" (2026-10-12 evaluation)."""
import re
from fractions import Fraction

WORDS = {'영': 0, '하나': 1, '한': 1, '둘': 2, '두': 2, '셋': 3, '세': 3, '넷': 4, '네': 4, '다섯': 5, '여섯': 6, '일곱': 7,
         '여덟': 8, '아홉': 9, '열한': 11, '열두': 12, '열': 10, '스물': 20}
NUM = r'(\d[\d,]*(?:\.\d+)?|열한|열두|열|하나|둘|셋|넷|다섯|여섯|일곱|여덟|아홉|스물|영|한|두|세|네)'
DAYS = {'하루': 1, '이틀': 2, '사흘': 3, '나흘': 4, '닷새': 5, '엿새': 6, '이레': 7}
WEEK = ['월', '화', '수', '목', '금', '토', '일']


def number(token):
    return Fraction(token.replace(',', '')) if token[0].isdigit() else Fraction(WORDS[token])


def show(value):
    """6 → '6', 0.75 → '0.75', 1/3 → '3분의 1'."""
    value = Fraction(value)
    if value.denominator == 1:
        return f'{value.numerator:,}' if abs(value.numerator) >= 10000 else str(value.numerator)
    decimal = value.numerator / value.denominator
    return f'{decimal:g}' if len(f'{decimal:g}') <= 6 else f'{value.denominator}분의 {value.numerator}'


def final(word):
    """True when the last syllable has a final consonant (받침), for 이야/야 and 은/는."""
    last = word.strip()[-1:] or ' '
    if '가' <= last <= '힣':
        return (ord(last) - 0xAC00) % 28 != 0
    return last.isdigit() and last in '013678'  # 영/일/삼/육/칠/팔 end in a consonant


def copula(word):
    return word + ('이야' if final(word) else '야')


def topic(word):
    return word + ('은' if final(word) else '는')


def days(token):
    return DAYS[token] if token in DAYS else int(number(token[:-1]))


def yes_no_only(text):
    return bool(re.search(r'(?:예|네)(?:또는|아니면|나|,|/)?아니오|한단어|한마디로', text) or choice(text))


YES = ('O', '예', '네', '참', '맞음', '맞아', '응', '그래', 'YES', 'yes', '⭕')
NO = ('X', '아니오', '아니요', '거짓', '틀림', '아니야', '아니', 'NO', 'no', '❌')


def choice(text):
    """'O 아니면 X 하나로만', "'맞음'이나 '틀림' 중 하나만", '참이면 참 거짓이면 거짓': the two words the answer must be."""
    if not re.search(r'하나로만|하나만|한단어|한마디|로만|만써|만답|중하나|중에하나|둘중|만골라|만적어|으로만|이면', text):
        return None
    word = lambda options: next((w for w in options if re.search((r'(?<![A-Za-z])' if w.isascii() else '') + r'["\'‘’“”]?' + re.escape(w) + r'["\'‘’“”]?(?=아니면|이나|나|또는|중|,|/|이면|거짓|틀림|X|$|하나|로|으로|둘)', text)), None)
    yes, no = word(YES), word(NO)
    return (yes, no) if yes and no and yes != no else None


def verdict(text, true):
    """'예'/'아니오', or the pair of words the user asked for."""
    pair = choice(text)
    return (pair[0] if true else pair[1]) if pair else ('예' if true else '아니오')


def solve(message):
    """A computed answer in Gamgam's voice, or None when the question is not a plain calculation."""
    text = re.sub(r'\s+', '', message)
    if re.search(r'여행|추천|예산|입장료|가격(?!을계산)|요금', text) and not re.search(r'더하|빼|곱|나누|합계|합치', text):
        return None
    ordered = chain(message)  # needs the original spacing to tell names apart
    if ordered:
        return ordered
    for solver in (zero_division, season, minutes, temperature, priced_items, total_amount, running_count, power, same_quantity, weekday, unit,
                   fraction_part, fraction_compare, word_problem, shares, half, each, binary, compare):
        answer = solver(text)
        if answer and (answer in YES + NO or uses_all_numbers(text, answer)):
            return answer
    return None


def uses_all_numbers(text, answer):
    """'2800원짜리 김밥 두 줄과 1900원짜리 …' answered as 2,800 + 1,900 leaves out the count: not a checked answer."""
    numbers = lambda s: {re.sub(r'\.0+$', '', n.replace(',', '')) for n in re.findall(r'\d[\d,]*(?:\.\d+)?', s)}
    return numbers(text) <= numbers(answer)


def same_quantity(text):
    """'1kg 철과 1kg 솜 중 어느 쪽이 더 무거워?' — equal amounts weigh the same."""
    m = re.search(NUM + r'(kg|킬로그램|g|그램|t|톤)([가-힣]+?)(?:과|와|이랑|랑)' + NUM + r'(kg|킬로그램|g|그램|t|톤)([가-힣]+?)중.*?(무거|가벼)', text)
    if not m:
        return None
    grams = {'kg': 1000, '킬로그램': 1000, 'g': 1, '그램': 1, 't': 10**6, '톤': 10**6}
    a, b = number(m.group(1)) * grams[m.group(2)], number(m.group(4)) * grams[m.group(5)]
    if a == b:
        return f'둘 다 {m.group(1)}{m.group(2)}이라 무게는 같아. {m.group(3)}{"이" if final(m.group(3)) else "가"} 더 무거워 보여도 부피가 다를 뿐이야.'
    heavier = m.group(3) if a > b else m.group(6)
    lighter = m.group(6) if a > b else m.group(3)
    return f'{topic(heavier)} 더 무겁고 {topic(lighter)} 더 가벼워.' if m.group(7) == '무거' else f'{topic(lighter)} 더 가볍고 {topic(heavier)} 더 무거워.'


def weekday(text):
    m = re.search(r'([월화수목금토일])요일(?:에서|부터|로부터)?(' + '|'.join(DAYS) + r'|\d+일)(?:뒤|후|지나|전)', text)
    if not m:
        return None
    n = days(m.group(2))
    sign = -1 if re.search(m.group(2) + r'전', text) else 1
    day = WEEK[(WEEK.index(m.group(1)) + sign * n) % 7]
    return f'{m.group(1)}요일에서 {m.group(2)} {"전" if sign < 0 else "뒤"}는 {day}요일이야.'


def unit(text):
    m = re.search('(' + '|'.join(DAYS) + r'|\d+일)(?:은|는|이면|동안)?(?:모두|총)?몇시간', text)
    if m:
        n = days(m.group(1))
        return f'{topic(m.group(1))} {n * 24}시간이야. {n}일 × 24시간이야.'
    m = re.search('(' + '|'.join(DAYS) + r'|\d+일)(?:은|는|이면|동안)?(?:모두|총|전부)?몇분', text)
    if m:
        n = days(m.group(1))
        return f'{topic(m.group(1))} {n * 1440}분이야. {n * 24}시간 × 60분이야.'
    m = re.search(r'(일주일|\d+주)(?:은|는|이면|동안)?(?:모두|총|전부)?몇시간', text)
    if m:
        n = 1 if m.group(1) == '일주일' else int(m.group(1)[:-1])
        return f'{topic(m.group(1))} {n * 168}시간이야. {n * 7}일 × 24시간이야.'
    m = re.search(r'(일주일|\d+주)(?:은|는|이면|동안)?(?:모두|총|전부)?(?:몇일|며칠)', text)
    if m:
        n = 1 if m.group(1) == '일주일' else int(m.group(1)[:-1])
        return f'{topic(m.group(1))} {n * 7}일이야.'
    m = re.search(NUM + r'시간(?:은|는|이면)?(?:모두|총|전부)?몇초', text)
    if m:
        return f'{m.group(1)}시간은 {show(number(m.group(1)) * 3600)}초야.'
    m = re.search(NUM + r'시간(?:' + NUM + r'분)?(?:은|는|이면)?(?:모두|총|전부)?몇분', text)
    if m:
        total = number(m.group(1)) * 60 + (number(m.group(2)) if m.group(2) else 0)
        said = f'{m.group(1)}시간' + (f' {m.group(2)}분' if m.group(2) else '')
        return f'{topic(said)} {show(total)}분이야.'
    conversions = [(r'(?:그램|g)', r'(?:킬로그램|kg|킬로)', Fraction(1, 1000), '그램', '킬로그램'),
                   (r'(?:킬로그램|kg)', r'(?:그램|g)', Fraction(1000), '킬로그램', '그램'),
                   (r'(?:미터|m)', r'(?:킬로미터|km)', Fraction(1, 1000), '미터', '킬로미터'),
                   (r'(?:킬로미터|km)', r'(?:미터|m)', Fraction(1000), '킬로미터', '미터'),
                   (r'(?:센티미터|cm)', r'(?:미터|m)(?!m)', Fraction(1, 100), '센티미터', '미터'),
                   (r'분', r'시간', Fraction(1, 60), '분', '시간')]
    for source, target, factor, a, b in conversions:
        m = re.search(NUM + source + r'(?:은|는|이면)?몇' + target, text)
        if m:
            return f'{m.group(1)}{a}{"은" if final(a) else "는"} {show(number(m.group(1)) * factor)}{copula(b)}.'
    return None


def fraction_part(text):
    """'10의 5분의 2' = 10 × 2/5."""
    m = re.search(NUM + r'의' + NUM + r'분의' + NUM, text)
    if not m:
        return None
    whole, den, num = (number(m.group(i)) for i in (1, 2, 3))
    if den == 0:
        return None
    return f'{m.group(1)}의 {m.group(2)}분의 {m.group(3)}{"은" if final(m.group(3)) else "는"} {copula(show(whole * num / den))}. {show(whole)} × {show(num)} ÷ {show(den)}로 계산해.'


def fraction_compare(text):
    m = re.search(NUM + r'분의' + NUM + r'(?:과|와|이랑|랑)' + NUM + r'분의' + NUM + r'중.*?(큰|커|작은|작아)', text)
    if not m:
        return None
    a = number(m.group(2)) / number(m.group(1))
    b = number(m.group(4)) / number(m.group(3))
    names = (f'{m.group(1)}분의 {m.group(2)}', f'{m.group(3)}분의 {m.group(4)}')
    if a == b:
        return f'{names[0]}과 {topic(names[1])} 크기가 같아.'
    bigger = (a > b) == (m.group(5) in ('큰', '커'))
    pick = names[0] if bigger else names[1]
    return f'{pick}{"이" if final(pick) else "가"} 더 {"커" if m.group(5) in ("큰", "커") else "작아"}. {topic(names[0])} {show(a)}, {topic(names[1])} {copula(show(b))}.'


def word_problem(text):
    """'사과 다섯 개 중 두 개를 먹고 세 개를 더 샀어. 지금 몇 개야?'"""
    if not re.search(r'몇개|남은|총몇|모두몇', text):
        return None
    start = re.search(NUM + r'개', text)
    if not start:
        return None
    total, steps, said = number(start.group(1)), [], [start.group(1)]
    for m in re.finditer(NUM + r'개(?:를|을)?(더)?(먹|잃|버리|버렸|줬|주고|팔|썼|쓰|샀|사|받|얻|주웠|생겼|넣)', text[start.end():]):
        amount = number(m.group(1))
        minus = m.group(3) in ('먹', '잃', '버리', '버렸', '줬', '주고', '팔', '썼', '쓰')
        total += -amount if minus else amount
        steps.append(('- ' if minus else '+ ') + show(amount))
    if len(steps) == 0:
        return None
    if total < 0:
        return None
    return f'{show(total)}개야. {show(number(start.group(1)))} {" ".join(steps)} = {copula(show(total))}.'


def shares(text):
    m = re.search(NUM + r'(개|원|장|명)?(?:을|를)?' + NUM + r'(명|사람|곳)(?:에게|한테|으로|이)?(?:똑같이|공평하게|나눠서|균등하게)?나누면', text)
    if not m:
        return None
    total, people = number(m.group(1)), number(m.group(3))
    if people == 0:
        return None
    each_one = total / people
    thing = m.group(2) or '개'
    return f'한 {m.group(4) if m.group(4) != "사람" else "명"}당 {show(each_one)}{thing}야. {show(total)} ÷ {show(people)} = {copula(show(each_one))}.'


def half(text):
    m = re.search(NUM + r'(분|개|원|시간|명|장|살)?의절반', text)
    if not m:
        return None
    value = number(m.group(1)) / 2
    return f'{m.group(1)}{m.group(2) or ""}의 절반은 {show(value)}{m.group(2) or ""}이야.'


def each(text):
    """'상자 세 개에 사탕이 각각 네 개씩'."""
    m = re.search(NUM + r'(?:개|명|곳|봉지|상자)(?:에|마다)[가-힣]*?(?:이|가)?각각' + NUM + r'개씩', text)
    if not m or not re.search(r'몇개|총|모두|전부', text):
        return None
    a, b = number(m.group(1)), number(m.group(2))
    return f'모두 {show(a * b)}개야. {show(a)} × {show(b)} = {copula(show(a * b))}.'


OPS = [(r'더하기|플러스|\+', '+'), (r'빼기|마이너스|−|-', '-'), (r'곱하기|×|\*|x', '×'), (r'나누기|÷|/', '÷')]


def apply(a, op, b):
    if op == '+': return a + b
    if op == '-': return a - b
    if op == '×': return a * b
    return a / b if b else None


def binary(text):
    for pattern, op in OPS:
        m = re.search(NUM + r'(?:' + pattern + r')' + NUM, text)
        if m:
            break
    else:
        m = re.search(NUM + r'(?:에서|에다|에)' + NUM + r'(?:을|를)(더하|빼|곱하|나누)면', text)
        if not m:
            return None
        op = {'더하': '+', '빼': '-', '곱하': '×', '나누': '÷'}[m.group(3)]
    a, b = number(m.group(1)), number(m.group(2))
    result = apply(a, op, b)
    if result is None:
        return '0으로는 나눌 수 없어.'
    claimed = re.search(r'(?:은|는|이|가)' + NUM + r'(?:이야|야|이지|지|맞아|이니|니|이라는|라는|이란|란|이라고|라고)', text[m.end():])
    if claimed and yes_no_only(text):
        return verdict(text, number(claimed.group(1)) == result)
    if claimed:
        right = number(claimed.group(1)) == result
        return f'{"응, 맞아" if right else "아니야"}. {show(a)} {op} {show(b)}{"은" if final(show(b)) else "는"} {copula(show(result))}.'
    return f'{show(a)} {op} {show(b)}{"은" if final(show(b)) else "는"} {copula(show(result))}.'


def compare(text):
    # "2와 5 중에 2가 더 크다는 게 맞아?": check the stated claim.
    m = re.search(NUM + r'(?:과|와|이랑|랑)' + NUM + r'중(?:에서|에)?' + NUM + r'(?:이|가)(?:더)?(크|작|많|적)(?:다는|단|다고|지)', text)
    if m and m.group(3) in (m.group(1), m.group(2)):
        a, b = number(m.group(1)), number(m.group(2))
        other = b if m.group(3) == m.group(1) else a
        true = number(m.group(3)) > other if m.group(4) in ('크', '많') else number(m.group(3)) < other
        if yes_no_only(text):
            return verdict(text, true)
        bigger = m.group(1) if a > b else m.group(2)
        return f'{"응, 맞아" if true else "아니야"}. {m.group(1)}와 {m.group(2)} 중에 더 큰 수는 {copula(bigger)}.'
    m = re.search(NUM + r'(?:과|와|이랑|랑)' + NUM + r'중(?:에서|에)?(?:어느(?:수|쪽|것|게)?(?:이|가)?)?(?:더)?(큰|작은|커|크|작아|작)', text)
    if m and m.group(3) in ('커', '크', '작아', '작'):
        a, b = number(m.group(1)), number(m.group(2))
        if a == b:
            return f'{m.group(1)}와 {m.group(2)}는 같은 수야.'
        big = m.group(3) in ('커', '크')
        pick = m.group(1) if (a > b) == big else m.group(2)
        return f'{copula(pick)}. {m.group(1)}{"과" if final(m.group(1)) else "와"} {m.group(2)} 중에 {pick}{"이" if final(pick) else "가"} 더 {"커" if big else "작아"}.'
    m = re.search(NUM + r'(?:과|와|이랑|랑)' + NUM + r'중(?:에서)?(?:더)?(큰|작은)', text)
    if m:
        a, b = number(m.group(1)), number(m.group(2))
        if a == b:
            return f'{m.group(1)}와 {m.group(2)}는 같은 수야.'
        pick = m.group(1) if (a > b) == (m.group(3) == '큰') else m.group(2)
        return f'{m.group(1)}{"과" if final(m.group(1)) else "와"} {m.group(2)} 중 더 {m.group(3)} 수는 {copula(pick)}.'
    m = re.search(NUM + r'(?:이|가|은|는)' + NUM + r'보다(?:더)?(커|큰|크|작아|작은|작|많아|많은|많|적어|적은|적)', text)
    if not m:
        return None
    a, b = number(m.group(1)), number(m.group(2))
    bigger = m.group(3) in ('커', '큰', '크', '많아', '많은', '많')
    true = a > b if bigger else a < b
    if yes_no_only(text):
        return verdict(text, true)
    return f'{"응" if true else "아니"}, {m.group(1)}{"은" if final(m.group(1)) else "는"} {m.group(2)}보다 {"커" if a > b else "작아" if a < b else "같아"}.'


def total_amount(text):
    """'3500원짜리와 2500원짜리를 하나씩 사면 합계는 얼마야?' — only the amounts the user gave."""
    if not re.search(r'합계|합쳐|모두얼마|총얼마|전부얼마|다해서얼마', text) or re.search(r'개씩|(?:두|세|네|다섯|여섯|일곱|여덟|아홉|열|[2-9])(?:개|줄|잔|병|권|장|그릇|봉지|마리|켤레|벌|송이|자루|캔|팩|조각|판)', text):
        return None
    amounts = [int(number(m.group(1))) for m in re.finditer(r'(\d[\d,]*)원', text)]
    if len(amounts) < 2:
        return None
    total = sum(amounts)
    return f'합계는 {total:,}원이야. ' + ' + '.join(f'{a:,}' for a in amounts) + f' = {total:,}이야.'


SEASONS = ['봄', '여름', '가을', '겨울']


def season(text):
    """'봄 여름 가을 겨울 순서에서 겨울 다음 계절은 뭐야?'"""
    m = re.search(r'(봄|여름|가을|겨울)(?:의)?(다음|뒤|이전|전|앞)(?:계절|에오는|에올)', text)
    if not m:
        return None
    step = -1 if m.group(2) in ('이전', '전', '앞') else 1
    return f'{m.group(1)} {"다음" if step > 0 else "전"} 계절은 {copula(SEASONS[(SEASONS.index(m.group(1)) + step) % 4])}.'


def minutes(text):
    """'90분을 시간과 분으로 바꾸면 어떻게 돼?'"""
    m = re.search(NUM + r'분(?:을|를|은|는|이면)?(?:시간과분|몇시간몇분|시간몇분|몇시간)', text)
    if not m:
        return None
    total = int(number(m.group(1)))
    hours, rest = divmod(total, 60)
    said = (f'{hours}시간' if hours else '') + (f' {rest}분' if rest else '')
    return f'{m.group(1)}분은 {copula(said.strip() or "0분")}.'


def zero_division(text):
    m = re.search(NUM + r'(?:을|를)?' + r'(영|0)(?:으로|로)나누면', text)
    if not m:
        return None
    return f'실수 계산에서는 0으로 나눌 수 없어. {m.group(1)} ÷ 0은 정해진 값이 없어.'


def chain(text):
    """'A는 B보다 키가 크고 B는 C보다 커. 세 명 중 누가 가장 커?' — order from the stated comparisons."""
    compact = re.sub(r'\s+', '', text)
    if not re.search(r'누가가장|누가제일|가장[크작많적높낮빠느]|제일[크작많적높낮빠느]', compact):
        return None
    pairs = re.findall(r'(?:^|[\s,])([A-Za-z가-힣]{1,4}?)(?:은|는|이|가)\s*([A-Za-z가-힣]{1,4}?)보다\s*(?:키가|나이가|더)?\s*(크|커|작|많|적|높|낮|빠르|빨라|느리|느려)', text)
    if len(pairs) < 2:
        return None
    up = {'크': 1, '커': 1, '많': 1, '높': 1, '빠르': 1, '빨라': 1, '작': -1, '적': -1, '낮': -1, '느리': -1, '느려': -1}
    above = [(a, b) if up[w] > 0 else (b, a) for a, b, w in pairs]  # (bigger, smaller)
    people = list(dict.fromkeys(x for pair in above for x in pair))
    smaller = {b for _, b in above}
    bigger = {a for a, _ in above}
    asked_big = re.search(r'(?:가장|제일)(?:키가)?(?:크|커|큰|많|높|빠)', compact)
    pick = [p for p in people if p not in smaller] if asked_big else [p for p in people if p not in bigger]
    if len(pick) != 1:
        return None
    word = '커' if asked_big else '작아'
    return f'{copula(pick[0])}. 말한 비교를 이어 보면 {pick[0]}{"이" if final(pick[0]) else "가"} 가장 {word}.'


def signed_degrees(value):
    value = Fraction(value)
    return f'영하 {show(-value)}도' if value < 0 else '0도' if value == 0 else f'영상 {show(value)}도'


def temperature(text):
    """'기온이 영하 2도였는데 5도 더 내려갔어. 지금 몇 도야?'"""
    m = re.search(r'(영하|영상|마이너스)?' + NUM + r'도(?:였|이었|인데|에서|였는데|이었는데|였다가|이었다가)?.{0,10}?' + NUM
                  + r'도(?:가|나|쯤)?(?:더)?(내려|내렸|떨어|낮아|하락|올라|올랐|오르|높아|상승)', text)
    if not m or not re.search(r'몇도|기온|온도', text):
        return None
    start = -number(m.group(2)) if m.group(1) in ('영하', '마이너스') else number(m.group(2))
    change = number(m.group(3)) * (-1 if m.group(4) in ('내려', '내렸', '떨어', '낮아', '하락') else 1)
    moved = '내려가면' if change < 0 else '올라가면'
    return f'{copula(signed_degrees(start + change))}. {signed_degrees(start)}에서 {show(abs(change))}도 {moved} {signed_degrees(start + change)}가 돼.'


COUNTED = r'(하나|한|두|둘|세|셋|네|넷|다섯|여섯|일곱|여덟|아홉|열|\d+)'


def priced_items(text):
    """'4200원짜리 과자 두 개와 1600원짜리 음료 하나를 사면 모두 얼마야?' — price × count for each item."""
    if not re.search(r'얼마|합계|총|모두|전부|다해서', text):
        return None
    items = []
    for m in re.finditer(r'(\d[\d,]*)원(?:짜리|하는)([가-힣]{0,6}?)' + COUNTED + r'(?:개|잔|병|권|장|그릇|봉지|마리|켤레|벌|송이|자루|줄|캔|팩|조각|판)?(?=와|과|랑|이랑|하고|를|을|씩|,|사|$)', text):
        items.append((int(number(m.group(1))), int(number(m.group(3)))))
    if len(items) < 2 and not (items and items[0][1] > 1):
        return None
    total = sum(price * n for price, n in items)
    work = ' + '.join(f'{price:,}원 × {n}' if n > 1 else f'{price:,}원' for price, n in items)
    return f'모두 {total:,}원이야. {work} = {total:,}원이야.'


def running_count(text):
    """'버스에 12명 있었는데 4명이 내리고 7명이 탔어. 지금 몇 명이야?'"""
    unit = r'(명|개|마리|대|권|장)'
    start = re.search(NUM + unit + r'(?:이|가)?(?:있었|있는데|있어|있다가|탔었|타고있)', text)
    asked = re.search(r'몇(명|개|마리|대|권|장)|모두|남은', text)
    if not start or not asked:
        return None
    total, steps = number(start.group(1)), [show(number(start.group(1)))]
    minus = r'내리|내렸|나가|나갔|떠나|떠났|빠지|빠졌|먹|팔|잃|줬|주고|날아가|가고|갔'
    plus = r'타|탔|들어오|들어왔|오고|왔|사|샀|받|생기|생겼|더'
    found = False
    for m in re.finditer(NUM + unit + r'(?:이|가|을|를)?(?:더)?(' + minus + '|' + plus + ')', text[start.end():]):
        n = number(m.group(1))
        sign = -1 if re.fullmatch(minus, m.group(3)) else 1
        total += sign * n
        steps.append(('- ' if sign < 0 else '+ ') + show(n))
        found = True
    if not found or total < 0:
        return None
    word = start.group(2)
    return f'{copula(show(total) + word)}. {" ".join(steps)} = {copula(show(total))}.'


def power(text):
    """'2를 세 번 곱하면 얼마야?' — the number multiplied by itself that many times."""
    m = re.search(NUM + r'(?:을|를)' + NUM + r'번(?:곱하면|곱해|거듭곱)', text)
    if not m:
        return None
    base, times = number(m.group(1)), int(number(m.group(2)))
    if not 1 <= times <= 10:
        return None
    return f'{copula(show(base ** times))}. ' + ' × '.join([show(base)] * times) + f' = {copula(show(base ** times))}.'
