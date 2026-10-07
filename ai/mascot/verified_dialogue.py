"""Bounded, labelled answers for app facts and capabilities; no action execution."""
import re
from conversation_context import conditions, summarize, summary_request, recall_question
from guidance import ui_guidance
from question_scope import scope_guidance


FACT_REPLY='지금은 실시간 정보를 조회할 수 없어. 운영시간·날씨·요금·동반 규정은 확인하지 않았으니 장소의 공식 안내나 기상 정보를 확인해 줘.'
CAPABILITY_REPLY='나는 AI 여행 도우미로, 대화와 사이트 이용 안내, DB 여행지 추천과 공개 주의노트 요약을 도와줘. 인터넷 실시간 검색, 위치 조회, 예약이나 여행 저장을 대신 실행할 수는 없어.'


def guide(message, history, state, previous):
    text=re.sub(r'\s+','',message)
    boundary=scope_guidance(message)
    if boundary:return boundary
    if re.search(r'주의사항.*(?:하지말|말고).*소개',text):return '나는 여행지 추천과 공개 주의노트 요약, 사이트 이용 안내를 돕는 감감이야.'
    if re.search(r'실시간|인터넷.*검색|할수있는|할수없는|가능한기능|네기능|인공지능|사람이야',text):
        return CAPABILITY_REPLY
    if re.search(r'예약해|예매해|대신.*예약',text):return '나는 표를 예약하거나 결제할 수 없어. 철도·항공사 등의 공식 예매 화면에서 직접 진행해 줘.'
    if re.search(r'날씨|기온|강수|몇시에?.*(?:열|닫)|아홉시|운영시간|개장|폐장|강아지|반려견|예약해|예매해|대신.*예약|문(?:을|은)?(?:여는|열어|열었|닫|여나)|영업(?:해|하|중|일|시간)|휴무|쉬는날',text):
        state['안내주제']='facts'
        if re.search(r'확인했|확인한거|확인해봤',text):return '아니, 확인하지 않았어. '+FACT_REPLY
        return FACT_REPLY
    if re.search(r'출처|추측|근거|확인한정보|확인된곳|파는게확인',text):
        return '실제로 조회한 출처나 메뉴·운영 정보는 없어. 확인되지 않은 내용을 사실이라고 단정할 수 없어.'
    if re.search(r'내위치|현재위치|지금.*위치|내보관함.*어떤',text):
        return '나는 네 위치나 개인 보관함을 조회할 수 없어. 저장한 여행은 로그인한 뒤 나의 보관함에서 직접 확인해 줘.'
    if re.search(r'대신.*저장|정말저장|저장된거|저장했어',text):
        return '내가 여행을 대신 저장한 것은 아니야. 로그인한 뒤 추천 결과의 여행 보관하기 버튼을 직접 눌러야 저장돼.'
    if '주의노트' in text or '주의사항게시판' in text or ('신고' in text and re.search(r'글|게시|광고|욕설',text)):state['안내주제']='notes'
    if '함께여행' in text:state['안내주제']='shared'
    if state.get('안내주제')=='notes' and re.search(r'주의노트|작성|쓰고|방문날짜|다른사람|타인|도움|수정|삭제|신고',text):
        if '신고' in text:
            if re.search(r'여러번|두번|다시|중복|또|몇번',text):return '같은 글은 한 번만 신고할 수 있어. 이미 신고한 글에는 ‘이미 신고한 글이에요. 관리자가 확인합니다.’라고 보여.'
            return '로그인한 뒤 신고할 글을 열고 ‘이 글 신고하기’를 눌러 줘. 사유(허위 정보·광고·욕설·개인정보 노출·기타)를 고르고 신고 접수를 누르면 관리자가 확인해. 내 글은 신고할 수 없어.'
        if re.search(r'날짜|내일',text):return '방문 날짜는 실제로 방문한 오늘 또는 과거 날짜만 입력할 수 있어. 내일처럼 미래 날짜는 사용할 수 없어.'
        if re.search(r'다른사람|타인|수정|삭제',text):return '로그인한 작성자만 자기 글을 수정하거나 삭제할 수 있어. 다른 사람의 글은 수정할 수 없어.'
        if '도움' in text:return '로그인한 뒤 도움 됐어요를 누르면 한 번 반영되고, 다시 누르면 취소돼.'
        return '로그인한 뒤 여행 주의노트 메뉴에서 글쓰기를 눌러 줘. 여행지·제목·실제 방문 날짜·주의할 점·해결 팁·태그를 입력하면 돼.'
    if state.get('안내주제')=='shared' and re.search(r'함께여행|초대|친구|링크',text):
        return '함께 여행 화면의 공유 · 설정에서 편집 초대 링크 복사를 눌러 친구에게 전달해 줘. 초대 권한이 있어야 편집 링크가 보여.'
    if re.search(r'보관|저장',text) and re.search(r'삭제|지우|없애|취소|빼',text):
        return '로그인한 뒤 나의 보관함에서 지우고 싶은 여행의 보관 취소 버튼을 누르면 돼. 내가 대신 취소해 줄 수는 없어.'
    if '로그인' in text and re.search(r'안했|하지않|않고|없이|비로그인',text):
        return '게임은 로그인 없이 할 수 있어. 여행을 보관하거나 주의노트를 작성하려면 로그인이 필요해.'
    marble=marble_guidance(text)
    if marble:return marble
    if '배구' in text and re.search(r'조작|키보드|키|움직|어떻게(?:해|하|움)|방법',text):
        return '혼자 할 때는 ←→로 이동, ↑로 점프, Space로 파워야. 둘이 할 때 감은 A·D·W·S+F, 귤은 방향키+Enter를 써. 터치 화면에서는 아래의 점프·⚡ 버튼을 쓰면 돼.'
    if '루트' in text and re.search(r'어디|만들|짜|방법',text):
        return '추천 결과의 여행 루트 링크로 들어가면 돼. 루트 화면의 커스텀 여행루트 짜기에서 장소를 골라 동선을 만들 수 있어.'
    if '다트' in text and '룰렛' in text:return '다트는 지도에 세 번 던져 여행 티켓을 고르고, 룰렛은 휠을 돌린 뒤 STOP을 눌러 지역을 뽑는 게임이야.'
    if '다트' in text:return '지도에 다트를 세 번 던진 뒤 나온 여행 티켓을 골라 줘. 별도의 티켓 구매가 필요한 게임은 아니야.'
    if '역방향' in text and '타로' in text:return '역방향이 무조건 나쁜 뜻은 아니야. 지금 마음과 여행 취향을 다른 관점으로 돌아보는 힌트로 읽어 줘.'
    if '룰렛' in text:return '휠을 돌린 뒤 STOP! 여기서 멈추기 버튼을 누르면 감속을 시작하고 당첨 지역이 정해져.'
    if re.search(r'감감|캐릭터',text) and re.search(r'옮|움직|드래그',text):state['안내주제']='drag'
    if state.get('안내주제')=='drag':
        if re.search(r'취소|Escape|이스케이프',text):return '끌고 있는 동안 Escape를 누르면 원래 자리로 돌아가. 터치 기기에서는 손을 떼어 내려놓은 뒤 다시 옮겨 줘.'
        if re.search(r'휴대폰|스마트폰|모바일|손가락',text):return '손가락으로 내 몸을 누른 채 원하는 자리로 끌고, 손을 떼면 내려놓을 수 있어.'
    if re.search(r'감감|캐릭터',text) and re.search(r'숨|다시나오',text):return '화면의 감감 부르기 버튼을 누르면 숨긴 감감이 다시 나타나.'
    if re.search(r'감감|캐릭터',text) and re.search(r'쉬게|휴식',text):return '감감 메뉴를 열고 쉬게 하기를 눌러 줘. 다시 움직이게 하려면 같은 메뉴에서 산책하기를 누르면 돼.'
    ui=ui_guidance(message)
    if ui:return ui
    if re.search(r'(?:지운|지웠|초기화한|초기화했|삭제한).*(?:남아|있어|그대로|기억)|아직.*(?:남아|기억하고)',text) and re.search(r'조건|취향|여행|기억',text):
        return summarize(state).replace('말해 준 여행 조건을 정리했어:','아직 기억하는 여행 조건이 있어:') if any(state.get(k) for k in TRAVEL_KEYS) else '지금 기억하고 있는 여행 조건은 없어. 초기화한 뒤로 남은 조건이 없어.'
    if summary_request(message):return summarize(state)
    if re.search(r'(?:여행조건|취향|대화).*(?:초기화|잊어|지워)',text):return '대화에서 기억하던 여행 조건을 지웠어. 새 조건으로 이야기해 줘.'
    if recall_question(text) and re.search(r'속상|힘들|슬펐|슬프|우울|무슨일|기분',text) and state.get('속상한일'):
        return '“'+state['속상한일']+'”라고 말해 줬어. 그래서 속상했구나.'
    if recall_question(text) and re.search(r'조건|취향|여행|지역|기간|동행|바다|박물관|어디|좋은일|합격|면접|시험|예산|교통|이동|제외|선호|뺀|싫',text):
        if re.search(r'좋은일|합격|면접|시험',text) and state.get('최근소식'):return '“'+state['최근소식']+'”라고 말해 줬어. 정말 축하해!'
        asked=[(label,state[key]) for key,label,pattern in (('예산','예산','예산'),('교통','교통','교통|이동방식|이동수단|차를|렌터카')) if re.search(pattern,text) and state.get(key)]
        if asked and not re.search(r'조건|전부|모두|다',text):
            final=lambda word:'가'<=word[-1]<='힣' and (ord(word[-1])-0xAC00)%28!=0  # 받침 → 이고/이라고
            parts=[f'{label}은 {value}'+(('이고' if final(value) else '고') if i<len(asked)-1 else ('이라고' if final(value) else '라고')) for i,(label,value) in enumerate(asked)]
            return ', '.join(parts)+' 말해 줬어.'
        if re.search(r'제외|뺀|싫',text):
            excluded=state.get('제외',[])+state.get('제외지역',[])
            return ('제외한 건 '+', '.join(excluded)+'이야.' if excluded else '지금 제외한 건 없어.')+' '+summarize(state)
        return summarize(state)
    if re.search(r'무슨말.*모르|무슨이야기.*모르|뭐부터말',text):return '바로 할 말이 떠오르지 않아도 괜찮아. 오늘 있었던 일이나 궁금한 것을 편하게 말해 줘.'
    if re.search(r'합격했|합격됐|시험에붙|면접에붙|통과했',text):
        event='면접에 합격했어' if '면접' in text else '시험에 합격했어' if '시험' in text else '합격했어'
        state['최근소식']=event;state['안내주제']='support';return '정말 축하해! 준비하면서 애쓴 네 노력이 좋은 결과로 이어졌구나.'
    if re.search(r'위로|속상|지쳤|외롭|기분이?별로|내얘기|내이야기|응원|실수했|축하만',text):
        state['안내주제']='support'
        event=next((s.strip() for s in re.split(r'(?<=[.!?。])\s*',message) if re.search(r'속상|힘들|망쳤|떨어졌|다퉜|싸웠|실수',s)),None)
        if event and not recall_question(text):state['속상한일']=event.rstrip('.!? ')[:60]
        if re.search(r'한문장|한마디|짧게',text) and not re.search(r'응원',text):return '오늘 많이 속상했겠지만, 그 일 하나가 네 노력의 가치를 정하지는 않아.'
        if '축하' in text:return '정말 축하해! 네 좋은 소식을 함께 기뻐하고 있어.'
        if '실수' in text:return '실수 한 번이 너라는 사람의 가치를 정하지는 않아. 너무 자책하지 않았으면 좋겠어.'
        if '외롭' in text:return '혼자 쉬고 싶으면서도 외로울 수 있어. 그런 마음 그대로 이야기해도 괜찮아.'
        if re.search(r'응원|한마디',text):return '오늘도 정말 수고했어. 네 노력을 응원해!'
        return '그런 일이 있었구나. 속상한 마음을 천천히 듣고 있을게.'
    if re.search(r'고마워|감사|마음이편해',text):return '이야기해 줘서 고마워. 언제든 편하게 말해 줘.'
    if re.fullmatch(r'[ㅋㅎ! .]+',message):return '웃으니까 나도 반가워!'
    if '미안' in text:return '괜찮아. 편하게 이야기해도 돼.'
    if '존댓말' in text:return '현재는 친근한 반말로 안내하도록 설정되어 있어. 말투 변경 기능은 아직 없어.'
    if '별' in text and re.search(r'색|누구|친구',text):return '노란 별은 나와 함께 여행하는 친구야.'
    if (re.fullmatch(r'(?:넌|너는|네|너의|감감아|감감이)?(?:이름(?:이|은)?뭐(?:야|니)|누구(?:야|니)|소개해줘)[?!.]*',text)
        or re.search(r'(?:너|네|감감).*(?:이름|누구|소개|어떤모습)',text)) and not re.search(r'지역|장소|여행지',text):return '나는 새싹 머리와 민트색 가방, 노란 별 친구와 함께하는 AI 여행 도우미 감감이야.'
    if '가방' in text and '색' in text:return '내 가방은 민트색이야.'
    if '별' in text and re.search(r'색|누구|친구',text):return '노란 별은 나와 함께 여행하는 친구야.'
    if re.search(r'머리.*뭐',text):return '내 머리 위에는 작은 새싹이 있어.'
    if re.match(r'안녕',text) and '일본어' not in text:return '안녕, 나는 감감이야! 편하게 이야기해 줘.'
    durations={'하루':1,'이틀':2,'사흘':3,'나흘':4,'닷새':5,'엿새':6,'이레':7}
    if re.search(r'며칠|몇일|무슨뜻',text):
        for word,count in durations.items():
            if word in text:return f'{word}은 {count}일을 뜻해.'
    coastal={'부산','인천','울산'}; inland={'서울','대전','대구','광주','세종'}
    if re.search(r'바다.*(?:도시|있|없)',text) and re.search(r'어디|중|있어|없어',text):
        coast=[city for city in sorted(coastal) if city in text]; land=[city for city in sorted(inland) if city in text]
        if coast and land:return ', '.join(coast)+'에는 바다가 있고, '+', '.join(land)+'은 내륙 도시야.'
        if land:return ', '.join(land)+'은 바다에 접하지 않은 내륙 도시야.'
        if coast:return ', '.join(coast)+'은 바다에 접한 도시야.'
    days=['월요일','화요일','수요일','목요일','금요일','토요일','일요일']
    for i,day in enumerate(days):
        if day in text and re.search(r'다음날|다음요일',text):return days[(i+1)%7]+'이야.'
    if '여행' in text and re.search(r'영어|영문',text):return '여행은 영어로 travel 또는 trip이라고 해.'
    if '안녕' in text and '일본어' in text:return '일본어 인사는 상황에 따라 달라. 낮 인사는 こんにちは(곤니치와)라고 해.'
    # Explicit statements of changed preferences get a faithful acknowledgement, not a new suggestion.
    keys=('지역','기간','동행','선호','제외','제외지역')
    if (any(state.get(k)!=previous.get(k) for k in keys) or any(k in conditions(message,[]) for k in keys)) and not recommendation_request(message,history):
        if re.search(r'여행|가고싶|보고싶|갈거|갈게|갈래|안갈|안가|바꿀|바꿔|좋아|싫어|제외|빼',text) and not re.search(r'추천|찾아|골라|알려|어디|갈곳|가볼곳|먹을곳',text):return summarize(state)
    return None


