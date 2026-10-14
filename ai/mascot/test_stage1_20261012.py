"""Stage 1 (2026-10-12): computed answers, conversation memory slots and server-side layout of explicit formats."""
import re
import unittest
from conversation_context import conditions
from memory import learn, reply as memory_reply
from response_format import spec, render
from skills import solve
from verified_dialogue import guide


def talk(turns):
    """Runs turns through the same state flow as the server; returns the rule answers."""
    state, history, answers = {}, [], []
    for message in turns:
        previous, state = state, conditions(message, [], state)
        answer = guide(message, history, dict(state), previous)
        answers.append(answer)
        history += [{'role': 'user', 'content': message}, {'role': 'assistant', 'content': answer or '(model)'}]
    return answers


class Skills(unittest.TestCase):
    def test_answers(self):
        cases = {'사과 다섯 개 중 두 개를 먹고 세 개를 더 샀어. 지금 몇 개야?': '6개',
                 '1kg 철과 1kg 솜 중 어느 쪽이 더 무거워?': '같아',
                 '사흘은 몇 시간이야?': '72시간',
                 '목요일에서 사흘 뒤는 무슨 요일이야?': '일요일',
                 '10의 5분의 2는 얼마야?': '4야',
                 '4분의 3과 2분의 1 중 어느 수가 더 커?': '4분의 3이 더 커',
                 '1000그램은 몇 킬로그램이야?': '1킬로그램',
                 '2시간 30분은 모두 몇 분이야?': '150분',
                 '12개를 세 명에게 똑같이 나누면 한 명당 몇 개야?': '4개',
                 '상자 세 개에 사탕이 각각 네 개씩 있어. 총 몇 개야?': '12개',
                 '3500원짜리와 2500원짜리를 하나씩 사면 합계는 얼마야?': '6,000원',
                 '15와 9 중 더 큰 수는 뭐야?': '15야',
                 '7 곱하기 8은 얼마야?': '56',
                 '5에서 8을 빼면 얼마야?': '-3',
                 '90분을 시간과 분으로 바꾸면 어떻게 돼?': '1시간 30분',
                 '봄 여름 가을 겨울 순서에서 겨울 다음 계절은 뭐야?': '봄',
                 'A는 B보다 키가 크고 B는 C보다 커. 세 명 중 누가 가장 커?': 'A야',
                 '일반적인 실수 계산에서 9를 0으로 나누면 얼마야?': '나눌 수 없어'}
        for question, expected in cases.items():
            self.assertIn(expected, solve(question) or '', question)

    def test_yes_no_only_answers_one_word(self):
        self.assertEqual(solve('10이 3보다 커? 예 아니오 중 정답 한 단어만 말해.'), '예')
        self.assertEqual(solve('2 더하기 2는 5야? 예 또는 아니오 중 하나로만 대답해.'), '아니오')

    def test_travel_and_chat_are_not_calculations(self):
        for question in ['부산 2박 3일 여행 추천해줘', '세 명이서 갈 만한 곳 알려줘', '하루 동안 갈 곳 추천해줘', '오늘 기분이 별로야',
                         '경복궁 입장료 얼마야?', '네 이름은 뭐야?']:
            self.assertIsNone(solve(question), question)


class Memory(unittest.TestCase):
    def test_name_snack_and_correction(self):
        answers = talk(['내 이름은 질문테스터야. 좋아하는 간식은 붕어빵이야. 기억해줘.', '내가 좋아하는 간식은 뭐였지?',
                        '붕어빵 말고 호떡으로 바꿀게.', '내 이름과 지금 좋아하는 간식을 말해줘.'])
        self.assertIn('이 대화에서', answers[0])
        self.assertIn('붕어빵', answers[1])
        self.assertIn('호떡', answers[2])
        self.assertNotIn('여행 조건', answers[2])
        self.assertTrue(answers[3].index('질문테스터') < answers[3].index('호떡'), answers[3])

    def test_first_and_current_favourite(self):
        answers = talk(['내가 좋아하는 음료는 레몬차야. 이 대화에서 기억해줘.', '지금은 레몬차보다 커피가 더 좋아. 좋아하는 음료를 커피로 바꿔줘.',
                        '처음 좋아한다고 한 음료와 지금 좋아하는 음료를 각각 알려줘.'])
        self.assertIn('레몬차', answers[2])
        self.assertIn('커피', answers[2])

    def test_pet_name_correction_and_kind(self):
        answers = talk(['우리 반려견 이름은 두부야. 이 대화에서 기억해줘.', '우리 반려견 이름은 뭐였지?',
                        '두부가 아니라 만두였어. 이름을 정정할게. 지금 이름은 뭐야?', '내 반려동물 종류와 정정한 이름을 함께 말해줘.'])
        self.assertIn('두부', answers[1])
        self.assertIn('만두', answers[2])
        self.assertIn('반려견', answers[3])
        self.assertIn('만두', answers[3])
        self.assertNotIn('두부', answers[3])

    def test_questions_about_gamgam_and_trips_are_not_memory(self):
        state = {}
        learn('내 이름은 질문테스터야.', state)
        self.assertIsNone(memory_reply('네 이름은 뭐야?', state, []))
        self.assertIsNone(memory_reply('부산 가볼 곳 추천해줘', state, []))
        self.assertEqual(learn('네 이름은 감감이야?', {}), [])


