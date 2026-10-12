# gogo 타로 SLM

화면을 산책하는 감감의 대화 SLM은 [mascot/README.md](mascot/README.md)에 별도로 정리했습니다. 타로 추천 모델과 캐릭터 대화 모델은 각각 설정하고 실행합니다.

Java 서비스 연동, DB 검증, 데이터 초안 생성, CPU 학습, 오프라인 비교 평가 도구입니다.
**초안 생성·속도 측정은 실제 모델 품질이나 사람의 검수 완료를 뜻하지 않습니다.**
웹 서비스의 기본값은 `GOGO_SLM_ENABLED=false`이며 기존 추천이 계속 동작합니다.

## 폴더 구성

학습 관련 자료는 이 `ai/` 폴더에 모았습니다. Java 코드는 Maven 기본 소스 구조 안의 `com.gogo.ai` 패키지로 분리했습니다.

| 위치 | 내용 |
| --- | --- |
| `ai/prepare.py`, `synthetic_corpus.py` | 데이터 초안 및 합성 실험 문장 생성 |
| `ai/train.py`, `evaluate.py`, `test_pipeline.py` | CPU 학습·평가·테스트 |
| `ai/data/` | 카드·장소 자료와 검수 대기 사례 |
| `ai/models/`, `ai/runs/` | 모델 캐시·실험 결과·중단 기록 |
| `ai/.venv/`, `requirements*.txt` | Python 실행 환경 및 의존성 |
| `src/main/java/com/gogo/ai/` | 모델 호출·검증·프롬프트·데이터 내보내기·오프라인 평가 |
| `src/test/java/com/gogo/ai/` | Java AI 연동 테스트 |

학습은 중단 상태입니다. 중단 지점과 재실행 명령은 [RESUME.md](RESUME.md)에 기록했습니다.

## 서버 동작

- 완료된 78장 리딩을 세션 잠금 안에서 복사한 뒤 잠금 밖에서 모델을 호출합니다.
- 첫 호출: 카드별·종합 해석, 허용 테마 2개, 시·도와 구·군 1곳, 장소명 최대 3개를 직접 제안합니다.
- 서버는 활성·검수된 DB 장소에 적용된 여행 조건을 유지하며 이름과 지역을 확인합니다. 공백만 정규화하고 모호한 이름은 제외합니다.
- 두 번째 호출: 검증된 장소와 카드 양쪽에 있는 테마 코드를 선택합니다. 서버가 카드명·상징·테마로 이유 문장을 조립합니다. 모델이 주소·가격 등의 사실을 쓰지 않습니다.
- 주요 장소를 앞에 놓고 같은 구·군의 기존 추천으로 최대 12곳을 채웁니다. 음식점 제한도 유지됩니다.
- 동시 추론 1건, 두 호출 합계 최대 30초, 응답 최대 64KiB. 장애·잘못된 결과·초과 시간·처리 중 요청은 기존 추천으로 복귀합니다.
- 리딩이 모델 처리 중 바뀌면 이전 결과를 세션에 덮어쓰지 않습니다.

기존 요청은 유지합니다. `gameSummary.slm`에는 `cardReadings`, `overallReading`, `recommendedRegion`, `modelVersion`,
`promptVersion`, `generationMode`(`MODEL`/`MIXED`/`RULES`), `fallback`, `fallbackReason`, `primaryPlaceIds`,
`supplementedPlaceIds`, `proposedCount`, `resolvedCount`, `latencyMs`가 추가됩니다. 가능한 필드만 포함됩니다.
SLM이 적용된 결과는 `algorithmVersion=REC-TAROT-SLM-V1`, 규칙 결과는 `REC-V1`입니다.
보관함은 기존 JSON 스냅샷에 그대로 저장하며 DB 스키마 변경이 없습니다. 이전 스냅샷도 표시됩니다.
새 로그는 해석·장소명·사용자 정보를 포함하지 않습니다.

## 실행 환경과 데이터

저장소 루트에서 실행합니다. Python 3.12와 Java 17+, Maven이 필요합니다. 모델·데이터·venv·실험 결과는 Git에서 제외합니다.
이 PC에서는 `ai/.venv/Scripts/python.exe`를 사용합니다. 별도 PC에서는 다음과 같이 만듭니다.

