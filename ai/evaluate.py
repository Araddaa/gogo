"""Compare serving-path predictions and explicit human ratings. Missing evidence never passes release."""
import argparse
import json
import math
from collections import defaultdict
from pathlib import Path
from prepare import read_rows, write_json

VARIANTS = ("rules", "base", "lora", "q4")


def evaluate(catalog_path, cases_path, prediction_paths, ratings_path=None):
    catalog = json.loads(Path(catalog_path).read_text(encoding="utf-8"))
    places = {p["placeId"]: p for p in catalog["places"]}
    cases = {c["caseId"]: c for c in read_rows(cases_path) if c["task"] == "proposal"}
    ratings = {(r["variant"], r["caseId"]): r for r in read_rows(ratings_path)} if ratings_path else {}
    variants = defaultdict(dict)
    for path in prediction_paths:
        for row in read_rows(path):
            key = row["caseId"]
            if key not in cases or key in variants[row["variant"]]:
                raise ValueError("Unknown or duplicate prediction case")
            variants[row["variant"]][key] = row
    reports = {}
    for variant, predictions in variants.items():
        correct, proposed, resolved, violations, fallbacks, model_used, target_hits, target_cases = 0, 0, 0, 0, 0, 0, 0, 0
        quality, semantic, elapsed = [], [], []
        reviewed = 0
        for key, row in predictions.items():
            case, result = cases[key], row["result"]
            slm = result["gameSummary"].get("slm", {})
            expected = [(c["cardId"], c["position"], c["reversed"]) for c in case["input"]["cards"]]
            actual = [(c.get("cardId"), c.get("position"), c.get("reversed")) for c in slm.get("cardReadings", [])]
            correct += actual == expected
            proposed += slm.get("proposedCount", 0)
            resolved += slm.get("resolvedCount", 0)
            fallbacks += bool(slm.get("fallback", True))
            model_used += slm.get("generationMode") in ("MODEL", "MIXED")
            targets = set(case.get("targetPlaceIds", []))
            if targets:
                target_cases += 1
                target_hits += bool(targets & {p["placeId"] for p in result["candidates"]})
            condition = case["input"]["tripCondition"]
            for candidate in result["candidates"]:
                place = places.get(candidate["placeId"])
                facts_match = place and all(candidate.get(field) == place.get(field) for field in
                    ("name", "address", "regionId", "regionName", "provinceCode", "provinceName", "themes", "latitude", "longitude"))
                respects_area = (not condition.get("provinceCode") or candidate["provinceCode"] == condition["provinceCode"])
                respects_area &= candidate["regionId"] not in condition.get("excludedRegionIds", [])
                respects_area &= candidate["provinceCode"] not in condition.get("excludedProvinceCodes", [])
                respects_theme = not condition.get("theme") or condition["theme"] in candidate["themes"]
                respects_area &= not case["input"].get("requestedRegionId") or candidate["regionId"] == case["input"]["requestedRegionId"]
                violations += not (facts_match and respects_area and respects_theme)
            elapsed.append(row["elapsedMs"])
            rating = ratings.get((variant, key), {})
            if rating.get("reviewed") is True and rating.get("reviewer", "").strip():
                scores = [rating.get(field) for field in ("naturalness", "coherence", "recommendationFit")]
                if not all(type(score) in (int, float) and 1 <= score <= 5 for score in scores) or type(rating.get("cardMeaningCorrect")) is not bool:
                    raise ValueError("Human ratings need three scores 1..5 and cardMeaningCorrect boolean")
                quality.append(sum(scores) / 3)
                semantic.append(rating["cardMeaningCorrect"])
                violations += rating.get("unverifiedClaim") is not False
                reviewed += 1
        n = len(predictions)
        complete = set(predictions) == set(cases) and n > 0
        reports[variant] = {"cases": n, "complete": complete, "humanReviewed": reviewed,
            "cardMetadataAccuracy": correct / n if n else None,
            "cardMeaningAccuracy": sum(semantic) / len(semantic) if semantic else None,
            "humanQualityMean": sum(quality) / len(quality) if quality else None,
            "directDbMatchRate": resolved / proposed if proposed else None,
            "proposedCount": proposed, "resolvedCount": resolved, "displayViolations": violations,
            "fallbackRate": fallbacks / n if n else None,
            "modelUsedRate": model_used / n if n else None,
            "targetHitRate": target_hits / target_cases if target_cases else None,
            "p95Ms": sorted(elapsed)[max(0, math.ceil(n * .95)-1)] if n else None}
    reasons = []
    if not cases:
        reasons.append("No fixed proposal test cases")
    for variant in VARIANTS:
        if variant not in reports or not reports[variant]["complete"]:
            reasons.append(f"Missing complete {variant} evaluation")
    for variant in ("base", "lora", "q4"):
        report = reports.get(variant)
        if not report:
            continue
        if report["humanReviewed"] != len(cases):
            reasons.append(f"{variant}: human review incomplete")
        if variant in ("lora", "q4"):
            for field, minimum in (("cardMetadataAccuracy", .95), ("cardMeaningAccuracy", .95), ("humanQualityMean", 4), ("directDbMatchRate", .8)):
                if report[field] is None or report[field] < minimum:
                    reasons.append(f"{variant}: {field} below target or unmeasured")
            if report["displayViolations"] or report["p95Ms"] is None or report["p95Ms"] > 30000:
                reasons.append(f"{variant}: grounding/latency target failed")
            if report["modelUsedRate"] is None or report["modelUsedRate"] < .8:
                reasons.append(f"{variant}: mostly rules fallback; model quality not established")
    base, lora = reports.get("base", {}), reports.get("lora", {})
    if base.get("humanQualityMean") is None or lora.get("humanQualityMean") is None or lora["humanQualityMean"] <= base["humanQualityMean"]:
        reasons.append("Human evaluation has not established improvement over the base model")
    return {"releaseEligible": not reasons, "blockingReasons": reasons, "variants": reports,
            "note": "Metadata accuracy alone does not measure semantic tarot correctness."}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", required=True)
    parser.add_argument("--cases", required=True)
    parser.add_argument("--predictions", nargs="+", required=True)
    parser.add_argument("--ratings")
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    report = evaluate(args.catalog, args.cases, args.predictions, args.ratings)
    write_json(args.output, report)
    print(json.dumps(report, ensure_ascii=False, indent=2))