class Formats(unittest.TestCase):
    def test_detection(self):
        self.assertEqual(spec('다른 말 없이 바나나라는 단어만 출력해줘.'), {'kind': 'word', 'word': '바나나'})
        self.assertEqual(spec('인사말 안녕 두 글자만 출력해. 설명은 붙이지 마.'), {'kind': 'word', 'word': '안녕'})
        self.assertIsNone(spec('인사말 반가워 두 글자만 출력해.'))  # three letters: not a word to copy
        self.assertEqual(spec('과일 두 개를 쉼표로만 구분해서 써줘. 설명과 번호는 쓰지 마.')['style'], 'comma')
        self.assertEqual(spec('실내 취미를 정확히 세 개만 번호 목록으로 알려줘.')['n'], 3)
        self.assertEqual(spec('여행을 주제로 두 줄짜리 시를 써줘.')['kind'], 'lines')
        self.assertEqual(spec('오늘 나에게 인사를 두 문장으로 해줘. 질문은 하지 마.'), {'kind': 'sentences', 'n': 2, 'no_question': True})
        for message in ["부산 가볼 곳 추천해줘", "한 줄로 요약하면 뭐야?"]:
            self.assertIsNone(spec(message), message)

    def test_layout_and_rejections(self):
        hyphen = spec('비 오는 날 준비물을 정확히 두 개만 하이픈 목록으로 써줘.')
        self.assertEqual(render(hyphen, {'items': ['1. 우산', '장화']}, '비 오는 날 준비물'), '- 우산\n- 장화')
        self.assertIsNone(render(hyphen, {'items': ['준비물 1', '준비물 2']}, '비 오는 날 준비물'))  # placeholders
        self.assertIsNone(render(hyphen, {'items': ['우산']}, '비 오는 날 준비물'))  # wrong count
        one = spec('취업에 성공했어! 한 문장으로 축하해줘.')
        self.assertIsNone(render(one, {'items': ['취업에 성공했어!']}, '취업에 성공했어! 한 문장으로 축하해줘.'))  # user's words
        self.assertEqual(render(one, {'items': ['정말 축하해!']}, '취업에 성공했어! 한 문장으로 축하해줘.'), '정말 축하해!')
        two = spec('오늘 나에게 인사를 두 문장으로 해줘. 질문은 하지 마.')
        reply = render(two, {'items': ['안녕! 감감이야!', '오늘도 즐거운 하루 보내!']}, '오늘 나에게 인사를 두 문장으로 해줘.')
        self.assertEqual(len(re.findall(r'[.!?]+', reply)), 2, reply)
        self.assertIsNone(render(two, {'items': ['안녕!', '나한테 인사해 줘!']}, '오늘 나에게 인사를 두 문장으로 해줘.'))


class TripPreferences(unittest.TestCase):
    def test_adverbs_do_not_hide_a_dislike(self):
        answers = talk(['제주에서 바다는 좋아하고 박물관은 싫어. 취향을 정리해줘.', '이제 바다는 싫고 박물관이 좋아. 취향을 정리해줘.',
                        '바다는 계속 싫어. 박물관도 이제 싫고 숲이 좋아. 취향을 정리해줘.', '현재 내가 좋아하는 것과 싫어하는 것을 빠짐없이 말해줘.'])
        for answer in answers[2:]:
            self.assertIn('선호: 숲', answer)
            self.assertIn('바다, 박물관', answer)


if __name__ == '__main__':
    unittest.main()
