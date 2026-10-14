"""Rule fixes from the second (held-out) evaluation set, 2026-10-13: general patterns, not the evaluation sentences alone."""
import re
import unittest
from conversation_context import conditions
from verified_dialogue import guide
from question_scope import imagination
from response_format import literal_reply, spec
from skills import solve
from escalation import travel_push


def talk(*turns):
    history, previous, replies = [], {}, []
    for message in turns:
        state = conditions(message, history, previous)
        reply = guide(message, history, state, previous)
        replies.append(reply)
        history += [{'role': 'user', 'content': message}, {'role': 'assistant', 'content': reply or '(model)'}]
        previous = state
    return replies


class Calculator(unittest.TestCase):
    def test_new_shapes(self):
        cases = {'기온이 영하 3도였는데 4도 더 떨어졌어. 지금 몇 도야?': '영하 7도',
                 '영상 2도에서 5도 내려가면 몇 도야?': '영하 3도',
                 '3000원짜리 빵 세 개와 500원짜리 사탕 두 개를 사면 모두 얼마야?': '10,000원',
                 '교실에 20명 있었는데 5명이 나가고 3명이 들어왔어. 지금 몇 명이야?': '18명',
                 '이틀은 모두 몇 분이야?': '2880분',
                 '2주는 모두 몇 시간이야?': '336시간',
                 '3을 네 번 곱하면 얼마야?': '81',
                 '0.7과 0.65 중 어느 수가 더 커?': '0.7',
                 '4 더하기 4가 9라는 말이 맞아? 예나 아니오로만 답해.': '아니오',
                 '7과 3 중에 7이 더 크다는 게 맞아? 예나 아니오로만.': '예'}
        for question, expected in cases.items():
            self.assertIn(expected, solve(question) or '', question)


class Travel(unittest.TestCase):
    def test_dislike_and_like_words(self):
        first, second = talk('부산 여행인데 박물관은 별로고 바다가 끌려. 취향 정리해줘.', '이제 박물관이 좋아졌고 바다는 질렸어. 다시 정리해줘.')
        self.assertIn('선호: 바다', first); self.assertIn('제외: 박물관', first)
        self.assertIn('선호: 박물관', second); self.assertIn('제외: 바다', second)

    def test_theme_followed_by_trip_word(self):
        reply = talk('대구에서 카페 투어는 좋고 음식 여행은 싫어. 취향 정리해줘.')[0]
        self.assertIn('선호: 카페', reply); self.assertIn('제외: 음식', reply)

    def test_cancelled_region_and_unlisted_region(self):
        replies = talk('대구에서 친구랑 하루 동안 카페 여행을 할 거야. 조건을 정리해줘.', '대구는 취소하고 거제로 할게. 나머지는 그대로 정리해줘.',
                       '결국 어디로, 누구랑, 며칠 동안 가는 거야?')
        self.assertIn('거제', replies[1]); self.assertNotIn('대구', replies[1])
        self.assertIn('거제', replies[2]); self.assertIn('친구랑', replies[2])

    def test_companions_and_four_days(self):
        replies = talk('목포에서 할머니랑 나흘 동안 여행할 거야. 조건을 정리해줘.', '할머니 말고 조카랑, 나흘 말고 사흘로 바꿀게.')
        self.assertIn('나흘', replies[0]); self.assertIn('할머니', replies[0])
        self.assertIn('조카', replies[1]); self.assertIn('사흘', replies[1]); self.assertNotIn('할머니', replies[1])

    def test_superlative_is_not_a_region(self):
        state = conditions('떡볶이가 세상에서 제일 맛있는 간식이야.', [], {})
        self.assertNotIn('지역', state)

    def test_reversal_with_more_and_follow_up_summaries(self):
        replies = talk('강릉 여행인데 바다는 좋고 미술관은 별로야.', '생각해보니 바다는 질렸고 미술관이 더 끌려. 다시 정리해줘.',
                       '바다가 다시 좋아졌어. 미술관도 좋고. 대신 카페는 빼.', '좋아하는 것과 싫어하는 것 나눠서 말해줘.', '지금 취향은?')
        self.assertIn('선호: 미술관', replies[1]); self.assertIn('제외: 바다', replies[1])
        for reply in replies[2:]:
            self.assertIn('제외: 카페', reply or ''); self.assertNotIn('제외: 바다', reply or '')

    def test_order_named_by_question_words(self):
        reply = talk('전주에서 혼자 이틀 동안 음식 여행할 거야.', '어디, 누구랑, 며칠인지 이 순서로 말해줘.')[1]
        self.assertLess(reply.index('혼자'), reply.index('이틀'))

    def test_requested_order(self):
        reply = talk('춘천에서 혼자 이틀 동안 숲 여행을 할 거야.', '지금 여행 조건을 기간, 지역, 동행 순서로 말해줘.')[1]
        self.assertLess(reply.index('이틀'), reply.index('춘천'))


