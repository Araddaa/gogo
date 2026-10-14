"""Option 3 (2026-10-13): a rule answers only when it covers the whole question; otherwise the model answers."""
import unittest
from verified_dialogue import guide
from skills import solve
from response_format import spec, render
from conversation_context import reply_issue


def ask(message):
    return guide(message, [], {}, {})


class Calculator(unittest.TestCase):
    def test_answers_use_every_number(self):
        self.assertIn('7,500원', solve('2800원짜리 김밥 두 줄과 1900원짜리 음료 하나를 사면 다 해서 얼마야?'))
        self.assertIsNone(solve('합계 얼마야? 3000원짜리 두 판하고 1500원'))  # count word without a parsed item

    def test_answer_words_the_user_chose(self):
        self.assertEqual(solve("6 곱하기 4는 24야? 'O' 아니면 'X' 하나로만."), 'O')
        self.assertEqual(solve("2 더하기 2가 5 맞아? '맞음'이나 '틀림' 중에 하나만 써줘."), '틀림')
        self.assertEqual(solve('4가 9보다 큰 수야? 맞아 아니면 아니야, 둘 중 하나로만 답해.'), '아니야')


class Rules(unittest.TestCase):
    def test_several_character_questions_get_every_fact(self):
        reply = ask('머리 위 초록색은 진짜 풀이야? 옆에 노란 애는 누구야?')
        self.assertIn('새싹', reply); self.assertIn('노란 별', reply)
        reply = ask('너는 밥 먹어? 여행은 가 본 적 있어?')
        self.assertIn('먹지', reply); self.assertIn('여행', reply)

    def test_fixed_lines_step_aside(self):
        self.assertIsNone(ask('동생한테 보낼 생일 축하 문구 써줘. 10자 이내로.'))
        self.assertIsNone(ask('토끼가 우산을 쓰면 비 오는 날씨는 어떨까?'))
        self.assertIsNone(ask('시속 40킬로미터로 3시간 가면 몇 km야?'))
        self.assertIsNotNone(ask('오늘 날씨 어때?'))
        self.assertIsNotNone(ask('그 박물관 몇 시에 문 닫아?'))


class Formats(unittest.TestCase):
    def test_json_array_without_the_examples(self):
        request = spec('채소 이름 두 개를 JSON 배열로만 써줘. 예를 들면 ["오이", "당근"]처럼. 예시 채소는 쓰지 말고.')
        self.assertEqual(request['style'], 'json')
        self.assertEqual(render(request, {'items': ['감자', '양파']}, ''), '["감자", "양파"]')
        self.assertIsNone(render(request, {'items': ['오이', '양파']}, ''))


class LiveCheck(unittest.TestCase):
    """Found on the running Colab site, 2026-10-13."""
    def test_past_tense_temperature_change(self):
        self.assertIn('영상 4도', solve('기온이 영하 3도였는데 7도 올랐어. 지금 몇 도야?'))
        self.assertIn('영하 2도', solve('영상 5도에서 7도 내렸어. 몇 도야?'))

    def test_advice_after_empathy_only_is_rejected(self):
        from escalation import advice_push
        self.assertTrue(advice_push('그럴 때는 손을 내미는 게 최고야.', '친구랑 싸워서 마음이 무거워. 조언 말고 공감만 해줘.'))
        self.assertFalse(advice_push('마음이 많이 무거웠겠다.', '친구랑 싸워서 마음이 무거워. 조언 말고 공감만 해줘.'))

    def test_format_items_in_another_script_are_rejected(self):
        request = spec('가을 하면 떠오르는 단어 세 개를 쉼표로만 써줘.')
        self.assertIsNone(render(request, {'items': ['단풍', '커피', '落叶']}, '가을 하면 떠오르는 단어 세 개를 쉼표로만 써줘.'))
        self.assertEqual(render(request, {'items': ['단풍', '커피', '낙엽']}, '가을 하면 떠오르는 단어 세 개를 쉼표로만 써줘.'), '단풍, 커피, 낙엽')


