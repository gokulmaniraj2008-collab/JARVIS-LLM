# JARVIS assistant features

## Run the local assistant

Install the base requirements and train a checkpoint first:

```bash
pip install -r requirements.txt
python train.py
python assistant.py
```

The assistant shell currently supports:
- Local SQLite notes: `/remember your note`, `/memory`, `/memory keyword`, `/forget 1`.
- Safe basic arithmetic: `/calc (12 + 8) * 3`.
- Optional web search: install `pip install -r requirements-search.txt`, then use `/search latest Tamil NLP research`.
- Text generation from `checkpoints/latest.pt`.

Set `JARVIS_MEMORY_DB` to change the local SQLite database path.

## Important limits

The current randomly initialized byte-level Transformer is a tiny educational model. It does not yet reliably understand questions, reason, or follow instructions. The memory feature stores notes but does not automatically learn them into model weights. Web search is an optional external tool and needs internet access. Search results must be checked before relying on them.

Speech input/output needs a microphone-capable client and speech engine. Android screen reading and control require a separate Android app with explicit Accessibility permission and user-visible safeguards; this Python repository does not silently control a phone.

## Planned implementation sequence

1. Add a tested assistant API and conversation/session handling.
2. Add document retrieval (RAG) with source references.
3. Add speech UI (speech-to-text and text-to-speech).
4. Build an Android client with opt-in Accessibility actions, confirmation for sensitive actions, and a stop control.
5. Improve the base model: larger licensed corpora, subword tokenizer, checkpoint resume, longer-context training, and rigorous evaluations.

No paid AI API is required for the from-scratch training path. Free hosted GPU availability is not guaranteed.
