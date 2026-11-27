# Dataset preparation

Read [SOURCES.md](SOURCES.md) before collecting data. Put separate UTF-8 text files somewhere outside Git (for example, upload them in Colab):
- English sentences: `english.txt`
- Tamil-script sentences: `tamil.txt`
- Romanized Tamil / Tanglish sentences: `tanglish.txt`

First validate the three labelled files (this catches invalid UTF-8, obvious script mismatches, duplicates, and some email/phone/secret patterns):\n\n```bash\npython data/validate_dataset.py --english english.txt --tamil tamil.txt --tanglish tanglish.txt\n```\n\nThis is only a basic check, not a language detector or complete privacy/licence audit; manually inspect flagged and unflagged data.\n\nRun from the repository root:

```bash
python data/prepare_dataset.py --english english.txt --tamil tamil.txt --tanglish tanglish.txt \
  --english-source "your source name or URL" --english-license "verified licence ID" \
  --tamil-source "your source name or URL" --tamil-license "verified licence ID" \
  --tanglish-source "your source name or URL" --tanglish-license "your own original text"
```

The script normalizes Unicode to NFC, cleans whitespace, removes exact duplicate lines, samples a reproducible approximate 40/40/20 mix where data is available, shuffles the result, and writes:
- `data/train.txt` for the current training script
- `data/manifest.json` recording source names, licence declarations, and counts

**Important:** The script does not determine whether a line is English, Tamil, or Tanglish, and it does not verify licences or remove personal information. Keep each input file correctly labelled, inspect it before training, and never mark a licence as verified unless you have checked the original dataset card and its terms. Hugging Face recommends dataset cards that document language, licence, provenance, and responsible-use context: https://huggingface.co/docs/hub/datasets-cards

Do not include private conversations, credentials, personal information, or data you do not have permission to use. The generated corpus and manifest are ignored by Git to avoid accidentally publishing data.
