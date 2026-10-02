import copy
import json
import tempfile
import unittest
from pathlib import Path
from prepare import prepare, read_rows, reviewed_rows, meaning_key, write_json
from evaluate import evaluate
from train import encoded_examples


def catalog():
    meanings = [{"cardId": f"M{i:02d}", "name": f"테스트 카드{i}", "reversed": reversed,
                 "keyword": "시험 상징", "meaning": "자연에서 쉬어가는 여행을 제안해요.", "themes": ["NATURE", "RELAX"]}
                for i in range(78) for reversed in (False, True)]
    places = [{"placeId": i, "regionId": i % 3, "provinceCode": "26", "provinceName": "부산", "regionName": f"테스트 구{i % 3}",
               "name": f"테스트 장소{i}", "address": f"시험 주소{i}", "themes": ["NATURE", "RELAX"],
               "latitude": 35.1, "longitude": 129.1, "sourceCode": "TEST", "externalId": str(i)} for i in range(1, 60)]
    return {"meanings": meanings, "places": places, "proposePrompt": "테스트 지시", "reasonsPrompt": "시험 이유", "promptVersion": "TEST", "themes": {"NATURE": "자연", "RELAX": "휴식"}}


class PipelineTest(unittest.TestCase):
    def test_reproducibility_group_isolation_holdout_and_review_gate(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            write_json(root / "catalog.json", catalog())
            first = prepare(root / "catalog.json", root / "one", 3000)
            second = prepare(root / "catalog.json", root / "two", 3000)
            self.assertEqual(first, second)
            self.assertEqual(sum(first["counts"].values()), 3000)
            rows = {name: read_rows(root / "one" / f"{name}.jsonl") for name in ("train", "validation", "test")}
            groups = {name: {r["groupId"] for r in values} for name, values in rows.items()}
            self.assertFalse(groups["train"] & groups["test"])
            self.assertFalse(groups["train"] & groups["validation"])
            self.assertFalse(groups["validation"] & groups["test"])
            held = {p["placeId"] for p in read_rows(root / "one" / "held-out-places.jsonl")}
            self.assertTrue(held)
            cold = read_rows(root / "one" / "held-out-cases.jsonl")
            self.assertEqual(len(held), len(cold))
            self.assertTrue({p for row in cold for p in row["targetPlaceIds"]} <= held)
            self.assertFalse(held & {p for row in rows["train"] for p in row["targetPlaceIds"]})
            self.assertEqual(156, len({meaning_key(row["input"]["cards"][0]) for values in rows.values() for row in values if row["task"] == "meaning"}))
            with self.assertRaisesRegex(ValueError, "human reviewed"):
                reviewed_rows(root / "one", "train")
            with self.assertRaisesRegex(ValueError, "Review exists"):
                prepare(root / "catalog.json", root / "one", 3000)

    def test_review_cannot_survive_dataset_edits(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            write_json(root / "catalog.json", catalog())
            manifest = prepare(root / "catalog.json", root / "data", 156)
            row = read_rows(root / "data" / "train.jsonl")[0]
            review = {"reviewer": "test fixture only", "rightsApproved": True, "sourceTerms": ["synthetic test fixtures"],
                      "catalogSha256": manifest["catalogSha256"], "splitSha256": manifest["splitSha256"],
                      "approvedMeaningKeys": [meaning_key(c) for c in catalog()["meanings"]], "approvedCaseIds": [row["caseId"]]}
            write_json(root / "data" / "review.json", review)
            self.assertEqual(1, len(reviewed_rows(root / "data", "train")))
            with (root / "data" / "train.jsonl").open("a", encoding="utf-8") as stream:
                stream.write("\n")
            with self.assertRaisesRegex(ValueError, "changed since review"):
                reviewed_rows(root / "data", "train")

    def test_missing_model_and_human_evidence_cannot_pass_release(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            write_json(root / "catalog.json", catalog())
            prepare(root / "catalog.json", root / "data", 156)
            (root / "predictions.jsonl").write_text("", encoding="utf-8")
            report = evaluate(root / "catalog.json", root / "data" / "test.jsonl", [root / "predictions.jsonl"])
            self.assertFalse(report["releaseEligible"])
            self.assertIn("Missing complete q4 evaluation", report["blockingReasons"])

    def test_labels_mask_prompt_and_never_silently_truncate(self):
        class Tokenizer:
            def apply_chat_template(self, chat, **kwargs):
                return [1, 2, 3] if len(chat) == 2 else [1, 2, 3, 4, 5]
        rows = [{"caseId": "fixture", "messages": [{}, {}, {}]}]
        encoded = encoded_examples(rows, Tokenizer(), 5)
        self.assertEqual([-100, -100, -100, 4, 5], encoded[0]["labels"])
        with self.assertRaisesRegex(ValueError, "do not silently truncate"):
            encoded_examples(rows, Tokenizer(), 4)

    def test_complete_grounded_human_evaluation_can_pass_and_fallback_cannot(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            data = catalog()
            write_json(root / "catalog.json", data)
            prepare(root / "catalog.json", root / "data", 156)
            cases = [r for r in read_rows(root / "data" / "test.jsonl") if r["task"] == "proposal"]
            paths, ratings = [], []
            for variant in ("rules", "base", "lora", "q4"):
                predictions = []
                for case in cases:
                    cards = case["input"]["cards"]
                    candidate = data["places"][0]
                    result = {"candidates": [candidate], "gameSummary": {"slm": {
                        "cardReadings": [{k: c[k] for k in ("cardId", "position", "reversed")} for c in cards],
                        "generationMode": "RULES" if variant == "rules" else "MODEL", "fallback": variant == "rules",
                        "proposedCount": 3, "resolvedCount": 3}}}
                    predictions.append({"caseId": case["caseId"], "variant": variant, "elapsedMs": 500, "result": result})
                    score = 3 if variant == "base" else 5
                    ratings.append({"caseId": case["caseId"], "variant": variant, "reviewer": "synthetic test fixture",
                        "reviewed": True, "naturalness": score, "coherence": score, "recommendationFit": score,
                        "cardMeaningCorrect": True, "unverifiedClaim": False})
                path = root / f"{variant}.jsonl"
                from prepare import write_rows
                write_rows(path, predictions)
                paths.append(path)
            write_rows(root / "ratings.jsonl", ratings)
            self.assertTrue(evaluate(root / "catalog.json", root / "data" / "test.jsonl", paths, root / "ratings.jsonl")["releaseEligible"])
            q4 = read_rows(paths[-1])
            for row in q4:
                row["result"]["gameSummary"]["slm"]["generationMode"] = "RULES"
            write_rows(paths[-1], q4)
            self.assertFalse(evaluate(root / "catalog.json", root / "data" / "test.jsonl", paths, root / "ratings.jsonl")["releaseEligible"])


if __name__ == "__main__":
    unittest.main()
