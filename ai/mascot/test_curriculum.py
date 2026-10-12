import json
import unittest
from curriculum import rows
from quality_cases import CASES, check
from pathlib import Path
import curriculum_v4
from compare import compare


class CurriculumTest(unittest.TestCase):
    def test_conversation_families_do_not_cross_splits(self):
        data=rows()
        train={row['group'] for row in data if row['split']=='train'}
        valid={row['group'] for row in data if row['split']=='validation'}
        self.assertTrue(train and valid)
        self.assertFalse(train & valid)
        normalized={split:{json.dumps(row['messages'],ensure_ascii=False) for row in data if row['split']==split} for split in ['train','validation']}
        self.assertFalse(normalized['train'] & normalized['validation'])
        self.assertGreater(sum(len(row['messages'])>2 for row in data),60)

    def test_dialogues_alternate_and_only_end_in_assistant(self):
        for row in rows():
            self.assertEqual(len(row['messages'])%2,0)
            for i,message in enumerate(row['messages']):
                self.assertEqual(message['role'],'assistant' if i%2 else 'user')
                self.assertTrue(message['content'].strip())

    def test_fixed_probe_conversations_are_not_training_conversations(self):
        training=[row['messages'][:-1] for row in rows()]
        for case in CASES:
            self.assertNotIn(case['history']+[{'role':'user','content':case['message']}],training)

    def test_balanced_continuation_keeps_groups_separate_and_probes_unseen(self):
        data=curriculum_v4.rows()
        train={row['group'] for row in data if row['split']=='train'}
        valid={row['group'] for row in data if row['split']=='validation'}
        self.assertFalse(train & valid)
        for case in CASES:
            self.assertNotIn(case['history']+[{'role':'user','content':case['message']}],[row['messages'][:-1] for row in data])
        self.assertIn('손가락',curriculum_v4.SYSTEM)
        self.assertIn('로그인',curriculum_v4.SYSTEM)

    def test_comparison_rejects_changed_prompts_or_rule_substitution(self):
        probe={'case':'identity','message':CASES[0]['message'],'history':[],'reply':'내 이름은 감감이야.'}
        control={'system':'same','sampling':{'seed':42},'guidanceApplied':False,'cases':[probe]}
        for changed in [dict(control,system='different'),dict(control,guidanceApplied=True),dict(control,sampling={'seed':43})]:
            with self.assertRaises(ValueError):compare(control,changed)
        report=compare(control,control)
        self.assertEqual(report['pairedCases'],1)
        self.assertFalse(report['humanReviewed'])
        self.assertFalse(report['productionQualityEstablished'])

    def test_memory_check_accepts_both_sea_word_forms(self):
        case=next(row for row in CASES if row['id']=='remember')
        self.assertTrue(check(case,'전주에 가고 싶고 바닷가는 싫다고 했어.')['passed'])
        self.assertFalse(check(case,'제주에서 바다를 보고 싶다고 했어.')['passed'])

    def test_incorrect_past_answer_is_masked_during_training(self):
        snapshots=Path('ai/runs/benchmark/cache/models--Qwen--Qwen3-0.6B/snapshots')
        caches=list(snapshots.glob('*/tokenizer_config.json'))
        if not caches:self.skipTest('Local tokenizer is not prepared')
        from transformers import AutoTokenizer
        from train_persona import encode_record
        from curriculum import SYSTEM
        tokenizer=AutoTokenizer.from_pretrained(caches[0].parent,local_files_only=True)
        record=next(row for row in rows() if row['group']=='correct-부산')
        encoded=encode_record(tokenizer,SYSTEM,record,512)
        target=tokenizer.decode([token for token in encoded['labels'] if token!=-100])
        self.assertIn('내가 잘못 이해했어',target)
        self.assertNotIn('바닷가 여행을 원한다는 뜻',target)
        self.assertNotIn(SYSTEM,target)


if __name__=='__main__':unittest.main()
