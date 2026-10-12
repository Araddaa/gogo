"""Synthetic-only task diagnostic. Does not read or store real user conversations."""
import argparse
import json
import recommendation
from server import Engine

parser=argparse.ArgumentParser()
parser.add_argument('--model',required=True)
parser.add_argument('--adapter')
parser.add_argument('--task',default='understand')
args=parser.parse_args()
engine=Engine(args.model,args.adapter,threads=8)
last=[''];original=recommendation.parse_object
def capture(text):
    last[0]=text
    return original(text)
# The server imports this function separately; both references are diagnostic-local.
import server
server.parse_object=capture
payload={'task':'understand','message':'부산 음식점 추천해줘','history':[]}
try:
    print(json.dumps(engine.reply(payload),ensure_ascii=False),flush=True)
except Exception as error:
    print(json.dumps({'error':str(error),'syntheticRaw':last[0]},ensure_ascii=False),flush=True)
