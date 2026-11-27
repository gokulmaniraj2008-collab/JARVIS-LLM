"""Create reproducible per-language train/validation files without leakage.

Example:
python data/split_dataset.py --english english.txt --tamil tamil.txt --tanglish tanglish.txt

Then pass data/split/train_*.txt to prepare_dataset.py and use
data/split/validation_*.txt with evaluate.py.
"""
import argparse
import random
import re
import unicodedata
from pathlib import Path

LANGUAGES = ("english", "tamil", "tanglish")


def clean_lines(path):
    text = Path(path).read_text(encoding="utf-8-sig")
    rows, seen = [], set()
    for raw in text.splitlines():
        line = re.sub(r"\\s+", " ", unicodedata.normalize("NFC", raw)).strip()
        key = line.casefold()
        if len(line) >= 2 and key not in seen:
            rows.append(line)
            seen.add(key)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for language in LANGUAGES:
        parser.add_argument(f"--{language}", required=True)
    parser.add_argument("--validation-ratio", type=float, default=0.10)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--output-dir", default="data/split")
    args = parser.parse_args()

    if not 0.05 <= args.validation_ratio <= 0.5:
        parser.error("--validation-ratio must be between 0.05 and 0.5")

    output = Path(args.output_dir)
    output.mkdir(parents=True, exist_ok=True)
    rng = random.Random(args.seed)

    for language in LANGUAGES:
        rows = clean_lines(getattr(args, language))
        if len(rows) < 2:
            parser.error(f"{language} needs at least 2 unique lines to split safely")
        rng.shuffle(rows)
        val_count = max(1, round(len(rows) * args.validation_ratio))
        val_rows = rows[:val_count]
        train_rows = rows[val_count:]
        (output / f"train_{language}.txt").write_text(
            "\n".join(train_rows) + "\n", encoding="utf-8"
        )
        (output / f"validation_{language}.txt").write_text(
            "\n".join(val_rows) + "\n", encoding="utf-8"
        )
        print(f"{language}: train={len(train_rows)} validation={len(val_rows)}")

    print(f"Split files written to {output}; keep validation files out of training.")


if __name__ == "__main__":
    main()
