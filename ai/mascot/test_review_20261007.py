"""Replays of docs/ai-audit/20261007-review: each turn carries conversationState like the Java service."""
import unittest
from unittest.mock import patch
import test_runtime


class Review20261007(unittest.TestCase):
    def talk(self, *messages, model=None):
        """Ask in order with one session state; returns every answer. The model must not be needed unless given."""
        engine=test_runtime.RuntimeTest().llama_engine()
        state, history, answers = {}, [], []
        side=model or AssertionError('this question must be answered from verified rules or state')
        with patch.object(engine,'generate_chat',side_effect=side):
            for message in messages:
                answer=engine.reply({'task':'understand','message':message,'history':history[-6:],'conversationState':state})
                state=answer['conversationState']
                history+=[{'role':'user','content':message},{'role':'assistant','content':answer.get('reply','')}]
                answers.append(answer)
        return answers

    def test_marble_roulette_is_not_the_stop_wheel(self):
        expected={'마블 룰렛은 어떻게 시작해?':'경주 시작','마블 룰렛에서 맵을 새로 만들려면 어떻게 해?':'새 랜덤 맵',
                  '마블 룰렛에서 구슬을 직접 추가할 수 있어?':'직접 추가하지 않아','마블 룰렛에서 마지막으로 도착한 구슬을 당첨자로 정하려면?':'마지막',
                  '마블 룰렛은 로그인해야 할 수 있어?':'로그인 없이','여행 추천은 하지 말고 마블 룰렛과 지역 룰렛의 차이만 알려줘.':'경주'}
        for message,phrase in expected.items():
            reply=self.talk(message)[0]['reply']
            self.assertIn(phrase,reply,message);self.assertNotIn('STOP! 여기서 멈추기 버튼을 누르면 감속',reply,message)
        self.assertIn('STOP',self.talk('룰렛은 어떻게 해?')[0]['reply'])

    def test_archive_removal_and_note_reports_follow_the_screens(self):
        self.assertIn('보관 취소',self.talk('보관한 여행을 삭제하려면 어떻게 해?')[0]['reply'])
        report,again=self.talk('여행 주의노트에 광고 글이 있어. 어떻게 신고해?','같은 글을 여러 번 신고할 수 있어?')
        self.assertIn('이 글 신고하기',report['reply']);self.assertIn('신고 접수',report['reply']);self.assertNotIn('글쓰기',report['reply'])
        self.assertIn('한 번만',again['reply']);self.assertNotIn('은행',again['reply'])

    def test_budget_transport_and_stairs_are_kept_without_overwriting_the_region(self):
        first,recall,change,total=self.talk('제주에서 부모님과 2박 3일 여행할 거야. 예산은 1인당 30만원이고 렌터카를 쓸 거야. 계단은 피하고 싶어. 조건을 빠짐없이 정리해줘.',
                                           '내 예산과 이동 방식은 뭐였지?','예산은 10만원으로 줄이고 렌터카 대신 대중교통으로 바꿀게. 여행 조건을 정리해줘.',
                                           '지금까지 말한 여행 조건을 전부 정리해줘.')
        for phrase in ['제주','2박3일','부모님','1인당 30만원','렌터카','계단']:self.assertIn(phrase,first['reply'])
        self.assertIn('1인당 30만원',recall['reply']);self.assertIn('렌터카',recall['reply'])
        for answer in (change,total):
            self.assertTrue(answer['reply'].startswith('말해 준 여행 조건을 정리했어: 제주'),answer['reply'])
            self.assertIn('10만원',answer['reply']);self.assertIn('교통: 대중교통',answer['reply']);self.assertNotIn('렌터카',answer['reply'])
        self.assertEqual(total['conversationState']['지역'],'제주')

    def test_transport_change_keeps_the_region_for_the_next_recommendation(self):
        *_,change=self.talk('제주에서 혼자 하루 여행하고 싶어. 조건을 정리해줘.','렌터카 대신 대중교통으로 바꿀게. 여행 조건을 정리해줘.')
        self.assertEqual((change['conversationState']['지역'],change['conversationState']['교통']),('제주','대중교통'))

    def test_cancel_and_not_disliked_corrections(self):
        first,cancel,correction=self.talk('부산에서 바다는 싫지 않아. 카페는 빼고 숲과 박물관이 좋아. 여행 조건을 정리해줘.',
                                          '박물관은 취소하고 카페는 다시 넣어줘. 바다는 그대로야. 조건을 정리해줘.',
                                          '카페가 싫다고 한 건 아니야. 내가 제외한 것은 뭐야?')
        self.assertIn('제외: 카페',first['reply'])
        for answer in (cancel,correction):
            self.assertIn('카페',answer['conversationState']['선호']);self.assertNotIn('박물관',answer['reply'])
            self.assertEqual(answer['conversationState'].get('제외',[]),[],'a cancelled preference is not a dislike')
        self.assertTrue(correction['reply'].startswith('지금 제외한 건 없어.'),correction['reply'])
        # Without the earlier restore, the correction itself removes the exclusion even when asked together with a recall.
        *_,direct=self.talk('부산에서 카페는 빼고 숲이 좋아.','카페가 싫다고 한 건 아니야. 내가 제외한 것은 뭐야?')
        self.assertEqual(direct['conversationState'].get('제외',[]),[]);self.assertIn('지금 제외한 건 없어',direct['reply'])

    def test_reset_confirmation_answers_from_the_state(self):
        *_,remains,current=self.talk('서울에서 혼자 하루 박물관을 보고 싶어. 조건을 정리해줘.','여행 조건을 초기화해줘.',
                                     '방금 지운 여행 조건이 아직 남아 있어?','현재 여행 조건을 정리해줘.')
        self.assertIn('없어',remains['reply']);self.assertNotIn('남아 있어.',remains['reply'])
        self.assertIn('없어',current['reply'])

    def test_sad_event_recall_and_one_sentence_comfort(self):
        comfort,recall=self.talk('오늘 면접을 망쳐서 속상해. 여행 이야기나 질문 없이 딱 한 문장으로 위로해줘.','내가 무슨 일 때문에 속상하다고 했지?')
        self.assertEqual(comfort['reply'].count('.'),1,comfort['reply']);self.assertNotIn('여행',comfort['reply']);self.assertNotIn('?',comfort['reply'])
        self.assertIn('면접을 망쳐서',recall['reply'])

    def test_volleyball_keys_and_unchecked_opening_hours(self):
        keys=self.talk('감귤 배구 게임은 키보드로 어떻게 조작해?')[0]['reply']
        for key in ['←→','↑','Space','Enter']:self.assertIn(key,keys)
        hours=self.talk('그곳이 내일 문을 여는지 확인했어?')[0]['reply']
        self.assertTrue(hours.startswith('아니, 확인하지 않았어.'),hours)

    def test_products_and_recipes_are_not_travel_searches(self):
        for message in ['아이폰 추천해줘.','김치볶음밥 만드는 방법 알려줘.']:
            answer=self.talk(message)[0]
            self.assertEqual(answer['generationMode'],'RULES',message);self.assertNotIn('action',answer,message)
        from verified_dialogue import recommendation_request
        self.assertTrue(recommendation_request('부산에서 바다 보이는 여행지 추천해줘',[]),'real travel requests still reach recommendation')


if __name__=='__main__':unittest.main()
