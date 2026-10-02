"""CPU-only scratch experiment, 100-step benchmark, reviewed LoRA training, and adapter merge."""
import argparse
import json
import os
import platform
import time
from pathlib import Path
from prepare import digest, read_rows, reviewed_rows, write_json


def hardware():
    memory = None
    if os.name == "nt":
        import ctypes
        class Status(ctypes.Structure):
            _fields_ = [("length", ctypes.c_ulong), ("load", ctypes.c_ulong)] + [(name, ctypes.c_ulonglong) for name in
                       ("total", "available", "page_total", "page_available", "virtual_total", "virtual_available", "extended")]
        status = Status()
        status.length = ctypes.sizeof(status)
        if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(status)):
            memory = status.total
    return {"processor": platform.processor(), "logicalCpus": os.cpu_count(), "ramBytes": memory, "python": platform.python_version()}


def dependencies():
    try:
        import torch
        import transformers
        import peft
        return torch, transformers, peft
    except ImportError as error:
        raise SystemExit("Missing CPU training dependencies. Install ai/requirements.txt in a workspace venv. " + str(error))


def memory_usage():
    import psutil
    info = psutil.Process().memory_info()
    return {"rssBytes": info.rss, "peakWorkingSetBytes": getattr(info, "peak_wset", None)}


def encoded_examples(rows, tokenizer, max_length):
    encoded, too_long = [], []
    for row in rows:
        chat = row["messages"]
        # Mask completed user/system messages. Include the assistant role markers in the target;
        # some non-thinking templates insert generation-only markers absent from completed chats.
        prefix = tokenizer.apply_chat_template(chat[:-1], tokenize=True, add_generation_prompt=False, enable_thinking=False)
        complete = tokenizer.apply_chat_template(chat, tokenize=True, add_generation_prompt=False, enable_thinking=False)
        if complete[:len(prefix)] != prefix:
            raise ValueError("Chat template prefix mismatch: cannot safely mask assistant labels")
        if len(complete) > max_length:
            too_long.append((row["caseId"], len(complete)))
            continue
        if len(complete) <= len(prefix):
            raise ValueError("Missing assistant target")
        encoded.append({"input_ids": complete, "labels": [-100] * len(prefix) + complete[len(prefix):]})
    if too_long:
        raise ValueError(f"{len(too_long)} examples exceed --max-length={max_length}; do not silently truncate labels. First: {too_long[0]}")
    return encoded


