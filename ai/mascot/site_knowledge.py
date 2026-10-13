"""Site facts for questions about using gogo (2026-10-13). Each fact is one sentence in Gamgam's voice that answers a
question on its own: what a visitor sees (button and menu labels as on screen) and what does not exist. The model
reads the question, picks the sentences that answer it, and the reply is those sentences. Checked against home.jsp,
onboarding, games, pinball, worldcup, route, shared-trip, demo-photos, place-info, mascot.js, travel-notes and
AuthServlet; test_confidence_20261013 checks every quoted label against the JSP/JS sources."""
import re

SECTIONS = [
    {'topic': '회원가입·로그인', 'keywords': ['회원가입', '가입', '로그인', '로그아웃', '아이디', '비밀번호', '자동로그인', '아이디기억', '계정', '별명', '닉네임'],
     'facts': ['회원가입은 화면 위쪽 로그인 버튼을 누른 뒤 창 아래 ‘처음 오셨나요? 회원가입’을 누르면 돼.',
               '가입할 때는 아이디(영문·숫자·밑줄 3~40자), 비밀번호(10~128자), 별명(1~30자)을 넣고 ‘회원가입하고 시작하기’를 누르면 돼.',
               '이미 누가 쓰는 아이디로는 가입할 수 없어.',
               '로그인은 화면 위쪽 로그인 버튼을 눌러 아이디와 비밀번호를 넣으면 돼. 시작 화면의 ‘로그인하고 시작하기’도 같은 창을 열어.',
               '로그인 창에는 ‘아이디 기억’과 ‘자동 로그인’이 있어. 자동 로그인은 30일 유지되니까 공용 기기에서는 쓰지 마.',
               '로그인 창에서 ‘비회원으로 계속하기’를 골라도 돼.',
               '로그아웃은 오른쪽 위 별명 버튼을 누르고 ‘로그아웃’을 고르면 돼.',
               '아이디 찾기와 비밀번호 재설정 기능은 없어.',
               '별명을 바꾸는 기능은 없어.',
               '위쪽 메뉴는 스크롤을 맨 위로 올려야 보여.']},
    {'topic': '마이페이지·계정 관리', 'keywords': ['마이페이지', '계정관리', '아이디변경', '아이디바꾸', '비밀번호변경', '비밀번호바꾸', '탈퇴', '프로필'],
     'facts': ['마이페이지는 로그인한 뒤 오른쪽 위 별명 버튼을 누르고 ‘마이페이지 →’를 고르면 들어갈 수 있어. 메인 메뉴에는 없어.',
               '마이페이지에서는 여행 성향, 보관한 여행과 다녀온 여행 수, 내가 좋아하는 여행 테마를 볼 수 있어.',
               '마이페이지의 ‘취향 다시 설정하기 →’로 좋아하는 테마를 다시 고를 수 있어.',
               '아이디는 마이페이지 계정 관리에서 새 아이디와 현재 비밀번호를 넣고 ‘아이디 변경하기 →’를 누르면 바뀌어.',
               '비밀번호는 마이페이지 계정 관리에서 현재 비밀번호와 새 비밀번호(10자 이상)를 넣고 ‘비밀번호 변경하기 →’를 누르면 바뀌어. 바꾸면 지금 기기에서 로그아웃돼.',
               '회원 탈퇴는 마이페이지 계정 관리에서 확인란에 ‘탈퇴’를 입력하고 ‘계정 비활성화하기’를 누르면 돼. 탈퇴하면 화면에서 되돌릴 수 없어.',
               '프로필 사진을 바꾸는 기능은 없어.']},
    {'topic': '비회원 이용', 'keywords': ['비회원', '로그인없이', '가입없이', '로그인안하', '가입안하', '회원이랑', '회원과'],
     'facts': ['비회원도 모든 게임과 여행지 추천, 여행지 상세 정보와 후기 보기, 여행지 월드컵, 여행 루트 짜기를 쓸 수 있어.',
               '여행지 보관, 나의 보관함, 마이페이지, 나의 여행 지도, 후기 쓰기, 함께 여행은 로그인해야 쓸 수 있어.',
               '비회원의 취향과 여행 조건은 계정에 저장되지 않아.']},
    {'topic': '여행 조건·취향', 'keywords': ['여행조건', '조건', '취향', '이동방식', '여행스타일', '제외지역'],
     'facts': ['처음에는 ‘STEP 1 · 취향 설정’에서 자연·도시·바다·음식·카페·문화·활동·휴식 중 3개 이상 고르고 ‘선택 완료 →’를 누르면 돼.',
               '다음 화면에서 여행 지역, 기간, 동행, 현지 예산, 여행 테마, 여행 스타일, 이동 방식, 제외 지역을 고르고 ‘게임 고르러 가기 →’를 누르면 돼.',
               '여행 조건을 바꾸려면 게임 라운지의 ‘← 조건 다시 보기’를 누르면 돼.',
               '추천에는 지역·테마·제외 지역만 반영되고, 기간·예산·이동 방식은 메모용이야.',
               '모든 지역을 제외하면 다음으로 넘어갈 수 없어.']},
    {'topic': '추천 결과', 'keywords': ['추천결과', '결과화면', '다시발견', '다시추천'],
     'facts': ['추천 결과 화면에는 ‘다시 발견하기’, ‘여행 루트 짜기 ↝’, ‘여행 보관하기 ♡’ 버튼이 있어.',
               '추천 결과 화면에는 공유 버튼이 없어. 친구랑 보려면 함께 여행방을 만들어야 해.',
               '추천 결과는 30분이 지나면 만료돼서 보관할 수 없어.']},
    {'topic': '여행지 상세 정보', 'keywords': ['상세', '자세히', '주소', '추천점수', '지도에서', '카카오맵', '영업시간', '메뉴정보'],
     'facts': ['추천 결과나 보관함에서 여행지 카드를 누르면 상세 창이 열려.',
               '상세 창에는 주소, 추천 점수, ‘지도에서 위치 보기 ↗’(카카오맵), 보관 버튼, 여행자 후기와 여행 팁이 나와.',
               '정보가 있는 음식점은 상세 창에 대표 메뉴, 영업시간, 휴무일, 주차 정보도 나와.',
               '운영 시간이나 입장료, 휴무는 방문 전에 꼭 직접 확인해 줘.',
               '장소마다 개인 메모를 남기는 기능은 없어.']},
    {'topic': '여행 보관함', 'keywords': ['보관', '저장', '다녀왔어요', '가고싶어요'],
     'facts': ['여행 보관은 로그인한 뒤 추천 결과에서 ‘여행 보관하기 ♡’를 누르면 나의 보관함에 저장돼.',
               '나는 여행을 대신 저장할 수 없어.',
               '나의 보관함은 오른쪽 위 별명 버튼을 누르고 ‘나의 보관함 →’를 고르면 열려.',
               '보관함의 여행 카드에는 ‘다녀왔어요’와 ‘보관 취소’ 버튼이 있어.',
               '다녀온 여행은 다시 눌러서 ‘가고 싶어요로 변경’할 수 있어.']},
    {'topic': '나의 여행 지도', 'keywords': ['여행지도', '나의여행지도', '색칠', '다녀온곳', '방문한곳'],
     'facts': ['나의 여행 지도는 로그인한 뒤 나의 보관함에서 ‘🗺️ 나의 여행 지도’를 누르면 열려.',
               '보관함에서 다녀왔어요로 바꾼 여행지가 지도에 색칠돼.',
               '지도에서 시·군·구를 눌러 읍면동까지 직접 표시할 수 있어.']},
    {'topic': '다트 게임', 'keywords': ['다트'],
     'facts': ['다트는 지도에 다트를 세 번 던지고, 나온 여행 티켓 중 하나를 고르는 게임이야.',
               '티켓은 사는 게 아니라 고르기만 하면 돼.',
               '이미 던진 다트는 되돌릴 수 없어.',
               '세 발을 다 던지거나 모두 빗나가면 ‘다트 다시 던지기 🎯’로 새 판을 시작하면 돼.']},
    {'topic': '지역 룰렛', 'keywords': ['룰렛', '지역룰렛'],
     'facts': ['지역 룰렛은 휠을 돌린 뒤 ‘STOP! 여기서 멈추기’를 누르면 천천히 멈추면서 당첨 지역이 정해져.',
               '룰렛 화면에는 지역을 빼는 버튼이 없어. 여행 조건에서 제외 지역을 고르면 휠에서 빠져.',
               '룰렛 화면의 ‘후보 지역·조건 바꾸기 ↗’로 조건 화면에 갈 수 있어.']},
    {'topic': '마블 룰렛(핀볼)', 'keywords': ['마블', '마블룰렛', '구슬', '경주', '핀볼'],
     'facts': ['‘핀볼’이라는 게임은 따로 없고, 게임 라운지의 마블 룰렛이 구슬 경주 게임이야.',
               '마블 룰렛은 내 여행 조건에 맞는 지역 구슬들이 코스를 내려가는 경주고, ‘경주 시작 ↗’을 누르면 시작돼.',
               '구슬은 알아서 굴러가서 조작하는 키는 없어.',
               '시작 전에 ‘누가 당첨되나요?’에서 첫 번째 도착과 마지막 도착 중 당첨 규칙을 고를 수 있어.',
               '경주 코스는 랜덤 탐험, 회전 정원, 구불구불 계곡 중에 고르고, ‘새 랜덤 맵 ↻’이나 ‘↻ 배치 섞기’도 쓸 수 있어.',
               '속도는 1×, 2×, 4× 중에 고를 수 있고, ‘일시정지 Ⅱ’, ‘계속하기 ▶’, ‘처음으로 ↺’ 버튼이 있어.',
               '당첨되면 ‘당첨 지역 추천 보기 ↗’로 그 지역 여행지를 볼 수 있어.',
               '마블 룰렛은 로그인 없이 할 수 있어.']},
    {'topic': '여행지 월드컵', 'keywords': ['월드컵', '토너먼트', '우승'],
     'facts': ['여행지 월드컵은 추천 결과 화면에서 해. 게임으로 추천을 받은 뒤 ‘여행지 월드컵 시작 →’을 누르면 돼.',
               '월드컵은 추천 후보가 2곳 이상일 때만 보여.',
               '월드컵은 4강, 8강, 16강, 32강 중에 시작 라운드를 고르고(기본 8강), 대진은 무작위로 짜여.',
               '월드컵에서는 두 곳 중 더 가고 싶은 곳의 ‘이곳으로 떠날래요 →’를 누르면 돼.',
               '월드컵 중에 ‘← 이전 선택 취소’나 ‘처음부터 다시 ↻’를 누를 수 있어.',
               '우승한 곳은 ‘우승 여행지 상세보기 →’로 보거나 ‘우승 여행지 보관하기 ♡’로 보관할 수 있어.',
               '월드컵은 로그인 없이 할 수 있지만, 우승 여행지를 보관하려면 로그인해야 해.']},
    {'topic': '여행 타로', 'keywords': ['타로', '카드뽑', '카드를뽑', '역방향'],
     'facts': ['여행 타로는 78장 카드를 섞고 세 더미로 나눈 뒤 세 장을 뽑아.',
               '뽑은 카드는 떠나는 마음, 여행의 모습, 만나게 될 곳 순서로 읽고, 결과에 맞는 여행지를 추천해.',
               '역방향 카드가 나쁜 뜻인 건 아니야.',
               '타로는 미래를 예언하는 게 아니라 여행지를 고르는 놀이야.']},
    {'topic': '감귤 배구', 'keywords': ['배구', '감귤배구'],
     'facts': ['감귤 배구는 메뉴에 없는 숨은 게임이야. 화면 위쪽 로고를 빠르게 다섯 번 누르면 열려.',
               '혼자 할 때는 ←→ 이동, ↑ 점프, Space 파워야.',
               '한 기기 둘이 하기, 온라인 대전, 혼자 하기(vs COM) 중에 고를 수 있어.']},
    {'topic': '여행 성향 테스트', 'keywords': ['성향', 'mbti', '엠비티아이', '테스트', '나를닮은'],
     'facts': ['성향 테스트는 위쪽 메뉴 ‘여행 발견하기’의 게임 라운지에서 ‘나를 닮은 여행’ 카드를 누르면 시작해.',
               '성향 테스트는 열두 장면이고, 장면마다 둘 중 하나를 고르면 돼. 키보드 1·2도 돼.',
               '성향 테스트 중에 ‘← 이전 장면’으로 돌아갈 수 있어.',
               '마지막에 ‘나의 여행 캐릭터 만나기 ✳’를 누르면 여행 캐릭터와 성향 키워드가 나와.',
               '결과 화면에서 ‘추천 여행지 보러 가기 →’나 ‘한 번 더 플레이 ↻’를 고를 수 있어.',
               '성향 테스트 결과는 놀이용이고 심리 진단은 아니야.',
               '로그인하고 테스트하면 마이페이지에 여행 성향이 남아.']},
    {'topic': '여행 루트', 'keywords': ['루트', '동선', '경로'],
     'facts': ['여행 루트는 추천 결과의 ‘여행 루트 짜기 ↝’를 누르면 내가 짠 동선을 볼 수 있어.',
               '‘커스텀 여행루트 짜기’에서 장소를 직접 고르고 동선 계산을 누를 수도 있어.',
               '방문 순서는 출발지와 이동 거리로 자동으로 정해지고, 직접 순서를 바꾸는 기능은 없어.']},
    {'topic': '함께 여행·공유', 'keywords': ['함께여행', '공유', '여행방', '초대', '열람자', '친구랑같이', '친구와같이', '같이짜', '링크'],
     'facts': ['함께 여행은 로그인한 뒤 위쪽 메뉴의 함께 여행에서 ‘공유 여행방 만들기 →’를 누르면 시작할 수 있어.',
               '루트 화면의 ‘친구와 이 일정 함께 짜기 ↗’를 누르면 지금 루트를 복사해서 여행방을 만들 수 있어.',
               '친구 초대는 여행방의 ‘공유 · 설정’에서 ‘편집 초대 링크 복사’를 누르면 돼. 방장만 할 수 있어.',
               '보기만 할 친구에게는 ‘공유 · 설정’의 ‘열람 링크 복사’를 보내면 돼.',
               '열람자는 일정을 보기만 하고 투표에만 참여할 수 있어.']},
    {'topic': '여행 주의노트·후기', 'keywords': ['주의노트', '후기', '여행팁', '팁모아', '리뷰', '신고', '도움됐어요', '별점'],
     'facts': ['후기는 로그인한 뒤 위쪽 메뉴의 여행 팁 모아보기에서 ‘후기와 팁 남기기’를 눌러 쓸 수 있어. 여행지 상세 창에서도 쓸 수 있어.',
               '후기에는 여행지, 별점, 내용, 사진(최대 3장, JPG·PNG)을 남길 수 있어.',
               '방문 날짜는 오늘이나 지난 날짜만 고를 수 있어.',
               '내가 쓴 글은 수정하거나 삭제할 수 있지만 남의 글은 고칠 수 없어.',
               '‘도움 됐어요’는 한 번 누르면 반영되고, 다시 누르면 취소돼.',
               '이상한 글은 ‘이 글 신고하기’로 신고할 수 있고, 같은 글은 한 번만 신고돼.']},
    {'topic': '사진 있는 여행지만 보기', 'keywords': ['사진있는', '사진만', '사진없는', '사진이없'],
     'facts': ['위쪽 막대의 ‘사진 있는 여행지만 보기’를 켜면 사진이 있는 여행지만 추천 결과, 월드컵, 보관함, 함께 여행 검색에 보여.',
               '사진 있는 여행지만 보기는 화면에서만 걸러 보는 기능이라 저장한 장소나 일정은 바뀌지 않아.',
               '사진 있는 여행지만 보기 설정은 이 브라우저에 기억돼.',
               '사진 있는 곳이 하나도 없으면 이 설정을 끄거나 다른 조건으로 추천을 받아 봐.']},
    {'topic': '감감이 조작', 'keywords': ['감감이를누르', '감감이누르', '감감이를클릭', '감감이클릭', '감감클릭', '쉬게하기', '쉬게하', '산책하기', '숨기기', '숨긴', '숨겼', '감감부르기', '드래그', '끌어서', '옮기', '옮길'],
     'facts': ['나를 한 번 누르면 ‘감감과 대화’, ‘쉬게 하기’, ‘숨기기’ 메뉴가 열려.',
               '쉬고 있을 때는 같은 메뉴의 ‘산책하기’를 누르면 다시 걸어.',
               '숨긴 나는 화면의 ‘감감 부르기’ 버튼으로 다시 부를 수 있어.',
               '마우스나 손가락으로 나를 잡아 끌면 옮길 수 있고, 끄는 중에 Escape를 누르면 원래 자리로 돌아가.']},
    {'topic': '감감이 한계', 'keywords': ['예약해', '예약할', '예약돼', '예약가능', '결제', '실시간', '내위치', '현재위치', '문자보내', '알림', '대신예약', '대신저장', '대신해'],
     'facts': ['나는 예약이나 결제, 저장을 대신할 수 없어.',
               '나는 실시간 날씨, 가격, 운영시간이나 네 위치를 조회하지 못해.',
               '나는 문자나 알림을 보낼 수 없어.']},
    {'topic': '게임 라운지', 'keywords': ['게임', '라운지', '여행발견하기'],
     'facts': ['게임은 위쪽 메뉴 ‘여행 발견하기’의 게임 라운지에서 고를 수 있어.',
               '게임 라운지에는 다트, 지역 룰렛, ‘나를 닮은 여행’(성향 테스트), 여행 타로, 마블 룰렛 같은 게임이 있어.',
               '게임은 모두 로그인 없이 할 수 있어.',
               '게임으로 추천을 받으면 추천 결과 화면에서 여행지 월드컵도 할 수 있어.']},
]


