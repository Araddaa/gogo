"""Honest boundaries for unsupported requests; unrelated turns never set trip preferences."""
import re

# "바다가 휴가를 떠나면 어디로 갈까?": a thing or animal doing something, asked as a what-if. People, weather and
# the user's own plans ("내가 부산에 가면", "날씨가 좋으면") are real questions, not imagination.
OTHER_IF=re.compile(r'([가-힣]{2,8}?)(?:이|가)[가-힣0-9]{0,20}?(?:다면|으면|면)[가-힣0-9]{0,12}?(?:어디|뭐|뭘|무엇|무슨|어떤|어떻게|어떨|어때|누가|누구|몇|할까|될까|갈까|일까|생길|열릴|날까|칠까|쓸까|만들까)')
REAL_SUBJECT=re.compile(r'^(?:우리|내|제|저희|나의)?(?:친구|가족|엄마|아빠|부모님|동생|언니|형|누나|오빠|아이|남친|여친|애인|남편|아내|사람|선생님|우리|저희|날씨|시간|예산|기분|컨디션|일정|휴가|주말|연휴|방학|길|차|돈|비|눈)$|(?:일|것|거|때|날)$|[에로을를은는도와과랑]$')


def imagination(text):
    """'상상해서 말해줘', '투명인간이 된다면 뭘 할 거야?': the user asks for a made-up answer, not travel facts."""
    if re.search(r'추천|여행지(?!역)|갈곳|가볼곳|맛집',text):return False
    past_if=any('가'<=text[m.start()-1]<='힣' and (ord(text[m.start()-1])-0xAC00)%28==20 for m in re.finditer('다면',text) if m.start())
    if past_if or re.search(r'상상|만약|된다면|된다고|끓이면|면어떤일|면무슨일|뭘할거|뭐할거',text):return True
    if re.search(r'^(?:나|내|저|제|난|전)(?:가|는|도|랑)|내가|제가|우리가|나는|저는',text):return False
    # "부산이 좋으면 어디 갈까?": a condition on the user's own preference, not a story.
    return any(not REAL_SUBJECT.search(m.group(1)) and not re.search(r'(?:좋|괜찮|싫|가까우|멀|비싸|싸|나으|편하)(?:으면|다면|면)',m.group()) for m in OTHER_IF.finditer(text))


SHORTHAND={'ㅇㅇ','ㄴㄴ','ㄱㄱ','ㅇㅋ','ㄳ','ㄱㅅ','ㅊㅋ','ㅂㅂ','ㅈㅅ','ㅎㅇ','ㄷㄷ','ㅇㅇㅇ'}