class PlaceRequestsAfterARestaurant(unittest.TestCase):
    """2026-10-13: after "부산 음식점 추천해줘", place requests kept the restaurant kind and the old region, found
    nothing in the catalog and fell through to an ad-filled web search."""
    def test_kind_and_region_follow_the_new_request(self):
        from conversation_context import conditions
        history, previous, states = [], {}, []
        for message in ['부산 음식점 추천해줘', '낭만있는 장소 추천해줘', '부천에 있는 장소 추천해줘', '거창에 관광명소 추천해줘']:
            state = conditions(message, history, previous)
            states.append(state)
            history += [{'role': 'user', 'content': message}, {'role': 'assistant', 'content': '...'}]
            previous = state
        self.assertEqual(states[0]['종류'], 'RESTAURANT')
        self.assertEqual(states[1]['종류'], 'PLACE'); self.assertNotIn('음식', states[1].get('선호', []))
        self.assertEqual(states[2]['지역'], '부천'); self.assertEqual(states[3]['지역'], '거창')

    def test_place_words_before_에_are_not_regions(self):
        from conversation_context import conditions
        self.assertNotIn('지역', conditions('회사 근처에 있는 맛집 알려줘', [], {}))


class AccountGuidance(unittest.TestCase):
    """2026-10-13: "회원가입 어떻게 해?" got an invented model answer; account how-tos are site facts."""
    def test_sign_up_and_sign_in(self):
        self.assertIn('처음 오셨나요? 회원가입', ask('회원가입 어떻게 해?'))
        self.assertIn('3~40자', ask('가입하려면 뭐가 필요해?'))
        self.assertIn('자동 로그인', ask('로그인 어떻게 해?'))
        self.assertIn('로그아웃', ask('로그아웃은 어디서 해?'))

    def test_missing_features_are_said_to_be_missing(self):
        self.assertIn('없어', ask('아이디 찾기 있어?'))
        self.assertIn('없어', ask('별명 바꾸고 싶어'))

    def test_guest_use(self):
        self.assertIn('없이도', ask('회원가입 안 하고도 쓸 수 있어?'))
        self.assertIn('로그인이 필요해', ask('로그인해야 보관할 수 있어?'))
        self.assertIn('탈퇴', ask('회원 탈퇴는 어떻게 해?'))


class SiteKnowledge(unittest.TestCase):
    """2026-10-13: questions the rules do not cover are answered by the model from verified site facts."""
    def topics(self, message, history=()):
        from site_knowledge import relevant
        return [section['topic'] for section in relevant(message, history=history)]

    def test_site_questions_find_their_facts(self):
        self.assertEqual(self.topics('다트는 어떻게 하는 거야?')[0], '다트 게임')
        self.assertEqual(self.topics('배구 게임은 어디서 해?')[0], '감귤 배구')
        self.assertIn('마이페이지·계정 관리', self.topics('비밀번호 바꾸는 방법 알려줘'))
        self.assertIn('함께 여행·공유', self.topics('친구 초대는 어떻게 해?'))

    def test_features_the_rules_never_covered(self):
        self.assertEqual(self.topics('핀볼 게임 어떻게 해?')[0], '마블 룰렛(핀볼)')
        self.assertEqual(self.topics('월드컵은 어디서 해?'), ['여행지 월드컵'])
        self.assertEqual(self.topics('마이페이지 어떻게 들어가?'), ['마이페이지·계정 관리'])
        self.assertEqual(self.topics('사진 있는 여행지만 보기는 뭐야?'), ['사진 있는 여행지만 보기'])
        self.assertEqual(self.topics('비회원이랑 회원 차이가 뭐야?'), ['비회원 이용'])
        self.assertEqual(self.topics('여행지 상세 정보에 뭐가 나와?'), ['여행지 상세 정보'])
        self.assertIn('함께 여행·공유', self.topics('추천 결과 공유할 수 있어?'))

    def test_follow_up_keeps_the_feature(self):
        history = [{'role': 'user', 'content': '월드컵은 어디서 해?'}, {'role': 'assistant', 'content': '...'}]
        self.assertEqual(self.topics('그건 로그인해야 돼?', history)[0], '여행지 월드컵')

    def test_everyday_chat_gets_no_site_facts(self):
        for message in ['내 별명은 민수야', '산책 가고 싶다', '감감아 오늘 기분 어때?', '부산 맛집 있어?', '대신 다른 곳 추천해줘',
                        '예산 10만원으로 갈만한 곳 있어?', '부산 바다 테마로 추천해줘']:
            self.assertEqual(self.topics(message), [], message)

    def test_every_quoted_label_is_on_screen(self):
        """Labels in the facts were checked against the JSP/JS sources; this keeps them from drifting."""
        import pathlib, re
        from site_knowledge import SECTIONS, label_text
        root = pathlib.Path(__file__).resolve().parents[2] / 'src' / 'main'
        source = ''.join(path.read_text(encoding='utf-8', errors='ignore') for pattern in ('**/*.jsp', '**/*.jspf', '**/*.js', '**/*.java')
                         for path in root.glob(pattern))
        source = label_text(re.sub(r'<[^>]*>', '', source))  # "선택 완료 <span>→</span>" reads as one label
        missing = [f'{section["topic"]}: {label}' for section in SECTIONS for label in re.findall(r'‘([^’]+)’', ' '.join(section['facts']))
                   if label not in ('탈퇴', '핀볼') and label_text(label) not in source]  # typed by the user / asked about
        self.assertEqual(missing, [])

    def test_quoted_labels_must_be_in_the_facts(self):
        from site_knowledge import relevant, invented_label
        sections = relevant('회원가입 어떻게 해?')
        self.assertFalse(invented_label("로그인 창에서 '처음 오셨나요? 회원가입'을 누르면 돼.", sections))
        self.assertTrue(invented_label("‘간편 가입’ 버튼을 누르면 돼.", sections))
        self.assertFalse(invented_label('로그인 버튼을 누르면 가입 화면으로 갈 수 있어.', sections))


