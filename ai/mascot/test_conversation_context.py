import unittest
from conversation_context import conditions, describe, align_listener_pronoun, speaker_issue


class ConversationContextTest(unittest.TestCase):
    def test_latest_theme_correction_retains_region_period_and_companion(self):
        history=[{'role':'user','content':'제주에서 친구와 이틀 동안 바다를 보고 싶어.'},
                 {'role':'assistant','content':'부산에서 혼자 숲을 원한다는 뜻이네.'}]
        state=conditions('이제 바다는 빼고 박물관만 보고 싶어.',history)
        self.assertEqual(state,{'선호':['박물관'],'제외':['바다'],'지역':'제주','기간':'이틀','동행':'친구와'})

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