# The model first writes what the question asks, then picks the sentence that answers it (and one that adds to it).
# The reply is those verified sentences, so a small model's misreading ("구슬을 조작해") never reaches the user.
SELECT_SYSTEM = ('너는 사이트 안내 문장을 고르는 역할이야. 먼저 사용자가 무엇을 묻는지 asks에 짧게 적어. '
                 '그다음 아래 문장 중 그 물음에 바로 답하는 문장 번호를 main에, main을 보충하면 좋은 문장 번호를 extra에 적어. '
                 '보충할 문장이 없으면 extra는 0, 물음에 답하는 문장이 없으면 main도 0이야.')
# When no sentence answers, the model answers itself from the same facts under this rule.
RULE = ('사이트 사용법은 위 정보만 근거로 생각해서 1~2문장으로 답해. 위 정보에 없는 버튼·메뉴·기능은 지어내지 말고, '
        '없다고 적힌 기능은 없다고 말해. 위 정보로 답할 수 없으면 그 부분은 모른다고 말해.')


def compact(text):
    return re.sub(r'\s+', '', text).lower()


def label_text(text):
    """A label without spacing and the arrow or heart drawn after it ("선택 완료 →" is shown as 선택 완료 + an arrow icon)."""
    return re.sub(r'[\s→↗↝↻↺♡✳▶Ⅱ🎯·]+', '', text).lower()


