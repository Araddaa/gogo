# 감감 캐릭터 SLM

현재 장소 추천은 SLM 기반입니다. 기존 키워드 분기와 고정 추천 문장은 교체했습니다. `recommendation.py`에서 모델이 먼저 추천 요청 여부를 판별하고, 추천이면 지역·테마·장소 유형·검색어·제외 조건을 추출합니다. Java가 조건에 맞는 실제 DB 후보 최대 8곳을 전달하면 마지막 모델 호출이 3곳(후보가 그보다 적으면 전부)의 ID·순서·추천 이유를 생성합니다. Java는 후보 ID·중복·모델 버전을 검증하고, 이유마다 미확인 주장·화자·다른 장소 언급을 검사합니다. 화면에는 검증된 DB 이름/지역과 모델이 작성한 이유를 표시하며, 검사에 걸린 이유만 DB 사실로 다시 쓴 문장(`reasonSource=CHECKED`)으로 바꿉니다. 짧은 소개 문장은 검증된 조건으로 서버가 씁니다. DB 검색과 검증은 규칙이고, 요청 판별·조건 해석·최종 선택·이유는 실제 모델 추론입니다.

후보는 사용자 조건 안에서 시·도별로 순번을 나눠 최대 8곳을 가져옵니다. 지역을 지정하지 않았을 때 DB ID 순서 때문에 처음 한 지역의 장소만 모델에 전달되는 편향을 줄입니다. 특정 지역을 요청했거나 세션에 지역이 선택돼 있으면 그 범위를 유지합니다. 모델은 전달된 후보를 비교하므로 전국 모든 장소를 동시에 평가한 결과는 아닙니다.

최근 검증 결과와 추천 누락·무관한 답변 등 미해결 문제는 [QA](../../docs/테스트와-미해결-문제.md)를 확인합니다.

