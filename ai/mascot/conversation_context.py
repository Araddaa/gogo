"""Tentative conditions from explicit user words; no assistant claims or stored identity."""
import json
import re
from question_scope import scope_guidance

VERSION='gamgam-user-context-v2'
REGIONS=['서울','부산','대구','인천','광주','대전','울산','세종','제주','전주','강릉','춘천','수원','청주','경주','속초','여수','목포','포항','창원','천안','공주','안동','군산','순천','양양','태백','원주','경기도','강원도','충청북도','충청남도','전라북도','전라남도','경상북도','경상남도']
THEMES={'음식점':'음식','식당':'음식','맛집':'음식','레스토랑':'음식','대나무숲':'숲','수목원':'숲','공원':'자연','해수욕장':'바다','바닷가':'바다','해변':'바다','바다':'바다','박물관':'박물관','미술관':'미술관','숲':'숲','자연':'자연','산책':'산책','도시':'도시','카페':'카페','음식':'음식','문화':'문화','활동':'활동','휴식':'휴식'}
THEME_CODES={'바다':'SEA','박물관':'CULTURE','미술관':'CULTURE','문화':'CULTURE','숲':'NATURE','자연':'NATURE','산책':'NATURE','도시':'CITY','카페':'CAFE','음식':'FOOD','활동':'ACTIVITY','휴식':'RELAX'}
NEGATIVE=re.compile(r'^(?:은|는|이|가|을|를|도|만)?(?:말고|빼|제외|없|싫(?!지않|어하지않|다고(?:한|말한|했던)?(?:건|게|거)아니|은(?:건|게|거)아니)|원하지|좋아하지|안좋아|아니|안갈|안가)')
POSITIVE=re.compile(r'^(?:은|는|이|가|을|를|도|만)?(?:다시)?(?:좋|원해|보고싶|가고싶|갈래|가볼래|괜찮|포함|넣|추가|싫지않|싫어하지않)')
# "박물관은 취소" withdraws a preference; it is not a dislike, so the theme is not added to 제외.
CANCEL=re.compile(r'^(?:은|는|이|가|을|를|도)?(?:취소|지워|없던걸로|안넣)')
# "카페가 싫다고 한 건 아니야" corrects an earlier exclusion.
NOT_DISLIKED=re.compile(r'^(?:은|는|이|가|을|를|도)?싫(?:다고(?:한|말한|했던)?|은)(?:건|게|거)아니')
TRANSPORT=('대중교통','렌터카','자가용','자동차','기차','KTX','고속버스','시외버스','버스','비행기','택시','도보','자전거','지하철')
ACCESS=re.compile(r'계단(?:을|은|이)?(?:피하|못|없|힘들|어려)|휠체어|유모차|무장애|거동|다리가불편|걷기(?:가)?(?:힘들|어려)')
REGION_CONTEXT=re.compile(r'^(?:특별시|광역시)?(?:에서|에(?:가|갈|여행)|(?:으)?로(?:가|갈|여행|바꿀|바꾸|변경)|이(?:야|라고)|(?:은|는)?(?:여행|가고))')
ROLE='너 자신이 감감이고, 사용자는 너와 이야기하는 친구야. 자신은 나, 사용자는 너로 구분하고 자연스러운 반말로 답해. 요약을 부탁한 경우를 제외하고 사용자 문장을 따라 읽지 말고 질문에 답해.'
MENUS=('초밥','비빔밥','국밥','막국수','삼겹살','파스타','피자','해산물','회')
DETAILS=('대나무숲','박물관','미술관','수목원','숲','공원','해수욕장')
STATE_SCALARS=('지역','기간','동행','검색어','종류','안내주제','최근소식','속상한일','예산','교통','접근성')
STATE_LISTS=('선호','제외','제외지역')


def checked_state(value):
    if not isinstance(value,dict) or any(k not in STATE_SCALARS+STATE_LISTS for k in value):
        raise ValueError('Invalid conversation state')
    result={}
    for key,item in value.items():
        if key in STATE_SCALARS:
            if not isinstance(item,str) or len(item)>80:raise ValueError('Invalid state field')
            result[key]=item
        else:
            if not isinstance(item,list) or len(item)>17 or any(not isinstance(x,str) or len(x)>40 for x in item):raise ValueError('Invalid state list')
            result[key]=list(item)
    return result


