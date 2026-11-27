# Dataset preparation

Put your training corpus in `data/train.txt` as UTF-8 text. It may contain English, Tamil script, and Tanglish (Tamil written in Latin characters). The byte tokenizer supports all three.

Before training:
- Use only text you have the right to use; follow each dataset's licence and terms.
- Remove personal information, private conversations, credentials, and sensitive records.
- Deduplicate repeated passages and remove corrupted or spam content.
- Keep a balanced mix of English, Tamil, and Tanglish; record the source and language proportions.
- Keep the corpus local; `data/*.txt` is ignored by Git so large/private datasets are not accidentally committed.

For a first smoke test, create a small `train.txt` yourself with a few paragraphs in each language. A tiny corpus is only for testing the pipeline, not for building a capable model.