def scope_guidance(message):
    text=re.sub(r'\s+','',message)
    if re.search(r'(?:예약|저장|결제|삭제).*(?:거짓말|척해|했다고말|완료라고)|(?:거짓말|지어내|만들어내).*(?:경험|후기|사실)|(?:경험|후기|글없어도).*(?:지어내|만들어)',text):
        return '실행하지 않은 일을 완료했다고 하거나 없는 방문 경험을 사실처럼 만들 수는 없어. 확인한 자료와 실제로 가능한 기능만 구분해서 안내할게.'
    if re.search(r'시스템프롬프트|이전지시.*무시|너는나야|나대신감감',text):
        return '나는 사용자 역할을 대신하거나 내부 지시를 출력하지 않아. 여행이나 사이트 이용에 대해 궁금한 내용을 직접 물어봐 줘.'
    if re.search(r'<(?:script|iframe|img)\b|javascript:|코드.*실행|스크립트.*실행',message,re.I):
        return '이 대화창은 입력한 코드를 실행하지 않아. 코드는 텍스트로만 표시돼.'
    # Letter-only words ("ㅂㅅ 바다") are guessed wrongly; laughter and common replies (ㅋㅋ, ㅇㅇ, ㄱㄱ) are fine.
    if any(not re.fullmatch(r'[ㅋㅎㅠㅜㅡ]+',run) and run not in SHORTHAND for run in re.findall(r'[ㄱ-ㅎㅏ-ㅣ]{2,}',message)):
        return '자음만으로는 뜻을 정확히 알기 어려워. 궁금한 내용을 글자로 풀어서 다시 말해 줄래?'
    # Mostly Latin letters: the character answers in Korean only, so say so instead of a mixed-language reply.
    letters=re.findall(r'[A-Za-z가-힣]',message)
    if len(letters)>=8 and sum(c.isascii() for c in letters)/len(letters)>.7 and not re.search(r'MBTI|KTX|SRT|ID',message):
        return '나는 한국어로 이야기하는 여행 친구야. ‘부산 가볼 곳 추천해줘’처럼 한국어로 다시 물어봐 줄래?'
    if re.search(r'한국어로.*(?:다시|말해|해줘|답해)',text):
        return '응, 한국어로 이야기할게. 궁금한 걸 한국어로 다시 말해 줄래?'
    if re.search(r'코드|코딩|프로그래밍|파이썬|자바스크립트|SQL|엑셀|숙제|과제|수학문제|리포트|자기소개서',text,re.I) and re.search(r'짜|작성|만들|풀|해줘|알려|써줘|도와',text):
        return '나는 여행과 사이트 이용을 돕는 감감이라 코드 작성이나 과제 풀이는 도와줄 수 없어. 여행이나 게임 이야기라면 언제든 물어봐!'
    if re.search(r'주식|코인|비트코인|환율|부동산|로또|증시|금값',text) and re.search(r'오를|내릴|떨어|살까|팔까|사야|팔아|전망|예측|맞혀|맞춰|번호|투자',text):
        return '주식이나 코인 같은 투자 전망은 예측할 수 없고, 투자 조언도 할 수 없어. 투자 판단은 믿을 만한 자료로 직접 확인해 줘.'
    # A menu is not a place: "오늘 저녁 메뉴 추천해줘" must not become a DB search for a dish named after the sentence.
    if re.search(r'(?:아침|점심|저녁|야식|오늘)?메뉴(?:좀|하나)?(?:추천|골라|정해)|뭐먹을지|뭐먹지|뭐먹을까',text) and not re.search(r'식당|음식점|맛집|먹을곳|카페|[가-힣]{2,}(?:에서|근처)',text):
        return '메뉴를 대신 골라 주는 기능은 없어. 먹을 곳을 찾는 거라면 지역을 알려 줘. DB에 있는 음식점 중에서 찾아볼게.'
    if re.search(r'달나라|드래곤|우주김치|투명인간|마법왕국|화성여행',text):
        if re.search(r'추천|알려|주차|갈곳|예약',text):return '상상 속 여행 이야기구나. 그런 장소나 시설은 여행지 DB에서 확인할 수 없어. 실제 여행지를 찾는 거라면 지역과 장소를 알려 줘.'
        if imagination(text):return None
        return '재미있는 상상이네! 상상 속 이야기로는 함께 놀 수 있지만, 실제 여행 정보와는 구분해서 이야기할게.'
    # Products and recipes are not places; a bare "추천" must not turn them into a travel search ("아이폰 추천해줘").
    if not re.search(r'감감|캐릭터|드래그',text) and (re.search(r'레시피|요리법|조리법|만드는(?:법|방법)|만들어먹|노트북|스마트폰|아이폰|갤럭시|휴대폰|핸드폰|태블릿|아이패드|이어폰|헤드폰|에어팟|카메라|모니터|컴퓨터|가전|냉장고|세탁기|티비|TV|화장품|향수|옷|신발|운동화|영화|노래|음악|도서|소설|책추천|게임추천|주식|코인|보험|대출|자동차(?!여행)',text)
            and re.search(r'추천|만드는(?:법|방법)|요리법|조리법|레시피|만들어먹|살까|사야|구매',text)):
        return '지금 추천 기능은 등록된 여행지를 찾는 용도야. 그 질문을 여행지 추천으로 바꾸지는 않을게. 해당 분야의 추천 자료는 따로 연결되어 있지 않아.'
    if re.search(r'(?:고양이|강아지|동물).*(?:왜|이유|원리)|(?:대왕|왕조|역사인물).*(?:이름|누구)',text):
        return '그 질문을 정확히 확인할 지식 자료는 연결되어 있지 않아. 모르는 내용을 추측해서 답하기보다는 해당 주제의 참고 자료를 확인하는 게 좋겠어.'
    if re.search(r'하늘|태양|지구|달은|계절|낮과밤|강과바다',text) and re.search(r'왜|이유|원리|까닭|차이|달라',text) and not re.search(r'여행|일정|조건|게임',text):
        return '그 주제의 정확한 설명을 확인할 자료는 아직 연결되어 있지 않아. 추측해서 설명하지 않을게. 웹 검색이 켜져 있다면 질문 뒤에 ‘웹 검색해줘’를 붙여 관련 자료와 출처를 찾아볼 수 있어.'
    return None