def train(args):
    # Review gate precedes dependency installation/model download.
    train_rows = read_rows(Path(args.data) / "train.jsonl") if args.benchmark else reviewed_rows(args.data, "train")
    valid_rows = read_rows(Path(args.data) / "validation.jsonl") if args.benchmark else reviewed_rows(args.data, "validation")
    if not train_rows or not valid_rows:
        raise ValueError("Train and validation examples are required")
    torch, transformers, peft = dependencies()
    torch.set_num_threads(args.threads)
    torch.manual_seed(20260930)
    cache = str(Path(args.output) / "cache")
    tokenizer = transformers.AutoTokenizer.from_pretrained(args.model, cache_dir=cache)
    # Benchmarks sample first: they estimate speed, never publish a trained artifact.
    train_rows = train_rows[:100] if args.benchmark else train_rows
    valid_rows = valid_rows[:10] if args.benchmark else valid_rows
    if args.benchmark:
        # Fixed-length synthetic speed measurement; no unreviewed target text is learned.
        generator = torch.Generator().manual_seed(20260930)
        def synthetic(count):
            rows = []
            for _ in range(count):
                tokens = torch.randint(0, len(tokenizer), (args.max_length,), generator=generator).tolist()
                rows.append({"input_ids": tokens, "labels": [-100] * (args.max_length // 2) + tokens[args.max_length // 2:]})
            return rows
        encoded_train, encoded_valid = synthetic(100), synthetic(10)
    else:
        encoded_train = encoded_examples(train_rows, tokenizer, args.max_length)
        encoded_valid = encoded_examples(valid_rows, tokenizer, args.max_length)
    model = transformers.AutoModelForCausalLM.from_pretrained(args.model, cache_dir=cache, torch_dtype=torch.float32)
    base_revision = getattr(model.config, "_commit_hash", None)
    model.config.use_cache = False
    config = peft.LoraConfig(r=8, lora_alpha=16, lora_dropout=0.05, target_modules=["q_proj", "v_proj"], task_type="CAUSAL_LM")
    model = peft.get_peft_model(model, config)
    model.gradient_checkpointing_enable()
    model.enable_input_require_grads()
    def collate(rows):
        width = max(len(row["input_ids"]) for row in rows)
        return {"input_ids": torch.tensor([r["input_ids"] + [tokenizer.pad_token_id] * (width - len(r["input_ids"])) for r in rows]),
                "labels": torch.tensor([r["labels"] + [-100] * (width - len(r["labels"])) for r in rows]),
                "attention_mask": torch.tensor([[1] * len(r["input_ids"]) + [0] * (width - len(r["input_ids"])) for r in rows])}
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=True)
    training = transformers.TrainingArguments(output_dir=str(output / "checkpoints"), use_cpu=True, report_to="none",
        per_device_train_batch_size=1, per_device_eval_batch_size=1, gradient_accumulation_steps=1,
        learning_rate=1e-4, num_train_epochs=3, max_steps=100 if args.benchmark else -1,
        eval_strategy="no" if args.benchmark else "epoch", save_strategy="no" if args.benchmark else "epoch",
        load_best_model_at_end=not args.benchmark, metric_for_best_model="eval_loss", greater_is_better=False,
        save_total_limit=2, logging_steps=10, seed=20260930, dataloader_pin_memory=False,
        gradient_checkpointing=True, fp16=False, bf16=False)
    trainer = transformers.Trainer(model=model, args=training, train_dataset=encoded_train,
        eval_dataset=encoded_valid, data_collator=collate,
        callbacks=[] if args.benchmark else [transformers.EarlyStoppingCallback(early_stopping_patience=1)])
    started = time.perf_counter()
    result = trainer.train()
    elapsed = time.perf_counter() - started
    report = {"hardware": hardware(), "memory": memory_usage(), "baseModel": args.model, "baseRevision": base_revision, "benchmark": args.benchmark,
              "libraryVersions": {"torch": torch.__version__, "transformers": transformers.__version__, "peft": peft.__version__},
              "maxLength": args.max_length, "elapsedSeconds": elapsed, "steps": trainer.state.global_step,
              "secondsPerStep": elapsed / max(1, trainer.state.global_step), "metrics": result.metrics,
              "estimatedThreeEpochHours": elapsed / max(1, trainer.state.global_step) * 3 * len(read_rows(Path(args.data) / "train.jsonl")) / 3600,
              "syntheticTokens": args.benchmark, "releaseEligible": False}
    if not args.benchmark:
        model.save_pretrained(output / "adapter")
        tokenizer.save_pretrained(output / "adapter")
        report["validation"] = trainer.evaluate()
        report["datasetManifestSha256"] = digest(Path(args.data) / "manifest.json")
        report["reviewSha256"] = digest(Path(args.data) / "review.json")
    write_json(output / "training-report.json", report)
    print(json.dumps(report, ensure_ascii=False, indent=2))


def scratch(args):
    license_review = json.loads(Path(args.corpus_review).read_text(encoding="utf-8"))
    if license_review.get("rightsApproved") is not True or not license_review.get("reviewer") or not license_review.get("sourceTerms") or license_review.get("sha256") != digest(args.corpus):
        raise ValueError("Scratch corpus needs rights review and a matching SHA256")
    torch, transformers, _ = dependencies()
    from tokenizers import Tokenizer, models, pre_tokenizers, trainers, decoders
    torch.set_num_threads(args.threads)
    torch.manual_seed(20260930)
    tokenizer = Tokenizer(models.BPE(unk_token="<unk>"))
    tokenizer.pre_tokenizer = pre_tokenizers.ByteLevel(add_prefix_space=False)
    tokenizer.decoder = decoders.ByteLevel()
    tokenizer.train([args.corpus], trainers.BpeTrainer(vocab_size=8192, special_tokens=["<unk>", "<s>", "</s>", "<pad>"],
                    initial_alphabet=pre_tokenizers.ByteLevel.alphabet()))
    fast = transformers.PreTrainedTokenizerFast(tokenizer_object=tokenizer, unk_token="<unk>", bos_token="<s>", eos_token="</s>", pad_token="<pad>")
    model = transformers.LlamaForCausalLM(transformers.LlamaConfig(vocab_size=len(fast), hidden_size=512, intermediate_size=1536,
        num_hidden_layers=8, num_attention_heads=8, num_key_value_heads=4, max_position_embeddings=256, tie_word_embeddings=True,
        bos_token_id=fast.bos_token_id, eos_token_id=fast.eos_token_id, pad_token_id=fast.pad_token_id))
    # Stream corpus in bounded lines and retain at most one million tokens for this experiment.
    ids = []
    with Path(args.corpus).open(encoding="utf-8") as corpus:
        for line in corpus:
            ids.extend(fast.encode(line) + [fast.eos_token_id])
            if len(ids) >= 1_000_000:
                ids = ids[:1_000_000]
                break
    blocks = [ids[i:i+256] for i in range(0, len(ids)-255, 256)]
    if len(blocks) < 10:
        raise ValueError("At least 2560 corpus tokens needed")
    model.train()
    optimizer = torch.optim.AdamW(model.parameters(), lr=3e-4)
    started = time.perf_counter()
    wall_limit = min(args.hours, 24) * 3600
    steps, losses = 0, []
    while steps < args.steps and time.perf_counter() - started < wall_limit:
        batch = torch.tensor([blocks[steps % (len(blocks)-1)]])
        optimizer.zero_grad(set_to_none=True)
        loss = model(input_ids=batch, labels=batch).loss
        loss.backward()
        torch.nn.utils.clip_grad_norm_(model.parameters(), 1)
        optimizer.step()
        losses.append(float(loss.detach()))
        steps += 1
    model.eval()
    with torch.no_grad():
        validation_loss = float(model(input_ids=torch.tensor([blocks[-1]]), labels=torch.tensor([blocks[-1]])).loss)
        prompt = torch.tensor([fast.encode("이번 여행은 ")])
        sample = fast.decode(model.generate(prompt, max_new_tokens=64, pad_token_id=fast.pad_token_id)[0])
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=True)
    model.save_pretrained(output / "scratch-model")
    fast.save_pretrained(output / "scratch-model")
    write_json(output / "scratch-report.json", {"hardware": hardware(), "parameters": sum(p.numel() for p in model.parameters()),
        "memory": memory_usage(), "corpusSha256": digest(args.corpus), "steps": steps, "elapsedSeconds": time.perf_counter()-started,
        "validationLoss": validation_loss, "sample": sample, "trainingLosses": losses, "releaseEligible": False,
        "nextStep": "Compare reviewed task evaluation; a short scratch run does not establish production quality."})


def merge(args):
    torch, transformers, peft = dependencies()
    model = transformers.AutoModelForCausalLM.from_pretrained(args.model, cache_dir=str(Path(args.output) / "cache"), torch_dtype=torch.float32)
    adapted = peft.PeftModel.from_pretrained(model, args.adapter)
    adapted.merge_and_unload().save_pretrained(args.output)
    transformers.AutoTokenizer.from_pretrained(args.adapter).save_pretrained(args.output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("hardware")
    for command in ("lora", "scratch", "merge"):
        sub = commands.add_parser(command)
        sub.add_argument("--output", required=True)
        sub.add_argument("--threads", type=int, default=max(1, min(8, os.cpu_count() or 1)))
        if command == "scratch":
            sub.add_argument("--corpus", required=True)
            sub.add_argument("--corpus-review", required=True)
            sub.add_argument("--steps", type=int, default=100)
            sub.add_argument("--hours", type=float, default=1)
        else:
            sub.add_argument("--model", default="Qwen/Qwen3-0.6B")
            if command == "lora":
                sub.add_argument("--data", required=True)
                sub.add_argument("--max-length", type=int, default=2048)
                sub.add_argument("--benchmark", action="store_true")
            else:
                sub.add_argument("--adapter", required=True)
    args = parser.parse_args()
    if args.command == "hardware":
        print(json.dumps(hardware(), ensure_ascii=False, indent=2))
    elif args.command == "lora":
        train(args)
    elif args.command == "scratch":
        scratch(args)
    else:
        merge(args)
