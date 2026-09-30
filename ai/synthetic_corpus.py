"""Original synthetic Korean text for a scratch speed experiment, not a language-quality corpus."""
import argparse
from pathlib import Path
from prepare import digest, write_json


def create(output):
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    starts = ["나는 아침에", "우리는 주말에", "여행자는 오후에", "친구와 함께", "가족은 휴일에", "혼자 쉬는 날에는"]
    activities = ["숲을 천천히 걷는다", "책을 읽으며 생각을 정리한다", "풍경을 바라본다", "따뜻한 차를 마신다",
                  "새로운 이야기를 나눈다", "그림을 감상한다", "음식을 나누어 먹는다", "일정을 가볍게 정한다"]
    endings = ["무리한 일정 대신 쉬는 시간을 둔다.", "취향을 서로 이야기하고 다음 목적지를 고른다.",
               "날씨와 이동 조건을 확인한 뒤 계획을 조정한다.", "마음에 드는 순간을 기록한다."]
    text = "\n".join(f"{start} {activity}. {ending}" for start in starts for activity in activities for ending in endings)
    path = output / "synthetic.txt"
    path.write_text((text + "\n") * 20, encoding="utf-8")
    write_json(output / "corpus-review.json", {"rightsApproved": True, "reviewer": "Codex: original synthetic benchmark text",
               "sourceTerms": ["AI-generated original sentences; no external corpus. Benchmark only."],
               "sha256": digest(path), "productionCorpus": False})
    return path


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    print(create(args.output))
