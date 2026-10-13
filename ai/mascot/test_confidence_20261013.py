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


class Echo(unittest.TestCase):
    def test_copied_system_line_is_regenerated(self):
        system = '다트는 지도에 세 번 던지고 여행 티켓을 고르는 게임, 룰렛은 지역을 고르는 게임이야.'
        self.assertIsNotNone(reply_issue('다트는 지도에 세 번 던지고 여행 티켓을 고르는 게임이야.', '10부터 1까지 세어 줘', (), system))
        self.assertIsNone(reply_issue('10 9 8 7 6 5 4 3 2 1', '10부터 1까지 세어 줘', (), system))


if __name__ == '__main__':
    unittest.main()
