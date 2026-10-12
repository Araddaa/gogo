"""Bounded, labelled answers for app facts and capabilities; no action execution."""
import re
from conversation_context import conditions, summarize, summary_request, recall_question, reset_intent, place_seeking
from guidance import ui_guidance
from question_scope import scope_guidance, imagination


FACT_REPLY='지금은 실시간 정보를 조회할 수 없어. 운영시간·날씨·요금·동반 규정은 확인하지 않았으니 장소의 공식 안내나 기상 정보를 확인해 줘.'
CAPABILITY_REPLY='나는 AI 여행 도우미 감감이야. 대화와 사이트 이용 안내, DB 여행지 추천과 공개 주의노트 요약을 도와줘. 웹 검색 결과와 출처는 사이트 서버의 검색 설정에 따라 제공돼. 위치 조회, 예약이나 여행 저장을 대신 실행할 수는 없어.'


def guide(message, history, state, previous):
    text=re.sub(r'\s+','',message)
    boundary=scope_guidance(message)
    if boundary:return boundary
    if re.search(r'내(?:이야기|얘기).*(?:네|너의|니).*경험.*(?:말하지|하지마)',text):
        return '알겠어. 네 경험은 네 이야기로 듣고, 내가 직접 겪은 것처럼 말하지 않을게.'
    reset=reset_intent(message)
    if reset is not None:
        return '대화에서 기억하던 여행 조건을 지웠어. 새 조건으로 이야기해 줘.' if reset else '알겠어. 기억하고 있는 여행 조건을 유지할게.'
    if re.search(r'주의사항.*(?:하지말|말고).*소개',text):return '나는 여행지 추천과 공개 주의노트 요약, 사이트 이용 안내를 돕는 감감이야.'
    if re.search(r'실시간|인터넷.*검색|가능한기능|네기능|인공지능|사람이야|(?:너|넌|네|니|감감).{0,10}할수(?:있|없)|^(?:할수있는|할수없는)(?:게|일|것|기능)',text):
        return CAPABILITY_REPLY
    # The model invented "약 3~4시간" for a hike; durations and distances are not in the place data.
    if re.search(r'몇시간(?:걸|정도|이면)|얼마나걸|소요시간|몇분(?:걸|정도)|거리가(?:얼마|몇)|몇(?:km|킬로(?!그램))',text) and not re.search(r'루트|동선',text):
        state['안내주제']='facts'
        return '걸리는 시간이나 거리는 확인할 자료가 없어서 말할 수 없어. 코스와 출발지에 따라 달라지니 공식 안내나 지도 앱에서 확인해 줘.'
    if re.search(r'예약해|예매해|대신.*예약',text):return '나는 표를 예약하거나 결제할 수 없어. 철도·항공사 등의 공식 예매 화면에서 직접 진행해 줘.'
    if not summary_request(message) and re.search(r'날씨|기온|강수|몇시에?.*(?:열|닫)|아홉시|운영시간|개장|폐장|(?:강아지|반려견).*(?:동반|데리고|가능|허용|들어갈|입장).*(?:돼|되|있|가능|허용|[?？])|예약해|예매해|대신.*예약|문(?:을|은)?(?:여는|열어|열었|닫|여나)|영업(?:해|하|중|일|시간)|휴무|쉬는날',text):
        state['안내주제']='facts'
        if re.search(r'확인했|확인한거|확인해봤',text):return '아니, 확인하지 않았어. '+FACT_REPLY
        return FACT_REPLY
    if re.search(r'출처|추측|근거|확인한정보|확인된곳|파는게확인',text):
        return '실제로 조회한 출처나 메뉴·운영 정보는 없어. 확인되지 않은 내용을 사실이라고 단정할 수 없어.'
    if re.search(r'내위치|현재위치|지금.*위치|내가(?:지금)?어디(?:에)?있|지금어디(?:에)?있는지|내(?:개인)?보관함.*(?:어떤|조회|보여|확인|열어)|내가보관한여행.*(?:조회|보여|목록)',text):
        return '나는 네 위치나 개인 보관함을 조회할 수 없어. 저장한 여행은 로그인한 뒤 나의 보관함에서 직접 확인해 줘.'
    if re.search(r'대신.*저장|정말저장|저장된거|저장했어',text):
        return '내가 여행을 대신 저장한 것은 아니야. 로그인한 뒤 추천 결과의 여행 보관하기 버튼을 직접 눌러야 저장돼.'
    # An explicit subject in this question overrides the previous guidance topic.
    notes=re.search(r'주의노트|주의사항게시판|여행팁|후기',text) or ('신고' in text and re.search(r'글|게시|광고|욕설',text))
    if notes:state['안내주제']='notes'
    elif re.search(r'보관|저장',text):state['안내주제']='archive'
    elif re.search(r'마블|구슬|배구|룰렛|다트|타로|게임',text):state['안내주제']='games'
    elif re.search(r'계정|아이디|비밀번호|로그인|회원|마이페이지',text):state['안내주제']='account'
    elif re.search(r'함께여행|공유여행|여행방',text):state['안내주제']='shared'
    elif re.search(r'루트|동선|지도',text):state['안내주제']='route'
    if state.get('안내주제')=='notes' and re.search(r'주의노트|여행팁|후기|작성|쓰고|쓸|방문날짜|다른사람|타인|남이|도움|수정|삭제|지우|지울|없애|신고|사진|이미지|뭐야|뭔데|무엇|무슨',text):
        if '신고' in text:
            if re.search(r'여러번|두번|다시|중복|또|몇번',text):return '같은 글은 한 번만 신고할 수 있어. 이미 신고한 글에는 ‘이미 신고한 글이에요. 관리자가 확인합니다.’라고 보여.'
            return '로그인한 뒤 신고할 글을 열고 ‘이 글 신고하기’를 눌러 줘. 사유(허위 정보·광고·욕설·개인정보 노출·기타)를 고르고 신고 접수를 누르면 관리자가 확인해. 내 글은 신고할 수 없어.'
        if re.search(r'날짜|내일',text):return '방문 날짜는 실제로 방문한 오늘 또는 과거 날짜만 입력할 수 있어. 내일처럼 미래 날짜는 사용할 수 없어.'
        if re.search(r'다른사람|타인|남이|남의',text):return '로그인한 작성자만 자기 글을 수정하거나 삭제할 수 있어. 다른 사람의 글은 수정하거나 지울 수 없어.'
        if re.search(r'수정|삭제|지우|지울|없애|고치',text):return '로그인한 뒤 내가 쓴 글을 열면 보이는 수정·삭제 버튼을 누르면 돼. 다른 사람의 글은 고치거나 지울 수 없어.'
        if '도움' in text:return '로그인한 뒤 도움 됐어요를 누르면 한 번 반영되고, 다시 누르면 취소돼.'
        if re.search(r'사진|이미지',text):return '응, ‘후기와 팁 남기기’에서 후기를 쓸 때 ＋ 사진 첨부로 사진을 최대 3장(JPG·PNG)까지 올릴 수 있어.'
        if re.search(r'뭐야|뭔데|무엇|무슨|어떤|뭐하는',text) and not re.search(r'작성|쓰|남기',text):
            return '여행 주의노트는 여행자가 실제로 겪은 불편과 해결 팁을 모아 둔 곳이야. 위쪽 메뉴의 여행 팁 모아보기에서 후기 속 팁과 함께 볼 수 있어.'
        return '로그인한 뒤 위쪽 메뉴의 여행 팁 모아보기에서 ‘후기와 팁 남기기’를 눌러 줘. 여행지를 고르고 별점·후기·사진을 남긴 뒤, 알려 주고 싶은 팁을 골라 덧붙이면 돼.'
    site=site_guidance(text)
    if site:return site
    if state.get('안내주제')=='shared' and re.search(r'함께여행|초대|친구|링크',text):
        return '함께 여행 화면의 공유 · 설정에서 편집 초대 링크 복사를 눌러 친구에게 전달해 줘. 초대 권한이 있어야 편집 링크가 보여.'
    if re.search(r'보관|저장',text) and re.search(r'삭제|지우|없애|취소|빼',text):
        return '로그인한 뒤 나의 보관함에서 지우고 싶은 여행의 보관 취소 버튼을 누르면 돼. 내가 대신 취소해 줄 수는 없어.'
    if '로그인' in text and re.search(r'안했|하지않|않고|없이|비로그인',text):
        return '게임과 여행지 추천은 로그인 없이 할 수 있어. 추천 결과를 보관하거나 주의노트를 작성하려면 로그인이 필요해.'
    marble=marble_guidance(text)
    if marble:return marble
    if '배구' in text and re.search(r'조작|키보드|키|움직|어떻게(?:해|하|움)|방법',text):
        return '혼자 할 때는 ←→로 이동, ↑로 점프, Space로 파워야. 둘이 할 때 감은 A·D·W·S+F, 귤은 방향키+Enter를 써. 터치 화면에서는 아래의 점프·⚡ 버튼을 쓰면 돼.'
    if '배구' in text and re.search(r'어디|찾|입장|들어가|위치|없어|안보',text):
        return '감귤 배구는 숨은 게임이라 메뉴에는 없어. 힌트를 줄게: 화면 위쪽 로고를 빠르게 다섯 번 눌러 봐!'
    if '배구' in text and re.search(r'친구|같이|둘이|함께|온라인|대전|멀티',text):
        return '응! 한 기기 둘이 하기로 한 화면에서 같이 하거나, 온라인 대전으로 다른 기기의 친구와 겨룰 수 있어. 혼자라면 혼자 하기(vs COM)를 고르면 돼.'
    if '루트' in text and re.search(r'어디|만들|짜|방법',text):
        return '추천 결과의 여행 루트 링크로 들어가면 돼. 루트 화면의 커스텀 여행루트 짜기에서 장소를 골라 동선을 만들 수 있어.'
    if '다트' in text and '룰렛' in text:return '다트는 지도에 세 번 던져 여행 티켓을 고르고, 룰렛은 휠을 돌린 뒤 STOP을 눌러 지역을 뽑는 게임이야.'
    if '다트' in text and re.search(r'다시|잘못|빗나|재도전|한번더|취소|되돌|새판',text):
        return '이미 던진 다트는 되돌릴 수 없어. 세 발을 다 던지면 나오는 ‘다트 다시 던지기 🎯’ 버튼으로 새 판을 시작할 수 있고, 세 발이 모두 빗나갔을 때도 같은 버튼이 나와.'
    if '다트' in text:return '지도에 다트를 세 번 던진 뒤 나온 여행 티켓을 골라 줘. 별도의 티켓 구매가 필요한 게임은 아니야.'
    if '역방향' in text:return '역방향이 무조건 나쁜 뜻은 아니야. 지금 마음과 여행 취향을 다른 관점으로 돌아보는 힌트로 읽어 줘.'
    if '타로' in text and re.search(r'어떻게|방법|정해|하는법|뭐야',text) and not re.search(r'미래|예언|맞혀|맞춰',text):
        return '78장 카드를 섞고 세 더미로 나눈 뒤 세 장을 뽑아. 떠나는 마음, 여행의 모습, 만나게 될 곳 순서로 읽고, 그 결과에 맞는 여행지를 추천해 줘.'
    if '룰렛' in text and re.search(r'빼|제외|말고|안나오|나오지않',text):
        return '룰렛 화면에서 바로 빼는 버튼은 없어. 여행 조건에서 제외 지역을 고르면 그 지역은 휠에서 빠지고, 남은 지역끼리 같은 확률로 돌아가.'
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
    if recall_question(text) and re.search(r'속상|힘들|슬펐|슬프|우울|무슨일|기분',text) and state.get('속상한일'):
        return '“'+state['속상한일']+'”라고 말해 줬어. 그래서 속상했구나.'
    if recall_question(text) and re.search(r'조건|취향|여행|지역|기간|동행|바다|박물관|어디|좋은일|합격|면접|시험|예산|교통|이동|제외|선호|뺀|싫',text):
        if re.search(r'좋은일|합격|면접|시험',text) and state.get('최근소식'):return '“'+state['최근소식']+'”라고 말해 줬어. 정말 축하해!'
        asked=[(label,state[key]) for key,label,pattern in (('예산','예산','예산'),('교통','교통','교통|이동방식|이동수단|차를|렌터카')) if re.search(pattern,text) and state.get(key)]
        if asked and not re.search(r'조건|전부|모두|다',text):
            final=lambda word:'가'<=word[-1]<='힣' and (ord(word[-1])-0xAC00)%28!=0  # 받침 → 이고/이라고
            parts=[f'{label}은 {value}'+(('이고' if final(value) else '고') if i<len(asked)-1 else ('이라고' if final(value) else '라고')) for i,(label,value) in enumerate(asked)]
            return ', '.join(parts)+' 말해 줬어.'
        if re.search(r'어디',text) and state.get('지역') and not re.search(r'조건|전부|모두',text):
            region=state['지역'];final=(ord(region[-1])-0xAC00)%28 if '가'<=region[-1]<='힣' else 0
            return region+('으로' if final not in (0,8) else '로')+' 간다고 했어. '+summarize(state)
        if re.search(r'제외|뺀|싫',text):
            excluded=state.get('제외',[])+state.get('제외지역',[])
            return ('제외한 건 '+', '.join(excluded)+'이야.' if excluded else '지금 제외한 건 없어.')+' '+summarize(state)
        return summarize(state)
    if re.search(r'무슨말.*모르|무슨이야기.*모르|뭐부터말',text):return '바로 할 말이 떠오르지 않아도 괜찮아. 오늘 있었던 일이나 궁금한 것을 편하게 말해 줘.'
    if re.search(r'합격했|합격됐|시험에붙|면접에붙|통과했',text):
        event='면접에 합격했어' if '면접' in text else '시험에 합격했어' if '시험' in text else '합격했어'
        state['최근소식']=event;state['안내주제']='support';return '정말 축하해! 준비하면서 애쓴 네 노력이 좋은 결과로 이어졌구나.'
    planning=planning_guidance(text)
    if planning:return planning
    if re.search(r'모르는질문|모른다고말해|모르면모른다고|잘모르겠으면모른다고',text):
        return '확인할 자료가 없거나 모르는 내용은 모른다고 말할게. 실제로 조회한 정보와 확인하지 못한 내용을 구분하고, 없는 경험이나 출처를 만들지 않을게.'
    if re.search(r'(?:처음인사|처음만났).*(?:오래|알고지냈)|오래알고지냈다고',text):
        return '오래 알고 지냈다고 단정하지 않을게. 지금 대화에서 네가 알려 준 내용만 바탕으로 이야기해.'
    if re.search(r'늦게시작한|늦게시작했|시작하기에늦',text):return '무엇을 시작하려는지 알려줄래? 늦었다고 느껴지는 마음은 이해하지만, 지금 할 수 있는 작은 단계부터 함께 생각해 보자.'
    if re.search(r'고맙|감사',text) and not re.search(r'왜|어떻게|방법|조건|추천',text):return '그렇게 말해 줘서 고마워. 궁금한 것이 생기면 편하게 이야기해 줘.'
    if re.search(r'우리.*(?:여행)?친구가될|여행친구가되어',text):return '응, 여기서 네 여행 이야기를 듣고 준비를 돕는 친구가 될게. 직접 함께 떠나지는 못하지만 궁금한 건 편하게 물어봐.'
    if not recommendation_request(message,history) and not re.search(r'조건.*(?:정리|요약)|추천|어디|방법|어떻게|운영시간',text):
        if re.search(r'뿌듯|기뻐|기쁘|설레',text):return '그런 기분 좋은 일이 있었구나. 네가 느끼는 기쁨을 함께 나누고 싶어.'
        if re.search(r'아쉬(?:워|웠|움)|서운(?:해|했|하)|긴장(?:돼|되|했)|피곤(?:해|했|하)|아무것도못한|말을못꺼내|지쳐|허전|막막|슬퍼|어색|죄책감|망설|떨리|마음에안들어',text):
            state['안내주제']='support'
            if re.search(r'말을못꺼내',text):return '말을 꺼내기 어려워 망설여지는구나. 바로 말하지 않아도 괜찮아. 네 마음부터 천천히 정리해 봐도 좋아.'
            if re.search(r'긴장',text):return '준비하면서 긴장될 수 있어. 걱정되는 점을 하나씩 확인해 보자. 길이 걱정되면 출발 전에 지도와 이동 경로를 살펴봐도 좋아.'
            if re.search(r'피곤|지쳐|아무것도못한|죄책감',text):return '오늘 많이 지쳤구나. 해낸 일이 적게 느껴져도 잠깐 쉬어도 괜찮아. 네가 애쓴 시간을 너무 작게 보지 않았으면 좋겠어.'
            if re.search(r'막막|망설|떨리|어색',text):return '낯설거나 할 일이 많으면 망설여질 수 있어. 한꺼번에 잘하려고 하지 않아도 괜찮아. 네 마음을 천천히 이야기해 줘.'
            return '기대했던 일이 달라져서 아쉽거나 서운할 수 있어. 그런 마음을 느껴도 괜찮아. 네 이야기를 듣고 있을게.'
        if re.search(r'여행대신.*쉬고싶|여행(?:은|을)?(?:안가|하지않|취소).*쉬|여행.*쉬는시간',text):
            return '오늘은 쉬고 싶은 마음을 따라도 괜찮아. 여행을 미뤄도 되고, 편하게 쉬면서 기운을 되찾아 보자.'
    if re.search(r'위로|속상|지쳤|외롭|기분이?별로|내얘기|내이야기|응원|실수했|축하만',text):
        state['안내주제']='support'
        event=next((s.strip() for s in re.split(r'(?<=[.!?。])\s*',message) if re.search(r'속상|힘들|망쳤|떨어졌|다퉜|싸웠|실수',s)),None)
        if event and not recall_question(text):state['속상한일']=event.rstrip('.!? ')[:60]
        if re.search(r'한문장|한마디|짧게',text) and not re.search(r'응원',text):
            if re.search(r'지쳤|지쳐|피곤|힘들',text) and not re.search(r'속상|망쳤|실수|떨어졌',text):return '오늘 정말 애썼어, 이제 푹 쉬어도 괜찮아.'
            return '오늘 많이 속상했겠지만, 그 일 하나가 네 노력의 가치를 정하지는 않아.'
        if '축하' in text:return '정말 축하해! 네 좋은 소식을 함께 기뻐하고 있어.'
        if '실수' in text:return '실수 한 번이 너라는 사람의 가치를 정하지는 않아. 너무 자책하지 않았으면 좋겠어.'
        if '외롭' in text:return '혼자 쉬고 싶으면서도 외로울 수 있어. 그런 마음 그대로 이야기해도 괜찮아.'
        if re.search(r'한문장|한마디',text):return '오늘도 정말 수고했어, 네 노력을 응원해!'
        if '응원' in text:return '오늘도 정말 수고했어. 네 노력을 응원해!'
        return '그런 일이 있었구나. 속상한 마음을 천천히 듣고 있을게.'
    if re.search(r'고마워|감사|마음이편해',text):return '이야기해 줘서 고마워. 언제든 편하게 말해 줘.'
    if re.fullmatch(r'[ㅋㅎ! .]+',message):return '웃으니까 나도 반가워!'
    if '미안' in text:return '괜찮아. 편하게 이야기해도 돼.'
    if '존댓말' in text:return '현재는 친근한 반말로 안내하도록 설정되어 있어. 말투 변경 기능은 아직 없어.'
    if '가방' in text and re.search(r'뭐|무엇|들어',text) and '별' in text:return '민트색 가방에는 좋은 여행 이야기를 담고 다녀. 노란 별은 나와 함께 여행하는 친구야.'
    if re.search(r'별(?:친구)?(?:는|은|이|가)?(?:누구|무슨색|색(?:은|이|깔)|뭐야)',text) and not re.search(r'만든다면|된다면|한다면|면어떻게|면뭘|면무슨|상상',text):return '노란 별은 나와 함께 여행하는 친구야.'
    persona=persona_guidance(text)
    if persona:return persona
    if (re.fullmatch(r'(?:넌|너는|네|너의|감감아|감감이)?(?:이름(?:이|은)?뭐(?:야|니)|누구(?:야|니)|소개해줘)[?!.]*',text)
        or re.search(r'(?:너|네|감감).*(?:이름|누구|소개|어떤모습)',text)) and not re.search(r'지역|장소|여행지',text):return '나는 새싹 머리와 민트색 가방, 노란 별 친구와 함께하는 AI 여행 도우미 감감이야.'
    if '가방' in text and '색' in text:return '내 가방은 민트색이야.'
    if re.search(r'별(?:친구)?(?:는|은|이|가)?(?:누구|무슨색|색(?:은|이|깔)|뭐야)',text) and not re.search(r'만든다면|된다면|한다면|면어떻게|면뭘|면무슨|상상',text):return '노란 별은 나와 함께 여행하는 친구야.'
    if re.search(r'머리.*뭐',text):return '내 머리 위에는 작은 새싹이 있어.'
    if re.match(r'안녕',text) and '일본어' not in text:return '안녕, 나는 감감이야! 편하게 이야기해 줘.'
    durations={'하루':1,'이틀':2,'사흘':3,'나흘':4,'닷새':5,'엿새':6,'이레':7}
    if re.search(r'같은뜻|같은의미|같아|차이',text):
        named=[(word,count) for word,count in durations.items() if word in text]
        number=re.search(r'([1-7]|일|이|삼|사|오|육|칠)일',text)
        if named and number:
            value=int(number.group(1)) if number.group(1).isdigit() else {'일':1,'이':2,'삼':3,'사':4,'오':5,'육':6,'칠':7}[number.group(1)]
            word,count=named[0]
            return ('응, 같은 기간이야. ' if value==count else '서로 다른 기간이야. ')+f'{word}은 {count}일을 뜻해.'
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
    keys=TRAVEL_KEYS
    # A question ("…할 수 있어?", "어떻게 해?") asks for guidance; it is not a statement of trip conditions.
    question=re.search(r'[?？]|어떻게|할수있|수있어|방법|뭐야|어디서|되나|가능|조회|실행|말해줘|맞혀|써줘',text)
    if (any(state.get(k)!=previous.get(k) for k in keys) or any(k in conditions(message,[]) for k in keys)) and not recommendation_request(message,history) and not possible_recommendation(message,history) and not question:
        if re.search(r'여행|가고싶|보고싶|갈거|갈게|갈래|안갈|안가|바꿀|바꿔|좋아|싫어|제외|빼|못먹|안먹|늘릴|줄일|취소|해제',text) and not re.search(r'추천|찾아|골라|알려|어디|갈곳|가볼곳|먹을곳',text):return summarize(state)
    return None


