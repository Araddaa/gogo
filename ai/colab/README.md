# 감감이를 Colab GPU에서 실행하기

PC 대신 Colab T4 GPU에서 감감이를 띄우고, 이 PC의 사이트가 그 주소로 대화를 보냅니다. PC에 4B 모델을 돌릴 CPU·메모리가 부족하거나 GPU 속도로 시험할 때 씁니다.

```
사이트(PC 8080) ──GOGO_MASCOT_SLM_ENDPOINT──▶ https://….trycloudflare.com ──▶ Colab
                                                                          ├ 8083 server.py (감감이 대화 API)
                                                                          ├ 8084 llama.cpp 추천·대화 모델 (Qwen3-1.7B Q8_0 + LoRA)
                                                                          └ 8086 llama.cpp 4B 보조 모델 (Qwen3-4B Q4_K_M)
```

8083만 인터넷에 열리고 8084·8086은 Colab 안에서만 쓰입니다. 모델은 PC에서 올리지 않고 Colab이 직접 받습니다. 1.7B 묶음은 `ai/models-download.json`의 Drive 파일을 받고, 4B는 `ai/escalation-model.json`에 `driveFileId`가 있으면 Drive, 없으면 Hugging Face에서 받습니다. 둘 다 SHA-256을 확인합니다.

## 준비 (한 번)

1. **WSL Ubuntu**: Colab CLI는 Windows를 지원하지 않습니다. `wsl --install -d Ubuntu-24.04`
2. **Colab CLI** (WSL 안): `uv tool install google-colab-cli`, 처음 `colab sessions`를 실행하면 브라우저로 Google 로그인
3. **4B 모델 Drive 업로드** (선택, 없으면 Hugging Face에서 받음)
   ```
   pwsh -File tools/package-ai-models.ps1 -Escalation
   ```
   안내된 `ai/models/mascot-chat-4b/Qwen3-4B-Q4_K_M.gguf`(2.33GB)를 Drive에 올리고 "링크가 있는 모든 사용자"로 공유한 뒤
   ```
   pwsh -File tools/package-ai-models.ps1 -EscalationDriveLink "공유 링크"
   ```

## 실행

```
pwsh -File ai/start-colab-mascot.ps1 -WriteEnv
```

처음에는 모델·llama.cpp 약 5GB를 받느라 몇 분 걸립니다. 끝나면 `.env`에 `GOGO_MASCOT_SLM_ENABLED=true`, `GOGO_MASCOT_SLM_ENDPOINT=https://….trycloudflare.com/v1/mascot/chat`, `GOGO_MASCOT_SLM_KEY`(이 세션의 비밀 키), `GOGO_MASCOT_RECOMMEND_TIMEOUT_MS=45000`이 들어갑니다. 사이트는 PC 밖 주소를 `https`이고 키가 있을 때만 쓰며, Colab의 대화 서버는 같은 키(`X-Gamgam-Key` 헤더)가 없는 요청을 401로 거절합니다. `run.bat` 창에서 Enter를 눌러 사이트를 다시 시작하세요. 주소가 PC 밖이면 `run.bat`은 로컬 감감이 모델을 받거나 띄우지 않습니다.

| 명령 | 하는 일 |
|---|---|
| `ai/start-colab-mascot.ps1` | 시작하고 주소만 출력 (`.env`는 그대로) |
| `ai/start-colab-mascot.ps1 -Status` | 세션 상태와 현재 주소 |
| `ai/start-colab-mascot.ps1 -Stop` | GPU 반납. **다 쓰면 꼭 실행** |

## 주의

- **사용량**: 세션이 켜져 있는 동안 Colab 사용량이 줄어듭니다. 시험이 끝나면 `-Stop`으로 끕니다.
- **주소가 바뀜**: trycloudflare 주소는 임시입니다. 새 세션마다 바뀌므로 다시 `-WriteEnv`로 실행하고 사이트를 재시작합니다. 다시 로컬로 돌아가려면 `.env`의 `GOGO_MASCOT_SLM_ENDPOINT`를 `http://127.0.0.1:8083/v1/mascot/chat`으로 되돌립니다.
- **공개 주소와 키**: 주소는 공개되지만 대화 API는 키가 있는 요청만 받습니다(`/health`는 키 없이 응답). 키는 Colab 세션마다 새로 만들어지며 `.env`에만 저장되고 화면에 출력하지 않습니다. 키를 공유하지 말고 시험이 끝나면 세션을 끕니다.
- **대화 경로**: 사용자 대화가 Cloudflare 터널과 Colab을 거칩니다. 모든 처리가 PC 안에서 끝나는 로컬 실행과 다르므로 시험·시연용으로 씁니다.
- **코드 반영**: `start`를 다시 실행하면 올린 코드로 8083 서버를 다시 띄웁니다. llama.cpp 서버(8084·8086)는 그대로 둡니다.
- **세션 이름**: `gamgam` 세션만 만들고 끕니다. 같은 계정의 다른 Colab 세션은 건드리지 않습니다. 다른 이름은 `GAMGAM_COLAB_SESSION` 환경변수로 정합니다.
- **올라가는 코드**: 실행할 때의 `ai/mascot` 작업 폴더가 그대로 올라갑니다. 커밋하지 않은 수정도 포함됩니다.
