# JARVIS-LLM v1

A from-scratch, small decoder-only Transformer language-model learning project for English, Tamil, and Tanglish.

## Training philosophy
- Model weights start from random initialization; no pretrained model is loaded.
- A UTF-8 byte-level tokenizer is used initially so English, Tamil Unicode, and Romanized Tamil (Tanglish) are representable without an external pretrained tokenizer.
- The first milestone is a tiny educational model, not a ChatGPT-scale assistant.
- Training data must be legally obtained, appropriately licensed, deduplicated, and checked for personal or sensitive information.

## Project layout
- config.py: small-model training settings
- tokenizer.py: UTF-8 byte-level tokenizer
- model.py: decoder-only causal Transformer
- train.py: next-token training loop
- generate.py: text generation from a trained checkpoint
- data/README.md: dataset preparation guidance

## Run
Install dependencies with: pip install -r requirements.txt
Place a UTF-8 plain-text corpus at data/train.txt, then run: python train.py
Generate text with: python generate.py --prompt "Vanakkam! How are you?"

The starter configuration is intentionally tiny and intended for learning/debugging. Free GPU availability and session limits vary.

## Important limitations
- Byte-level tokenization has 256 possible byte values and supports Tamil Unicode, but is less compute-efficient than a trained subword tokenizer.
- A small model trained on a small corpus will produce weak, repetitive, or incoherent text. It will not automatically become a capable assistant.
- This repository does not include training data or pretrained weights.
- Keep API keys and private data out of this repository.

## Roadmap
1. Prepare and validate a licensed English + Tamil + Tanglish corpus.
2. Train the baseline and record loss.
3. Evaluate each language separately and inspect samples.
4. Improve data quality, tokenizer efficiency, and model size as compute permits.
5. Add instruction tuning only after a reliable base model exists.