# A keyword alone is not a site question ("내 별명은 민수야", "산책 가고 싶다"): the message must also ask how, where or whether.
USAGE = re.compile(r'어떻게|어디|방법|버튼|메뉴|기능|화면|뭐야|뭐예요|뭔데|무슨|있어|없어|있나|없나|돼\?|되나|돼요|되요|안돼|안되|'
                   r'가능|할수있|하려면|하는법|쓰는법|사용법|이용|누르|눌러|클릭|알려|설명|규칙|해야|필요|왜|하고싶|해보고싶|할래|하자|궁금|모르겠|'
                   r'뭐가|나와|보여|어떡해|어쩌지|몇|[?？]$')
# A place request ("예산 10만원으로 갈만한 곳 있어?") is a recommendation, not a question about the site.
PLACE_REQUEST = re.compile(r'추천해|갈만한|가볼만|갈곳|가볼곳|맛집|여행지알려')
# "그건 로그인해야 돼?" after a site question asks about the same feature.
FOLLOW_UP = re.compile(r'^(?:그럼|그러면|근데|그건|그거|거기|그다음|그리고|그때|이건|이거)')


def relevant(message, limit=2, history=()):
    """The sections a question is about, best first. Empty when the question is not about using the site."""
    text = compact(message)
    if not USAGE.search(text) or PLACE_REQUEST.search(text):
        return []
    found = matches(text)
    if FOLLOW_UP.search(text):
        previous = next((row['content'] for row in reversed(history) if row.get('role') == 'user'), '')
        earlier = matches(compact(previous))
        found = earlier + [section for section in found if section not in earlier]
    return found[:limit]


