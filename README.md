# JARVIS-LLM v1

JARVIS-LLM is a learning project with two related but separate parts:

1. A small language model built from scratch to experiment with English, Tamil, and Tanglish.
2. A native Android voice-control assistant that can interpret commands and perform a limited set of phone actions with user approval.

**Important:** The from-scratch language model is an educational starter, not the AI brain currently powering the phone assistant. When configured, Groq is a separate hosted command-interpreter provider; it does not train or supply the model weights.

## Project status

- The from-scratch decoder-only Transformer and byte-level tokenizer are an early learning baseline.
- The Cloudflare phone-relay foundation was merged in [PR #2](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/pull/2).
- The screen-aware Android assistant work is in [PR #1](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/pull/1); check its status before assuming those features are included in the main branch.
- Physical-device testing is still required. A successful APK build does not prove that every feature works on every Android phone.

## 1. From-scratch language model

### Training approach
- Model weights start from random initialization; no pretrained model is loaded.
- A UTF-8 byte-level tokenizer represents English, Tamil Unicode, and Romanized Tamil (Tanglish).
- The first milestone is a tiny educational decoder-only Transformer, not a ChatGPT-scale model.
- Training data must be legally obtained, appropriately licensed, deduplicated, and checked for personal or sensitive information.

### Project layout
- `config.py` — small-model training settings
- `tokenizer.py` — UTF-8 byte-level tokenizer
- `model.py` — decoder-only causal Transformer
- `train.py` — next-token training loop
- `generate.py` — text generation from a trained checkpoint
- `data/README.md` — dataset preparation guidance

### Train and generate
Install the model-training dependencies:

```bash
pip install -r requirements-training.txt
```

Prepare a UTF-8 corpus using the source, licensing, and validation guidance in `data/README.md`. Keep English, Tamil, and Tanglish validation files separate from the training corpus.

```bash
python train.py --data data/train.txt
python evaluate.py --english data/validation/english.txt --tamil data/validation/tamil.txt --tanglish data/validation/tanglish.txt
python generate.py --prompt "Vanakkam! How are you?"
```

The API's `requirements.txt` intentionally does not install PyTorch, keeping the training dependency out of the Vercel backend deployment.

### Limitations
- Byte-level tokenization supports Tamil Unicode but is less compute-efficient than a trained subword tokenizer.
- A tiny model trained on a small corpus may generate weak, repetitive, or incoherent text.
- This repository does not include a ready-made training corpus or pretrained model weights.
- Free GPU availability and session limits vary; larger training runs may not be practical on a phone alone.
- Never commit API keys, access tokens, private datasets, or personal information.

## 2. Native Android JARVIS voice-control app

The native Android application is under `android/` and is separate from the language-model training code. It uses Android speech recognition, a configured command-interpreter provider, and Android Accessibility permission for a limited set of phone-navigation actions.

### Phone-control foundation
The merged Cloudflare relay foundation includes:
- Device pairing and device-specific command routing.
- Device tokens and encrypted token storage on Android.
- Manual command polling and command-result reporting.
- Local approval and cancellation before an approved action is executed.

The initial safe action set includes opening an installed app, Back, Home, and scrolling. The screen-aware assistant work is tracked separately in [PR #1](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/pull/1).

### Build the debug APK
The GitHub Actions workflow **Build JARVIS Android APK** builds:

```
android/app/build/outputs/apk/debug/app-debug.apk
```

The workflow uploads an artifact named `jarvis-voice-control-debug`.

1. Open [GitHub Actions](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/actions).
2. Select a successful **Build JARVIS Android APK** run.
3. Download the `jarvis-voice-control-debug` artifact.
4. Extract the ZIP and install the APK on your Android device.

A successful build confirms compilation only; test the app on the target phone before relying on it.

### First-run setup
For the Cloudflare Worker relay setup:

1. Configure the required Worker secrets, including `GROQ_API_KEY` and `JARVIS_CLIENT_TOKEN`, in your own deployment.
2. Enter the matching client token in the app's connection settings.
3. Grant microphone permission.
4. Enable **JARVIS Phone Control** under Android Settings → Accessibility.
5. Pair the phone with the control interface.
6. Review each proposed action and explicitly approve it before execution.

Keep tokens private and rotate them if exposed. A token used by a client app should not be treated as a permanent server-side secret.

### Safety and current limitations
- Android accessibility elements and app labels vary by device and application; physical-device validation is required.
- Background wake-word listening, a persistent floating voice panel, and fully hands-free operation are not guaranteed by the current starter.
- Do not assume support for sending messages, making calls, payments, purchases, or destructive actions.
- Keep sensitive actions approval-gated and never bypass Android permission prompts or user confirmation.

## 3. Roadmap

1. Prepare a licensed, quality-checked English, Tamil, and Tanglish corpus.
2. Train the baseline model and record its loss.
3. Evaluate all three language varieties separately.
4. Improve data quality, tokenizer efficiency, and model size as compute permits.
5. Complete and review the screen-aware Android assistant work.
6. Test pairing and safe commands on a physical Android phone.
7. Add instruction tuning only after a reliable base model exists.

## Links
- [Repository](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM)
- [Actions / APK builds](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/actions)
- [Pull requests](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/pulls)
- [Issues](https://github.com/gokulmaniraj2008-collab/JARVIS-LLM/issues)
