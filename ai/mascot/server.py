"""Loopback-only CPU inference for the Gamgam character. No cloud API or chat logs."""
import argparse
import hmac
import json
import os
import re
import threading
import time
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import torch
from transformers import AutoConfig, AutoTokenizer, AutoModelForCausalLM, StoppingCriteria, StoppingCriteriaList
from persona import SYSTEM, VERSION, few_shots
from guidance import ui_guidance
from verified_dialogue import guide, recommendation_request, possible_recommendation
from escalation import config as escalation_config, route as escalation_route, weak as escalation_weak, formal as escalation_formal, foreign as escalation_foreign, messages as escalation_messages, every_chat as escalation_every_chat, travel_push as escalation_travel_push, advice_push as escalation_advice_push, SYSTEM as ESCALATION_SYSTEM
from site_knowledge import relevant as site_relevant, facts_text as site_facts_text, invented_label as site_invented_label, RULE as SITE_RULE, \
    candidates as site_candidates, select_messages as site_select_messages, select_schema as site_select_schema, chosen_reply as site_chosen_reply
from response_format import spec as format_spec, schema as format_schema, instruction as format_instruction, render as format_render
from conversation_context import conditions, checked_state
from model_profile import family, valid_version
from conversation_context import describe, align_listener_pronoun, reply_issue, conversation_only, conversation_guidance, supportive_fallback, normalize_typos, PLACE_FALLBACK, VERSION as CONTEXT_VERSION
from recommendation import INTENT_SYSTEM, PLAN_SYSTEM, SELECT_SYSTEM, intent_input, parse_object, validate_plan, validate_selection, ground_plan, plan_input, selection_context, llama_complete, local_profile, post_backend, chat_lora, VERSION as RECOMMENDATION_VERSION

SENTENCE_END = re.compile(r'[.!?。]+')
CHAT_CONTEXT_CHARS = 2600  # roughly the 1,800-token budget of the transformers path


def first_sentences(text, count=2):
    """Apply the transformers path's stopping rule (two sentences) to a llama.cpp completion."""
    ends = list(SENTENCE_END.finditer(text))
    return text[:ends[count-1].end()] if len(ends) >= count else text


def clean_reply(text):
    text = re.sub(r'<think>.*?</think>', '', text, flags=re.S).strip()
    text = re.sub(r'^(감감(?:이)?\s*[:：]\s*)', '', text).strip()
    if not text or '<think>' in text or any(ord(c) < 32 and c not in '\n\t' for c in text):
        raise ValueError('Empty or incomplete reply')
    if len(text) > 360:
        short = text[:360]
        boundaries = [short.rfind(c) for c in '.!?。']
        text = short[:max(boundaries)+1] if max(boundaries) > 80 else short.rstrip()+'…'
    return text


