"""Tentative conditions from explicit user words; no assistant claims or stored identity."""
import json
import re

VERSION='gamgam-user-context-v1'
REGIONS=['서울','부산','대구','인천','광주','대전','울산','세종','제주','전주','강릉','춘천','수원','청주','경주','속초','여수','목포','포항','창원','천안','공주','안동','군산','순천','양양','태백','원주','경기도','강원도','충청북도','충청남도','전라북도','전라남도','경상북도','경상남도']
THEMES={'바닷가':'바다','해변':'바다','바다':'바다','박물관':'박물관','미술관':'미술관','숲':'숲','산책':'산책','도시':'도시'}
NEGATIVE=re.compile(r'^(?:은|는|이|가|을|를|도)?(?:말고|빼|제외|싫|원하지|좋아하지|안좋아|아니)')
REGION_CONTEXT=re.compile(r'^(?:특별시|광역시)?(?:에서|에(?:가|갈|여행)|로(?:가|갈|여행)|이(?:야|라고)|(?:은|는)?(?:여행|가고))')
ROLE='너 자신이 감감이고, 사용자는 너와 이야기하는 친구야. 자신은 나, 사용자는 너로 구분하고 자연스러운 반말로 답해. 요약을 부탁한 경우를 제외하고 사용자 문장을 따라 읽지 말고 질문에 답해.'


def conditions(message, history):
    state={'선호':[],'제외':[]}
    region_pattern=re.compile('|'.join(sorted(REGIONS,key=len,reverse=True)))
    theme_pattern=re.compile('|'.join(sorted(THEMES,key=len,reverse=True)))
    for text in [row['content'] for row in history if row.get('role')=='user']+[message]:
        compact=re.sub(r'\s+','',text)
        regions=[match.group() for match in region_pattern.finditer(compact)
                 if not NEGATIVE.match(compact[match.end():]) and
                 (REGION_CONTEXT.match(compact[match.end():]) or re.search(r'(?:지역|여행지)(?:은|는)?$',compact[:match.start()]))]
        if regions:state['지역']=regions[-1]
        durations=list(re.finditer(r'당일치기|당일|하루|이틀|사흘|[1-9][0-9]?박[1-9][0-9]?일|[1-9][0-9]?일',compact))
        if durations:state['기간']=durations[-1].group()
        companions=list(re.finditer(r'혼자|친구(?:와|랑)|가족(?:과|이랑)',compact))
        if companions:state['동행']=companions[-1].group()
        preferred=[]
        for match in theme_pattern.finditer(compact):
            theme=THEMES[match.group()]
            if NEGATIVE.match(compact[match.end():]):
                if theme not in state['제외']:state['제외'].append(theme)
                if theme in state['선호']:state['선호'].remove(theme)
            elif re.search(r'싶|좋|원|선호|여행|당일|준비|대신|바꾸|바뀌|이제|쉬|가고|보고',compact):
                preferred.append(theme)
        if preferred:
            if re.search(r'대신|말고|바꾸|바뀌|이제|변경',compact):state['선호']=[]
            for theme in preferred:
                if theme in state['제외']:state['제외'].remove(theme)
                if theme not in state['선호']:state['선호'].append(theme)
    return {key:value for key,value in state.items() if value}


def describe(message, history):
    text=re.sub(r'\s+','',message)
    hints=[ROLE]
    no_travel=any(word in text for word in ['여행말고','여행얘기말고','여행이야기말고','여행갈기분이아니','여행을권하지'])
    if no_travel:
        hints.append('이번에는 여행을 권하거나 여행 이야기를 꺼내지 말고 사용자의 일상 이야기를 들어줘.')
    if '응원' in text and any(word in text for word in ['한마디','질문하지','하지말고']):
        hints.append('이번에는 질문이나 행동 지시 없이 짧은 응원만 해줘.')
    if any(word in text for word in ['휴대폰','스마트폰','터치','모바일']) and any('감감' in row['content'] or '내 몸' in row['content'] for row in history):
        hints.append('현재 후속 질문의 조작 대상은 화면 속 감감이야. 휴대폰에서는 손가락으로 몸을 누른 채 끌고 손을 떼어 내려놓는 조작을 설명해.')
    state=conditions(message,history)
    travel_question=re.search(r'조건|요약|정리|아까|방금|지역|풍경|취향|싫|어디였|뭐였|여행|가고|가볼|가면|추천|장소|루트|기간|바다|숲|박물관|미술관',text)
    if state and travel_question and not no_travel:
        hints.append('사용자 발언에서 정리한 최신 여행 조건: '+json.dumps(state,ensure_ascii=False))
        hints.append('기간과 동행은 사용자가 새로 고치지 않았다면 유지해. 제외한 풍경을 권하지 마. 정리된 조건을 원문과 함께 확인하고 최신 정정을 우선해.')
    return '\n'.join(hints)


SPEAKER_RETRY='방금 답은 화자가 뒤바뀌었어. 너는 감감이고 친구에게 반말로 답해. 사용자 말을 그대로 따라 하거나 감감을 부르지 말고, 부탁하는 말투(~해줘) 대신 감감의 대답을 해.'
FORMAT_RETRY='방금 답은 JSON처럼 보였어. 위의 조건 정리는 참고 자료일 뿐이야. 괄호나 따옴표 없이 자연스러운 한국어 반말 문장으로 답해.'
_VOCATIVE=re.compile(r'(?:^|[\s,!.?~])감감(?:아|야|님)(?=[\s,!.?~]|$)|^\s*(?:안녕(?:하세요)?\s*[,!.~]*\s*)?감감\s*[!,.~]|안녕하세요')
_COMPACT=re.compile(r'[\s.,!?~…·"\'“”‘’()\[\]-]+')


def speaker_issue(reply, message, history=()):
    """Detect a reply spoken in the user's voice: repeating a user turn or calling out to Gamgam."""
    said = _COMPACT.sub('', reply)
    for text in [message]+[row['content'] for row in history if row.get('role')=='user']:
        asked = _COMPACT.sub('', text)
        if len(asked) >= 6 and (asked in said or len(said) >= 6 and said in asked):
            return 'echo'
    if _VOCATIVE.search(reply):
        return 'addresses-gamgam'
    return None


def reply_issue(reply, message, history=()):
    """A reason to regenerate once, with the matching reminder, or None."""
    if re.match(r'\s*[{\[]', reply):
        return 'structured', FORMAT_RETRY  # copied the JSON condition summary instead of speaking
    issue = speaker_issue(reply, message, history)
    return (issue, SPEAKER_RETRY) if issue else None


def align_listener_pronoun(reply, message):
    """Correct one unambiguous speaker inversion; retain other model text unchanged."""
    compact=re.sub(r'\s+','',message)
    request=re.search(r'내(?:이야기|얘기)(.{0,24})',compact)
    if not request or not re.search(r'들어|듣',request.group(1)) or re.search(r'말고|하지마|않',request.group(1)):
        return reply
    # Any standalone 내/나의 before "이야기를 들어", not only at the start ("힘들었으면 내 이야기를 들어줄게").
    return re.sub(r'(?<![가-힣])(?:내|나의)(?=\s*(?:이야기|얘기)(?:를)?\s*(?:들어|듣))','네',reply,count=1)