def recall_question(text):
    return bool(re.search(r'내가.*(?:했(?:어|지)[?？]|말했)|어디였|뭐였|무엇이었|무슨.*있었다|기억해|내가.*(?:한|했던|말한|고른|뺀)(?:것|거)(?:은|는|이)?(?:뭐|무엇)',text))


def conditions(message, history, initial=None):
    # State comes from the server session, not from an assistant's generated summary.
    state=checked_state(initial or {})
    for key in STATE_LISTS:state.setdefault(key,[])
    theme_pattern=re.compile('|'.join(sorted(THEMES,key=len,reverse=True)))
    # Sentences of the current message are read separately, so a recall question ("내가 제외한 것은 뭐야?") does not
    # discard a correction in the same message ("카페가 싫다고 한 건 아니야.").
    sentences=[part for part in re.split(r'(?<=[.!?。])\s+',message) if part.strip()] or [message]
    for text in [row['content'] for row in history if row.get('role')=='user']+sentences:
        compact=re.sub(r'\s+','',text)
        if scope_guidance(text):continue
        if recall_question(compact) or re.search(r'외롭|지쳤|속상|위로|다퉜|실수했|며칠|몇일|무슨뜻|영어|일본어|번역',compact):continue
        if re.search(r'(?:여행조건|취향|대화)(?:을|를)?(?:초기화|잊어|지워)',compact):
            state={key:[] for key in STATE_LISTS};continue
        # Unknown place names with an explicit location particle are retained as user claims;
        # the Java catalog resolves them before any recommendation is shown.
        locations=[]
        for match in re.finditer(r'(?<![가-힣])([가-힣]{2,12}?)(에서|으로|로)(?=\s|여행|바꿀|변경|가|갈)',text):
            name=match.group(1)
            if match.group(2)!='에서' and not re.match(r'\s*(?:여행|바꿀|바꾸|변경|갈|가고)',text[match.end():]):continue
            if name not in set(THEMES)|set(TRANSPORT)|{'음식점','식당','혼자','하루','이틀','사흘','가족','친구','말','한문장','카페','기간','지역','여행지','조건','예산','교통','교통편','이동','만원','천원'}:
                locations.append((match.start(),name,re.sub(r'\s+','',text[match.end():])))
        for match in re.finditer('|'.join(re.escape(n) for n in sorted(set(REGIONS+[state.get('지역','')]+state.get('제외지역',[]))-{''},key=len,reverse=True)),compact):
            tail=compact[match.end():]
            if REGION_CONTEXT.match(tail) or NEGATIVE.match(tail) or re.search(r'(?:지역|여행지)(?:은|는|을|를)?$',compact[:match.start()]):
                locations.append((text.find(match.group()),match.group(),tail))
            elif re.search(r'(?<![가-힣])'+re.escape(match.group())+r'(?=\s)',text) and re.search(r'여행|조건|음식점|식당|맛집|카페|박물관|미술관|초밥|비빔밥|국밥|숲|바다',text):
                locations.append((text.find(match.group()),match.group(),tail))
        explicit=re.search(r'(?:지역|여행지)(?:은|는|을|를)?\s+([가-힣]{2,12}?)(?:으로|로|에서|야|이야|\s)',text)
        if explicit:locations.append((explicit.start(1),explicit.group(1),''))
        for _,name,tail in sorted(locations):
            name=re.sub(r'(?:광역시|특별시)$','',name)
            if NEGATIVE.match(tail):
                if name not in state['제외지역']:state['제외지역'].append(name)
                if state.get('지역')==name:state.pop('지역',None)
            else:
                state['지역']=name
                if name in state['제외지역']:state['제외지역'].remove(name)
        for key,pattern in [('기간',r'당일치기|당일|하루|이틀|사흘|[1-9][0-9]?박[1-9][0-9]?일|[1-9][0-9]?일'),
                            ('동행',r'혼자|둘이|[2-9]명|친구(?:와|랑)?|가족(?:과|이랑)?|엄마(?:와|랑)?|부모님(?:과|이랑)?')]:
            if key=='동행' and not re.search(r'여행|동행|갈|바꿔|바꿀|함께|혼자|둘이|하루|이틀|사흘|[1-9]박',compact):continue
            for match in re.finditer(pattern,compact):
                if NEGATIVE.match(compact[match.end():]):state.pop(key,None)
                else:state[key]=match.group()
        matches=list(theme_pattern.finditer(compact));preferred=[]
        for i,match in enumerate(matches):
            theme=THEMES[match.group()];tail=compact[match.end():matches[i+1].start() if i+1<len(matches) else len(compact)]
            if CANCEL.match(tail):
                if theme in state['선호']:state['선호'].remove(theme)
                if state.get('검색어')==match.group():state.pop('검색어',None)
            elif NOT_DISLIKED.match(tail):
                if theme in state['제외']:state['제외'].remove(theme)
            elif NEGATIVE.match(tail):
                if theme not in state['제외']:state['제외'].append(theme)
                if theme in state['선호']:state['선호'].remove(theme)
                if state.get('검색어')==match.group():state.pop('검색어',None)
            elif POSITIVE.match(tail) or re.search(r'싶|좋|원해|선호|여행|추천|찾|알려|대신|바꾸|바꿔|바뀌|쉬|가고|보고',tail) or summary_request(message):
                preferred.append(theme)
                if match.group() in DETAILS:state['검색어']=match.group()
        if preferred:
            if not any(word in compact for word in DETAILS):state.pop('검색어',None)
            if re.search(r'대신|말고|바꾸|바꿔|바뀌|이제|변경',compact):state['선호']=[]
            for theme in preferred:
                if theme in state['제외']:state['제외'].remove(theme)
                if theme not in state['선호']:state['선호'].append(theme)
        for detail in DETAILS:
            if detail in compact and not NEGATIVE.match(compact.split(detail,1)[1]) and not CANCEL.match(compact.split(detail,1)[1]):state['검색어']=detail;break
        travel_details(text,compact,state)
        menu=next((word for word in MENUS if word in compact and (word!='회' or '횟집' in compact)),None)
        specific_food=re.search(r'(?<![가-힣])([가-힣]{2,10}?)(?:집|전문점)(?=\s|만|을|추천|찾|알려|[.!?]|$)',text)
        if not menu and specific_food:menu=specific_food.group(1)
        if menu:
            state['검색어']=menu;state['종류']='RESTAURANT'
        elif re.search(r'카페(?:로|를|만|추천|알려)|카페.*(?:추천|찾)',compact):
            state['종류']='CAFE';state.pop('검색어',None)
        elif re.search(r'(?:음식점|식당|맛집|먹을곳).*(?:추천|찾|알려)',compact):
            state['종류']='RESTAURANT';state.pop('검색어',None)
        elif preferred and not set(preferred)&{'음식','카페'}:state['종류']='PLACE'
    return {key:value[-17:] if isinstance(value,list) else value for key,value in state.items() if value}


