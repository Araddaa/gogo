import unittest
from server import clean_reply, Engine
import torch
from model_profile import family, valid_version
from types import SimpleNamespace
from persona import EXAMPLES, SYSTEM
from guidance import ui_guidance


class RuntimeTest(unittest.TestCase):
    def test_explicit_summary_skips_inference_and_is_labelled_as_guidance(self):
        from unittest import mock
        engine=self.llama_engine()
        payload={'task':'understand','message':'방금 말한 여행 조건을 정리해줘.','history':[{'role':'user','content':'부산에서 혼자 이틀 숲 여행이 좋아.'}]}
        with mock.patch.object(engine,'generate_chat',side_effect=AssertionError()),mock.patch.object(engine,'recommendation',side_effect=AssertionError()):
            reply=engine.reply(payload)
        self.assertEqual((reply['generationMode'],reply['modelVersion'],reply['fallbackReason']),('RULES','none','CONVERSATION_GUIDANCE'))
        for word in ['부산','혼자','이틀','숲']:self.assertIn(word,reply['reply'])

    def test_repeated_bad_support_reply_uses_labelled_safe_response(self):
        from unittest import mock
        engine=self.llama_engine()
        with mock.patch.object(engine,'generate_chat',return_value='오늘의 발표를 잘听了고, 내 마음을 배려할 수 있어.') as generate:
            reply=engine.reply({'task':'chat','message':'질문하지 말고 한마디만 응원해줘.','history':[]})
        self.assertEqual(generate.call_count,0)
        self.assertEqual(reply['fallbackReason'],'CONVERSATION_GUIDANCE')
        self.assertIn('수고',reply['reply'])

    def test_torch_understanding_classifies_before_extracting_conditions(self):
        import json
        captured=[]
        class Tokenizer:
            eos_token_id=0
            def apply_chat_template(self,messages,**kwargs):
                captured.append(messages)
                return torch.zeros((1,2),dtype=torch.long)
            def decode(self,*args,**kwargs):return json.dumps({'action':'CHAT'})
        class Model:
            def generate(self,encoded,**kwargs):return torch.cat((encoded,torch.ones((1,1),dtype=torch.long)),dim=1)
        engine=Engine.__new__(Engine);engine.model=Model();engine.tokenizer=Tokenizer()
        self.assertEqual(engine.torch_structured('understand',{'message':'안녕 감감아','history':[]}),{'action':'CHAT'})
        self.assertEqual(len(captured),1)
        self.assertIn('CHAT 또는 RECOMMEND',captured[0][0]['content'])

    def test_adapter_versions_cannot_cross_model_families(self):
        config=SimpleNamespace(model_type='qwen2',hidden_size=1536)
        self.assertEqual(family(config),'qwen2.5-1.5b')
        self.assertTrue(valid_version('gamgam-qwen2.5-1.5b-lora-v5',family(config)))
        self.assertFalse(valid_version('gamgam-qwen3-1.7b-lora-v4',family(config)))
        with self.assertRaises(ValueError):family(SimpleNamespace(model_type='unknown',hidden_size=1536))
    def test_character_and_original_examples_match_current_design(self):
        self.assertIn('새싹', SYSTEM)
        self.assertIn('민트색', SYSTEM)
        self.assertIn('별 친구', SYSTEM)
        self.assertEqual(len(EXAMPLES), len({q for q, _ in EXAMPLES}))

    def test_hidden_thinking_is_not_a_user_reply(self):
        self.assertEqual('안녕!', clean_reply('<think>internal</think>안녕!'))
        with self.assertRaises(ValueError):
            clean_reply('<think>unfinished')
        with self.assertRaises(ValueError):
            clean_reply('  ')

    def test_long_replies_end_at_a_sentence_boundary(self):
        text = '가' * 100 + '. ' + '나' * 300
        self.assertEqual('가' * 100 + '.', clean_reply(text))

    def test_resting_drag_does_not_instruct_the_character_to_resume_walking(self):
        reply = ui_guidance('쉬고 있는 감감을 옮기면 어떻게 돼?')
        self.assertIn('계속 쉴게', reply)
        self.assertNotIn('다시 산책', reply)
        self.assertIsNone(ui_guidance('부산 여행 때 짐을 다른 호텔로 옮기고 싶어'))

    def test_interface_facts_do_not_invent_card_slots_or_save_controls(self):
        reply = ui_guidance('타로 세 장을 어떤 순서로 읽어?')
        self.assertIn('떠나는 마음, 여행의 모습, 만나게 될 곳', reply)
        self.assertIn('추천 결과에서 여행 보관하기', ui_guidance('여행을 보관하려면 어디를 눌러?'))
        self.assertIsNone(ui_guidance('오늘 어떤 여행을 해볼까?'))

    def test_long_context_keeps_recent_correction_instead_of_dropping_all_history(self):
        calls=[]
        class Tokenizer:
            eos_token_id=0
            def apply_chat_template(self,messages,**kwargs):
                calls.append([dict(row) for row in messages])
                return torch.zeros((1,1900 if len(messages)>4 else 100),dtype=torch.long)
            def decode(self,*args,**kwargs):return '대전에서 숲을 보고 싶다고 했어.'
        class Model:
            def generate(self,encoded,**kwargs):return torch.cat((encoded,torch.ones((1,1),dtype=torch.long)),dim=1)
        engine=Engine.__new__(Engine)
        engine.tokenizer,engine.model=Tokenizer(),Model()
        engine.system,engine.persona_version,engine.model_version='설정','test','test'
        engine.inject_examples,engine.quantized=False,False
        reply=engine.reply({'message':'내가 원하는 곳은?', 'history':[
            {'role':'user','content':'오래된 질문'},{'role':'assistant','content':'오래된 답변'},
            {'role':'user','content':'아니 대전에서 숲이 좋아'},{'role':'assistant','content':'대전에서 숲을 생각해보자'}]},grounded=False)
        self.assertEqual(reply['generationMode'],'MODEL')
        self.assertEqual([row['content'] for row in calls[-1][1:-1]],['아니 대전에서 숲이 좋아','대전에서 숲을 생각해보자'])


    def llama_engine(self):
        engine=Engine.__new__(Engine)
        engine.tokenizer=engine.model=None
        engine.system,engine.persona_version,engine.model_version='설정','test','gamgam-qwen3-1.7b-lora-v4'
        engine.inject_examples,engine.quantized=False,False
        engine.chat_profile={'endpoint':'http://127.0.0.1:8084/v1/chat/completions','modelVersion':'gamgam-gguf-fixture','quantization':'Q8_0'}
        return engine

    def test_llama_chat_regenerates_once_when_the_reply_is_in_the_users_voice(self):
        from unittest import mock
        bodies=[]
        replies=iter(['안녕하세요, 감감! 반가워요.','안녕, 나는 감감이야! 오늘은 어디로 가볼까? 같이 골라보자.'])
        def backend(endpoint,body,timeout=25):
            bodies.append(body);return {'choices':[{'message':{'content':next(replies)}}]}
        with mock.patch('server.post_backend',backend):
            reply=self.llama_engine().reply({'message':'안녕 감감아','history':[]},grounded=False)
        self.assertEqual(reply['reply'],'안녕, 나는 감감이야! 오늘은 어디로 가볼까?')  # two sentences, as in the transformers path
        self.assertEqual((reply['modelVersion'],reply['chatBackend'],reply['postprocessing'],reply['quantization']),('gamgam-gguf-fixture','llama.cpp','speaker-retry','q8_0'))
        self.assertEqual([body['seed'] for body in bodies],[42,43])
        self.assertIn('화자가 뒤바뀌었어',bodies[1]['messages'][0]['content'])
        self.assertEqual((bodies[0]['temperature'],bodies[0]['top_p'],bodies[0]['top_k'],bodies[0]['min_p'],bodies[0]['max_tokens']),(.7,.8,20,0,112))

    def test_a_json_copy_of_the_condition_summary_is_regenerated_as_speech(self):
        from unittest import mock
        bodies=[]
        replies=iter(['{"선호": ["박물관"], "제외": ["바다"]}','제주에서 이틀 동안 바다는 빼고 박물관을 보는 여행이야.'])
        def backend(endpoint,body,timeout=25):
            bodies.append(body);return {'choices':[{'message':{'content':next(replies)}}]}
        with mock.patch('server.post_backend',backend):
            reply=self.llama_engine().reply({'message':'새 조건을 정리해줘.','history':[]},grounded=False)
        self.assertEqual((reply['reply'],reply['postprocessing']),('제주에서 이틀 동안 바다는 빼고 박물관을 보는 여행이야.','format-retry'))
        self.assertIn('JSON처럼 보였어',bodies[1]['messages'][0]['content'])

    def test_a_second_speaker_inversion_is_not_returned_as_a_model_answer(self):
        from unittest import mock
        with mock.patch('server.post_backend',lambda *a,**k:{'choices':[{'message':{'content':'부산 바다 여행지 추천해줘'}}]}):
            with self.assertRaises(ValueError):
                self.llama_engine().reply({'message':'부산 바다 여행지 추천해줘','history':[]},grounded=False)

    def test_llama_selection_prompt_is_stable_across_calls(self):
        import json
        from unittest import mock
        sent=[]
        def backend(endpoint,body,timeout=25):
            sent.append(json.loads(body['messages'][1]['content']))
            return {'choices':[{'finish_reason':'stop','message':{'content':'{"selections":[{"id":1,"reason":"부산 바다 장소라 딱이야."}]}'}}]}
        plan={'action':'RECOMMEND','region':'부산','theme':'SEA','kind':'PLACE','query':'','excludedThemes':[],'excludedRegions':[]}
        payload={'task':'recommend','message':'부산 바다 추천해줘','history':[],'want':'부산 바다 여행지',
                 'candidates':[{'id':1,'name':'해운대','area':'부산 해운대구','themes':['바다'],'restaurant':False}]}
        engine=self.llama_engine()
        with mock.patch('server.local_profile',lambda:engine.chat_profile),mock.patch('recommendation.post_backend',backend):
            for elapsed in (1200,3400):
                reply=engine.reply({**payload,'conditions':{**plan,'generationMode':'MODEL','modelVersion':'x','elapsedMs':elapsed}},grounded=False)
        self.assertEqual(sent[0],sent[1])
        self.assertEqual(sent[0]['conditions'],plan)
        self.assertEqual((reply['selections'][0]['id'],reply['modelVersion']),(1,'gamgam-gguf-fixture'))

    def test_llama_chat_drops_old_turns_beyond_the_context_budget(self):
        from unittest import mock
        sent=[]
        def backend(endpoint,body,timeout=25):
            sent.append(body['messages']);return {'choices':[{'message':{'content':'대전 숲에서 쉬어 가자.'}}]}
        history=[{'role':'user','content':'가'*360},{'role':'assistant','content':'나'*360}]*3
        history[-2:]=[{'role':'user','content':'아니 대전에서 숲이 좋아'},{'role':'assistant','content':'대전에서 숲을 생각해보자'}]
        with mock.patch('server.post_backend',backend):
            self.llama_engine().reply({'message':'내가 원하는 곳은?','history':history},grounded=False)
        contents=[row['content'] for row in sent[0]]
        self.assertLessEqual(sum(map(len,contents)),2600)
        self.assertEqual(contents[-3:],['아니 대전에서 숲이 좋아','대전에서 숲을 생각해보자','내가 원하는 곳은?'])


if __name__ == '__main__':
    unittest.main()