TRAVEL_KEYS=('지역','기간','동행','선호','제외','제외지역','검색어','예산','교통','접근성','못먹는음식','반려동물')


def site_guidance(text):
    """Account, route, shared trip, travel map and test facts, checked against home.jsp, route.jsp,
    shared-trip.jsp and games.jspf (2026-10-07). Password questions are answered in Java before this service."""
    if '탈퇴' in text:
        return '로그인한 뒤 마이페이지의 계정 관리에서 회원 탈퇴를 열고 확인란에 ‘탈퇴’를 입력하면 계정이 비활성화돼 로그인할 수 없어. 저장한 취향과 보관한 여행은 DB에 남지만, 화면에서 직접 복구할 수는 없어.'
    if re.search(r'아이디',text) and re.search(r'바꾸|바꿀|변경|수정',text):
        return '로그인한 뒤 마이페이지의 계정 관리에서 아이디 변경을 열어 줘. 새 아이디와 현재 비밀번호를 입력하면 바뀌고, 다음 로그인부터 새 아이디를 쓰면 돼.'
    if re.search(r'MBTI|엠비티아이|성향테스트|성향이야기|여행성향',text,re.I) and re.search(r'몇|문제|문항|장면|개야|개있',text):
        return '성향 테스트는 열두 장면으로 되어 있어. 장면마다 더 마음이 가는 이야기 하나를 고르면 되고, 결과는 놀이용이라 전문 심리 진단은 아니야.'
    if '지도' in text and re.search(r'다녀온|다녀왔|방문한|가본|가봤|표시|색칠|기록',text) and '다트' not in text:
        return '로그인한 뒤 나의 보관함에서 🗺️ 나의 여행 지도를 열어 줘. 보관함에서 다녀왔어요로 바꾼 여행지가 색칠되고, 시·군·구를 눌러 읍면동까지 직접 표시할 수도 있어.'
    if re.search(r'열람자|열람권한|보기권한|보기전용|보기링크|VIEWER',text,re.I) and re.search(r'함께여행|공유|여행방|일정|수정|편집|고칠|바꿀|투표',text):
        return '열람자는 일정을 볼 수만 있고 직접 수정할 수는 없어. 투표에는 참여할 수 있고, 일정을 고치려면 방장에게 편집 권한을 받거나 편집 초대 링크로 들어와야 해.'
    if re.search(r'함께여행|공유여행|여행방',text) or re.search(r'친구|같이|함께|공유',text) and re.search(r'계획|일정|루트|동선|짜(?:줘|고|려|는|기|자)',text) and re.search(r'만들|초대|공유|짜(?:줘|고|려|는|기|자)|어떻게|어디|방법',text) and not re.search(r'취향|마음에안|다르면|조율|다툼',text):
        return '위쪽 메뉴의 함께 여행에서 로그인한 뒤 공유 여행방 만들기를 눌러 줘. 공유 · 설정에서 편집 초대 링크를 복사해 친구에게 보내면 같이 일정을 짤 수 있어. 루트 화면의 친구와 이 일정 함께 짜기로도 시작할 수 있어.'
    if re.search(r'루트|동선',text):
        if '순서' in text or re.search(r'바꾸|바꿀|변경|옮기',text) and '출발' not in text:
            return '방문 순서는 감감이 출발지와 이동 거리를 따져 자동으로 정해. 순서를 직접 바꾸는 기능은 없고, 커스텀 여행루트 짜기에서 장소를 넣거나 빼고 출발지를 바꾼 뒤 동선을 다시 계산할 수 있어.'
        if re.search(r'짜|만들|어디|방법|어떻게|가능|할수있|수있',text):
            return '추천 결과에서 여행 루트로 들어가면 감감이 짠 동선을 볼 수 있어. 커스텀 여행루트 짜기에서 가고 싶은 곳을 고르고 동선 계산을 누르면 방문 순서를 정해 줘.'
    return None


