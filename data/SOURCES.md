# JARVIS-LLM v1 — dataset source register

This file records source decisions for the first English + Tamil + Tanglish corpus.
It is a source register, not a claim that a complete training corpus has been downloaded.

## Current decisions

| Language | Initial source plan | Licence / status | Decision |
|---|---|---|---|
| Tamil script | AI4Bharat IndicCorpV2 Tamil subset | Dataset card states CC-0 | Approved as a candidate source; download only a manageable subset and retain attribution/citation metadata. |
| English | Original text written by the project owner, plus separately audited open datasets | Not yet selected | Pending; do not import random web text. |
| Tanglish | Original Romanized-Tamil examples written or explicitly contributed for this project | Original contributions; permission must be recorded | Pending collection; do not scrape social media or private chats. |

## Tamil source details

- Dataset: [ai4bharat/IndicCorpV2](https://huggingface.co/datasets/ai4bharat/IndicCorpV2)
- Dataset card: the maintainers state that datasets created as part of the work are released under CC-0; cite the ACL 2023 paper listed on the dataset card.
- Tamil file: [data/ta.txt](https://huggingface.co/datasets/ai4bharat/IndicCorpV2/blob/main/data/ta.txt)
- Size warning: the repository lists the Tamil text file at approximately 11.8 GB. This is too large for our first phone/free-compute milestone; use a carefully sampled subset rather than attempting a full download.
- Before ingestion: record the exact dataset revision, file checksum if available, retrieval date, selected byte/line range or sampling method, and source citation in the generated manifest.

A smaller third-party Tamil corpus, [mozhi-ai/tamil-corpus](https://huggingface.co/datasets/mozhi-ai/tamil-corpus), displays a dataset-level CC-BY-SA-4.0 licence and includes row-level source/licence metadata with multiple licence values. Do not treat the entire corpus as CC-0. It may only be considered later after reviewing the individual row provenance and the dataset's share-alike obligations.

## English and Tanglish collection rules

1. Prefer text written by the project owner or contributors who explicitly grant permission for JARVIS-LLM training.
2. For external datasets, inspect the dataset card and the underlying source terms; record the exact licence identifier and attribution requirements.
3. Exclude non-commercial-only sources, unclear licences, scraped private conversations, copyrighted books/articles without permission, credentials, and personal/sensitive information.
4. Keep raw inputs and generated corpus files out of Git. Commit only code, documentation, and non-sensitive aggregate statistics.
5. Keep evaluation examples separate from training data to reduce accidental memorization and misleading evaluation.

## Initial corpus target

For the first tiny-model experiment, target a small, clean pilot corpus rather than a massive download:
- English: 1,000–5,000 original or verified open sentences.
- Tamil: 1,000–5,000 original or verified CC-0 sentences.
- Tanglish: 1,000–5,000 original or explicitly permitted examples.

These are learning milestones, not enough data for a capable general-purpose assistant. The 40% English / 40% Tamil / 20% Tanglish ratio in the preparation script is a provisional sampling target and may be revised after inspecting real source availability.

## Required provenance for every input

For each language file, record:
- source name and canonical URL;
- exact licence identifier and a link to its terms;
- dataset version/revision and retrieval date;
- whether attribution or share-alike terms apply;
- any filters, sampling, normalization, and exclusions.

Do not mark a licence as verified based only on a third-party summary. Check the original source card and licence before using the data.
