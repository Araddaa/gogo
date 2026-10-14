"""Stage 2 (2026-10-12): open questions get a second opinion from the local 4B model, with the 1.7B as the fallback."""
import unittest
from unittest import mock
import test_runtime
from escalation import route, weak, formal, foreign

FOUR_B = 'http://127.0.0.1:8086/v1/chat/completions'


def answer(text):
    return {'choices': [{'message': {'content': text}, 'finish_reason': 'stop'}]}


class Routing(unittest.TestCase):
    def test_open_questions_go_to_the_larger_model(self):
        for message in ['구름을 먹을 수 있다면 무슨 맛일 것 같아?', '우산이 재채기를 하면 어떤 소리가 날까? 소리를 상상해서 적어줘.',
                        '친구랑 다퉈서 마음이 무거워. 조언은 말고 공감만 해줘.',
                        '비가 와서 심심해. 여행 추천은 하지 말고 내 기분에 공감해줘.']:
            self.assertTrue(route(message), message)

    def test_travel_site_and_persona_questions_stay_on_the_character_model(self):
        # General-knowledge questions stay on the 1.7B and reach the 4B only through a weak or rejected reply.
        for message in ['부산 가볼 곳 추천해줘', '타로 게임은 어떻게 해?', '너는 누구야?', '네 가방은 무슨 색이야?', '안녕 반가워',
                        '고래는 물고기야, 포유류야?', '봄 여름 가을 겨울 순서에서 겨울 다음 계절은 뭐야?']:
            self.assertFalse(route(message), message)

    def test_quality_checks(self):
        self.assertTrue(weak('우산이 재채기를 하면 소리가 나지 않나?', '우산이 재채기를 하면 어떤 소리가 날까?'))
        self.assertTrue(weak('감감은 구름이 신발을 잃어버렸다며 놀라며, 어디서 찾아볼까 하고 질문한다.', '구름이 신발을 잃어버렸다면 어디서 찾아볼까?'))
        self.assertTrue(weak('감감은 흥미로운 상상이 있겠지.', '달나라에서 김치찌개를 끓이면 어떤 일이 생길까?'))
        self.assertFalse(weak('에취! 하고 펄럭펄럭 펼쳐지는 소리가 날 것 같아.', '우산이 재채기를 하면 어떤 소리가 날까?'))
        self.assertFalse(weak('삼각형에는 변이 세 개 있어.', '삼각형에는 변이 몇 개 있어?'))
        self.assertTrue(weak('오늘 하루 어땠는지 들어줄래.', '오늘 하루 어땠는지 들어줄래'))
        self.assertTrue(formal('일요일이에요.'))
        self.assertFalse(formal('일요일이야.'))
        self.assertTrue(foreign('그렇게 힘들었나 looking~', '친구랑 다퉈서 마음이 무거워.'))
        self.assertFalse(foreign('book이야.', '책을 영어로 book이라고 해?'))


class Cascade(unittest.TestCase):
    def engine(self):
        engine = test_runtime.RuntimeTest().llama_engine()
        engine.escalation = {'endpoint': FOUR_B, 'modelVersion': 'gamgam-qwen3-4b-q4km-escalation-v1', 'alias': 'gamgam-escalation'}
        return engine

    def chat(self, engine, message, replies):
        calls = []

        def backend(endpoint, body, timeout=25):
            calls.append(endpoint)
            value = replies[endpoint].pop(0) if replies.get(endpoint) else None
            if value is None:
                raise OSError('connection refused')
            return answer(value)
        with mock.patch('server.post_backend', side_effect=backend):
            return engine.reply({'task': 'chat', 'message': message, 'history': []}), calls

    def test_routed_question_uses_the_4b_answer(self):
        result, calls = self.chat(self.engine(), '우산이 재채기를 하면 어떤 소리가 날까?', {FOUR_B: ['에취! 하고 우산이 펄럭 펼쳐질 것 같아.']})
        self.assertEqual(result['postprocessing'], 'escalated-4b')
        self.assertEqual(result['modelVersion'], 'gamgam-qwen3-4b-q4km-escalation-v1')
        self.assertEqual(calls, [FOUR_B])

    def test_formal_or_foreign_4b_answers_are_retried_then_dropped(self):
        result, calls = self.chat(self.engine(), '우산이 재채기를 하면 어떤 소리가 날까?',
                                  {FOUR_B: ['에취 소리가 나요.', 'sneeze 소리야.'], 'http://127.0.0.1:8084/v1/chat/completions': ['에취! 하는 소리가 날 것 같아.']})
        self.assertNotEqual(result.get('postprocessing'), 'escalated-4b')
        self.assertEqual(calls[:2], [FOUR_B, FOUR_B])

    def test_4b_not_running_keeps_the_1_7b_path(self):
        result, calls = self.chat(self.engine(), '구름을 먹을 수 있다면 무슨 맛일 것 같아?',
                                  {'http://127.0.0.1:8084/v1/chat/completions': ['솜사탕처럼 폭신하고 달콤할 것 같아!']})
        self.assertEqual(result['reply'], '솜사탕처럼 폭신하고 달콤할 것 같아!')
        self.assertEqual(calls[0], FOUR_B)

    def test_weak_1_7b_reply_to_ordinary_chat_is_escalated(self):
        result, calls = self.chat(self.engine(), '오늘 하루 어땠는지 들어줄래',
                                  {'http://127.0.0.1:8084/v1/chat/completions': ['오늘 하루 어땠는지 들어줄래?', '오늘 하루 어땠는지 들어줄래?'],
                                   FOUR_B: ['그럼, 오늘 있었던 일 편하게 이야기해 줘. 다 들어줄게.']})
        self.assertIn(FOUR_B, calls)

    def test_mode_all_sends_ordinary_chat_to_the_4b_first(self):
        engine = self.engine()
        engine.escalation['mode'] = 'all'
        result, calls = self.chat(engine, '오늘 점심으로 김밥 먹었어', {FOUR_B: ['김밥 맛있었겠다. 든든하게 먹었구나.']})
        self.assertEqual(result['postprocessing'], 'escalated-4b')
        self.assertEqual(calls, [FOUR_B])

    def test_mode_all_falls_back_to_the_1_7b(self):
        engine = self.engine()
        engine.escalation['mode'] = 'all'
        result, calls = self.chat(engine, '오늘 점심으로 김밥 먹었어', {'http://127.0.0.1:8084/v1/chat/completions': ['김밥 맛있었겠다!']})
        self.assertEqual(result['reply'], '김밥 맛있었겠다!')
        self.assertEqual(calls[0], FOUR_B)

    def test_without_the_model_file_nothing_changes(self):
        engine = test_runtime.RuntimeTest().llama_engine()  # no escalation attribute, as on a machine without the 4B
        result, calls = self.chat(engine, '구름을 먹을 수 있다면 무슨 맛일 것 같아?',
                                  {'http://127.0.0.1:8084/v1/chat/completions': ['솜사탕처럼 폭신하고 달콤할 것 같아!']})
        self.assertNotIn(FOUR_B, calls)


if __name__ == '__main__':
    unittest.main()