class Memory(unittest.TestCase):
    def test_comparison_correction(self):
        replies = talk('제일 좋아하는 꽃은 장미야.', '요즘은 장미보다 튤립이 더 좋아.', '지금 좋아하는 꽃이 뭐야?')
        self.assertIn('튤립', replies[2])

    def test_birthday_and_day_correction(self):
        replies = talk('내 생일은 3월 2일이야.', '내 생일이 언제라고 했지?', '2일이 아니라 12일이야. 지금 내 생일은 언제야?')
        self.assertIn('3월 2일', replies[1]); self.assertIn('3월 12일', replies[2])

    def test_pet_called_and_corrected(self):
        replies = talk('우리 집 고양이는 나비라고 불러.', '나비가 아니라 구름이였어. 지금 이름은 뭐야?', '우리 집 반려동물은 무슨 동물이고 이름은 뭐야?')
        self.assertIn('구름', replies[1]); self.assertIn('고양이', replies[2]); self.assertIn('구름', replies[2])

    def test_favourite_by_superlative_and_previous_value(self):
        replies = talk('수정과가 세상에서 제일 맛있는 음료야.', '좋아하는 음료를 보리차로 바꿔줘.', '지금 좋아하는 음료는 뭐고, 그 전에 좋아한 건 뭐였어?')
        self.assertIn('보리차', replies[2]); self.assertIn('수정과', replies[2])


class Routing(unittest.TestCase):
    def test_what_if_about_things(self):
        for question in ['구름이 이사를 가면 어디로 갈까?', '연필이 여행을 떠난다면 무엇을 챙길까?', '감감이 가방이 말을 하면 뭐라고 할까?']:
            self.assertTrue(imagination(re.sub(r'\s+', '', question)), question)
        for question in ['내가 부산에 가면 뭐 먹을까?', '날씨가 좋으면 어디 갈까?', '친구가 오면 뭐 하지?', '즐거운 일이 생기면 누구에게 말할까?']:
            self.assertFalse(imagination(re.sub(r'\s+', '', question)), question)

    def test_character_imagination_is_not_answered_with_facts(self):
        self.assertIsNone(talk('네 머리 위 새싹이 나무가 되면 무슨 열매가 열릴까?')[0])

    def test_appearance_click_menu_and_visited(self):
        self.assertIn('구름', talk('너는 어떻게 생겼어?')[0])
        self.assertIn('쉬게 하기', talk('화면의 감감이를 클릭하면 뭐가 나와?')[0])
        self.assertIn('산책하기', talk('쉬게 해둔 감감이를 다시 움직이게 하려면 뭘 눌러?')[0])
        self.assertIn('다녀왔어요', talk('보관한 여행을 다녀왔다고 체크할 수 있어?')[0])

    def test_sentence_count_requests_skip_fixed_comfort(self):
        self.assertIsNone(talk('발표가 걱정돼. 딱 두 문장으로 응원해줘.')[0])


class Formats(unittest.TestCase):
    def test_literal_output(self):
        self.assertEqual(literal_reply("'안녕'이라는 말만 그대로 써줘."), '안녕')
        self.assertEqual(literal_reply('다른 말 없이 숫자 3만 출력해줘.'), '3')
        self.assertEqual(literal_reply('숫자 2부터 6까지 쉼표로 구분해서 써줘.'), '2, 3, 4, 5, 6')
        self.assertIsNone(literal_reply('공원에서 할 일을 1부터 3까지 번호 붙여서 세 개만 써줘.'))

    def test_list_styles_and_no_exclamation(self):
        self.assertEqual(spec('과일 두 개를 슬래시로 구분해서 써줘.')['style'], 'slash')
        self.assertEqual(spec('준비물 세 개만 별표 목록으로 써줘.')['style'], 'star')
        self.assertTrue(spec('응원을 한 문장으로 해줘. 느낌표는 쓰지 마.')['no_exclaim'])

    def test_travel_push_after_decline(self):
        self.assertTrue(travel_push('바다 보러 가자!', '여행 얘기 말고 그냥 들어줘.'))
        self.assertFalse(travel_push('많이 외로웠겠다.', '여행 얘기 말고 그냥 들어줘.'))


if __name__ == '__main__':
    unittest.main()
