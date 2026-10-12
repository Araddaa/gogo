"""2026-10-12 regressions: missed recommendation requests and invented places in chat replies."""
import unittest
from unittest.mock import patch
import test_runtime
from conversation_context import invented_places, place_seeking, PLACE_FALLBACK
from verified_dialogue import recommendation_request, possible_recommendation

INVENTED = '서울에 있는 실내 데이트 코스는 여러 가지가 있어. 예를 들어, 구로구의 루시아나, 여주도의 라이브러리, 신도림의 코스모스 등이 있단다.'


class Routing20261012(unittest.TestCase):
    def test_common_place_requests_are_recommendations(self):
        for message in ['강릉 갈만한 곳 있어?', '전주에서 뭐 먹지?', '서울 실내 데이트 코스 알려줘', '경주 여행지 3곳만',
                        '서울에 갈 데 없을까', '부산 가서 뭐 하고 놀까', '맛집 두 곳만']:
            self.assertTrue(recommendation_request(message, []), message)

    def test_chat_and_site_questions_stay_out_of_recommendations(self):
        for message in ['안녕 감감아', '오늘 기분이 별로야', '타로 게임은 어떻게 해?', '보관함에 저장한 여행 어디서 봐?',
                        '너는 누구야?', '1 더하기 1은?', '나는 전주에 가고 싶고 바닷가는 싫어.', '여행 준비물 뭐 챙기지?',
                        '장소 추천 말고 그냥 얘기하자']:
            self.assertFalse(recommendation_request(message, []), message)
            self.assertFalse(possible_recommendation(message, []), message)

    def test_unclear_place_questions_ask_the_intent_model(self):
        for message in ['강릉은 어디가 좋아', '제주 카페 괜찮은 데']:
            self.assertTrue(possible_recommendation(message, []), message)

    def test_server_skips_the_intent_model_only_for_clear_requests(self):
        engine = test_runtime.RuntimeTest().llama_engine()
        seen = []
        def capture(payload):
            seen.append(payload.get('confirmedRequest'))
            return {'action': 'RECOMMEND', 'region': '', 'theme': '', 'kind': 'PLACE', 'query': '', 'excludedThemes': [], 'excludedRegions': []}
        with patch.object(engine, 'recommendation', side_effect=capture), patch.object(engine, 'generate_chat', side_effect=AssertionError('no chat')):
            engine.reply({'task': 'understand', 'message': '경주 여행지 3곳만', 'history': []})
            engine.reply({'task': 'understand', 'message': '강릉은 어디가 좋아', 'history': []})
        self.assertEqual([True, False], seen)

    def test_condition_summary_does_not_swallow_a_place_request(self):
        engine = test_runtime.RuntimeTest().llama_engine()
        with patch.object(engine, 'recommendation', return_value={'action': 'RECOMMEND'}) as recommend:
            answer = engine.reply({'task': 'understand', 'message': '경주 여행지 3곳만', 'history': []})
        self.assertTrue(recommend.called)
        self.assertNotIn('조건을 정리했어', answer.get('reply', ''))

    def test_invented_place_names_are_detected_only_for_place_questions(self):
        self.assertTrue(place_seeking('서울 실내 데이트 코스 알려줘'))
        self.assertTrue(invented_places(INVENTED, '서울 실내 데이트 코스 알려줘'))
        self.assertFalse(invented_places('여행 준비물로는 물, 간식, 우산 등을 챙기면 좋아.', '여행 준비물 뭐 챙기지?'))
        self.assertFalse(invented_places('서울은 실내에서도 즐길 거리가 많아. 지역과 분위기를 말해 주면 골라 줄게!', '서울 실내 데이트 코스 알려줘'))

    def test_chat_reply_with_invented_places_is_regenerated_then_replaced(self):
        engine = test_runtime.RuntimeTest().llama_engine()
        with patch.object(engine, 'generate_chat', side_effect=[INVENTED, INVENTED]):
            answer = engine.reply({'task': 'chat', 'message': '서울 실내 데이트 코스 알려줘', 'history': []})
        self.assertEqual(PLACE_FALLBACK, answer['reply'])
        self.assertEqual('RULES', answer['generationMode'])
        with patch.object(engine, 'generate_chat', side_effect=[INVENTED, '지역과 분위기를 말해 주면 확인된 여행지에서 골라 줄게!']):
            answer = engine.reply({'task': 'chat', 'message': '서울 실내 데이트 코스 알려줘', 'history': []})
        self.assertEqual('grounding-retry', answer['postprocessing'])


if __name__ == '__main__':
    unittest.main()
