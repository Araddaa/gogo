"""A small, original persona LoRA experiment. Does not approve the tarot corpus."""
import argparse
import hashlib
import json
import time
import sys
from pathlib import Path
import torch
from transformers import AutoTokenizer, AutoModelForCausalLM, Trainer, TrainingArguments
from peft import LoraConfig, PeftModel, get_peft_model
from persona import SYSTEM, VERSION, EXAMPLES
from model_profile import family, valid_version


def encode_record(tokenizer, system, record, max_length):
    # A record may carry its own runtime system prompt (curriculum_v6); otherwise the curriculum system is used.
    messages = [{'role': 'system', 'content': record.get('system', system)}] + record['messages']
    prefix = tokenizer.apply_chat_template(messages[:-1], tokenize=True, add_generation_prompt=False, enable_thinking=False)
    complete = tokenizer.apply_chat_template(messages, tokenize=True, enable_thinking=False)
    if complete[:len(prefix)] != prefix or len(complete) > max_length:
        raise ValueError('Persona example has invalid template or length')
    return {'input_ids': complete, 'labels': [-100] * len(prefix) + complete[len(prefix):], 'split': record['split'], 'group': record['group']}


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    parser = argparse.ArgumentParser()
    parser.add_argument('--model', required=True)
    parser.add_argument('--output')
    parser.add_argument('--steps', type=int, default=64)
    parser.add_argument('--threads', type=int, default=6)
    parser.add_argument('--adapter', help='Continue training an existing local LoRA adapter')
    parser.add_argument('--curriculum', action='store_true', help='Use grouped multi-turn v3 dialogue data')
    parser.add_argument('--curriculum-version',choices=['v3','v4','v5','v6'],default='v3')
    parser.add_argument('--learning-rate', type=float)
    parser.add_argument('--eval-every', type=int, default=32)
    parser.add_argument('--max-length', type=int, default=512)
    parser.add_argument('--resume-from-checkpoint')
    parser.add_argument('--model-version')
    parser.add_argument('--no-gradient-checkpointing', action='store_true', help='Faster steps on machines with enough memory')
    args = parser.parse_args()
    if args.curriculum:
        if args.curriculum_version=='v6':
            import curriculum_v6 as curriculum
        elif args.curriculum_version=='v5':
            import curriculum_v5 as curriculum
        elif args.curriculum_version=='v4':
            import curriculum_v4 as curriculum
        else:
            import curriculum
        version, system, records = curriculum.VERSION, curriculum.SYSTEM, curriculum.rows()
        source = Path(curriculum.__file__)
    else:
        version, system = VERSION, SYSTEM
        source = Path(__file__).with_name('persona.py')
        records = [{'group':str(i),'split':'train' if i%5 else 'validation','messages':[{'role':'user','content':q},{'role':'assistant','content':a}]} for i,(q,a) in enumerate(EXAMPLES)]
    output = Path(args.output or 'ai/models/mascot-'+version.rsplit('-',1)[-1])
    if (output/'adapter').exists():
        raise ValueError('Use a new output folder to preserve the previously trained adapter')
    torch.set_num_threads(args.threads)
    torch.manual_seed(20260930)
    tokenizer = AutoTokenizer.from_pretrained(args.model, local_files_only=True)
    tokenizer.pad_token = tokenizer.eos_token
    rows = []
    for record in records:
        rows.append(encode_record(tokenizer, system, record, args.max_length))
    train = [row for row in rows if row['split']=='train']
    valid = [row for row in rows if row['split']=='validation']
    if not train or not valid or {row['group'] for row in train} & {row['group'] for row in valid}:
        raise ValueError('Training and validation conversation groups must be disjoint')
    model = AutoModelForCausalLM.from_pretrained(args.model, local_files_only=True, torch_dtype=torch.float32)
    model.config.use_cache = False
    model_family = family(model.config)
    model_version = args.model_version or 'gamgam-'+model_family+'-lora-'+version.rsplit('-',1)[-1]
    if not valid_version(model_version,model_family):raise ValueError('Model version does not match the base model')
    targets = ['q_proj','k_proj','v_proj','o_proj'] if args.curriculum else ['q_proj','v_proj']
    model = PeftModel.from_pretrained(model, args.adapter, is_trainable=True, local_files_only=True) if args.adapter else get_peft_model(model, LoraConfig(r=8, lora_alpha=16, lora_dropout=.05, target_modules=targets, task_type='CAUSAL_LM'))
    model.enable_input_require_grads()
    def collate(batch):
        width = max(len(row['input_ids']) for row in batch)
        return {'input_ids': torch.tensor([row['input_ids'] + [tokenizer.pad_token_id] * (width-len(row['input_ids'])) for row in batch]),
                'labels': torch.tensor([row['labels'] + [-100] * (width-len(row['labels'])) for row in batch]),
                'attention_mask': torch.tensor([[1] * len(row['input_ids']) + [0] * (width-len(row['input_ids'])) for row in batch])}
    output.mkdir(parents=True, exist_ok=True)
    (output/'training-persona.py').write_bytes(source.read_bytes())
    data_file = getattr(curriculum, 'DATA', None) if args.curriculum else None
    if data_file:
        (output/data_file.name).write_bytes(data_file.read_bytes())
    dataset={'personaVersion':version,'system':system,'records':records}
    (output/'training-data.json').write_text(json.dumps(dataset,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    training = TrainingArguments(output_dir=str(output/'checkpoints'), use_cpu=True, report_to='none',
        per_device_train_batch_size=1, per_device_eval_batch_size=1, learning_rate=args.learning_rate or (3e-5 if args.curriculum else 1e-4 if args.adapter else 2e-4), max_steps=args.steps,
        save_strategy='steps', eval_strategy='steps', save_steps=args.eval_every, eval_steps=args.eval_every, save_total_limit=2,
        load_best_model_at_end=True, metric_for_best_model='eval_loss', greater_is_better=False,
        logging_steps=8, gradient_checkpointing=not args.no_gradient_checkpointing,
        dataloader_pin_memory=False, seed=20260930)
    trainer = Trainer(model=model, args=training, train_dataset=train, eval_dataset=valid, data_collator=collate)
    started = time.perf_counter()
    baseline = trainer.evaluate()
    (output/'baseline-validation.json').write_text(json.dumps(baseline,indent=2)+'\n',encoding='utf-8')
    result = trainer.train(resume_from_checkpoint=args.resume_from_checkpoint)
    validation = trainer.evaluate()
    model.save_pretrained(output/'adapter')
    tokenizer.save_pretrained(output/'adapter')
    report = {'personaVersion': version, 'modelVersion': model_version, 'baseModel': args.model, 'initialAdapter': args.adapter,
        'runtimeSystem':system,'injectPersonaExamples':not args.curriculum,'curriculum':args.curriculum,'targetModules':targets,
        'steps': trainer.state.global_step, 'threads':args.threads,'maxLength':args.max_length,'learningRate':training.learning_rate,
        'baselineValidation': baseline, 'bestCheckpoint': trainer.state.best_model_checkpoint,
        'elapsedSeconds': time.perf_counter()-started, 'training': result.metrics, 'validation': validation,
        'trainCases': len(train), 'validationCases': len(valid), 'syntheticTokens': False,
        'source': 'Original development examples based on docs/감감-캐릭터.md', 'humanReviewed': False,
        'productionQualityEstablished': False, 'personaSha256': hashlib.sha256((output/'training-persona.py').read_bytes()).hexdigest(),
        'datasetSha256':hashlib.sha256((output/'training-data.json').read_bytes()).hexdigest()}
    (output/'training-report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