def travel_details(text, compact, state):
    """Budget, transport and accessibility are trip notes; they are recorded but cannot be verified per place."""
    budget=re.search(r'예산(?:은|는|을|이)?((?:1인당|인당|총)?[0-9][0-9,]*(?:만|천)?원)',compact)
    if budget:state['예산']=re.sub(r'^(1인당|인당|총)',r'\1 ',budget.group(1))
    instead=re.search('('+'|'.join(TRANSPORT)+r')(?:을|를)?대신(?:에)?('+'|'.join(TRANSPORT)+')',compact)
    if instead:state['교통']=instead.group(2)
    else:
        for match in re.finditer('|'.join(TRANSPORT),compact):
            tail=compact[match.end():]
            if NEGATIVE.match(tail):
                if state.get('교통')==match.group():state.pop('교통',None)
            elif re.match(r'(?:을|를|로|으로)?(?:쓸|탈|타고|이용|갈|바꿀|바꿔|쓰|타|이야|만)',tail) or re.search(r'교통|이동',compact):
                state['교통']=match.group()
    access=ACCESS.search(compact)
    if access:
        word=access.group()
        state['접근성']='계단 피하기' if word.startswith('계단') else '휠체어 이동' if '휠체어' in word else '유모차 이동' if '유모차' in word else '이동 편의 필요'


def summarize(state):
    parts=[state[key] for key in ('지역','기간','동행') if state.get(key)]
    parts+=[label+': '+state[key] for key,label in (('예산','예산'),('교통','교통'),('접근성','이동 조건')) if state.get(key)]
    if state.get('선호'):parts.append('선호: '+', '.join(state['선호']))
    if state.get('제외'):parts.append('제외: '+', '.join(state['제외']))
    if state.get('검색어') and state['검색어'] not in state.get('선호',[]):parts.append('세부 요청: '+state['검색어'])
    if state.get('제외지역'):parts.append('제외 지역: '+', '.join(state['제외지역']))
    if not parts:return '아직 정리할 여행 조건이 없어. 원하는 지역이나 기간을 알려줄래?'
    return '말해 준 여행 조건을 정리했어: '+ ' / '.join(parts)+'.'