class SiteAnswer(unittest.TestCase):
    """The model picks the verified sentences that answer a site question; the reply is those sentences."""
    def setUp(self):
        from test_stage2_20261012 import Cascade, FOUR_B
        self.cascade, self.four_b = Cascade(), FOUR_B

    def test_picked_sentences_are_the_reply(self):
        from site_knowledge import relevant, candidates
        facts = candidates(relevant('핀볼 게임 어떻게 해?'))
        result, calls = self.cascade.chat(self.cascade.engine(), '핀볼 게임 어떻게 해?',
                                          {self.four_b: ['{"asks": "핀볼 하는 법", "main": 1, "extra": 3}']})
        self.assertEqual(result['reply'], facts[0] + ' ' + facts[2])
        self.assertIn('따로 없고', result['reply'])
        self.assertEqual(result['postprocessing'], 'site-facts')
        self.assertEqual(calls, [self.four_b])

    def test_no_answering_sentence_lets_the_model_answer_from_the_facts(self):
        result, calls = self.cascade.chat(self.cascade.engine(), '핀볼 게임 어떻게 해?',
                                          {self.four_b: ['{"asks": "핀볼", "main": 0, "extra": 0}', '마블 룰렛에서 구슬 경주를 보면 돼.']})
        self.assertEqual(result['postprocessing'], 'escalated-4b')
        self.assertEqual(calls, [self.four_b, self.four_b])

    def test_site_questions_are_not_place_recommendations(self):
        engine = self.cascade.engine()
        result = engine.reply({'task': 'understand', 'message': '월드컵은 어디서 해?', 'history': []})
        self.assertEqual(result['action'], 'CHAT')


class Echo(unittest.TestCase):
    def test_copied_system_line_is_regenerated(self):
        system = '다트는 지도에 세 번 던지고 여행 티켓을 고르는 게임, 룰렛은 지역을 고르는 게임이야.'
        self.assertIsNotNone(reply_issue('다트는 지도에 세 번 던지고 여행 티켓을 고르는 게임이야.', '10부터 1까지 세어 줘', (), system))
        self.assertIsNone(reply_issue('10 9 8 7 6 5 4 3 2 1', '10부터 1까지 세어 줘', (), system))


if __name__ == '__main__':
    unittest.main()