```powershell
python -m venv ai/.venv
ai/.venv/Scripts/python.exe -m pip install torch --index-url https://download.pytorch.org/whl/cpu
ai/.venv/Scripts/python.exe -m pip install -r ai/requirements.txt
ai/.venv/Scripts/python.exe ai/train.py hardware
mvn test package
$slmClasspath = 'target/classes;target/gogo/WEB-INF/lib/*'
# Servlet API is provided by the container, so add it for the offline evaluator:
$slmServletJar = Join-Path $env:USERPROFILE '.m2/repository/jakarta/servlet/jakarta.servlet-api/6.0.0/jakarta.servlet-api-6.0.0.jar'
$slmClasspath = $slmClasspath + ';' + $slmServletJar
java -cp $slmClasspath com.gogo.ai.ExportTarotSlmData ai/data/catalog.json --with-places
ai/.venv/Scripts/python.exe ai/prepare.py --catalog ai/data/catalog.json --output ai/data/draft-v3 --count 3000
```

Exporter는 `.env`의 기존 DB 설정을 사용하며 SELECT만 실행합니다. 회원·세션 정보는 가져오지 않습니다.
같은 카드 조합의 순서 변경과 문장 변형은 같은 분할에 두고, 단일 카드 사례도 카드·방향별로 분할합니다.
80/10/10 비율은 그룹 단위 해시로 적용해 정확히 2400/300/300이 되지는 않습니다.
장소 약 10%는 학습 대상에서 제외하고 `held-out-places.jsonl`에 기록합니다. 별도 `held-out-cases.jsonl`의
최대 200건으로 미학습 장소 평가를 실행할 수 있습니다. 평가의 `targetHitRate`로 해당 장소가 결과에 등장했는지 확인합니다.
생성된 장소 제안은 DB로 만든 템플릿 정답 초안이며, 자연스러운 추천 정답으로 확정되지 않았습니다.

`review.json`의 기본값은 미승인입니다. 검수자는 자료 이용 조건을 `sourceTerms`에 기록하고,
카드 의미 156개를 읽은 뒤 `approvedMeaningKeys`에 `M00:0` 등의 키를,
검수한 학습/검증 사례를 `approvedCaseIds`에 기록합니다. `reviewer`와 `rightsApproved`도 명시해야 합니다.
단순히 전체 ID를 복사해 승인하지 말고 카드·방향·자리와 장소 존재·추천 적합성을 검수합니다.
검수 중 문장을 수정하면 JSONL 해시와 review의 해시를 재검토해 갱신해야 합니다.
이미 review 파일이 있는 출력 폴더는 덮어쓰지 않습니다. 새 데이터 버전은 새 폴더로 생성합니다.

## CPU 실험과 학습

```powershell
# 자체 작성한 합성 문장으로 약 30M 모델을 처음부터 학습하는 속도 실험.
ai/.venv/Scripts/python.exe ai/synthetic_corpus.py --output ai/data/scratch-benchmark
ai/.venv/Scripts/python.exe ai/train.py scratch --corpus ai/data/scratch-benchmark/synthetic.txt --corpus-review ai/data/scratch-benchmark/corpus-review.json --output ai/runs/scratch --steps 100 --hours 1
# Qwen3-0.6B LoRA 100스텝. 검수 전에는 같은 길이의 무작위 토큰으로 속도만 측정하며 어댑터를 저장하지 않습니다.
ai/.venv/Scripts/python.exe ai/train.py lora --data ai/data/draft-v3 --output ai/runs/benchmark --benchmark --max-length 512
# 사람의 검수 완료 후 실제 도메인 학습. rank 8, 배치 1, 최대 3에포크, 검증 loss 최소 체크포인트.
ai/.venv/Scripts/python.exe ai/train.py lora --data ai/data/draft-v3 --output ai/runs/lora-v1
ai/.venv/Scripts/python.exe ai/train.py merge --adapter ai/runs/lora-v1/adapter --output ai/models/merged-v1
```

기본 공개 모델은 `Qwen/Qwen3-0.6B`, CPU FP32 학습입니다. GPU·QLoRA·bitsandbytes를 요구하지 않습니다.
스크래치 구조는 Llama decoder 8층, hidden 512, FFN 1536, byte-level BPE 최대 8192, 문맥 256입니다.
실험 시간은 최대 24시간으로 제한하고, 합성 코퍼스의 생성 품질은 실사용 평가로 취급하지 않습니다.
스크래치 결과는 HF 형식의 연구 산출물이며 사용자 정의 토크나이저의 GGUF 호환성을 보장하지 않습니다.