class Engine:
    def __init__(self, model_path, adapter, threads=6, quantize=False, chat_backend='auto'):
        torch.set_num_threads(threads)
        model_family = family(AutoConfig.from_pretrained(model_path, local_files_only=True))
        self.model_version = 'gamgam-'+model_family+('-lora-v1' if adapter else '-base-v1')
        self.system, self.persona_version, self.inject_examples = SYSTEM, VERSION, True
        if adapter:
            report_path = Path(adapter).parent / 'training-report.json'
            if report_path.exists():
                report = json.loads(report_path.read_text(encoding='utf-8'))
                version = report.get('modelVersion', self.model_version)
                if not valid_version(version,model_family):
                    raise ValueError('Invalid adapter model version')
                self.model_version = version
                if report.get('curriculum'):
                    if not isinstance(report.get('runtimeSystem'), str) or not 1 <= len(report['runtimeSystem']) <= 4000:
                        raise ValueError('Invalid training runtime profile')
                    self.system = report['runtimeSystem']
                    self.persona_version = report['personaVersion']
                    self.inject_examples = False
        self.quantized = quantize
        # The GGUF profile is the same base model and LoRA quantized to Q8_0. Use it for chat only when it was
        # converted from this exact adapter, so switching runtimes never silently switches the character model.
        self.chat_profile = None
        if chat_backend in ('auto', 'llama'):
            profile = local_profile()
            ai_root = Path(__file__).resolve().parents[1]
            # A profile may carry a second, chat-only adapter (chatAdapterSource) next to the recommendation adapter.
            source = profile.get('chatAdapterSource', profile.get('adapterSource', '')) if profile else ''
            if profile and adapter and (ai_root/source).resolve() == Path(adapter).resolve():
                self.chat_profile = profile
            elif chat_backend == 'llama':
                raise ValueError('The llama.cpp chat backend needs a GGUF profile converted from this adapter')
        self.tokenizer = self.model = None
        if self.chat_profile is None:
            self.tokenizer = AutoTokenizer.from_pretrained(model_path, local_files_only=True)
            model = AutoModelForCausalLM.from_pretrained(model_path, local_files_only=True, torch_dtype=torch.float32)
            if adapter:
                from peft import PeftModel
                model = PeftModel.from_pretrained(model, adapter, local_files_only=True).merge_and_unload()
            if quantize:
                # Leave the tied output/embedding weights alone; quantize the decoder Linear layers.
                modules = {name: torch.ao.quantization.default_dynamic_qconfig for name, layer in model.named_modules()
                           if isinstance(layer, torch.nn.Linear) and name != 'lm_head'}
                model = torch.ao.quantization.quantize_dynamic(model, modules, dtype=torch.qint8)
            self.model = model.eval()
        self.escalation = escalation_config()  # the 4B second opinion (escalation.py); None without its model file
        self.gate = threading.BoundedSemaphore(1)

    @property
    def chat_backend(self):
        return 'llama.cpp' if getattr(self, 'chat_profile', None) else 'transformers'

    @property
    def chat_version(self):
        profile = getattr(self, 'chat_profile', None)
        return profile.get('chatModelVersion', profile['modelVersion']) if profile else self.model_version

    @property
    def chat_quantization(self):
        profile = getattr(self, 'chat_profile', None)
        return profile.get('quantization', 'gguf').lower() if profile else 'dynamic-int8' if self.quantized else 'fp32'

    def reply(self, payload, grounded=True):
        if not grounded or payload.get('task')=='recommend':
            return self._reply(payload, grounded)
        message=payload.get('message')
        if not isinstance(message,str) or not 1<=len(message.strip())<=300:raise ValueError('Invalid question')
        message=normalize_typos(message);payload={**payload,'message':message}
        history=payload.get('history',[])
        if not isinstance(history,list) or len(history)>6 or any(not isinstance(r,dict) or r.get('role') not in ('user','assistant') or not isinstance(r.get('content'),str) or len(r['content'])>361 for r in history):raise ValueError('Invalid history')
        pending=payload.get('pendingMessages',[])
        if not isinstance(pending,list) or len(pending)>16 or any(not isinstance(x,str) or len(x)>240 for x in pending):raise ValueError('Invalid pending questions')
        previous=checked_state(payload.get('conversationState',{}))
        prior=[{'role':'user','content':x} for x in pending] if 'conversationState' in payload else history
        state=conditions(message,prior,previous)
        page_topic={'여행 주의노트':'notes','함께 여행':'shared'}.get(payload.get('page'))
        if page_topic:state['안내주제']=page_topic
        response=guide(message,history,state,previous)
        formatted=None if response else self.formatted_reply(message,history)
        if response:
            result=self.conversation_reply(response)
        elif formatted:
            result=formatted
        # A question about a site feature ("월드컵은 어디서 해?") is chat even when it sounds like a place question.
        elif payload.get('task')=='understand' and not (explicit:=recommendation_request(message,history)) \
                and (not possible_recommendation(message,history) or site_relevant(message,history=history)):
            result={'action':'CHAT','generationMode':'MODEL','modelVersion':self.chat_version}
        else:
            # 확실한 추천 요청만 의도 판별을 건너뛴다. 애매한 장소 질문("강릉 갈만한 곳 있어?")은 의도 모델이 CHAT/RECOMMEND를 정한다.
            enriched={**payload,'conversationState':state,'confirmedRequest':payload.get('task')=='understand' and explicit}
            try:result=self._reply(enriched,False)
            except (ValueError, TimeoutError, OSError):
                result=self.conversation_reply('지금 답변을 제대로 만들지 못했어. 질문을 조금 더 구체적으로 다시 말해 줄래?')
                result['fallbackReason']='MODEL_REPLY_REJECTED'
        result['conversationState']=state
        return result

    def _reply(self, payload, grounded=True):
        message = payload.get('message')
        if not isinstance(message, str) or not 1 <= len(message.strip()) <= 300:
            raise ValueError('A question of 1 to 300 characters is required')
        history=payload.get('history',[])
        if not isinstance(history,list) or len(history)>6 or any(not isinstance(row,dict) or row.get('role') not in ['user','assistant'] or not isinstance(row.get('content'),str) or len(row['content'])>361 for row in history):
            raise ValueError('Invalid history')
        summary=conversation_guidance(message,history) if grounded else None
        if summary:
            return self.conversation_reply(summary)
        guide = ui_guidance(message) if grounded else None
        if guide:
            return {'reply': guide, 'modelVersion': 'none', 'personaVersion': self.persona_version, 'generationMode': 'RULES',
                    'elapsedMs': 0, 'quantization': 'none'}
        if payload.get('task') in ['understand','recommend']:
            if payload['task']=='understand' and conversation_only(message,history):
                return {'action':'CHAT','generationMode':'MODEL','modelVersion':self.chat_version}
            return self.recommendation(payload)
        messages = self.chat_messages(payload, message)
        history = payload.get('history', [])
        started = time.perf_counter()
        facts = {key: payload[key] for key in ['cards', 'places'] if payload.get(key)}
        # Questions about using the site are answered from verified site facts (site_knowledge.py), not invented.
        site = site_relevant(message, history=history)
        if site:
            answered = self.site_answer(message, history, site, started)
            if answered:
                return answered
            messages[0]['content'] += '\n확인된 사이트 정보:\n' + site_facts_text(site) + '\n' + SITE_RULE
        # Imagination and empathy questions go to the 4B first (escalation.py); with mode "all", every chat question does,
        # and so does a site question, which the 4B answers from the facts above.
        profile = getattr(self, 'escalation', None)
        routed = bool(profile) and (escalation_every_chat(profile) or escalation_route(message) or bool(site))
        if routed:
            escalated = self.escalate(message, history, facts, started, payload.get('conversationState'), site)
            if escalated:
                return escalated
        reply = self.generate_chat(messages, 42)
        notes = []
        issue = reply_issue(reply, message, history, self.system)
        if issue:
            # One regeneration with the matching reminder; a second failure is not shown as a model answer.
            messages[0]['content'] += '\n' + issue[1]
            reply = self.generate_chat(messages, 43)
            again = reply_issue(reply, message, history, self.system)
            if again and not routed:
                escalated = self.escalate(message, history, facts, started)
                if escalated:
                    return escalated
            if again:
                # 장소를 지어낸 답이 반복되면 모델 답 대신 확인된 추천을 쓰는 방법을 안내한다.
                fallback=PLACE_FALLBACK if again[0]=='grounding' else supportive_fallback(message)
                if fallback:return self.conversation_reply(fallback)
                raise ValueError('Reply in the wrong voice or format')
            notes.append({'structured':'format-retry','language':'language-retry','support':'support-retry','grounding':'grounding-retry'}.get(issue[0],'speaker-retry'))
        aligned = align_listener_pronoun(reply, message)
        if aligned != reply:
            notes.append('listener-pronoun')
        if escalation_weak(aligned, message):
            if not routed:
                escalated = self.escalate(message, history, facts, started)
                if escalated:
                    return escalated
            else:
                # The 4B already failed: a third-person or evasive 1.7B line ("감감이 말했다.") is not shown as an answer.
                raise ValueError('Weak fallback reply')
        return {'reply': aligned, 'modelVersion': self.chat_version, 'personaVersion': self.persona_version,
                'generationMode': 'MODEL', 'postprocessing': '+'.join(notes) or 'none', 'chatBackend': self.chat_backend,
                'elapsedMs': round((time.perf_counter()-started)*1000), 'quantization': self.chat_quantization}

    def formatted_reply(self, message, history):
        """Explicit layouts ("세 개만 번호 목록으로", "두 줄짜리 시", "한 문장으로"): the model fills a JSON schema with exactly
        the requested number of items and response_format.py lays them out. None falls back to the usual path."""
        request=format_spec(message)
        if not request or recommendation_request(message,history):return None
        if request['kind']=='word':
            return self.conversation_reply(request['word'])
        if not getattr(self,'chat_profile',None):return None
        messages=[{'role':'system','content':self.system+'\n'+format_instruction(request)}]
        messages+=[{'role':row['role'],'content':row['content']} for row in history[-4:]]
        messages.append({'role':'user','content':message.strip()})
        started=time.perf_counter()
        profile=getattr(self,'escalation',None)
        if escalation_every_chat(profile):
            # mode "all": the 4B fills the layout first; the 1.7B is the fallback.
            text=self.formatted_4b(profile,request,messages,message)
            if text:
                return self.formatted_4b_reply(profile,text,started)
        for seed in (42,43,44):
            body={'model':'gamgam-recommendation','messages':messages,'stream':False,'temperature':.7,'top_p':.8,'top_k':20,'min_p':0,'seed':seed,
                  'max_tokens':220,'lora':[chat_lora(self.chat_profile)],'chat_template_kwargs':{'enable_thinking':False},
                  'response_format':{'type':'json_schema','json_schema':{'name':'gamgam_format','strict':True,'schema':format_schema(request)}}}
            try:
                choice=post_backend(self.chat_profile['endpoint'],body)['choices'][0]
                text=format_render(request,parse_object(choice['message']['content']),message) if choice.get('finish_reason')=='stop' else None
            except (ValueError,KeyError,TypeError,IndexError,OSError):
                text=None
            if text:
                return {'reply':text,'modelVersion':self.chat_version,'personaVersion':self.persona_version,'generationMode':'MODEL',
                        'postprocessing':'format-structured','chatBackend':self.chat_backend,'elapsedMs':round((time.perf_counter()-started)*1000),
                        'quantization':self.chat_quantization}
        # The 1.7B could not fill the layout three times: the 4B fills the same schema once (escalation.py).
        if profile and not escalation_every_chat(profile):
            text=self.formatted_4b(profile,request,messages,message)
            if text:
                return self.formatted_4b_reply(profile,text,started)
        return None

    def formatted_4b(self, profile, request, messages, message):
        rows=[{'role':'system','content':ESCALATION_SYSTEM+'\n'+format_instruction(request)}]+messages[1:]
        body={'model':profile.get('alias','gamgam-escalation'),'messages':rows,'stream':False,'temperature':.7,'top_p':.8,'top_k':20,'min_p':0,'seed':42,
              'max_tokens':220,'chat_template_kwargs':{'enable_thinking':False},
              'response_format':{'type':'json_schema','json_schema':{'name':'gamgam_format','strict':True,'schema':format_schema(request)}}}
        try:
            choice=post_backend(profile['endpoint'],body,timeout=30)['choices'][0]
            text=format_render(request,parse_object(choice['message']['content']),message) if choice.get('finish_reason')=='stop' else None
        except (ValueError,KeyError,TypeError,IndexError,OSError):
            return None
        return text if text and not escalation_formal(text) else None

    def formatted_4b_reply(self, profile, text, started):
        return {'reply':text,'modelVersion':profile['modelVersion'],'personaVersion':self.persona_version,'generationMode':'MODEL',
                'postprocessing':'format-structured-4b','chatBackend':'llama.cpp','elapsedMs':round((time.perf_counter()-started)*1000),
                'quantization':'q4_k_m'}

    def site_answer(self, message, history, site, started):
        """A site question: the model reads it, picks the verified sentences that answer it (site_knowledge.py), and the
        reply is those sentences. The 4B picks when it runs, else the 1.7B. None when no sentence answers."""
        profile = getattr(self, 'escalation', None) or getattr(self, 'chat_profile', None)
        if not profile:
            return None
        facts = site_candidates(site)
        body = {'model': profile.get('alias', 'gamgam-escalation') if profile is getattr(self, 'escalation', None) else 'gamgam-recommendation',
                'messages': site_select_messages(message, history, facts), 'stream': False, 'temperature': 0, 'seed': 42, 'max_tokens': 90,
                'chat_template_kwargs': {'enable_thinking': False},
                'response_format': {'type': 'json_schema', 'json_schema': {'name': 'site_facts', 'strict': True, 'schema': site_select_schema(len(facts))}}}
        try:
            choice = post_backend(profile['endpoint'], body, timeout=30)['choices'][0]
            text = site_chosen_reply(parse_object(choice['message']['content']), facts) if choice.get('finish_reason') == 'stop' else None
        except (ValueError, KeyError, TypeError, IndexError, OSError):
            return None
        if not text:
            return None
        large = profile is getattr(self, 'escalation', None)
        return {'reply': text, 'modelVersion': profile['modelVersion'] if large else self.chat_version, 'personaVersion': self.persona_version,
                'generationMode': 'MODEL', 'postprocessing': 'site-facts', 'chatBackend': 'llama.cpp',
                'elapsedMs': round((time.perf_counter()-started)*1000), 'quantization': 'q4_k_m' if large else self.chat_quantization}

    def escalate(self, message, history, facts, started, state=None, site=None):
        """The 4B answer when it passes the same checks as the 1.7B (plus no evasive or formal reply), else None."""
        profile = getattr(self, 'escalation', None)
        if not profile:
            return None
        rows = escalation_messages(message, history, facts, state)
        if site:
            rows[0]['content'] += '\n확인된 사이트 정보:\n' + site_facts_text(site) + '\n' + SITE_RULE
        # With every chat on the 4B (mode "all") a third try is cheap on a GPU and saves a fall back to the 1.7B.
        for seed in ((42, 43, 44) if escalation_every_chat(profile) else (42, 43)):
            # A site answer restates facts, so it samples closer to them.
            body = {'model': profile.get('alias', 'gamgam-escalation'), 'messages': rows, 'stream': False, 'temperature': .4 if site else .7, 'top_p': .8,
                    'top_k': 20, 'min_p': 0, 'seed': seed, 'max_tokens': 160, 'chat_template_kwargs': {'enable_thinking': False}}
            try:
                text = clean_reply(first_sentences(post_backend(profile['endpoint'], body, timeout=30)['choices'][0]['message']['content']))
            except (ValueError, KeyError, IndexError, TypeError, OSError):
                return None  # not running or no usable text: the 1.7B path continues
            if reply_issue(text, message, history, ESCALATION_SYSTEM) or escalation_weak(text, message) or escalation_formal(text) or escalation_foreign(text, message) or escalation_travel_push(text, message) or escalation_advice_push(text, message) \
                    or (site and site_invented_label(text, site)):
                continue
            return {'reply': text, 'modelVersion': profile['modelVersion'], 'personaVersion': self.persona_version, 'generationMode': 'MODEL',
                    'postprocessing': 'escalated-4b', 'chatBackend': 'llama.cpp', 'elapsedMs': round((time.perf_counter()-started)*1000),
                    'quantization': 'q4_k_m'}
        return None

    def conversation_reply(self, text):
        return {'reply':text,'modelVersion':'none','generationMode':'RULES','fallbackReason':'CONVERSATION_GUIDANCE',
                'personaVersion':self.persona_version,'elapsedMs':0,'quantization':'none'}

    def generate_chat(self, messages, seed):
        return self.llama_chat(messages, seed) if getattr(self, 'chat_profile', None) else self.torch_chat(messages, seed)

    def llama_chat(self, messages, seed):
        while sum(len(row['content']) for row in messages) > CHAT_CONTEXT_CHARS and len(messages) > 2:
            del messages[1:min(3, len(messages)-1)]
        if sum(len(row['content']) for row in messages) > CHAT_CONTEXT_CHARS:
            raise ValueError('Context too long')
        # Same sampling as the transformers path; min_p is off there, so turn off llama.cpp's default too.
        body = {'model': 'gamgam-recommendation', 'messages': messages, 'stream': False, 'temperature': .7, 'top_p': .8, 'top_k': 20,
                'min_p': 0, 'seed': seed, 'max_tokens': 112, 'lora': [chat_lora(self.chat_profile)], 'chat_template_kwargs': {'enable_thinking': False}}
        result = post_backend(self.chat_profile['endpoint'], body)
        return clean_reply(first_sentences(result['choices'][0]['message']['content']))

    def chat_messages(self, payload, message):
        facts = {key: payload[key] for key in ['cards', 'places'] if payload.get(key)}
        guidance = self.system + '\n현재 화면: ' + str(payload.get('page', '홈'))
        if facts:
            guidance += '\n확인된 정보: ' + json.dumps(facts, ensure_ascii=False)
        messages = [{'role': 'system', 'content': guidance}]
        for question, answer in (few_shots(message) if self.inject_examples else []):
            messages += [{'role': 'user', 'content': question}, {'role': 'assistant', 'content': answer}]
        history = payload.get('history', [])
        if not isinstance(history, list) or len(history) > 6:
            raise ValueError('Invalid history')
        for row in history:
            if not isinstance(row, dict) or row.get('role') not in ['user', 'assistant'] or not isinstance(row.get('content'), str) or len(row['content']) > 361:
                raise ValueError('Invalid turn')
            messages.append({'role': row['role'], 'content': row['content']})
        messages.append({'role': 'user', 'content': message.strip()})
        messages[0]['content'] += '\n'+describe(message,history)
        if payload.get('conversationState'):messages[0]['content'] += '\n서버에 보존된 사용자 조건: '+json.dumps(payload['conversationState'],ensure_ascii=False)
        messages[0]['content'] += '\n실시간 검색, 위치 조회, 저장, 예약을 실행할 도구가 없어. 실행했다고 주장하지 마. 최신 사실은 모른다고 밝혀.'
        return messages

    def torch_chat(self, messages, seed):
        encoded = self.tokenizer.apply_chat_template(messages, tokenize=True, add_generation_prompt=True, enable_thinking=False, return_tensors='pt')
        while encoded.shape[1] > 1800 and len(messages) > 2:
            # Remove the oldest pair, retaining recent corrections and follow-up context.
            del messages[1:min(3, len(messages)-1)]
            encoded = self.tokenizer.apply_chat_template(messages, tokenize=True, add_generation_prompt=True, enable_thinking=False, return_tensors='pt')
        if encoded.shape[1] > 1800:
            raise ValueError('Context too long')
        tokenizer = self.tokenizer
        prefix_length = encoded.shape[1]
        class TwoSentences(StoppingCriteria):
            def __call__(self, input_ids, scores, **kwargs):
                text = tokenizer.decode(input_ids[0, prefix_length:], skip_special_tokens=True)
                return len(SENTENCE_END.findall(text)) >= 2
        with torch.inference_mode():
            torch.manual_seed(seed)
            output = self.model.generate(encoded, attention_mask=torch.ones_like(encoded), max_new_tokens=112,
                max_time=22, do_sample=True, temperature=.7, top_p=.8, top_k=20,
                stopping_criteria=StoppingCriteriaList([TwoSentences()]),
                pad_token_id=self.tokenizer.eos_token_id, eos_token_id=self.tokenizer.eos_token_id)
        return clean_reply(self.tokenizer.decode(output[0, encoded.shape[1]:], skip_special_tokens=True))

    def recommendation(self,payload):
        task=payload['task'];history=payload.get('history',[])
        if not isinstance(history,list) or len(history)>6 or any(not isinstance(row,dict) or row.get('role') not in ['user','assistant'] or not isinstance(row.get('content'),str) or len(row['content'])>361 for row in history):
            raise ValueError('Invalid history')
        context={'message':payload['message'],'history':history,'confirmedRequest':payload.get('confirmedRequest',False)}
        if task=='understand':
            context['page']=payload.get('page','홈')
        else:
            candidates=payload.get('candidates')
            if not isinstance(candidates,list) or not 1<=len(candidates)<=8 or any(not isinstance(row,dict) or type(row.get('id')) is not int for row in candidates):
                raise ValueError('Invalid database shortlist')
            context['conditions']=validate_plan(payload.get('conditions',{}))
            want=payload.get('want')
            if isinstance(want,str) and 1<=len(want)<=120:context['want']=want  # Java's summary of the verified conditions
            context['candidates']=candidates
        started=time.perf_counter()
        profile=local_profile()
        if profile:
            value,version=llama_complete(task,context,profile)
        else:
            value,version=self.torch_structured(task,context),self.model_version
        value=ground_plan(validate_plan(value),payload['message'],history,payload.get('conversationState')) if task=='understand' else validate_selection(value,context['candidates'])
        return {**value,'generationMode':'MODEL','modelVersion':version,'recommendationVersion':RECOMMENDATION_VERSION,
                'elapsedMs':round((time.perf_counter()-started)*1000)}

    def torch_structured(self,task,context):
        if self.model is None:
            raise ValueError('The recommendation GGUF profile was removed while chat runs on llama.cpp')
        if task=='understand':
            intent={'action':'RECOMMEND'} if context.get('confirmedRequest') else self.torch_structured('intent',context)
            if intent.get('action')=='CHAT':return {'action':'CHAT'}
            if intent.get('action')!='RECOMMEND':raise ValueError('Invalid model intent')
            system,content,limit=PLAN_SYSTEM,plan_input(context['message'],context['history']),190
        elif task=='intent':
            system,content,limit=INTENT_SYSTEM,intent_input(context['message'],context['history']),40
        else:
            system,limit=SELECT_SYSTEM,270;content=json.dumps(selection_context(context),ensure_ascii=False,separators=(',',':'))
        messages=[{'role':'system','content':system},{'role':'user','content':content}]
        encoded=self.tokenizer.apply_chat_template(messages,tokenize=True,add_generation_prompt=True,enable_thinking=False,return_tensors='pt')
        if encoded.shape[1]>2600:raise ValueError('Recommendation context too long')
        tokenizer=self.tokenizer;prefix=encoded.shape[1]
        class CompleteObject(StoppingCriteria):
            def __call__(self,input_ids,scores,**kwargs):
                try:
                    parse_object(tokenizer.decode(input_ids[0,prefix:],skip_special_tokens=True));return True
                except (ValueError,TypeError):return False
        with torch.inference_mode():
            output=self.model.generate(encoded,attention_mask=torch.ones_like(encoded),max_new_tokens=limit,max_time=24,
                do_sample=False,stopping_criteria=StoppingCriteriaList([CompleteObject()]),
                pad_token_id=self.tokenizer.eos_token_id,eos_token_id=self.tokenizer.eos_token_id)
        return parse_object(self.tokenizer.decode(output[0,prefix:],skip_special_tokens=True))


