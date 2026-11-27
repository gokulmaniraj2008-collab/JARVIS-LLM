"""Prepare a deduplicated, balanced plain-text corpus for JARVIS-LLM.

Inputs are separate UTF-8 files. Language labels are supplied by the user;
this script does not guess whether a sentence is Tamil or Tanglish.
"""
from __future__ import annotations

import argparse
import json
import random
import re
import unicodedata
from collections import Counter
from pathlib import Path


LANGUAGES = ("english", "tamil", "tanglish")


def read_lines(path: str | None) -> list[str]:
    if not path:
        return []
    text = Path(path).read_text(encoding="utf-8-sig")
    cleaned = []
    seen = set()
    for raw in text.splitlines():
        line = unicodedata.normalize("NFC", raw)
        line = re.sub(r"\\s+", " ", line).strip()
        if len(line) < 2:
            continue
        key = line.casefold()
        if key in seen:
            continue
        seen.add(key)
        cleaned.append(line)
    return cleaned


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    for language in LANGUAGES:
        parser.add_argument(f"--{language}", help=f"UTF-8 text file for {language}")
        parser.add_argument(f"--{language}-source", default="user-provided",
                            help="Dataset/source name or URL for manifest")
        parser.add_argument(f"--{language}-license", default="UNVERIFIED",
                            help="Exact licence identifier or UNVERIFIED")
    parser.add_argument("--output", default="data/train.txt")
    parser.add_argument("--manifest", default="data/manifest.json")
    parser.add_argument("--english-ratio", type=float, default=0.40)
    parser.add_argument("--tamil-ratio", type=float, default=0.40)
    parser.add_argument("--tanglish-ratio", type=float, default=0.20)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    ratios = {
        "english": args.english_ratio,
        "tamil": args.tamil_ratio,
        "tanglish": args.tanglish_ratio,
    }
    if any(value < 0 for value in ratios.values()) or abs(sum(ratios.values()) - 1.0) > 1e-6:
        parser.error("Language ratios must be non-negative and add up to 1.0.")

    rng = random.Random(args.seed)
    pools = {lang: read_lines(getattr(args, lang)) for lang in LANGUAGES}
    available = {lang: rows for lang, rows in pools.items() if rows and ratios[lang] > 0}
    if not available:
        parser.error("Provide at least one non-empty language input file.")

    # Build a deterministic, approximately ratio-balanced corpus without
    # duplicating examples or inventing data for missing languages.
    active_total = sum(ratios[lang] for lang in available)
    normalized = {lang: ratios[lang] / active_total for lang in available}
    target_size = min(len(available[lang]) / normalized[lang] for lang in available)
    target_size = int(target_size)
    selected: dict[str, list[str]] = {}
    for lang, rows in available.items():
        count = min(len(rows), int(target_size * normalized[lang]))
        shuffled = rows[:]
        rng.shuffle(shuffled)
        selected[lang] = shuffled[:count]

    # Shuffle the final corpus so batches do not contain long single-language runs.
    combined = [(lang, line) for lang, rows in selected.items() for line in rows]
    rng.shuffle(combined)
    output_path = Path(args.output)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text("\n".join(line for _, line in combined) + "\n", encoding="utf-8")

    manifest = {
        "project": "JARVIS-LLM v1",
        "seed": args.seed,
        "output": str(output_path),
        "total_examples": len(combined),
        "language_counts": dict(Counter(lang for lang, _ in combined)),
        "sources": {
            lang: {
                "input": getattr(args, lang),
                "source": getattr(args, f"{lang}_source"),
                "license": getattr(args, f"{lang}_license"),
                "cleaned_unique_examples": len(pools[lang]),
                "selected_examples": len(selected.get(lang, [])),
            }
            for lang in LANGUAGES
        },
        "notes": [
            "Language labels are user-supplied; this script does not perform language identification.",
            "UNVERIFIED means the dataset licence has not yet been checked; do not use it for training until verified.",
            "Review data for personal information, sensitive content, spam, and source-specific restrictions.",
            "Deduplication is exact after Unicode NFC normalization, whitespace cleanup, and case-folding."
        ],
    }
    manifest_path = Path(args.manifest)
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {len(combined):,} examples to {output_path}")
    print("Selected examples:", manifest["language_counts"])
    print(f"Manifest: {manifest_path}")
    if any(getattr(args, f"{lang}_license") == "UNVERIFIED" for lang in available):
        print("WARNING: at least one source licence is UNVERIFIED; verify rights before training.")


if __name__ == "__main__":
    main()