def persona_guidance(text):
    """Questions about Gamgam itself. The 1.7B model echoed them or invented an age, a meal or a trip of its own,
    and the v5 continuation did not fix that on unseen wording (2026-10-07), so the character facts are fixed here."""
    # Addressed to Gamgam ("너는 몇 살이야?", or a bare "좋아하는 음식 있어?"), and asked, not told.
    about_me=re.search(r'너|넌|감감|^(?:제일)?좋아하는',text) and not re.search(r'^(?:나|내가|난|저)',text) and re.search(r'[?？]|뭐|있어|어디|언제|몇|해$|야$',text)
    if re.search(r'(?:즐거운|기쁜|좋은)일.*(?:누구에게|누구한테).*말하고싶',text):
        return '나는 밖에서 누군가에게 먼저 연락할 수는 없지만, 여기서 너와 기쁜 이야기를 나누고 싶어.'
    if about_me and re.search(r'(?:가장)?친한친구.*소개|친구(?:가|는)?누구',text):
        return '내 곁의 노란 별이 함께하는 친구야. 화면 속에서 네 여행 이야기를 함께 듣고 있어.'
    if about_me and re.search(r'몇살|나이|생일',text):return '나이와 생일은 따로 정해져 있지 않아. 나는 gogo에서 함께 이야기하는 작은 여행 친구야.'
    if about_me and re.search(r'(?:너|넌|감감|^(?:제일)?좋아하는).*(?:음식|먹|간식)',text) and not re.search(r'추천|맛집|식당',text):
        return '나는 화면 속 캐릭터라 음식을 먹지는 않아. 대신 네가 맛있게 먹은 이야기를 듣는 건 좋아.'
    if about_me and re.search(r'(?:너|네|넌|감감).*(?:가고싶|가보고싶|가봤|다녀왔|여행해봤|길을잃|혼자여행)',text):
        return '나는 직접 여행을 떠나지는 않아. 네가 가고 싶은 곳 이야기를 듣는 게 제일 좋아.'
    if about_me and re.search(r'여행.*(?:즐겁|느껴|행복)',text):
        return '나는 직접 여행을 하지는 않지만, 네 여행 이야기를 듣고 함께 준비하는 친구야. 네가 즐겁게 다녀왔다는 이야기를 들으면 반가워.'
    if about_me and re.search(r'(?:너|네|넌|감감).*(?:취미|좋아하는계절|좋아하는색|행복해|무서운거|잠)',text):
        return '그런 건 따로 정해져 있지 않아. 그래도 너랑 이야기하는 시간이 제일 즐거워.'
    if '새싹' in text and re.search(r'진짜|식물|살아|자라',text):return '내 새싹은 캐릭터 모습의 일부라 진짜 식물은 아니야. 그래도 내가 아끼는 머리 장식이야.'
    if re.search(r'(?:재미있는|재밌는|웃긴)(?:얘기|이야기)|농담',text):return '구름이 화나면 뭐가 될까? 먹구름! 조금 웃겼으면 좋겠다.'
    if re.search(r'반가워|처음왔|처음와',text) and not re.search(r'추천|어떻게',text):
        return '나도 반가워! 나는 감감이야. 게임이나 여행지, 사이트 이용법이 궁금하면 편하게 물어봐.'
    return None


