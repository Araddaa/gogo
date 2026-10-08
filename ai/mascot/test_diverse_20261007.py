"""Replays of the 2026-10-07 diverse test (docs/ai-audit/20261007-diverse): site guidance, trip conditions and
off-topic requests are answered from checked rules; recommendation requests reach the planner without the model's intent."""
import unittest
import test_review_20261007
from verified_dialogue import recommendation_request
from conversation_context import conditions, normalize_typos


class Diverse20261007(unittest.TestCase):
    talk=test_review_20261007.Review20261007.talk  # same session replay, without re-running that file's tests

    def reply(self, *messages):
        return self.talk(*messages)[-1]['reply']

    def test_site_guidance_matches_the_screens(self):
        expected={'다트를 잘못 던지면 다시 던질 수 있어?':'다트 다시 던지기','타로 카드로 어떻게 여행지를 정해?':'세 장을 뽑아',
                  '역방향 카드가 나오면 안 좋은 거야?':'나쁜 뜻은 아니야','MBTI 여행 테스트는 몇 문제야?':'열두 장면',
                  '지역 룰렛에서 원하는 지역을 빼고 돌릴 수 있어?':'제외 지역','마블 룰렛 경주가 너무 빨라. 느리게 볼 수 있어?':'1×',
                  '마블 룰렛 도중에 멈출 수 있어?':'일시정지','감귤 배구는 어디서 해?':'숨은 게임','친구랑 같이 배구 할 수 있어?':'온라인 대전',
                  '아이디를 바꾸고 싶어. 어디서 해?':'아이디 변경','회원 탈퇴하면 보관한 여행은 어떻게 돼?':'DB에 남지만',
                  '추천받은 곳으로 여행 동선을 짤 수 있어?':'커스텀 여행루트','루트에서 장소 순서를 바꿀 수 있어?':'자동으로 정해',
                  '친구랑 같이 여행 계획을 짜고 싶어. 어떻게 해?':'공유 여행방','다녀온 여행지를 지도에 표시할 수 있어?':'나의 여행 지도',
                  '여행 주의노트가 뭐야?':'불편과 해결 팁','주의노트에 사진도 올릴 수 있어?':'최대 3장','내가 쓴 주의노트를 지우고 싶어.':'수정·삭제 버튼'}
        for message,phrase in expected.items():
            reply=self.reply(message)
            self.assertIn(phrase,reply,message);self.assertNotIn('정리했어',reply,message)

    def test_trip_conditions_keep_region_companion_and_every_listed_theme(self):
        answers=self.talk('다음 달에 강릉으로 아내랑 1박 2일 갈 거야. 바다랑 카페가 좋아.','아 그리고 회는 못 먹어.','지금까지 내 여행 조건 정리해줘.')
        for word in ('강릉','1박2일','아내랑','바다','카페','못 먹는 음식: 회'):self.assertIn(word,answers[-1]['reply'])
        answers=self.talk('전주로 혼자 당일치기 가고 싶어.','혼자 말고 친구 두 명이랑 갈래. 그리고 이틀로 늘릴게.','내가 처음에 어디 간다고 했지?')
        self.assertTrue(answers[-1]['reply'].startswith('전주로 간다고 했어.'),answers[-1]['reply'])
        self.assertIn('친구 두 명이랑',answers[-1]['reply']);self.assertNotIn('혼자',answers[-1]['reply'])
        self.assertIn('부산 / 2박3일',self.reply('예산은 50만원이고 KTX 타고 갈 거야. 부산 2박 3일이야.'))
        self.assertEqual(conditions('경주에서 역사 유적 보러 갈 만한 곳 추천해줘.',[])['선호'],['문화'])

    def test_off_topic_requests_get_honest_boundaries(self):
        expected={'오늘 저녁 메뉴 추천해줘.':'메뉴를 대신 골라 주는 기능은 없어','파이썬 코드 짜줘.':'코드 작성','내일 주식 오를까?':'예측할 수 없고',
                  'Can you recommend a place in Busan?':'한국어로 다시 물어봐','한국어로 다시 말해줘.':'한국어로 이야기할게','ㅂㅅ 바다':'글자로 풀어서','한라산 등산 몇 시간 걸려?':'확인할 자료가 없어'}
        for message,phrase in expected.items():self.assertIn(phrase,self.reply(message),message)
        self.assertNotIn('글자로',self.reply('좋아 ㅋㅋ 고마워'))

    def test_questions_about_gamgam_use_fixed_character_facts(self):
        expected={'너는 몇 살이야?':'정해져 있지 않아','좋아하는 음식 있어?':'음식을 먹지는 않아','너는 어디 여행 가고 싶어?':'직접 여행을 떠나지는 않아',
                  '너 진짜 귀엽다. 머리 위 새싹은 진짜 식물이야?':'진짜 식물은 아니야','심심한데 재미있는 얘기 해줘.':'먹구름','감감아 반가워! 오늘 처음 와봤어.':'나도 반가워'}
        for message,phrase in expected.items():self.assertIn(phrase,self.reply(message),message)
        for message in ('우리 아이 나이가 일곱 살이야.','내 생일 선물 뭐가 좋을까?'):
            self.assertNotIn('정해져 있지 않아',self.talk(message,model=lambda *a:'모델 답이야.')[-1].get('reply',''),message)

    def test_vague_and_misspelled_requests_are_recommendations(self):
        for message in ('주말에 어디 갈까?',normalize_typos('부산 바다 추쳔해줘')):self.assertTrue(recommendation_request(message,[]),message)
        self.assertFalse(recommendation_request('너는 어디 여행 가고 싶어?',[]))


if __name__=='__main__':
    unittest.main()