TRAVEL_KEYS=('지역','기간','동행','선호','제외','제외지역','검색어','예산','교통','접근성')


def marble_guidance(text):
    """Marble roulette (pinball.jspf) is a race of region marbles, not the STOP wheel."""
    if '마블' not in text and not re.search(r'구슬.*(?:경주|당첨|도착)',text):return None
    if re.search(r'차이|다른점|다르',text):
        return '지역 룰렛은 휠을 돌린 뒤 STOP! 여기서 멈추기를 눌러 한 지역을 뽑아. 마블 룰렛은 내 여행 조건에 맞는 지역 구슬들이 코스를 내려가는 경주라, 경주 시작을 누르면 정한 규칙(첫 번째 또는 마지막 도착)대로 당첨 지역이 정해져.'
    if '로그인' in text:return '마블 룰렛은 로그인 없이 할 수 있어. 당첨 지역의 추천을 보관하려면 그때 로그인이 필요해.'
    if re.search(r'맵|코스',text):return '경주 코스에서 랜덤 탐험을 고르고 새 랜덤 맵 ↻을 누르면 새 코스가 만들어져. 회전 정원이나 구불구불 계곡 같은 코스도 고를 수 있어.'
    if re.search(r'구슬',text) and re.search(r'추가|넣|직접|만들',text):
        return '구슬은 직접 추가하지 않아. 내 여행 조건(지역·테마·제외 지역)에 맞는 지역이 자동으로 참가해. 참가 지역을 바꾸려면 여행 조건 변경 뒤 조건 다시 적용을 눌러 줘.'
    if re.search(r'마지막|당첨|첫번째|먼저|규칙|누가',text):
        return '‘누가 당첨되나요?’에서 첫 번째 또는 마지막으로 도착한 구슬을 고를 수 있어. 마지막 도착을 고른 뒤 경주 시작을 누르면 돼.'
    return '마블 룰렛은 여행 조건이 자동 적용된 뒤 경주 시작 ↗ 버튼을 누르면 시작돼. 경주 코스와 당첨 규칙(첫 번째/마지막 도착)은 시작 전에 고를 수 있어.'


def recommendation_request(message, history):
    text=re.sub(r'\s+','',message)
    if scope_guidance(message):return False
    if recall_question(text) or summary_request(message):return False
    if re.search(r'추천(?:하지|말고|은말고)|장소추천말고|영어|번역|어떻게|사용법|차이|할수있',text):return False
    detailed=bool(re.search(r'초밥|비빔밥|박물관|미술관|음식점|카페|식당|숲|바다|여행지|맛집',text) and re.search(r'알려|찾|골라',text))
    explicit=bool(re.search(r'추천|(?:갈|가볼|먹을|놀|쉴)곳.*(?:어디|알려|찾|좋|골라)|어디서.*(?:놀|먹)|뭐먹으러',text))
    prior=any(row['role']=='assistant' and re.search(r'골라봤|추천한|추천지',row['content']) for row in history)
    follow=prior and bool(re.search(r'다른곳|다른장소|새로알려|(?:추천한|알려준|나온).*(?:빼|제외|말고)|중하나|한곳|하나만|바꿔|바꿀',text))
    return explicit or detailed or follow