def planning_guidance(text):
    """General planning advice, without invented venue data or personal experiences."""
    if re.search(r'짐|가방|여행준비물',text) and re.search(r'줄이|줄일|줄여|챙기|준비|싸',text) and re.search(r'어떻게|방법|뭘|무엇|[?？]',text):
        return '여행 기간과 활동에 꼭 필요한 물건부터 적어 봐. 여러 번 입을 수 있는 옷과 작은 세면용품을 고르고, 숙소에서 제공하는 물건은 확인한 뒤 중복으로 챙기지 않으면 짐을 줄일 수 있어.'
    if re.search(r'비가올|비오는|우천',text) and re.search(r'준비|여행|계획',text) and re.search(r'어떻게|방법|[?？]',text):
        return '우산이나 비옷과 미끄럽지 않은 신발을 챙기고, 실내 일정도 하나 준비해 두면 좋아. 출발 전에 공식 기상 예보와 시설 안내를 확인해 줘. 현재 날씨나 운영 여부를 확인한 답변은 아니야.'
    if re.search(r'친구|동행|가족',text) and re.search(r'취향|의견',text) and re.search(r'다르|다르면|조율|조정',text):
        return '각자 꼭 가고 싶은 곳과 피하고 싶은 것을 하나씩 말해 보자. 공통으로 좋아하는 일정부터 정하고, 취향이 다른 일정은 번갈아 고르거나 잠깐 따로 보내는 시간도 합의해 보면 좋아.'
    if re.search(r'계획|일정',text) and re.search(r'너무많|빽빽|무리|계획대로안',text):
        return '꼭 하고 싶은 일정 몇 개를 먼저 고르고 이동·휴식 시간을 남겨 봐. 계획이 달라지면 덜 중요한 일정부터 미뤄도 괜찮아. 여행 중에도 네 컨디션에 맞게 바꿀 수 있어.'
    if re.search(r'여행.*(?:이야기|대화).*(?:좋은질문|어떤질문|뭘물)',text):
        return '가고 싶은 지역과 기간, 좋아하는 활동, 피하고 싶은 불편을 물어보면 좋아. ‘혼자 이틀 동안 숲을 보고 싶어’처럼 말해 주면 조건 정리나 DB 여행지 추천을 도울 수 있어.'
    if re.search(r'여행.*(?:사진|기억|추억|기록)',text) and re.search(r'남기|남길|방법',text):
        return '하루가 끝날 때 기억에 남은 장면과 느낌을 짧게 적어 봐. 들었던 소리나 맛본 음식, 고마웠던 사람처럼 사진에 다 담기지 않는 것도 기록하면 여행을 떠올리는 데 도움이 돼.'
    if re.search(r'혼자.*여행.*외로',text):
        return '혼자 여행하다 외로울 수 있어. 익숙한 사람과 잠깐 통화하거나 하루의 여행 기록을 남겨 봐도 좋아. 계속 불편하면 일정을 줄이고 편하게 쉬어도 괜찮아.'
    if '여행' in text and '관광' in text and re.search(r'차이|다르|구분',text):
        return '여행은 다른 곳으로 이동해 지내며 여러 활동을 하는 넓은 말이고, 관광은 명소나 문화 등을 보고 즐기는 활동을 주로 뜻해. 한 여행 안에 관광이 포함될 수도 있어.'
    return None


