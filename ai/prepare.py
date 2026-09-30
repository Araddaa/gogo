"""Create reproducible, explicitly UNREVIEWED training drafts from a read-only gogo export."""
import argparse
import hashlib
import json
import random
from collections import Counter, defaultdict
from pathlib import Path

POSITIONS = ["떠나는 마음", "여행의 모습", "만나게 될 곳"]


def digest(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def write_json(path, value):
    Path(path).write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def write_rows(path, rows):
    Path(path).write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows), encoding="utf-8")


def read_rows(path):
    return [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]


def meaning_key(card):
    return f"{card['cardId']}:{int(card['reversed'])}"


def group_key(cards):
    # Rewordings, task changes, and permutations of the same oriented cards stay together.
    return "/".join(sorted(meaning_key(card) for card in cards))


def split_for(key):
    bucket = int(hashlib.sha256(key.encode()).hexdigest()[:8], 16) % 10
    return "train" if bucket < 8 else "validation" if bucket == 8 else "test"


def held_out(place):
    return int(hashlib.sha256(f"{place['sourceCode']}:{place['externalId']}".encode()).hexdigest()[:8], 16) % 10 == 0


def messages(system, request, response):
    return [{"role": "system", "content": system},
            {"role": "user", "content": json.dumps(request, ensure_ascii=False)},
            {"role": "assistant", "content": json.dumps(response, ensure_ascii=False)}]


