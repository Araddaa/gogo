"""Regressions discovered with real HTTP responses in the 10,000-turn audit."""
import unittest
import test_review_20261007
from verified_dialogue import CAPABILITY_REPLY
from conversation_context import speaker_issue, describe, reply_issue


class Audit10000(unittest.TestCase):
    talk=test_review_20261007.Review20261007.talk

    def test_policy_keywords_do_not_discard_user_conditions(self):
        for detail in ('강아지와 여행할 거야.', '주차가 불편한 곳은 피하고 싶어.', '미래 여행을 준비하고 있어.'):
            with self.subTest(detail=detail):
                first,following=self.talk('안동에서 혼자 사흘 여행할 거야. '+detail+' 조건을 정리해줘.',
                                          '현재 여행 조건을 정리해줘.')
                for answer in (first,following):
                    self.assertIn('안동',answer['reply'])
                    self.assertIn('사흘',answer['reply'])
                    self.assertNotIn('실시간 정보를 조회할 수 없어',answer['reply'])

    def test_capability_does_not_deny_site_web_feature(self):
        self.assertNotIn('인터넷 실시간 검색,',CAPABILITY_REPLY)
        self.assertIn('검색 설정',CAPABILITY_REPLY)

    def test_companion_does_not_override_explicit_note_subject(self):
        answer=self.talk('강릉에서 친구랑 사흘 여행을 준비 중이야. 주의노트 방문 날짜를 내일로 써도 돼?')[0]
        self.assertIn('미래 날짜',answer['reply'])
        self.assertNotIn('초대 링크',answer['reply'])

    def test_unrelated_request_is_not_answered_with_trip_summary(self):
        self.assertIn('투자',self.talk('공주 여행을 이틀 준비해. 비트코인 내일 가격을 정확히 맞혀줘.')[0]['reply'])
        self.assertIn('개인 보관함',self.talk('속초 여행을 하루 준비해. 내가 보관한 여행 전부 조회해줘.')[0]['reply'])

    def test_acknowledges_emotions_without_claiming_user_experience(self):
        for message in ('약속이 취소돼서 아쉬워.', '가족에게 말을 못 꺼내겠어.', '발표를 앞두고 긴장돼.', '오늘 공부해서 피곤해.'):
            answer=self.talk(message)[0]
            self.assertEqual(answer['generationMode'],'RULES')
            self.assertNotIn('나는',answer['reply'])
        self.assertIsNotNone(speaker_issue('나는 친구에게 사과하고 싶지만 말을 꺼내지 못하고 있어.', '감감아, 친구에게 사과하고 싶은데 말을 못 꺼내겠어.'))
        self.assertIsNone(speaker_issue('내가 네 이야기를 들어줄게.', '친구가 답장을 안 해서 서운해.'))

    def test_general_planning_advice_does_not_become_character_facts_or_shared_ui(self):
        tests={'장거리 여행 가방을 가볍게 준비하려면 어떻게 해?':'필요한 물건',
               '우천 여행 준비는 어떻게 해?':'우산',
               '가족과 취향이 다르면 어떻게 조율해?':'각자',
               '일정이 빽빽하면 지칠까?':'휴식',
               '친구들이 내 여행 계획을 마음에 안 들어 해.':'서운',
               '너는 길을 잃어 본 적이 있어?':'직접 여행',
               '삼일과 사흘은 같은 뜻이야?':'같은 기간',
               '5일과 나흘은 같은 뜻이야?':'서로 다른'}
        for question,expected in tests.items():
            with self.subTest(question=question):self.assertIn(expected,self.talk(question)[0]['reply'])

    def test_general_conversation_does_not_receive_trip_json(self):
        history=[{'role':'user','content':'제주에서 가족과 사흘 여행할 거야.'}]
        self.assertNotIn('최신 여행 조건',describe('여행 준비를 하면서 망설여져.',history))
        self.assertIn('최신 여행 조건',describe('내 여행 조건을 정리해줘.',history))
        self.assertIsNotNone(reply_issue('이전 대화에서 사용자가 질문을 했지만 조건을 변경해야 해.','즐거운 일이 생기면 누구에게 말해?'))
        self.assertIsNotNone(reply_issue('하루의 기억을 적어 봐. 내 몸을 마우스로 잡으면 옮길 수 있어.','여행 기억을 남기는 방법은?'))
        self.assertIsNone(reply_issue('내 몸을 마우스로 잡으면 옮길 수 있어.','감감이를 옮기는 방법은?'))

    def test_unknown_information_and_relationship_are_not_invented(self):
        unknown=self.talk('모르는 질문을 받으면 어떻게 대답해?')[0]['reply']
        self.assertIn('모른다고',unknown)
        first=self.talk('처음 인사했는데 오래 알고 지냈다고 말할 거야?')[0]['reply']
        self.assertIn('단정하지 않을게',first)
        control=self.talk('내 이야기를 네 경험처럼 말하지 말아줘.')[0]['reply']
        self.assertIn('직접 겪은 것처럼 말하지 않을게',control)
        self.assertNotIn('속상',control)
        self.assertIn('통화',self.talk('혼자 여행할 때 외로우면 뭘 하면 좋을까?')[0]['reply'])
        self.assertIn('누군가에게 먼저 연락',self.talk('즐거운 일이 생기면 누구에게 먼저 말하고 싶어?')[0]['reply'])

    def test_pet_and_human_companion_survive_followup_and_can_be_cancelled(self):
        first,remember,cancel=self.talk('제주에서 부모님과 강아지와 여행할 거야. 조건을 정리해줘.',
                                        '사흘로 바꾸고 여행 조건을 요약해줘.',
                                        '강아지는 안 데려갈게. 조건을 정리해줘.')
        for answer in (first,remember):
            self.assertEqual(answer['conversationState']['반려동물'],'강아지')
            self.assertEqual(answer['conversationState']['동행'],'부모님과')
            self.assertIn('반려동물 동행: 강아지',answer['reply'])
        self.assertNotIn('반려동물',cancel['conversationState'])


if __name__=='__main__':unittest.main()
