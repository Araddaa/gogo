"""Controlled baseline dialogue comparison; no UI guidance or FAQ substitution."""
import argparse
import json
import sys
import time
import re
from pathlib import Path
import torch
from transformers import AutoTokenizer, AutoModelForCausalLM, StoppingCriteria, StoppingCriteriaList
from peft import PeftModel
from quality_cases import CASES, check
from conversation_context import describe

SYSTEM = '너는 여행 친구 감감이야. 이름은 감감, 하얀 구름 몸, 새싹 머리, 민트색 가방, 노란 별 친구가 있어. 한국어로 질문에 맞게 자연스럽고 짧게 대답해. 사용자가 말한 조건을 기억하고, 바꾸면 새 조건을 따라. 모르는 사실은 만들어내지 마. 여행과 관련 없는 질문에도 그 질문에 답해.'


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    parser=argparse.ArgumentParser()
    parser.add_argument('--model',required=True)
    parser.add_argument('--adapter')
    parser.add_argument('--label',required=True)
    parser.add_argument('--output',required=True)
    parser.add_argument('--limit',type=int,default=8)
    parser.add_argument('--start',type=int,default=0)
    parser.add_argument('--curriculum',action='store_true')
    parser.add_argument('--curriculum-version',choices=['v3','v4'],default='v3')
    parser.add_argument('--user-context',action='store_true')
    args=parser.parse_args()
    system=SYSTEM
    if args.curriculum:
        if args.curriculum_version=='v4':
            from curriculum_v4 import SYSTEM as system
        else:
            from curriculum import SYSTEM as system
    torch.set_num_threads(8)
    tok=AutoTokenizer.from_pretrained(args.model,local_files_only=True)
    model=AutoModelForCausalLM.from_pretrained(args.model,local_files_only=True,dtype=torch.float32).eval()
    if args.adapter:
        model=PeftModel.from_pretrained(model,args.adapter,local_files_only=True).merge_and_unload().eval()
    rows=[]
    for case in CASES[args.start:args.start+args.limit]:
        context=system+('\n'+describe(case['message'],case['history']) if args.user_context else '')
        messages=[{'role':'system','content':context}]+case['history']+[{'role':'user','content':case['message']}]
        encoded=tok.apply_chat_template(messages,tokenize=True,add_generation_prompt=True,enable_thinking=False,return_tensors='pt')
        torch.manual_seed(42)
        started=time.perf_counter()
        class TwoSentences(StoppingCriteria):
            def __call__(self,input_ids,scores,**kwargs):
                return len(re.findall(r'[.!?。]+',tok.decode(input_ids[0,encoded.shape[1]:],skip_special_tokens=True)))>=2
        with torch.inference_mode():
            out=model.generate(encoded,attention_mask=torch.ones_like(encoded),max_new_tokens=112,max_time=22,
                do_sample=True,temperature=.7,top_p=.8,top_k=20,stopping_criteria=StoppingCriteriaList([TwoSentences()]),pad_token_id=tok.eos_token_id)
        answer=tok.decode(out[0,encoded.shape[1]:],skip_special_tokens=True).strip()
        row={'case':case['id'],'message':case['message'],'history':case['history'],'reply':answer,
             'elapsedMs':round((time.perf_counter()-started)*1000),'checks':check(case,answer)}
        rows.append(row);print(json.dumps(row,ensure_ascii=False),flush=True)
    report={'label':args.label,'baseModel':args.model,'adapter':args.adapter,'system':system,'sampling':{'seed':42,'temperature':.7,'top_p':.8,'top_k':20,'maxNewTokens':112,'maxTimeSeconds':22,'stopAfterSentences':2},
            'guidanceApplied':False,'userContextApplied':args.user_context,'humanReviewed':False,'cases':rows}
    Path(args.output).write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')


if __name__=='__main__':main()