def prepare(catalog_path, output, count=3000, seed=20260930):
    if count < 156:
        raise ValueError("At least 156 examples are needed for meaning coverage")
    catalog = json.loads(Path(catalog_path).read_text(encoding="utf-8-sig"))
    meanings, places = catalog["meanings"], catalog["places"]
    if len(meanings) != 156 or len({meaning_key(c) for c in meanings}) != 156:
        raise ValueError("Expected 78 cards in both directions")
    if not places:
        raise ValueError("Export eligible DB places with --with-places first; do not invent them")
    output = Path(output)
    if (output / "review.json").exists():
        raise ValueError("Review exists: use a fresh output directory to avoid stale approvals")
    output.mkdir(parents=True, exist_ok=True)
    rng = random.Random(seed)
    splits = {name: [] for name in ("train", "validation", "test")}
    held = [p for p in places if held_out(p)]
    pools = {"train": [p for p in places if not held_out(p)], "validation": places, "test": places}
    by_region, by_province, name_counts = {}, {}, {}
    for split, pool in pools.items():
        by_region[split], by_province[split] = defaultdict(list), defaultdict(list)
        for p in pool:
            by_region[split][p["regionId"]].append(p)
            by_province[split][p["provinceCode"]].append(p)
        name_counts[split] = {region: Counter(p["name"].replace(" ", "") for p in rows) for region, rows in by_region[split].items()}
    regions = list({(p["provinceName"], p["regionName"]) for p in places})
    regions.sort()
    for index in range(count):
        cards = [dict(meanings[index % 156])]
        cards += [dict(c) for c in rng.sample([c for c in meanings if c["cardId"] != cards[0]["cardId"]], 2)]
        if cards[1]["cardId"] == cards[2]["cardId"]:
            cards[2] = dict(next(c for c in meanings if c["cardId"] not in {cards[0]["cardId"], cards[1]["cardId"]}))
        for card, position in zip(cards, POSITIONS):
            card["position"] = position
        task = ("proposal", "reasons", "meaning")[(index // 156) % 3]
        group = meaning_key(cards[0]) if task == "meaning" else group_key(cards)
        split = split_for(group)
        if not pools[split]:
            raise ValueError("No non-held-out training places")
        codes = sorted(by_province[split])
        first = rng.choice(by_province[split][codes[index % len(codes)]])
        matching = by_region[split][first["regionId"]]
        themes = list(cards[2]["themes"][:2])
        if len(themes) != 2:
            raise ValueError("Expected two themes per meaning")
        selected = [p for p in matching if set(p["themes"]) & set(themes)]
        # Avoid teaching ambiguous names even when tags differ.
        selected = [p for p in selected if name_counts[split][first["regionId"]][p["name"].replace(" ", "")] == 1][:3]
        request = {"cards": cards, "tripCondition": {"provinceCode": first["provinceCode"]},
                   "preferences": {}, "allowedThemes": list(catalog["themes"]),
                   "allowedRegions": [{"provinceName": a, "regionName": b} for a, b in regions if a == first["provinceName"]]}
        response = {"cardReadings": [{k: c[k] for k in ("cardId", "position", "reversed")} | {"text": c["meaning"]} for c in cards],
                    "overallReading": " ".join(c["meaning"] for c in cards), "themes": themes,
                    "region": {"provinceName": first["provinceName"], "regionName": first["regionName"]},
                    "places": [{"name": p["name"]} for p in selected]}
        target_places = selected
        if task == "proposal":
            chat = messages(catalog["proposePrompt"], request, response)
        elif task == "reasons":
            grounds = [{k: p[k] for k in ("placeId", "name", "address", "themes")} for p in selected]
            reasons = []
            for place in selected:
                bridge = next(((c, t) for c in cards for t in c["themes"] if t in place["themes"]), None)
                if bridge:
                    reasons.append({"placeId": place["placeId"], "cardId": bridge[0]["cardId"], "theme": bridge[1]})
            chat = messages(catalog["reasonsPrompt"], {"cards": cards, "places": grounds}, {"reasons": reasons})
        else:
            target_places = []
            chat = messages("카드의 방향과 상징을 근거로 한국어 여행 제안을 쓰세요. 미래를 확정하지 마세요.",
                            {"card": cards[0]}, {"cardId": cards[0]["cardId"], "reversed": cards[0]["reversed"], "text": cards[0]["meaning"]})
        splits[split].append({"caseId": f"draft-{index:05d}", "groupId": group, "task": task,
                              "reviewed": False, "messages": chat, "input": request, "expected": response,
                              "targetPlaceIds": [p["placeId"] for p in target_places],
                              "sourceReferences": [{"sourceCode": p["sourceCode"], "externalId": p["externalId"]} for p in target_places]})
    for split, rows in splits.items():
        write_rows(output / f"{split}.jsonl", rows)
    write_json(output / "meanings-review.json", [{**c, "reviewed": False} for c in meanings])
    # Explicit held-out place evaluation; never consumed by the trainer.
    write_rows(output / "held-out-places.jsonl", held)
    cold_start = []
    for index, place in enumerate(held[:200]):
        relevant = [c for c in meanings if set(c["themes"]) & set(place["themes"])]
        anchor = relevant[index % len(relevant)]
        others = [c for c in meanings if c["cardId"] != anchor["cardId"]]
        cards = [dict(others[0]), dict(next(c for c in others if c["cardId"] != others[0]["cardId"])), dict(anchor)]
        for card, position in zip(cards, POSITIONS):
            card["position"] = position
        cold_start.append({"caseId": f"heldout-{index:05d}", "task": "proposal", "reviewed": False,
            "groupId": group_key(cards), "input": {"cards": cards, "tripCondition": {"provinceCode": place["provinceCode"]},
            "preferences": {}, "requestedRegionId": place["regionId"]}, "targetPlaceIds": [place["placeId"]]})
    write_rows(output / "held-out-cases.jsonl", cold_start)
    manifest = {"schemaVersion": "TAROT-SLM-DATA-V1", "status": "DRAFT_UNREVIEWED", "seed": seed,
                "catalogSha256": digest(catalog_path), "promptVersion": catalog["promptVersion"],
                "counts": {name: len(rows) for name, rows in splits.items()},
                "splitSha256": {name: digest(output / f"{name}.jsonl") for name in splits},
                "heldOutPlaceCount": len(held), "heldOutCaseCount": len(cold_start), "meaningCount": len(meanings),
                "notes": "Template drafts are not human labels and do not establish model quality."}
    write_json(output / "manifest.json", manifest)
    review_path = output / "review.json"
    write_json(review_path, {"reviewer": "", "rightsApproved": False, "sourceTerms": [],
                            "catalogSha256": manifest["catalogSha256"], "splitSha256": manifest["splitSha256"],
                            "approvedMeaningKeys": [], "approvedCaseIds": []})
    return manifest


def reviewed_rows(directory, split):
    directory = Path(directory)
    manifest = json.loads((directory / "manifest.json").read_text(encoding="utf-8"))
    review = json.loads((directory / "review.json").read_text(encoding="utf-8"))
    meanings = json.loads((directory / "meanings-review.json").read_text(encoding="utf-8"))
    if (not review.get("reviewer", "").strip() or review.get("rightsApproved") is not True or not review.get("sourceTerms")
            or review.get("catalogSha256") != manifest["catalogSha256"]
            or review.get("splitSha256") != manifest["splitSha256"]
            or set(review.get("approvedMeaningKeys", [])) != {meaning_key(c) for c in meanings}):
        raise ValueError("Source rights and all 156 meanings must be human reviewed before training")
    if digest(directory / f"{split}.jsonl") != manifest["splitSha256"][split]:
        raise ValueError("Dataset changed since review")
    approved = set(review["approvedCaseIds"])
    rows = [row for row in read_rows(directory / f"{split}.jsonl") if row["caseId"] in approved]
    if not rows:
        raise ValueError(f"No human-reviewed {split} examples")
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--count", type=int, default=3000)
    args = parser.parse_args()
    print(json.dumps(prepare(args.catalog, args.output, args.count), ensure_ascii=False, indent=2))