def summary_request(message):
    text=re.sub(r'\s+','',message)
    return bool(re.search(r'요약|정리',text) and re.search(r'조건|취향|여행|방금|아까',text)
                and not re.search(r'(?:추천|찾아|골라)(?:해)?(?:줘|줄|주세요)|(?:정리|요약)(?:하지|는)?말',text))


def listening_request(message):
    text=re.sub(r'\s+','',message)
    return bool(re.search(r'내(?:얘기|이야기).*들어',text) and not re.search(r'듣지|들어주지',text))


def encouragement_request(message):
    text=re.sub(r'\s+','',message)
    return '응원' in text and any(word in text for word in ['한마디','질문하지','하지말고'])


def conversation_only(message, history):
    """Explicit conversation requests must not be turned into place searches by the intent model."""
    if summary_request(message) or listening_request(message) or encouragement_request(message):return True
    text=re.sub(r'\s+','',message)
    if re.search(r'추천|알려|골라|찾아|어디|[?？]',text):return False
    prior_recommendation=any(row.get('role')=='assistant' and re.search(r'골라봤|추천할|추천해|추천하',row['content']) for row in history)
    return not prior_recommendation and bool(conditions(message,[])) and bool(re.search(r'싶어|싫어|좋아|이야|바꿀게|할거야',text))


def conversation_guidance(message, history):
    """Summaries are composed only from explicit user conditions, never assistant suggestions."""
    if not summary_request(message):return None
    return summarize(conditions(message,history))


def supportive_fallback(message):
    if encouragement_request(message):return '오늘도 정말 수고했어. 한 번의 결과가 네 노력의 가치를 지우지는 않아.'
    if listening_request(message):return '그런 일이 있었구나. 네 마음을 천천히 듣고 있을게.'
    return None


def describe(message, history):
    text=re.sub(r'\s+','',message)
    hints=[ROLE]
    no_travel=any(word in text for word in ['여행말고','여행얘기말고','여행이야기말고','여행갈기분이아니','여행을권하지'])
    if no_travel:
        hints.append('이번에는 여행을 권하거나 여행 이야기를 꺼내지 말고 사용자의 일상 이야기를 들어줘.')
    if listening_request(message):
        hints.append('지금은 해결책이나 사과를 지시하지 말고 사용자가 말한 감정에 공감하며 들어줘. 사용자가 말하지 않은 다툼이나 오해를 만들어내지 마.')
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
        if not summary_request(message) and len(asked) >= 6 and (asked in said or len(said) >= 6 and said in asked):
            return 'echo'
    if _VOCATIVE.search(reply):
        return 'addresses-gamgam'
    return None


def reply_issue(reply, message, history=()):
    """A reason to regenerate once, with the matching reminder, or None."""
    if re.match(r'\s*[{\[]', reply):
        return 'structured', FORMAT_RETRY  # copied the JSON condition summary instead of speaking
    if not re.search(r'번역|일본어|중국어',message) and re.search(r'[\u3400-\u9fff\u3040-\u30ff]',reply):
        return 'language', '방금 문장에 다른 언어가 섞였어. 자연스러운 한국어 문장으로만 다시 답해.'
    if encouragement_request(message) and (re.search(r'[?？]|해봐|해야|노력해|여행',reply) or not re.search(r'수고|괜찮|힘내|잘했|고생|응원|애썼',reply)):
        return 'support', '질문이나 행동 지시를 하지 말고 수고를 인정하는 짧은 응원만 해줘.'
    if listening_request(message) and (re.search(r'사과|오해|노력해|해야|네\s*탓|(?:내가|나의|내)\s*(?:말|얘기|이야기).{0,24}(?:들어|들었|듣)',reply) or not re.search(r'힘들|속상|그랬|그런|들어|듣|마음|괜찮',reply)):
        return 'support', '다른 사건을 만들어내거나 행동을 지시하지 말고 친구의 마음을 들어주는 짧은 한국어 답변을 해줘.'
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
