import json
import unittest
from recommendation import parse_object,validate_plan,validate_selection,ground_plan,plan_input,selection_context

class RecommendationTest(unittest.TestCase):
    def test_followup_cannot_forget_explicit_exclusion_and_reversal_is_allowed(self):
        history=[{'role':'user','content':'나는 전주에 가고 싶고 바닷가는 싫어.'}]
        mistaken={**self.plan(),'region':'대전','theme':'SEA','kind':'PLACE'}
        result=ground_plan(mistaken,'대전으로 바꿔줘',history)
        self.assertEqual(result['excludedThemes'],['SEA'])
        self.assertEqual(result['theme'],'')
        reversed_plan={**mistaken,'excludedThemes':['SEA']}
        result=ground_plan(reversed_plan,'대전에서 이제 바다도 좋아.',history)
        self.assertEqual(result['excludedThemes'],[])
        self.assertEqual(result['theme'],'SEA')

    def plan(self):return {'action':'RECOMMEND','region':'부산','theme':'FOOD','kind':'RESTAURANT','query':'','excludedThemes':[],'excludedRegions':[]}
    def test_model_conditions_must_be_consistent_and_bounded(self):
        self.assertEqual(validate_plan(self.plan())['region'],'부산')
        for changes in [{'theme':'SEA'},{'kind':'FAKE'},{'excludedRegions':['x'*41]},{'excludedThemes':['FAKE']}]:
            with self.assertRaises(ValueError):validate_plan({**self.plan(),**changes})
    def test_selection_keeps_model_order_and_reasons(self):
        value={'reply':'먹고 싶은 곳을 골라봤어.','selections':[{'id':2,'reason':'요청한 음식 테마에 맞아.'},{'id':1,'reason':'부산 안에 있는 식당이야.'}]}
        self.assertEqual(validate_selection(value,[{'id':1},{'id':2}]),value)
    def test_invented_duplicate_or_non_integer_ids_are_rejected(self):
        for ids in [[99],[1,1],['1']]:
            with self.assertRaises(ValueError):validate_selection({'reply':'추천','selections':[{'id':i,'reason':'이유'} for i in ids]},[{'id':1}])
    def test_conditions_the_user_never_said_are_removed_but_none_are_added(self):
        chat=[{'role':'user','content':'감감아, 너는 누구야?'},{'role':'assistant','content':'제주에서 쉬어 가자.'}]
        copied={'action':'RECOMMEND','region':'제주','theme':'NATURE','kind':'PLACE','query':'','excludedThemes':['SEA'],'excludedRegions':['감감']}
        grounded=ground_plan(copied,'어디서 노는 게 좋아?',chat)
        self.assertEqual((grounded['region'],grounded['excludedThemes'],grounded['excludedRegions'],grounded['theme']),('',[],[],'NATURE'))
        said={**copied,'region':'부산','excludedThemes':['SEA'],'excludedRegions':[]}
        self.assertEqual(ground_plan(said,'바다 말고 숲으로 바꿔줘',[{'role':'user','content':'부산 바다 추천해줘'}]),said)
        self.assertEqual(ground_plan({**said,'region':'부산광역시'},'부산 숲 말고 공원',[])['region'],'부산광역시')
        self.assertEqual(ground_plan({'action':'CHAT'},'안녕',[]),{'action':'CHAT'})
    def test_selection_input_is_compact_and_omits_the_transcript(self):
        context={'message':'부산 카페','history':[{'role':'user','content':'긴 이전 대화'}],'want':'부산 카페','conditions':{},
                 'candidates':[{'id':7,'name':'동백','area':'부산 영도구','themes':['카페'],'restaurant':True},{'id':8,'name':'아홉산숲','area':'부산 기장군','themes':['자연','휴식'],'restaurant':False}]}
        self.assertEqual(selection_context(context),{'message':'부산 카페','want':'부산 카페','conditions':{},'candidates':['7: 동백 (부산 영도구) 카페 카페','8: 아홉산숲 (부산 기장군) 자연·휴식 장소']})
    def test_selection_conditions_omit_run_metadata(self):
        echoed={**self.plan(),'generationMode':'MODEL','modelVersion':'gamgam-x','recommendationVersion':'v1','elapsedMs':1834}
        context={'message':'부산 음식점','want':'부산 먹을 곳','conditions':echoed,'candidates':[{'id':1,'name':'식당','area':'부산 중구','themes':['음식'],'restaurant':True}]}
        self.assertEqual(selection_context(context)['conditions'],self.plan())
    def test_condition_input_carries_only_user_turns(self):
        history=[{'role':'user','content':'부산 바다 추천해줘'},{'role':'assistant','content':'제주 용머리해안도 좋아'}]
        self.assertEqual(json.loads(plan_input('다른 곳은?',history)),{'earlierUserMessages':['부산 바다 추천해줘'],'currentMessage':'다른 곳은?'})
    def test_truncated_output_is_not_repaired_into_success(self):
        with self.assertRaises(ValueError):parse_object('{"action":"RECOMMEND"')
        with self.assertRaises(ValueError):parse_object('추천할게!')
        self.assertEqual(parse_object('```json\n{"action":"CHAT","reply":"안녕"}\n```')['action'],'CHAT')

if __name__=='__main__':unittest.main()
