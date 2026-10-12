import unittest
from conversation_context import conditions, describe, align_listener_pronoun, speaker_issue, conversation_only, conversation_guidance, reply_issue


class ConversationContextTest(unittest.TestCase):
    def test_reported_region_correction_keeps_exclusion(self):
        history=[{'role':'user','content':'나는 전주에 가고 싶고 바닷가는 싫어.'}]
        state=conditions('아니, 전주 말고 대전으로 바꿀게.',history)
        self.assertEqual(state['지역'],'대전')
        self.assertEqual(state['제외'],['바다'])
        self.assertTrue(conversation_only('아니, 전주 말고 대전으로 바꿀게.',history))

    def test_summary_uses_user_facts_and_allows_restatement(self):
        history=[{'role':'user','content':'내 여행 조건은 부산에서 이틀, 혼자 숲 산책이야.'},
                 {'role':'assistant','content':'제주에서 친구와 하루 여행을 골라봤어!'}]
        message='방금 내가 말한 여행 조건을 그대로 정리해줘.'
        self.assertTrue(conversation_only(message,history))
        summary=conversation_guidance(message,history)
        for word in ['부산','이틀','혼자','숲']:self.assertIn(word,summary)
        self.assertNotIn('제주',summary)
        self.assertIsNone(reply_issue('부산에서 이틀, 혼자 숲 산책이야.',message,history))
        self.assertFalse(conversation_only('조건에 맞는 여행지를 추천해줘.',history))

    def test_mixed_language_and_unrequested_advice_are_rejected(self):
        self.assertEqual(reply_issue('오늘의 발표를 잘听了고, 내 마음을 배려할 수 있어.','한마디만 응원해줘.')[0],'language')
        self.assertEqual(reply_issue('사과하고 오해를 풀도록 노력해.','여행 말고 내 얘기를 들어줘.')[0],'support')
        self.assertEqual(reply_issue('정말 속상하다. 내가 말한 걸 잘 들었으면 좋겠어.','내 얘기를 들어줘.')[0],'support')
        self.assertIsNone(reply_issue('오늘도 수고했어. 네 노력을 응원해!','한마디만 응원해줘.'))

    def test_latest_theme_correction_retains_region_period_and_companion(self):
        history=[{'role':'user','content':'제주에서 친구와 이틀 동안 바다를 보고 싶어.'},
                 {'role':'assistant','content':'부산에서 혼자 숲을 원한다는 뜻이네.'}]
        state=conditions('이제 바다는 빼고 박물관만 보고 싶어.',history)
        self.assertEqual(state,{'선호':['박물관'],'제외':['바다'],'지역':'제주','기간':'이틀','동행':'친구와','종류':'PLACE','검색어':'박물관'})

    def test_region_and_period_corrections_use_the_latest_explicit_value(self):
        state=conditions('강릉 말고 대전이야. 이틀 대신 하루로 바꿀래.',[])
        self.assertEqual(state['지역'],'대전')
        self.assertEqual(state['기간'],'하루')

    def test_character_nouns_do_not_become_travel_regions(self):
        self.assertNotIn('지역',conditions('공주 캐릭터를 추천해줘',[]))
        self.assertEqual(conditions('공주에서 이틀 여행하고 싶어',[])['지역'],'공주')
        self.assertEqual(conditions('부산광역시에서 혼자 여행하고 싶어',[])['지역'],'부산')

    def test_ordinary_and_listening_questions_do_not_receive_old_travel_preferences(self):
        history=[{'role':'user','content':'부산에서 숲을 보러 여행하고 싶어.'}]
        for question in ['여행 얘기 말고 내 이야기 들어줘','3 더하기 2는?']:
            self.assertNotIn('최신 여행 조건',describe(question,history))
        self.assertIn('여행 이야기를 꺼내지',describe('여행 얘기 말고 내 이야기 들어줘',history))

    def test_mobile_followup_receives_actual_touch_instructions(self):
        history=[{'role':'user','content':'감감을 옮기려면?'}]
        self.assertIn('손가락으로 몸을 누른 채 끌고',describe('그럼 스마트폰에서는?',history))
        self.assertNotIn('조작 대상',describe('스마트폰 가격은?',[]))

    def test_only_unambiguous_listener_speaker_inversion_is_corrected(self):
        self.assertEqual(align_listener_pronoun('네, 내 이야기 들어줄게.','여행 얘기 말고 내 이야기 들어줄래?'),'네, 네 이야기 들어줄게.')
        self.assertEqual(align_listener_pronoun('내 이야기를 들어줄게.','내 이야기 들어줘'),'네 이야기를 들어줄게.')
        self.assertEqual(align_listener_pronoun('내 이야기를 들어줘.','네 이야기를 들려줘'),'내 이야기를 들어줘.')
        self.assertEqual(align_listener_pronoun('내 이야기를 들려줄게.','내 이야기 듣지 말고 네 이야기 들려줘'),'내 이야기를 들려줄게.')
        self.assertEqual(align_listener_pronoun('그랬구나. 힘들었으면 내 이야기를 들어줄게.','여행 얘기 말고 그냥 내 이야기 들어줄래?'),'그랬구나. 힘들었으면 네 이야기를 들어줄게.')

    def test_replies_in_the_users_voice_are_detected(self):
        history=[{'role':'user','content':'대전에서 숲을 보며 쉬고 싶어.'},{'role':'assistant','content':'대전 숲 좋아!'}]
        for reply,message in [('부산에서 바다 보이는 여행지 추천해줘','부산에서 바다 보이는 여행지 추천해줘'),('안녕하세요, 감감!','안녕 감감아'),
                              ('감감아, 반가워!','안녕'),('대전에서 숲을 보며 쉬고 싶어.','아니, 강릉 말고 대전이라고 했어.')]:
            self.assertIsNotNone(speaker_issue(reply,message,history),reply)
        for reply,message in [('안녕, 나는 감감이야!','안녕 감감아'),('감감은 한국의 여행 친구야.','너는 누구야?'),('대전 숲에서 쉬어 가자.','아니, 강릉 말고 대전이라고 했어.')]:
            self.assertIsNone(speaker_issue(reply,message,history),reply)


if __name__=='__main__':unittest.main()
