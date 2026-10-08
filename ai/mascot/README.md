# 감감 캐릭터 SLM

현재 장소 추천은 SLM 기반입니다. 기존 키워드 분기와 고정 추천 문장은 교체했습니다. `recommendation.py`에서 모델이 먼저 추천 요청 여부를 판별하고, 추천이면 지역·테마·장소 유형·검색어·제외 조건을 추출합니다. Java가 조건에 맞는 실제 DB 후보 최대 8곳을 전달하면 마지막 모델 호출이 3곳(후보가 그보다 적으면 전부)의 ID·순서·추천 이유를 생성합니다. Java는 후보 ID·중복·모델 버전을 검증하고, 이유마다 미확인 주장·화자·다른 장소 언급을 검사합니다. 화면에는 검증된 DB 이름/지역과 모델이 작성한 이유를 표시하며, 검사에 걸린 이유만 DB 사실로 다시 쓴 문장(`reasonSource=CHECKED`)으로 바꿉니다. 짧은 소개 문장은 검증된 조건으로 서버가 씁니다. DB 검색과 검증은 규칙이고, 요청 판별·조건 해석·최종 선택·이유는 실제 모델 추론입니다. 아래의 '실제 장소 추천 보강'은 이전 규칙 기반 경로의 기록입니다.

후보는 사용자 조건 안에서 시·도별로 순번을 나눠 최대 8곳을 가져옵니다. 지역을 지정하지 않았을 때 DB ID 순서 때문에 처음 한 지역의 장소만 모델에 전달되는 편향을 줄입니다. 특정 지역을 요청했거나 세션에 지역이 선택돼 있으면 그 범위를 유지합니다. 모델은 전달된 후보를 비교하므로 전국 모든 장소를 동시에 평가한 결과는 아닙니다.

이번 연결 검증은 관련 Java 17개, Python 24개, 대화 화면 14개가 통과했습니다. 화면 검사는 실제 SLM·DB·Java를 거쳐 모호한 추천 질문, 부산 음식점과 후속 지역 유지, 전주·바다 제외·숲 조건 변경, 후보 0건, 일반 캐릭터 소개·대화 기억·모바일 사용법 후속 질문을 포함합니다. 후보를 지역별로 분산한 마지막 수정 뒤 모호한 질문과 모든 지역 제외 화면 2개를 다시 확인했습니다. 해당 두 추천 질문의 화면 시험 총 시간은 약 56초이며 요청별 P95나 전체 한국어 품질 인증은 아닙니다. 화면 캡처는 `output/gamgam-chat-places.png`와 `output/gamgam-chat-restaurants.png`에 있습니다.

현재 추천과 일반 대화 모두 같은 Qwen3-1.7B 기반과 v4 LoRA를 GGUF로 변환한 `gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1` CPU Q8_0입니다. 일반 대화는 이 GGUF가 현재 대화 어댑터(`mascot-active.json`)에서 변환된 경우에만 llama.cpp로 보내며(`server.py --chat-backend auto`, 기본값), 그렇지 않거나 `--chat-backend torch`이면 기존 `gamgam-qwen3-1.7b-lora-v4` CPU FP32 경로를 씁니다. 추가 학습 없이 추론/연동을 변경했습니다. `ai/models/mascot-recommendation-active.json`에서 GGUF와 어댑터를 선택하고 `ai/start-recommendation.ps1`이 localhost:8084에서 llama.cpp를 창 없이 실행합니다. Python:8083에서 추천 작업을 이 서버로 연결합니다. `start-mascot.ps1`은 두 프로세스를 준비합니다. 일반 질문은 추천 모델이 CHAT로 분류한 뒤 기존 감감 대화 모델이 답합니다.

## 2026-10-01 정비: 화자·추천 이유·대기열·속도

같은 PC(CPU, Ryzen 7 4800H)에서 실제 모델로 측정했습니다. 문장 수가 적은 개발 점검이며 품질 인증이나 응답 P95가 아닙니다.