def run(engine, port):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass  # Do not retain user questions or model text.
        def send_json(self, status, body):
            encoded = json.dumps(body, ensure_ascii=False).encode('utf-8')
            self.send_response(status); self.send_header('Content-Type', 'application/json; charset=utf-8')
            self.send_header('Content-Length', str(len(encoded))); self.send_header('Cache-Control', 'no-store')
            self.end_headers(); self.wfile.write(encoded)
        def do_GET(self):
            if self.path == '/health':
                try:
                    profile=local_profile()
                except ValueError:
                    profile={'modelVersion':'invalid-profile'}
                recommendation_model=profile.get('modelVersion') if profile else engine.model_version
                escalation=getattr(engine,'escalation',None)
                self.send_json(200, {'ready': True, 'escalationModelVersion': escalation['modelVersion'] if escalation else None, 'modelVersion': engine.model_version, 'personaVersion': engine.persona_version, 'userContextVersion':CONTEXT_VERSION,'recommendationVersion':RECOMMENDATION_VERSION,'recommendationModelVersion':recommendation_model,
                                     'chatBackend': engine.chat_backend, 'chatModelVersion': engine.chat_version, 'device': 'cpu', 'quantization': engine.chat_quantization})
            else:
                self.send_json(404, {'message': 'Not found'})
        def do_POST(self):
            if self.path != '/v1/mascot/chat':
                self.send_json(404, {'message': 'Not found'});return
            # Behind a public tunnel (ai/colab), only callers with the shared key may use the model.
            expected = os.environ.get('GAMGAM_API_KEY', '')
            if expected and not hmac.compare_digest(self.headers.get('X-Gamgam-Key', ''), expected):
                self.send_json(401, {'message': 'Unauthorized'});return
            try:
                size = int(self.headers.get('Content-Length', '0'))
                if not 0 < size <= 16000 or not self.headers.get('Content-Type', '').startswith('application/json'):
                    self.send_json(400, {'message': 'Invalid request'});return
                payload = json.loads(self.rfile.read(size))
                if not isinstance(payload, dict):
                    raise ValueError()
            except (ValueError, json.JSONDecodeError):
                self.send_json(400, {'message': 'Invalid request'});return
            if not engine.gate.acquire(blocking=False):
                self.send_json(429, {'message': 'Model busy'});return
            try:
                self.send_json(200, engine.reply(payload))
            except ValueError:
                self.send_json(400, {'message': 'Invalid input or output'})
            except (BrokenPipeError, ConnectionResetError):
                pass
            except Exception:
                self.send_json(503, {'message': 'Generation unavailable'})
            finally:
                engine.gate.release()
    server = ThreadingHTTPServer(('127.0.0.1', port), Handler)
    server.daemon_threads = True
    print(json.dumps({'ready': True, 'port': port, 'modelVersion': engine.model_version, 'device': 'cpu'}, ensure_ascii=False), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--model', required=True)
    parser.add_argument('--adapter')
    parser.add_argument('--port', type=int, default=8083)
    parser.add_argument('--threads', type=int, default=6)
    parser.add_argument('--fp32', action='store_true')
    parser.add_argument('--int8', action='store_true', help='Experimental; compare quality before use')
    parser.add_argument('--chat-backend', choices=['auto', 'llama', 'torch'], default='auto',
                        help='auto: llama.cpp when its GGUF was converted from --adapter, otherwise transformers')
    args = parser.parse_args()
    run(Engine(args.model, args.adapter, args.threads, args.int8 and not args.fp32, args.chat_backend), args.port)
