import unittest
from recommendation import parse_object,validate_plan,validate_selection

class RecommendationTest(unittest.TestCase):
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
    def test_truncated_output_is_not_repaired_into_success(self):
        with self.assertRaises(ValueError):parse_object('{"action":"RECOMMEND"')
        with self.assertRaises(ValueError):parse_object('추천할게!')
        self.assertEqual(parse_object('```json\n{"action":"CHAT","reply":"안녕"}\n```')['action'],'CHAT')

if __name__=='__main__':unittest.main()