- **화자 확인**: 일반 대화 답이 사용자 발언(이전 사용자 발언 포함)을 그대로 반복하거나, `감감아`·`안녕하세요, 감감!`처럼 감감을 부르거나, JSON 형태이면 한 번 다시 생성합니다(`postprocessing=speaker-retry|format-retry`). 다시 걸리면 모델 답으로 보이지 않고 기본 안내(`MODEL_REPLY_REJECTED`)로 바뀝니다. Java도 같은 검사를 한 번 더 합니다.
- **의도·조건 프롬프트**: 기존 문장은 대화 기록이 하나라도 있으면 인사를 추천으로 분류하고, 예시의 `제주`와 `SEA` 제외를 실제 조건에 복사했습니다. 바꾼 뒤 의도 분류는 고정 16개·처음 보는 18개·긴 대화 2개 모두 맞았고(기존: 처음 보는 18개 중 13개), 조건 추출은 고정 11개 중 10개·처음 보는 8개 모두 맞았습니다(기존 8개 중 4개). 조건 추출에는 사용자 발언만 넣고, 사용자가 말하지 않은 지역과 거절 표현 없는 제외 테마는 지웁니다. 지우기만 하고 키워드로 조건을 새로 만들지는 않습니다.
- **추천 이유**: 후보를 한 줄(`ID: 이름 (시·군·구) 테마 장소/식당`)로 줄이고 이유 형식을 정했습니다. Java는 미확인 주장(유명·대표·맛집·가격 등), 사용자 말투(`…추천해줘`), 다른 후보 이름, 다른 시·군·구, 제외한 테마, 길이 제한에 잘린 문장을 찾으면 그 이유만 DB 사실 문장으로 바꾸고(`checked-reasons`) 화면에 그 사실을 표시합니다. 예전에는 미확인 주장이 한 곳에만 있어도 추천 전체가 기본 안내로 바뀌었습니다. 저장한 실제 요청 6개(18개 이유)에서 15개가 그대로 통과했고 3개(`맛집`)가 교체됐습니다.
- **대기열**: 위 실행 항목 참고. 세 방문자가 동시에 물었을 때 모두 차례대로 답을 받았습니다(1.2초·약 17초·15초).
- **속도**: 일반 대화 21개 문장 중앙값 14.3초 → 2.8초, 장소 추천 13~19초(기존 20~22초, 대화가 길어지면 30초 이상). 추천 시간의 대부분은 마지막 선택 단계의 생성(약 8~11초)입니다. 의도·선택 단계에는 대화 전문 대신 최근 발언 첫 줄과 조건 요약만 보냅니다.
- **대화 품질 비교**(`quality_cases.py` 12개 + `probe.py` 5개 + 화자 질문 4개): FP32 17/21·화자 오류 2건 → llama.cpp Q8_0 19/21·화자 오류 0건. 남은 실패는 이전 사용자 문장을 반복한 1건(기본 안내로 전환)과 응원 요청 1건(FP32도 실패)입니다.
- **남은 한계**: 요약 요청에 사용자 말투(`~보고 싶어`)로 답하는 경우가 있습니다. 이유 문장은 짧고 서로 비슷합니다. GGUF가 없을 때의 transformers 경로는 의도 분류 없이 조건 프롬프트만 써서 일반 질문도 추천으로 처리될 수 있습니다(이전부터 같은 동작).

