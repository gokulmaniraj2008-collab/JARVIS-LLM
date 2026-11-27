"""Validate labelled JARVIS-LLM corpus inputs before preparation.

This is a conservative quality/safety check, not a perfect language detector or
PII scanner. Review flagged lines manually; never assume an unflagged corpus is safe.
"""
from __future__ import annotations

import argparse
import re
import sys
import unicodedata
from pathlib import Path

LANGUAGES = ("english", "tamil", "tanglish")
EMAIL = re.compile(r"\b[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}\b")
URL = re.compile(r"https?://\S+", re.I)
PHONE = re.compile(r"(?<!\w)(?:\+?\d[\d ()-]{7,}\d)(?!\w)")
SECRET = re.compile(r"(?i)\b(?:api[_ -]?key|secret|password|token)\s*[:=]\s*\S+")


def script_counts(text: str) -> tuple[int, int, int]:
    tamil = latin = other = 0
    for char in text:
        name = unicodedata.name(char, "")
        if "TAMIL" in name:
            tamil += 1
        elif "LATIN" in name:
            latin += 1
        elif char.isalpha():
            other += 1
    return tamil, latin, other


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    for lang in LANGUAGES:
        parser.add_argument(f"--{lang}", help=f"UTF-8 input file labelled {lang}")
    parser.add_argument("--min-lines", type=int, default=1)
    args = parser.parse_args()

    failed = False
    total = 0
    for lang in LANGUAGES:
        filename = getattr(args, lang)
        if not filename:
            print(f"{lang}: NOT PROVIDED")
            continue
        path = Path(filename)
        if not path.is_file():
            print(f"ERROR {lang}: file not found: {path}")
            failed = True
            continue
        try:
            raw_lines = path.read_text(encoding="utf-8-sig").splitlines()
        except UnicodeDecodeError as exc:
            print(f"ERROR {lang}: invalid UTF-8: {exc}")
            failed = True
            continue

        lines = [unicodedata.normalize("NFC", line).strip() for line in raw_lines]
        lines = [line for line in lines if len(line) >= 2]
        total += len(lines)
        if len(lines) < args.min_lines:
            print(f"ERROR {lang}: only {len(lines)} usable lines; minimum is {args.min_lines}")
            failed = True
        unique = len(set(line.casefold() for line in lines))
        duplicates = len(lines) - unique
        flagged = []
        for number, line in enumerate(lines, 1):
            if EMAIL.search(line) or PHONE.search(line) or SECRET.search(line):
                flagged.append(number)
        tamil_chars, latin_chars, other_chars = script_counts("\n".join(lines))
        print(
            f"{lang}: lines={len(lines)}, unique={unique}, duplicates={duplicates}, "
            f"Tamil letters={tamil_chars}, Latin letters={latin_chars}, other letters={other_chars}"
        )
        if flagged:
            print(f"  REVIEW REQUIRED: possible email/phone/secret patterns at cleaned line(s): {flagged[:20]}")
            failed = True
        if lang == "tamil" and tamil_chars == 0 and lines:
            print("  REVIEW REQUIRED: no Tamil-script letters detected.")
            failed = True
        if lang in ("english", "tanglish") and latin_chars == 0 and lines:
            print("  REVIEW REQUIRED: no Latin-script letters detected.")
            failed = True

    print(f"Total usable lines across supplied files: {total}")
    print("WARNING: manual review is still required for privacy, copyright, source licence, and language quality.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
