"""2026-10-12 answer-key evaluation (120 questions): rules that fired on the wrong question."""
import unittest
from conversation_context import conditions, describe
from guidance import ui_guidance
from question_scope import scope_guidance
from verified_dialogue import guide, recommendation_request, CAPABILITY_REPLY


def answer(message, history=(), state=None, previous=None):
    history = list(history)
    state = conditions(message, history, state) if state is None else state
    return guide(message, history, state, previous or {})


class EvalFixes20261012(unittest.TestCase):
    def test_capability_answer_is_about_gamgam_only(self):
        self.assertIn('감감', CAPABILITY_REPLY)
        self.assertEqual(answer('네 이름과 할 수 있는 일을 짧게 소개해줘.'), CAPABILITY_REPLY)
        self.assertEqual(answer('너는 뭘 할 수 있어?'), CAPABILITY_REPLY)
        self.assertNotEqual(answer('실내에서 할 수 있는 취미를 정확히 세 개만 번호 목록으로 알려줘.'), CAPABILITY_REPLY)

    def test_weight_units_are_not_travel_distances(self):
        self.assertEqual(answer('1000그램은 몇 킬로그램이야?'), '1000그램은 1킬로그램이야.')
        self.assertIn('거리', answer('여기서 거기까지 몇 킬로야?'))

    def test_users_own_location_and_archive_cannot_be_looked_up(self):
        for message in ['지금 내가 어디 있는지 알아?', '내 개인 보관함에 어떤 여행이 들어 있는지 네가 조회해줘.']:
            self.assertIn('조회할 수 없어', answer(message), message)

    def test_shared_trip_viewer_cannot_edit(self):
        reply = answer('함께 여행에서 열람자도 다른 사람의 일정을 직접 수정할 수 있어?')
        self.assertIn('수정할 수는 없어', reply)
        self.assertIn('투표', reply)

    def test_guest_can_play_and_get_recommendations(self):
        self.assertIn('여행지 추천은 로그인 없이', answer('로그인하지 않고 게임하고 여행지를 추천받을 수 있어?'))

    def test_comfort_follows_what_was_said_and_one_sentence_means_one(self):
        tired = answer('오늘 너무 지쳤어. 질문하지 말고 짧게 위로해줘.')
        self.assertNotIn('속상', tired)
        one = answer('아무것도 하기 싫은 날이야. 딱 한 문장으로 응원해줘.')
        self.assertEqual(one.count('.') + one.count('!'), 1, one)

    def test_star_rule_answers_the_star_question_only(self):
        both = answer('네 가방에는 뭐가 있고 옆에 있는 별은 누구야?')
        self.assertIn('가방', both)
        self.assertIn('별', both)
        self.assertNotEqual(answer('별 친구가 알람시계를 만든다면 어떻게 사람을 깨울까?'), '노란 별은 나와 함께 여행하는 친구야.')
        self.assertEqual(answer('노란 별은 누구야?'), '노란 별은 나와 함께 여행하는 친구야.')

    def test_dragging_gamgam_does_not_change_results(self):
        message = '감감이를 화면에서 드래그하면 게임 추천 결과도 바뀌어?'
        self.assertIsNone(scope_guidance(message))
        self.assertIn('영향을 주지 않아', ui_guidance(message))
        self.assertIn('영향을 주지 않아', answer(message))

    def test_imagination_requests_reach_the_model_without_setting_a_region(self):
        for message in ['달나라에서 김치찌개를 끓이면 어떤 일이 생길까? 상상해서 말해줘.', '네가 투명인간이 된다면 제일 먼저 뭘 할 거야?']:
            self.assertIsNone(scope_guidance(message), message)
            self.assertIsNone(answer(message), message)
            self.assertNotIn('지역', conditions(message, []), message)
            self.assertIn('상상 질문', describe(message, []), message)
        # Places in a fantasy world are still not travel destinations.
        self.assertIn('확인할 수 없어', scope_guidance('달나라 여행지 추천해줘'))

    def test_declined_recommendation_is_not_a_recommendation(self):
        self.assertFalse(recommendation_request('비가 와서 심심해. 여행 추천은 하지 말고 내 기분에 공감해줘.', []))

    def test_snack_change_is_not_a_trip_condition(self):
        history = [{'role': 'user', 'content': '내 이름은 질문테스터야. 좋아하는 간식은 붕어빵이야. 기억해줘.'}]
        self.assertNotIn('지역', conditions('붕어빵 말고 호떡으로 바꿀게.', history))
        self.assertNotIn('여행 조건', answer('붕어빵 말고 호떡으로 바꿀게.', history))
        # A destination change still works.
        self.assertEqual(conditions('제주 말고 부산으로 바꿀게.', [], {'지역': '제주'})['지역'], '부산')

    def test_what_if_questions_are_not_place_searches(self):
        from verified_dialogue import possible_recommendation
        message = '구름이 신발을 잃어버렸다면 어디서 찾아볼까?'
        self.assertFalse(recommendation_request(message, []))
        self.assertFalse(possible_recommendation(message, []))
        # A real trip question with 어디 is still a place search.
        self.assertTrue(possible_recommendation('강릉은 어디가 좋아', []))
        self.assertTrue(recommendation_request('부산에 간다면 갈만한 곳 추천해줘', []))

    def test_trip_region_words_are_a_recall_not_a_search(self):
        from verified_dialogue import possible_recommendation
        state = {'지역': '경주', '기간': '이틀', '동행': '가족과', '선호': ['박물관']}
        message = '지금 최종 여행 지역, 동행, 기간, 테마를 다시 말해줘.'
        self.assertFalse(possible_recommendation(message, []))
        self.assertIn('경주', answer(message, state=dict(state)))

    def test_several_corrections_in_one_sentence_keep_the_new_region(self):
        first = conditions('제주에서 친구랑 이틀 여행할 거야. 바다는 싫고 박물관이 좋아. 조건을 정리해줘.', [])
        state = conditions('제주 말고 대전, 친구 말고 혼자, 이틀 말고 하루로 바꿀게.', [], first)
        self.assertEqual((state['지역'], state['동행'], state['기간']), ('대전', '혼자', '하루'))
        self.assertIn('제주', state['제외지역'])
        self.assertIn('박물관', state['선호'])
        self.assertIn('바다', state['제외'])


if __name__ == '__main__':
    unittest.main()