**계획의 길이 512를 기본 총 길이 2048로 조정했습니다.** 실제 카드 3장·시스템 지시·지역 목록·JSON 정답은
512토큰을 넘길 수 있습니다. 긴 사례를 조용히 잘라 정답을 잃는 대신 길이 초과를 오류로 보고합니다.
512 실험은 `--max-length 512`로 명시할 수 있고, 실제 토크나이저로 초과 여부를 확인합니다.
수렴 지표는 검증 loss이며 해석의 의미 정확도는 별도 사람 평가가 필요합니다.

## GGUF와 평가

llama.cpp를 별도로 준비합니다. 도구의 절대 경로를 변수에 넣고 실행합니다.

```powershell
$slmLlamaDir = 'C:/tools/llama.cpp'
ai/.venv/Scripts/python.exe "$slmLlamaDir/convert_hf_to_gguf.py" ai/models/merged-v1 --outfile ai/models/tarot-f16.gguf --outtype f16
& "$slmLlamaDir/build/bin/Release/llama-quantize.exe" ai/models/tarot-f16.gguf ai/models/tarot-q4.gguf Q4_K_M
& "$slmLlamaDir/build/bin/Release/llama-server.exe" -m ai/models/tarot-q4.gguf --alias q4 --host 127.0.0.1 --port 8081 -ngl 0 -np 1 -c 8192
```

Windows 배포 바이너리의 디렉터리는 빌드 방식에 따라 다릅니다. `-ngl 0`으로 CPU만 사용합니다.
변환 실패는 그대로 보고하며 파일 이름만 바꿔 양자화했다고 처리하지 않습니다.
기본 모델·LoRA 병합 모델·Q4 모델을 각각 같은 테스트 세트로 실행합니다. 서버 alias도 `base`, `lora`, `q4`로 맞춥니다.

```powershell
java -cp $slmClasspath com.gogo.ai.EvaluateTarotSlm ai/data/catalog.json ai/data/draft-v3/test.jsonl ai/runs/rules.jsonl rules rules
java -cp $slmClasspath com.gogo.ai.EvaluateTarotSlm ai/data/catalog.json ai/data/draft-v3/test.jsonl ai/runs/q4.jsonl q4 http://127.0.0.1:8081/v1/chat/completions
# base.jsonl과 lora.jsonl도 각 해당 모델로 동일하게 수집한 뒤 비교합니다.
ai/.venv/Scripts/python.exe ai/evaluate.py --catalog ai/data/catalog.json --cases ai/data/draft-v3/test.jsonl --predictions ai/runs/rules.jsonl ai/runs/base.jsonl ai/runs/lora.jsonl ai/runs/q4.jsonl --ratings ai/data/ratings.jsonl --output ai/runs/release-evaluation.json
```

`ratings.jsonl`의 한 줄은 `variant`, `caseId`, `reviewer`, `reviewed: true`,
`naturalness`, `coherence`, `recommendationFit`(각 1~5), `cardMeaningCorrect`(boolean), `unverifiedClaim: false`를 담습니다.
코드상 카드 ID·자리·방향 일치는 의미 해석 정확도와 별도로 보고합니다.
모든 비교 모델의 고정 시험 사례·사람 평가가 있어야 공개 여부를 판단합니다.
LoRA/Q4의 의미 정확도 95%, 품질 4/5, 직접 제안 DB 일치율 80%, 화면 위반 0건, P95 30초와
기본 모델 대비 품질 개선이 확인되어야 `releaseEligible=true`입니다. 평가의 80% 이상에서 실제 모델 결과가 사용되어야 하며,
모델 장애로 규칙만 나온 결과는 모델 품질 평가로 승인하면 안 됩니다.

웹 서비스는 평가 후 `.env.example`의 SLM 설정을 `.env`에 적용해 활성화합니다. 모델 alias와 `GOGO_SLM_MODEL`을 일치시키고
검증한 버전 이름을 사용합니다. 평가 결과가 설정을 자동으로 켜지는 않으며 `false`로 즉시 복귀할 수 있습니다.

## 검증

```powershell
mvn test
ai/.venv/Scripts/python.exe -m unittest discover -s slm -p 'test_*.py' -v
node --test tools/game-math.test.cjs tools/tarot-ui.test.cjs tools/route-map.test.cjs
```

Java 테스트는 존재·동명 장소, 지역 제약, 잘못된 방향·테마, 접속 실패, 초과 시간,
동시 요청, 세션 잠금·오래된 리딩, 스냅샷 보존, HTTP 본문 크기·본문 수신 시간 제한을 검증합니다.
Python 테스트는 분할 누출·보류 장소·검수 후 파일 변경·학습 라벨 마스킹·평가 증거 부족을 검증합니다.

