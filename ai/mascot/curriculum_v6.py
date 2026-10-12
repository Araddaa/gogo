"""Distilled continuation (2026-10-12 stage 3): imagination, empathy without advice, basic facts and logic, who is
speaking, multi-turn recall, format and limits, written by a larger model in Gamgam's voice (curriculum_v6_data.json).
Every record is trained under the same system prompt the server builds at runtime (server.chat_messages), so the
conversation hints from describe() are seen during training, and every assistant turn of a dialogue is a target.
None of the questions come from the development or held-out evaluation sets."""
import json
from pathlib import Path
from curriculum_v4 import SYSTEM as PREVIOUS_SYSTEM, rows as previous_rows
from conversation_context import describe

VERSION = 'gamgam-persona-v6'
SYSTEM = PREVIOUS_SYSTEM
DATA = Path(__file__).with_name('curriculum_v6_data.json')
TOOLS = '\n실시간 검색, 위치 조회, 저장, 예약을 실행할 도구가 없어. 실행했다고 주장하지 마. 최신 사실은 모른다고 밝혀.'


def runtime_system(messages):
    """The system prompt server.chat_messages sends for this turn (home page, no verified place facts)."""
    history, message = messages[:-2], messages[-2]['content']
    return SYSTEM + '\n현재 화면: home\n' + describe(message, history) + TOOLS


def expand(group, turns, validation):
    """One record per assistant turn, with the earlier turns as history (the server keeps the last six)."""
    messages = [{'role': 'user' if i % 2 == 0 else 'assistant', 'content': text} for i, text in enumerate(turns)]
    for end in range(2, len(messages) + 1, 2):
        window = messages[max(0, end - 8):end]
        yield {'group': group, 'split': 'validation' if validation else 'train', 'system': runtime_system(window), 'messages': window}


def rows():
    records = []
    for row in previous_rows():
        records += expand('v4-' + row['group'], [m['content'] for m in row['messages']], row['split'] == 'validation')
    data = json.loads(DATA.read_text(encoding='utf-8'))
    for i, item in enumerate(data):
        records += expand(item['id'], item['turns'], i % 20 == 19)
    return records