def matches(text):
    scored = []
    for section in SECTIONS:
        hits = [k for k in section['keywords'] if k in text]
        if hits:
            scored.append((sum(len(k) for k in hits), section))
    scored.sort(key=lambda pair: -pair[0])
    return [section for _, section in scored]


def candidates(sections):
    """The numbered sentences the model chooses from, without repeats across sections."""
    return list(dict.fromkeys(fact for section in sections for fact in section['facts']))


def select_messages(message, history, facts):
    rows = [{'role': 'system', 'content': SELECT_SYSTEM + '\n' + '\n'.join(f'{i}. {fact}' for i, fact in enumerate(facts, 1))}]
    rows += [{'role': row['role'], 'content': row['content']} for row in history[-2:]]
    return rows + [{'role': 'user', 'content': message.strip()}]


def select_schema(count):
    number = {'type': 'integer', 'minimum': 0, 'maximum': count}
    return {'type': 'object', 'properties': {'asks': {'type': 'string', 'maxLength': 40}, 'main': number, 'extra': number},
            'required': ['asks', 'main', 'extra'], 'additionalProperties': False}


def chosen_reply(picked, facts):
    """The answer made of the picked sentences, or None when the model found none."""
    main, extra = picked.get('main'), picked.get('extra')
    if not isinstance(main, int) or not 1 <= main <= len(facts):
        return None
    chosen = [facts[main-1]] + ([facts[extra-1]] if isinstance(extra, int) and 1 <= extra <= len(facts) and extra != main else [])
    return ' '.join(chosen)


def facts_text(sections):
    return '\n'.join(f'[{s["topic"]}] ' + ' '.join(s['facts']) for s in sections)


def invented_label(reply, sections):
    """A quoted button or menu name in the reply that the facts do not contain."""
    known = label_text(facts_text(sections))
    labels = re.findall(r'[‘\'"“]([^’\'"”]{2,24})[’\'"”]', reply)
    return any(label_text(label) not in known for label in labels)