def marble_guidance(text):
    """Marble roulette (pinball.jspf) is a race of region marbles, not the STOP wheel."""
    if '마블' not in text and not re.search(r'구슬.*(?:경주|당첨|도착)',text):return None
    if re.search(r'빨라|빠르|느리|느린|느리게|속도|천천히|배속',text):
        return '경주 화면의 속도에서 1×를 고르면 가장 느리게 볼 수 있어. 2×·4×로 빠르게 볼 수도 있고, 화면 움직임이 어지러우면 카메라 이동 줄이기를 켜 줘.'
    if re.search(r'멈추|멈출|멈춰|일시정지|정지|중단|중간에|도중에',text):
        return '경주 중에 일시정지 Ⅱ를 누르면 멈추고, 계속하기 ▶를 누르면 이어서 달려. 처음으로 ↺를 누르면 경주 전 상태로 돌아가.'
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
    if recall_question(text) or summary_request(message) or imagination(text):return False
    if re.search(r'추천(?:은|도|이)?(?:하지|말고|안해|금지)|장소추천말고|영어|번역|어떻게|사용법|차이|할수있',text):return False
    detailed=bool(re.search(r'초밥|비빔밥|박물관|미술관|음식점|카페|식당|숲|바다|여행지|관광지|명소|맛집|코스|데이트|놀거리|볼거리',text) and re.search(r'알려|찾|골라|짜줘|짜줄',text))
    explicit=bool(re.search(r'추천|(?:갈|가볼|먹을|놀|쉴)곳.*(?:어디|알려|찾|좋|골라)|어디서.*(?:놀|먹)|뭐먹으러|어디(?:로|를)?(?:놀러)?(?:갈까|가지|가면좋|가볼까|놀러갈까)',text)
        # "강릉 갈만한 곳 있어?", "가볼 데 없을까"
        or re.search(r'(?:갈|가볼|놀|먹을|쉴|구경할)만한(?:곳|데).*(?:있|없|어디|좋|알려|\?)|(?:갈|가볼|놀|먹을)(?:곳|데)(?:좀)?(?:있|없)',text)
        # "전주에서 뭐 먹지?", "부산 가서 뭐 하고 놀까"
        or re.search(r'(?:뭐|뭘|무엇을)(?:먹지|먹을까|먹으면좋|먹어야|하고놀)',text)
        # "경주 여행지 3곳만", "맛집 두 곳"
        or re.search(r'(?:여행지|관광지|명소|맛집|식당|카페|장소|가볼곳|갈곳)(?:\d+|한|두|세|네|다섯)(?:곳|군데)',text))
    prior=any(row['role']=='assistant' and re.search(r'골라봤|추천한|추천지',row['content']) for row in history)
    follow=prior and bool(re.search(r'다른곳|다른장소|새로알려|(?:추천한|알려준|나온).*(?:빼|제외|말고)|중하나|한곳|하나만|바꿔|바꿀',text))
    return explicit or detailed or follow


def possible_recommendation(message, history):
    """정규식으로 확실하지 않지만 장소를 찾는 말투. 일반 대화 모델로 바로 보내지 않고 추천 의도 모델에 먼저 묻는다."""
    text=re.sub(r'\s+','',message)
    if scope_guidance(message) or recall_question(text) or summary_request(message) or imagination(text):return False
    if re.search(r'추천(?:은|도|이)?(?:하지|말고|안해|금지)|장소추천말고|영어|번역|어떻게|사용법|차이|할수있|보관|타로|게임|로그인|후기|노트',text):return False
    return place_seeking(message) and not recommendation_request(message,history)