추천 모델의 공식 변환 도구와 CPU 런타임은 [llama.cpp b11146](https://github.com/ggml-org/llama.cpp/tree/b11146)이며, 이미 받은 [Qwen3-1.7B](https://huggingface.co/Qwen/Qwen3-1.7B/tree/70d244cc86ccca08cf5af4e1e306ecf908b1ad5e) 가중치와 v4 어댑터를 로컬에서 변환했습니다. 새 GGUF 모델의 대용량 다운로드가 지연돼 직접 변환을 선택했으며 기존 모델과 실험 기록은 유지합니다. 변환에는 프로젝트 가상환경의 sentencepiece 0.2.2와 해당 태그의 `conversion`·`gguf-py` 모듈을 사용했습니다. 기본 GGUF는 Q8_0, LoRA GGUF는 F16이며 학습 가중치를 새로 만든 것은 아닙니다.

모델·런타임·로컬 선택 파일은 `.gitignore`의 `ai/models/`·`ai/runs/` 아래에 있습니다. 다른 컴퓨터에서는 이 자료를 따로 준비해야 합니다. 추천 선택 파일의 필수 구성은 다음과 같으며 경로는 `ai/` 기준입니다. 현재 기본 GGUF는 약 2.16GB, 어댑터 GGUF는 약 6.42MB입니다.

```json
{
  "modelVersion": "gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1",
  "endpoint": "http://127.0.0.1:8084/v1/chat/completions",
  "runtime": "runs/llama-b11146/bin/llama-server.exe",
  "model": "models/mascot-recommendation/Qwen3-1.7B-Q8_0.gguf",
  "adapter": "models/mascot-recommendation/gamgam-v4-lora.gguf"
}
```

변환을 다시 할 때는 b11146의 `convert_hf_to_gguf.py --outtype q8_0`와 `convert_lora_to_gguf.py --outtype f16 --base <로컬 기본 모델 폴더>`를 사용하고, 기존 파일을 덮어쓰지 않는 새 `--outfile`을 지정합니다. `gguf-py`를 Python 경로에 포함합니다. 어댑터를 새로 학습했다면 GGUF 어댑터도 다시 변환하고 선택 파일의 경로·버전을 바꾼 뒤 해당 로컬 모델 프로세스를 재시작합니다.

요청 판별·조건 추출·선택과 DB 조회를 합친 서버 제한은 `GOGO_MASCOT_RECOMMEND_TIMEOUT_MS` 기본 60초(최대 60초), 브라우저는 62초입니다. 처리 중 추가 요청·모델 중단·잘린 JSON·없는/중복 ID·DB 후보 0건은 MODEL 성공으로 표시하지 않습니다. 이번 경로의 초기 음식점 요청은 약 41초였고, P95 30초 목표를 확인한 것은 아닙니다. 추천 결과는 대화창에 표시하며 기존 게임 추천/보관/루트/계정 상태는 변경하지 않습니다.

화면을 산책하는 감감의 구름 몸·새싹 머리·민트 가방·노란 별 친구를 유지하며 공개 Qwen3 모델에 자체 작성한 한국어 대화를 LoRA로 추가 학습합니다. v1·v2는 Qwen3-0.6B, v3·v4 실험은 Qwen3-1.7B를 사용합니다. 기존 타로 학습 자료의 검수 상태는 변경하지 않습니다.

`persona.py`는 기존 캐릭터 설정과 예제, `curriculum.py`·`curriculum_v4.py`는 대화 자료, `train_persona.py`는 CPU 학습, `server.py`는 로컬 CPU 추론입니다. 어댑터와 학습 보고서는 `ai/models/mascot-v1/`~`mascot-v4/`, 실제 응답 확인 기록은 `ai/runs/mascot/`에 있습니다. 짧은 학습과 기능 검증이 장기적인 응답 품질을 보장하지는 않으며, 사람 평가를 완료했다고 기록하지 않습니다.

v3는 원본 개발 대화 165개(학습 145·검증 20)를 사용합니다. 69개는 여러 번 이어지는 대화이며 지역·취향 기억, 조건 변경, 잘못 이해한 말 정정, 요약, 사용법 후속 질문, 일상 대화와 간단한 계산을 포함합니다. 같은 지역·의도의 문장 변형은 같은 분할에 넣습니다. 정정 사례에서 이전의 잘못된 답변은 학습 라벨에서 제외하고 마지막 올바른 답변만 학습합니다. 실제 사용자 대화를 수집한 자료가 아니며 `humanReviewed=false`입니다.

v3의 32스텝 학습은 손실이 줄었지만 자기소개 화자 혼동, 휴대폰 사용법 환각, 조건 생략이 남아 활성화하지 않았습니다. `ai/runs/mascot/v3-review.md`에 검토 근거를 남겼습니다. `curriculum_v4.py`는 반복적인 여행 권유를 줄인 138개 대화(학습 120·검증 18, 다중 발언 69개)로 별도 추가 학습하며, 실제 옮기기·보관 방법을 시스템 문장에도 명시합니다. v4의 초기 직접 생성에도 조건 변경 오류가 남아 단독 적용을 보류했습니다. 현재 로컬 서비스는 아래의 사용자 조건 정리를 함께 적용한 v4 실험 모델입니다.

`conversation_context.py`는 최근 사용자 발언의 지역·기간·동행·선호·제외 풍경을 잠정 정리해 입력에 붙입니다. 모델이 앞서 잘못 말한 조건은 기억의 근거로 쓰지 않습니다. 여행 얘기를 원하지 않는 요청과 모바일 조작 후속 질문도 분리해 알려줍니다. 지원하는 표현만 정리하는 보완 기능이며, 원래 대화도 함께 전달합니다. 실제 여행 선택·보관 상태를 바꾸는 기능은 아닙니다. 명확히 사용자의 이야기를 들어 달라는 요청에서 모델이 '내 이야기 들어줄게'라고 화자를 뒤집으면 해당 대명사만 '네'로 교정합니다. 이 교정과 조건 정리 효과를 학습 효과로 보고하지 않습니다.

Qwen2.5-1.5B-Instruct도 추가 학습 전 대화 후보로 비교했지만 게임 설명·조건 기억·모바일 안내 오류가 있어 선택하지 않았습니다. 해당 모델은 비교 캐시만 준비했으며 새 어댑터를 학습했다고 기록하지 않습니다.

Qwen3-1.7B의 동일 시스템 문장·동일 질문·동일 샘플링으로 학습 전후를 비교합니다. 기존 v2 진단은 원인 확인용이며, 모델 크기와 시스템 문장까지 달라진 v2→v3 차이를 추가 학습만의 효과로 해석하지 않습니다. `diagnose.py`는 사용법 규칙을 적용하지 않은 직접 모델 답변을 저장합니다. `quality_cases.py`의 자동 검사는 좁은 회귀 검사이며 한국어 자연스러움 점수나 실사용 품질 인증이 아닙니다.

## 실행

저장소 루트에서:

```powershell
powershell -ExecutionPolicy Bypass -File ai/start-mascot.ps1
# 또는 창 없이 별도 프로세스로 실행:
powershell -ExecutionPolicy Bypass -File ai/start-mascot.ps1 -Background
```

캐시와 어댑터가 없으면 먼저 Python 환경과 기본 모델을 준비하고 다음과 같이 학습합니다. `--model`은 Qwen3-0.6B의 로컬 Hugging Face 폴더입니다.

1.7B 실험의 원본은 [Qwen 공식 모델](https://huggingface.co/Qwen/Qwen3-1.7B)입니다. 사용한 캐시 revision은 `70d244cc86ccca08cf5af4e1e306ecf908b1ad5e`이며 모델 파일과 분할 가중치 인덱스를 함께 준비합니다. 다음 명령이 출력하는 경로를 `LOCAL_QWEN_17_FOLDER` 자리에 사용합니다.

```powershell
ai/.venv/Scripts/python.exe -c "from huggingface_hub import snapshot_download; print(snapshot_download('Qwen/Qwen3-1.7B', revision='70d244cc86ccca08cf5af4e1e306ecf908b1ad5e', cache_dir='ai/runs/benchmark/cache', allow_patterns=['config.json','generation_config.json','tokenizer*','merges.txt','vocab.json','model*.safetensors','model.safetensors.index.json']))"
```

```powershell
ai/.venv/Scripts/python.exe ai/mascot/train_persona.py --model 'LOCAL_QWEN_MODEL_FOLDER' --output ai/models/mascot-v2 --steps 96 --threads 6
# 기존 어댑터에서 별도 버전으로 추가 학습:
ai/.venv/Scripts/python.exe ai/mascot/train_persona.py --model 'LOCAL_QWEN_MODEL_FOLDER' --adapter ai/models/mascot-v1/adapter --output ai/models/mascot-v2 --steps 96 --threads 4
# Qwen3-1.7B를 사용하는 v3 대화 실험:
ai/.venv/Scripts/python.exe ai/mascot/train_persona.py --model 'LOCAL_QWEN_17_FOLDER' --output ai/models/mascot-v3 --curriculum --steps 32 --eval-every 16 --threads 8
ai/.venv/Scripts/python.exe ai/mascot/diagnose.py --model 'LOCAL_QWEN_17_FOLDER' --curriculum --limit 12 --label base --output ai/runs/mascot/base-comparison.json
ai/.venv/Scripts/python.exe ai/mascot/diagnose.py --model 'LOCAL_QWEN_17_FOLDER' --adapter ai/models/mascot-v3/adapter --curriculum --limit 12 --label trained --output ai/runs/mascot/trained-comparison.json
# v3에서 균형을 조정한 v4 대화 학습으로 이어가기:
ai/.venv/Scripts/python.exe ai/mascot/train_persona.py --model 'LOCAL_QWEN_17_FOLDER' --adapter ai/models/mascot-v3/adapter --output ai/models/mascot-v4 --curriculum --curriculum-version v4 --steps 48 --eval-every 16 --threads 8 --learning-rate 0.0002
# v4 비교 시 양쪽 diagnose 명령 모두 --curriculum-version v4 추가
ai/.venv/Scripts/python.exe ai/mascot/compare.py --before ai/runs/mascot/base-comparison.json --after ai/runs/mascot/trained-comparison.json --output ai/runs/mascot/matched-comparison.json
```

기본은 32스텝마다, 위 v3 명령은 16스텝마다 검증·체크포인트 저장을 수행하고 검증 손실이 가장 낮은 어댑터를 최종 저장합니다. v3는 rank 8, q/k/v/o projection, 학습률 3e-5, 배치 1, 최대 512토큰, CPU FP32입니다. 학습에 사용한 `training-persona.py`와 전체 `training-data.json` 사본·해시, 초기·최종 검증 값을 보고서에 남깁니다. 기존 모델 폴더를 덮어쓰지 않는 새 출력 폴더를 사용합니다.

위 명령은 출력 모델이 아직 없는 경우의 예입니다. 이미 `mascot-v2/adapter`가 있으면 새 출력 폴더 이름을 지정하세요. 기존 어댑터가 있는 출력 폴더는 거부합니다.

검증한 모델 선택은 로컬 `ai/models/mascot-active.json`에 기록합니다. 파일이 없으면 v1을 사용합니다. 예를 들어 v2 선택은 `{"adapter":"models/mascot-v2/adapter","modelVersion":"gamgam-qwen3-0.6b-lora-v2"}`입니다. v3 선택에는 `baseModel`로 ai 내부의 실제 Qwen3-1.7B 캐시 경로도 기록합니다. 어댑터는 ai/models 내부, 기본 모델은 ai 내부 경로만 허용하며, 선택을 바꾸면 감감 추론 프로세스를 재시작합니다. 웹 서버의 API 주소는 유지합니다.

기본 주소는 `http://127.0.0.1:8083`, 상태 확인은 `/health`, 대화는 `/v1/mascot/chat`입니다. transformers 경로는 어댑터를 병합하고 FP32로 CPU에서 실행합니다. 기본(auto)에서 대화가 llama.cpp로 가면 PyTorch 모델을 메모리에 올리지 않으며(약 7GB 절약), `/health`의 `chatBackend`·`chatModelVersion`·`quantization`으로 실제 경로를 확인합니다. 기본 모델과 LoRA 모델 모두 동적 INT8 비교에서 답변의 반복·캐릭터 정보 오류를 보여 INT8을 기본 경로에서 제외했습니다. `--int8`은 별도 비교용 옵션입니다. GGUF 4비트 변환 모델은 아닙니다.

v1·v2는 질문에 관련된 예제 두 개를 함께 전달합니다. v3·v4는 학습 보고서에 저장된 시스템 문장을 사용하며 예제 답변을 매번 끼워 넣지 않습니다. 추론은 비사고 모드에서 temperature 0.7, top_p 0.8, top_k 20으로 짧게 생성합니다. 비밀번호·타로 예언·확인되지 않은 요금이나 영업시간 질문은 Java에서 명확한 기본 안내로 처리하고 모델 답변이라고 표시하지 않습니다. 문장 반복이나 어색한 한국어가 남을 수 있어 실험 모델로 사용합니다.

실제 비교에서 모델이 휴식 중 옮기기, 타로 자리, 저장 방법을 틀리게 설명했습니다. `guidance.py`는 이 사용법 질문에 검증된 문장을 `RULES`·모델 버전 `none`으로 반환하고 Java와 화면에서도 기본 안내로 표시합니다. 일반 대화는 `MODEL`을 사용합니다. `probe.py --model ... --adapter ... --output ...`는 이 안내를 적용하기 전의 모델 답변을 별도로 확인합니다. 키워드 확인은 문장 자연스러움이나 전체 사실 정확도를 평가하는 지표가 아닙니다.

gogo의 `.env`에는 다음 설정을 사용합니다. Java 변경 후에는 서버를 재시작합니다.

```dotenv
GOGO_MASCOT_SLM_ENABLED=true
GOGO_MASCOT_SLM_ENDPOINT=http://127.0.0.1:8083/v1/mascot/chat
GOGO_MASCOT_SLM_TIMEOUT_MS=30000
```

위 설정이면 `run.bat`에서 로컬 모델을 창 없이 자동으로 시작하며, 이미 실행 중인 같은 버전의 감감 서비스(FP32 또는 llama.cpp 대화)는 재사용합니다. 코드를 바꾼 뒤에는 기존 8083 프로세스를 끄고 다시 시작해야 반영됩니다. Java가 이미 실행 중이라면 Enter로 재빌드·재시작합니다. 설정 예제는 기본 비활성화이며 이번 로컬 작업의 `.env`에는 감감만 활성화했습니다.

감감 → 감감과 대화를 누르면 대화창이 열립니다. 대화는 페이지 메모리에만 두고 최대 최근 6개 발언을 전달합니다. 모델 답변과 UI_GUIDANCE 사용법 안내를 후속 질문의 문맥에 포함하며 개인정보 안내·장애 답변은 제외합니다. 문맥 토큰 한도 초과 시 가장 오래된 발언부터 줄여 최근 정정 내용을 유지합니다. 로그인 정보와 숨겨진 카드는 전달하지 않습니다. 카드 질문에는 이미 뒤집은 3장, 결과 질문에는 현재 추천 결과의 최대 3개 후보만 서버가 덧붙입니다. 이 대화 기능은 추천·보관·계정 상태를 변경하지 않습니다.

감감의 그림을 잡아 끌면 마우스와 터치로 옮길 수 있습니다. 드래그는 브라우저 JavaScript에서 처리합니다. 클릭과 드래그를 구분하고, 놓은 높이에서 산책을 이어가며 휴식·동작 줄이기 설정을 유지합니다. Escape·터치 취소·창 전환은 원래 자리로 되돌립니다. 위치는 현재 페이지에서만 유지합니다.

동시 추론은 1건이며 Java가 공정한 대기열로 순서를 정합니다. 대기는 4건까지이고, 차례가 와도 남은 시간이 20초보다 적으면 기다리지 않고 바로 안내합니다(`QUEUE_FULL`). 같은 방문자의 두 번째 질문은 첫 답이 올 때까지 `BUSY`로 안내합니다. 중단·장애 중에는 기본 안내로 돌아가며 화면에 기본 안내임을 표시합니다. 모델은 외부에 노출하지 않고 loopback에만 바인딩하며, 클라이언트는 CSRF 검사를 거치는 Java API를 사용합니다. 질문·답변을 파일 로그나 localStorage에 저장하지 않습니다.

## 검증

```powershell
mvn test
ai/.venv/Scripts/python.exe -m unittest discover -s ai/mascot -p 'test_*.py' -v
# 서버와 Playwright가 준비된 경우 실제 화면 확인:
$env:GOGO_MASCOT_INTEGRATION='true'
node --test tools/mascot-chat.test.cjs
node --test tools/mascot-drag.test.cjs
```

`GOGO_BASE_URL`로 검증 서버 주소, `GOGO_BROWSER_EXECUTABLE_PATH`로 브라우저 실행 파일, `NODE_PATH`로 Playwright 위치를 지정할 수 있습니다. `GOGO_MASCOT_MODEL_INTEGRATION=true`를 함께 설정하면 실제 학습 모델을 호출하는 화면 시험도 실행합니다.

현재 활성 모델 시험에는 `GOGO_MASCOT_MODEL_VERSION=gamgam-qwen3-1.7b-lora-v4`를 지정합니다. v2 비교에는 `gamgam-qwen3-0.6b-lora-v2`를 사용합니다.

2026-10-01 로컬 검증: Java 87개 통과·10개 조건부 생략, Python 3개 통과, 산책·대화·CSRF 안내 화면 시험 14개 통과, 실제 학습 모델 화면 시험 1개 통과. `/health`에서 CPU·FP32·학습 어댑터 버전을 확인했습니다. 실제 화면 시험 한 건은 약 13초였으며 지연 시간 P95나 전반적인 대화 품질 기준을 통과했다는 의미는 아닙니다.

같은 날 v2 추가 학습은 CPU 4스레드로 96스텝을 완료했습니다. 초기 검증 손실 2.0138 → 최종 1.8552이며 checkpoint-96을 선택했습니다. 학습·검증을 포함해 약 21분 걸렸고, 병행한 추론 비교 시간도 포함됩니다. 당시 로컬 활성 모델은 v2 실험 버전이었으며 v1 파일은 유지했습니다. 직접 생성 답변에는 어색한 표현과 사용법 오류가 남아 검증된 안내를 함께 사용했습니다.

최종 검증은 Java 88개 통과·10개 조건부 생략, Python 5개 통과, 브라우저 23개 통과입니다. 브라우저에는 산책 10개·드래그 7개·대화/CSRF 4개·실제 v2 연결과 안내 표시 2개가 포함됩니다. 실제 v2 대화 화면 시험은 약 8초였습니다. 학습 보고서와 별도 생성 비교 기록의 `humanReviewed`·`productionQualityEstablished`는 계속 false입니다.

## v4 후속 결과 (2026-10-01)

1.7B 모델의 v3 학습 32스텝에 이어 v4 자료로 48스텝을 완료했습니다. v4 학습률은 2e-4, CPU 8스레드이며 초기 검증 손실 3.1563→1.0860, 선택은 checkpoint-48, 학습과 검증은 약 26분입니다. `ai/models/mascot-v4/training-report.json`에 설정과 원본 자료 해시를 남겼습니다.

동일한 v4 시스템 문장·사용자 조건 정리·샘플링으로 기본 1.7B 모델과 학습 모델을 비교했습니다. 12개 직접 생성의 좁은 회귀 검사는 11→12개 통과했습니다. 학습 모델은 숲 취향을 반영했고, 기본 모델에서 시간 제한으로 끊겼던 게임·모바일 설명을 완결했습니다. 조건 정리 없이 실행한 v4와의 차이는 입력 보강 효과이며 추가 학습만의 성과로 주장하지 않습니다. 원본 `v4-context-base.json`, `v4-context-trained.json`, 비교 `v4-context-comparison.json`은 `ai/runs/mascot/`에 있습니다. 회귀 검사 통과는 한국어 자연스러움 점수나 일반 지능 평가가 아닙니다.

현재 로컬 선택은 `gamgam-qwen3-1.7b-lora-v4` + `gamgam-user-context-v1`, CPU FP32입니다. 기존 v1·v2·v3 파일과 교체 전 선택은 유지했습니다. 어색한 일상 대화는 남아 있으며 사람 평가·공개 품질 인증은 완료하지 않았습니다.

후속 검증은 Java 89개 통과·10개 조건부 생략(최종 문장 분류 수정은 해당 서비스 7개 재확인), 대화 화면 9개 통과입니다. 실제 모델의 캐릭터 소개·사용법 안내 뒤 모바일 후속 질문·전주 기억까지 Java와 브라우저를 거쳐 확인했습니다. 화면 시험 약 56초는 여러 요청과 화면 조작을 포함한 총 시간이며 응답 P95가 아닙니다.

Python 최종 검사 20개가 통과했습니다. 지역은 여행 문맥에서만 정리해 '공주 캐릭터' 같은 일상 단어가 지역 선택으로 오해되지 않게 했습니다.

## 실제 장소 추천 보강 (2026-10-01)

'어디서 노는게 좋아?', '추천 장소를 알려줘'에서 장소 없이 추천하겠다는 문장만 반복하는 문제가 확인됐습니다. 장소 추천 요청은 Java의 `MascotPlaceRecommendations`에서 활성 DB 목록을 읽어 이름·지역·테마를 최대 3곳 표시합니다. 게임 전에도 사용할 수 있으며 기존 추천 결과가 있으면 그 후보를 우선합니다. 추천·보관·여행 조건의 세션 상태는 변경하지 않습니다. 지역 미지정 시 예시 지역임을 명시하고 원하는 지역을 묻습니다.

사용자 발언의 최신 지역과 테마, 기존 선택·제외 조건을 반영합니다. 전국 자료의 지역 ID가 시·도 단위인 경우 확인된 주소의 시·군·구를 사용해 도시 범위를 좁힙니다. 없는 지역이나 조건에 맞는 후보가 없는 경우 다른 지역으로 넓히지 않고 확인 안내를 반환합니다. 장소 목록에는 DB 테마만 설명하며 가격·영업시간·교통 적합성을 추가하지 않습니다.

이 경로는 `generationMode=RULES`, `modelVersion=none`, `fallbackReason=VERIFIED_PLACES`이며 화면에 'DB에서 확인한 장소 추천'으로 표시합니다. 추천 대화도 최근 발언 문맥에 포함합니다. Qwen3-1.7B LoRA v4 가중치의 추가 학습이나 일반 대화 품질 개선을 의미하지 않습니다.

최종 관련 Java 검사 16개, 실제 DB·CSRF·대화 화면 검사 8개가 통과했습니다. 화면에서 보고된 두 질문의 실제 장소 3곳 표시, 전주 주소 범위·바다 제외·자연 테마 후속 변경, 모든 지역 제외 시 빈 결과를 확인했습니다. 이번 화면 실행에서는 별도 모델 생성 검사 4개를 생략했습니다.

후속 '부산 음식점 추천해줘' 문제도 수정했습니다. 지역 뒤의 음식점·식당·맛집·카페 같은 여행 명사를 지역 표현으로 인식하며, 음식점·식당·레스토랑·맛집 요청은 음식 테마와 `contentTypeId=39` 음식점 유형을 함께 요구합니다. 카페 요청은 카페 테마와 같은 유형 분류를 함께 요구합니다. 음식 테마만 있는 시장·문화시설·유형 미확인 장소는 식당으로 보충하지 않습니다. 유형 요청을 후속 대화에 유지하되 명시적인 테마 변경에는 새 조건을 반영합니다. 모델 학습 가중치는 변경하지 않았습니다.

음식점 보강 관련 Java 검사 19개, 실제 DB 화면 검사 9개가 통과했습니다. 화면에서 부산 식당 목록과 후속 질문의 지역 유지, 시장·체험관 제외 및 지역 미지정 안내 제거를 확인했습니다. 별도 모델 생성 검사 4개는 이번에도 생략했습니다.

## 대화 처리 보강 (2026-10-06)

명시적인 여행 조건 요약·공감·짧은 응원 요청은 장소 추천으로 보내지 않습니다. 조건 요약은 최근 사용자 발언에 있는 지역·기간·동행·선호·제외만 사용하고 `RULES / none / CONVERSATION_GUIDANCE`로 표시합니다. 화면에서도 기본 안내로 구분하며 다음 질문의 문맥에 포함합니다. 일반 대화는 계속 로컬 모델을 사용합니다. GGUF 설정이 없는 PyTorch 경로도 조건 추출 전에 대화 의도를 분류합니다.

지역만 바꾸는 후속 추천에서 명시적인 제외 테마를 보존하고, 사용자가 다시 좋아한다고 변경하면 제외를 해제합니다. 지역 표현은 `대전으로 바꿀게` 같은 정정을 처리합니다. 다른 언어가 섞이거나 공감 요청에 행동을 지시하고 화자를 뒤바꾼 응답은 한 번 다시 생성합니다. 공감·응원 요청의 두 번째 답변도 검사에 실패하면 기본 안내로 돌아갑니다. 모델 가중치를 재학습한 것은 아니며 일반 대화의 전체 품질을 보장하는 검사는 아닙니다.

대화창 닫기·통신 실패·모델 혼잡 때에는 입력한 질문을 보존하고 재시도할 수 있습니다. 실패한 질문은 답변 없는 대화 줄로 중복 표시하지 않으며, 성공한 대화의 최근 6개 발언을 후속 질문에 전달합니다. 페이지를 새로 열면 대화 기록은 초기화됩니다.

검증: Python 41개, Java 감감 서비스·추천 26개, `node --test tools/mascot-chat-state.test.cjs` 4개 통과. 실제 로컬 서버에서 기존 10턴을 다시 확인하고 공감·응원·대전으로 지역 변경 후 SEA 제외 추천을 추가 검증했습니다. 브라우저에서 요청 도중 창을 닫았다 다시 열 때 질문이 보존되는 것도 확인했습니다. 부하 시험과 모델 재학습은 실행하지 않았습니다.


## 2026-10-06 대화 신뢰성 보완

- 여행 조건은 Java HTTP 세션의 `mascotConversationState`에 별도로 보존한다. 최근 6개 발언 밖으로 밀려나도 지역·기간·동행·선호·제외가 남는다. 클라이언트가 보낸 상태 값은 받지 않는다.
- 조건은 Python의 검증된 스키마로 갱신하고, 첫 추론 응답 후에 저장한다. 이후 답변 생성 실패는 조건을 지우지 않는다. 첫 호출 자체가 실패하면 최대 16개의 미처리 사용자 발언을 다음 호출에서 다시 해석한다. 비밀번호 발언은 앞단에서 차단한다.
- 부정·이중 부정·지역 취소와 변경, 질문 형태의 기억 확인을 구분한다. 명시적 지역 조사와 기존 지역 이름을 보존하며 추천 전 Java 장소 카탈로그에서 실제 지역을 확인한다.
- `verified_dialogue.py`는 사이트 조작, 기능 한계, 제한된 인사·정서 응답과 기본 지식 안내를 담당한다. 이런 응답은 `RULES / CONVERSATION_GUIDANCE`로 표시한다. 모델 재학습이나 생성 품질 향상으로 포장하지 않는다.
- 메뉴 판매 여부는 현재 Place 스키마로 증명할 수 없어 특정 메뉴 식당 추천을 단정하지 않는다. 세부 장소 유형/이름은 후보 이름에 요청어가 있는지 확인한다. 이름 검색은 보수적이므로 실제로 적합하더라도 이름에 요청어가 없는 장소는 누락될 수 있다.
- 대화에서 추천한 장소 ID는 최근 128개까지 세션에 유지하며 ‘다른 곳’ 요청에서 제외한다. ‘그중 하나’는 직전 후보 안에서 한 곳만 반환한다. 응답 개수를 채우려고 무관한 장소를 넣지 않는다.
- 오류는 모델 응답 거절과 연결 실패를 구분한다. UI는 실패한 질문의 초안을 유지하고, 주의노트/함께 여행의 현재 화면을 서버에 전달한다.

회귀 테스트: Python `test_conversation_context`, `test_recommendation`, `test_runtime`, `test_audit_regressions`; Java `MascotSlmServiceTest`, `MascotPlaceRecommendationsTest`; Node `tools/mascot-chat-state.test.cjs`.
실제 응답 전후 비교와 한계는 `docs/ai-audit/20261006-fixed-final/README.md`를 참고한다. 변경 후 Python 추론 서버와 Java 서버를 모두 재시작해야 한다. DB 마이그레이션이나 모델 파일 변경은 없다.

## 2026-10-07 다양한 질문 보완과 v5 재학습

62개 질문 테스트에서 34개가 틀렸고, 대부분 조건 추출·사용법 안내·질문 분류의 빈틈이었습니다. 수정한 뒤 다시 보낸 결과는 맞음 57, 일부 5, 틀림 0이며 기록은 `docs/ai-audit/20261007-diverse/`에 있습니다. 회귀 검사는 `test_diverse_20261007.py`입니다.

`curriculum_v5.py`로 일상 대화 v5 어댑터를 학습했지만(`train_persona.py --curriculum-version v5 --max-length 640`), 학습하지 않은 질문에서 시스템 문장을 그대로 말하거나 화자를 뒤바꾸는 답이 생겨 활성화하지 않았습니다. 대신 캐릭터 질문(나이·음식·가고 싶은 곳·새싹)은 `verified_dialogue.persona_guidance`의 정해진 답으로 처리합니다.

추천 선택 파일에 `chatAdapter`(GGUF), `chatAdapterSource`(학습 어댑터), `chatModelVersion`을 넣으면 `start-recommendation.ps1`이 두 번째 `--lora`로 함께 불러옵니다. 추천 요청은 id 0, 대화 요청은 id 1만 켜고, 요청에 적지 않은 어댑터는 llama-server가 0으로 둡니다. `mascot-active.json`의 어댑터가 `chatAdapterSource`와 같아야 대화가 llama.cpp 경로를 씁니다. v5를 쓰려면 로컬의 `mascot-*-active.v5.json`을 활성 파일로 복사하고 8084와 8083을 다시 시작합니다.

## 2026-10-08 서로 다른 1만 질문 검증

실제 Java 채팅 API에서 서로 다른 질문 10,000개를 포함한 14,468턴을 수집하고 동일 문항을 재검증했습니다. 원시 모델 답변은 107건이며 나머지는 조건·사이트 안내 등의 규칙 응답입니다. [전체 보고서](../../docs/ai-audit/20261008-10000/README.md)와 [페이지별 비교 화면](../../docs/ai-audit/20261008-10000/index.html)에 원문·모드·검증 한계를 구분했습니다.

검색 기능 질문과 검색 실행, 여행 계획의 미래 표현과 타로 예언, 주차·반려동물·계단 조건 요약과 시설 정보·주의노트 조회를 구분합니다. 일반 대화에는 불필요한 여행 조건 JSON을 주지 않고, 화자 혼동·내부 지시·무관한 화면 안내는 재검사합니다. 확인된 안내는 RULES로 표시하며 원시 모델 품질 개선으로 포장하지 않습니다.

대화 상태 v3는 `반려동물`을 사람 동행과 별도로 보존하며 취소도 지원합니다. DB에는 동반 허용 여부가 없으므로 후속 추천은 `pets-unverified`로 미확인 안내를 유지합니다. DB 마이그레이션은 없습니다.

추가 학습, 어댑터 해제, 기존 로컬 4B 모델 활성화는 적용하지 않았습니다. 비교에서 오류가 남아 v4를 유지했고, 대화 분기·기억·검증·안내를 수정했습니다. Java와 Python 서버 모두 재시작해야 수정이 반영됩니다.
