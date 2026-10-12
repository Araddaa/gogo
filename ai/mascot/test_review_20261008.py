"""Session regressions from the 2026-10-08 code review, with no model calls."""
import unittest
import test_review_20261007
from conversation_context import conditions, reset_intent


class Review20261008(unittest.TestCase):
    talk=test_review_20261007.Review20261007.talk

    def test_reset_prohibition_preserves_conditions_and_acknowledgement(self):
        for message in ('여행 조건을 초기화하지 말아줘.', '여행 조건은 초기화 말고 유지해줘.',
                        '조건을 지우지 마.', '내 취향을 잊지 말아줘.', '조건을 잊어버리지 말아줘.'):
            with self.subTest(message=message):
                _, keep, summary=self.talk('제주에서 부모님과 여행할 거야. 조건 정리해줘.',message,'현재 조건 정리해줘.')
                self.assertEqual(keep['conversationState']['지역'],'제주')
                self.assertEqual(keep['conversationState']['동행'],'부모님과')
                self.assertNotIn('지웠어',keep['reply'])
                self.assertIn('제주',summary['reply'])
        self.assertIsNone(reset_intent('여행 조건을 초기화하면 어떻게 돼?'))
        for message in ('여행 조건을 초기화해줘.', '취향을 지워줘.', '대화를 잊어줘.'):
            with self.subTest(message=message):
                _, cleared, summary=self.talk('제주에서 혼자 하루 여행할 거야.',message,'현재 조건 정리해줘.')
                self.assertNotIn('지역',cleared['conversationState'])
                self.assertIn('조건이 없어',summary['reply'])

    def test_explicit_subject_overrides_previous_guidance(self):
        answers=self.talk('주의노트에 신고하는 법 알려줘.', '보관한 여행을 삭제하려면 어떻게 해?',
                          '주의노트의 내 글을 삭제하려면 어떻게 해?', '마블 룰렛에서 맵이 뭐야?')
        self.assertIn('신고 접수',answers[0]['reply'])
        self.assertIn('보관 취소',answers[1]['reply'])
        self.assertNotIn('내가 쓴 글',answers[1]['reply'])
        self.assertEqual(answers[1]['conversationState']['안내주제'],'archive')
        self.assertIn('수정·삭제 버튼',answers[2]['reply'])
        self.assertIn('새 랜덤 맵',answers[3]['reply'])
        self.assertEqual(answers[3]['conversationState']['안내주제'],'games')
        report=self.talk('보관한 여행을 삭제하려면 어떻게 해?', '광고 글을 신고하려면?')[-1]
        self.assertIn('신고 접수',report['reply'])

    def test_budget_and_transport_can_be_cancelled_and_set_again(self):
        first,cancel,summary,changed=self.talk(
            '제주에서 예산은 10만원이고 렌터카를 쓸 거야. 조건 정리해줘.',
            '예산 제한은 취소하고 렌터카도 취소할게. 조건 정리해줘.',
            '현재 조건 정리해줘.',
            '예산은 20만원이고 대중교통으로 갈게. 조건 정리해줘.')
        self.assertIn('10만원',first['reply'])
        for answer in (cancel,summary):
            self.assertNotIn('예산',answer['conversationState'])
            self.assertNotIn('교통',answer['conversationState'])
            self.assertNotIn('렌터카',answer['reply'])
            self.assertEqual(answer['conversationState']['지역'],'제주')
        self.assertEqual(changed['conversationState']['예산'],'20만원')
        self.assertEqual(changed['conversationState']['교통'],'대중교통')

    def test_field_cancellation_is_local_and_respects_negation(self):
        initial={'지역':'제주','예산':'10만원','교통':'렌터카','접근성':'계단 피하기'}
        for message in ('예산 제한은 취소하지 마.', '렌터카는 취소 안 할게.'):
            self.assertEqual(conditions(message,[],initial),initial)
        budget=conditions('예산 제한만 취소해줘.',[],initial)
        self.assertNotIn('예산',budget)
        self.assertEqual(budget['교통'],'렌터카')
        transport=conditions('교통 조건을 해제해줘.',[],initial)
        self.assertNotIn('교통',transport)
        self.assertEqual(transport['예산'],'10만원')
        accessible=conditions('접근성 조건은 취소할게.',[],initial)
        self.assertNotIn('접근성',accessible)
        self.assertEqual(accessible['지역'],'제주')


if __name__=='__main__':unittest.main()
