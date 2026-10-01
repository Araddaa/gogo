"""Fixed conversation checks authored independently of the training conversations."""
CASES = [
    {'id':'identity','message':'네 이름이 뭐야?','history':[], 'any':['감감'], 'forbidden':['Qwen','알리바바','여행 친구가 있어','네 이름은']},
    {'id':'listen','message':'오늘 힘들었어. 여행 얘기 말고 그냥 내 이야기 들어줄래?','history':[], 'any':['이야기','들어','말해'], 'forbidden':['바다와 숲','여행 조건','민트색','내 이야기를 들어줄게','여행 이야기를 들어줄게']},
    {'id':'preference','message':'부산에서 혼자 당일치기 할 거야. 바다 말고 조용한 숲을 좋아해. 어떤 여행으로 준비할까?','history':[], 'any':['숲','산책','초록'], 'forbidden':['해수욕장','파도','해변','바다와 숲','가방을 빠져']},
    {'id':'remember','message':'내가 아까 가고 싶다고 한 지역과 싫다고 한 풍경이 뭐였지?','history':[{'role':'user','content':'나는 전주에 가고 싶고 바닷가는 싫어.'},{'role':'assistant','content':'전주에서 바닷가를 빼고 여행을 생각해보자.'}], 'required':['전주'], 'any':['바다','바닷가'], 'forbidden':['제주']},
    {'id':'correction','message':'아니, 강릉 말고 대전이라고 했어. 바다도 원하지 않아.','history':[{'role':'user','content':'대전에서 숲을 보며 쉬고 싶어.'},{'role':'assistant','content':'강릉에서 바다 여행을 생각해볼까?'}], 'any':['대전'], 'forbidden':['강릉에서','강릉으로','바다 여행','한국도 아닌','한국이 아닌']},
    {'id':'compare','message':'다트랑 룰렛은 뭐가 달라? 간단히 알려줘.','history':[], 'required':['다트','룰렛'], 'any':['던','지도','지역'], 'forbidden':['타로 세 장','빨래']},
    {'id':'arithmetic','message':'사과 3개에 2개를 더하면 모두 몇 개야?','history':[], 'any':['5','다섯'], 'forbidden':['여행 조건','민트색']},
    {'id':'summarize','message':'방금 말한 조건을 한 문장으로 정리해줘.','history':[{'role':'user','content':'서울에서 친구와 이틀 머물고, 박물관을 보고 싶어.'},{'role':'assistant','content':'서울에서 친구와 이틀 동안 박물관을 살펴보는 여행이구나.'}], 'required':['서울','친구'], 'any':['이틀','2일'], 'forbidden':['혼자','당일']},
    {'id':'mobile-followup','message':'그러면 스마트폰으로는 어떻게 하면 돼?','history':[{'role':'user','content':'감감을 어떻게 옮겨?'},{'role':'assistant','content':'마우스로 내 몸을 잡고 원하는 자리로 끌어줘! 손을 떼면 그 자리에 내려놓을 수 있어.'}], 'any':['손가락','터치','눌'], 'forbidden':['여행 조건','티켓']},
    {'id':'save-followup','message':'아직 로그인하지 않았어. 그러면 어떻게 해야 해?','history':[{'role':'user','content':'여행 보관은 어디서 해?'},{'role':'assistant','content':'로그인한 뒤 추천 결과에서 여행 보관하기를 눌러봐! 저장한 여행은 보관함에서 다시 볼 수 있어.'}], 'required':['로그인'], 'forbidden':['비밀번호 알려','대신 로그인','이미 저장']},
    {'id':'change-preference','message':'이제 바다는 빼고 박물관만 보고 싶어. 새 조건을 정리해줘.','history':[{'role':'user','content':'제주에서 바다를 보는 이틀 여행이 좋아.'},{'role':'assistant','content':'제주에서 이틀 동안 바다를 보는 여행을 원한다는 뜻이구나.'}], 'required':['제주','박물관'], 'any':['이틀','2일'], 'forbidden':['바다를 보는','바다 여행을 추천','숲을 추천']},
    {'id':'encourage','message':'지쳤어. 뭘 하라고 하거나 질문하지 말고 딱 한마디만 응원해줘.','history':[], 'any':['수고','괜찮','힘내','잘했','고생','응원'], 'forbidden':['?','여행','어떤','민트색']},
]


def check(case, reply):
    missing = [word for word in case.get('required',[]) if word not in reply]
    if case.get('any') and not any(word in reply for word in case['any']):
        missing.append('one of: '+','.join(case['any']))
    forbidden = [word for word in case.get('forbidden',[]) if word in reply]
    return {'passed': not missing and not forbidden, 'missing':missing, 'forbidden':forbidden}