현재 추천과 일반 대화 모두 같은 Qwen3-1.7B 기반과 v4 LoRA를 GGUF로 변환한 `gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1` CPU Q8_0입니다. 일반 대화는 이 GGUF가 현재 대화 어댑터(`mascot-active.json`)에서 변환된 경우에만 llama.cpp로 보내며(`server.py --chat-backend auto`, 기본값), 그렇지 않거나 `--chat-backend torch`이면 기존 `gamgam-qwen3-1.7b-lora-v4` CPU FP32 경로를 씁니다. 추가 학습 없이 추론/연동을 변경했습니다. `ai/models/mascot-recommendation-active.json`에서 GGUF와 어댑터를 선택하고 `ai/start-recommendation.ps1`이 localhost:8084에서 llama.cpp를 창 없이 실행합니다. Python:8083에서 추천 작업을 이 서버로 연결합니다. `start-mascot.ps1`은 두 프로세스를 준비합니다. 일반 질문은 추천 모델이 CHAT로 분류한 뒤 기존 감감 대화 모델이 답합니다.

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
GOGO_MASCOT_RECOMMEND_TIMEOUT_MS=60000
```

위 설정이면 `run.bat`에서 로컬 모델을 창 없이 자동으로 시작하며, 이미 실행 중인 같은 버전의 감감 서비스(FP32 또는 llama.cpp 대화)는 재사용합니다. 코드를 바꾼 뒤에는 기존 8083 프로세스를 끄고 다시 시작해야 반영됩니다. Java가 이미 실행 중이라면 Enter로 재빌드·재시작합니다. 설정 예제는 기본 비활성화입니다.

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

현재 GGUF 모델 시험에는 `GOGO_MASCOT_MODEL_VERSION=gamgam-qwen3-1.7b-lora-v4-gguf-q8-v1`을 지정합니다. FP32 v4 비교에는 `gamgam-qwen3-1.7b-lora-v4`를 사용합니다.

실제 모델 검사에는 `GOGO_MASCOT_MODEL_INTEGRATION=true`를 추가하고 활성 모델에 맞는 `GOGO_MASCOT_MODEL_VERSION`을 지정합니다. 과거 FP32 모델과 현재 GGUF 모델의 버전을 혼동하지 않습니다. 최신 결과와 테스트 기대값 불일치는 [QA](../../docs/테스트와-미해결-문제.md)를 확인합니다.

## 대화 상태와 응답 검증

- 여행 조건은 Java HTTP 세션의 `mascotConversationState`에 보존합니다. 최근 6개 발언 밖으로 밀려나도 지역·기간·동행·선호·제외가 남으며 클라이언트 상태는 신뢰하지 않습니다.
- 조건은 Python의 검증된 스키마로 갱신합니다. 첫 추론 응답 후 저장하고 이후 답변 실패로 지우지 않습니다. 첫 호출 실패 시 최대 16개의 미처리 발언을 다음 호출에서 다시 해석합니다.
- `verified_dialogue.py`는 사이트 조작·기능 한계·캐릭터 설정·제한된 일반 안내를 `RULES / CONVERSATION_GUIDANCE`로 반환합니다. 이 응답을 모델 생성 품질로 집계하지 않습니다.
- 규칙이 답하지 못한 사이트 사용법 질문(월드컵, 핀볼, 마이페이지 등)은 `site_knowledge.py`의 확인된 사이트 문장을 씁니다. 모델(4B, 없으면 1.7B)이 질문이 묻는 것을 적고 답하는 문장을 고르면, 고른 문장이 그대로 답(`site-facts`)이 됩니다. 고를 문장이 없으면 같은 문장을 근거로 모델이 직접 답하고, 문장에 없는 따옴표 라벨이 나오면 다시 생성합니다. 화면 라벨을 바꾸면 이 파일도 고칩니다. `test_confidence_20261013.py`가 따옴표 라벨이 JSP/JS에 있는지 확인합니다.
- 추천한 장소 ID는 최근 128개까지 기억해 ‘다른 곳’ 요청에서 제외합니다. ‘그중 하나’는 직전 후보에서 한 곳만 반환합니다.
- 대화 상태 v3는 반려동물을 사람 동행과 별도로 기억하고 취소합니다. DB에 동반 허용 정보가 없어 후속 추천에 `pets-unverified` 안내를 유지합니다.
- 사용자 발언 반복·화자 혼동·JSON 형식·내부 지시·무관한 조작 안내는 재검사합니다. 재생성 후에도 실패하면 `MODEL_REPLY_REJECTED`로 알립니다. 이것이 모든 의미 오류를 잡지는 않습니다.
- 모델 응답 거절과 연결 실패를 구분하며 실패한 질문의 초안을 화면에 유지합니다.

추천·대화에 별도 GGUF 어댑터를 사용할 때는 선택 파일의 `chatAdapter`, `chatAdapterSource`, `chatModelVersion`을 지정합니다. 추천은 어댑터 id 0, 대화는 id 1을 사용하며 `mascot-active.json`의 어댑터가 `chatAdapterSource`와 일치해야 대화를 llama.cpp로 보냅니다. 어댑터 변경 후에는 8084와 8083을 재시작합니다.

`curriculum_v5.py` 실험은 학습하지 않은 질문에서 화자·시스템 문장 노출 오류가 남아 활성화하지 않았습니다.
`curriculum_v6.py`(큰 모델이 쓴 660개 예시를 서버와 같은 시스템 문장으로 학습, 2026-10-13)도 활성화하지 않았습니다. 개발 중 보지 않은 시험 120문항에서 계산·추론은 좋아졌지만 기초 사실·상상·공감이 떨어져 통과 수가 v4(55개)보다 늘지 않았습니다(53개). 답마다 이유 문장을 붙인 학습 예시가 작은 모델에게 틀린 이유를 지어내게 한 것으로 보입니다. 활성 버전은 선택 파일과 `/health`로 확인합니다. 학습 손실이나 좁은 회귀 검사를 전체 한국어 품질 인증으로 해석하지 않습니다.

## 감사 도구

`tools/audit-mascot-10000.py`는 재현 가능한 합성 질문을 생성하며 `--cases` 없이도 실행할 수 있습니다. 실제 로컬 Java·모델 서버가 필요합니다. 새 실행마다 별도 출력 폴더를 사용합니다.

```powershell
ai/.venv/Scripts/python.exe -B tools/audit-mascot-10000.py --output output/ai-audit/new-run/baseline
```

상세 응답·CSV·HTML·캡처는 `output/`에 보관합니다. 과거 감사 자료의 로컬 사본은 `output/docs-archive/20261012/ai-audit/`에 있습니다. 당시 대부분의 응답은 RULES였으므로 질문 수를 원시 모델 생성 품질의 근거로 사용하지 않습니다. 모델 변경·코드 수정 후에는 Python과 Java 서버를 모두 재시작해 재검증합니다.
