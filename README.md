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

## Run the from-scratch model
Install the API dependencies separately from the model-training dependency:

```bash
pip install -r requirements-training.txt
```

Prepare a UTF-8 corpus using the checks and source/licence instructions in `data/README.md`. Keep separate English, Tamil, and Tanglish holdout files outside the training corpus. Then run:

```bash
python train.py --data data/train.txt
python evaluate.py --english data/validation/english.txt --tamil data/validation/tamil.txt --tanglish data/validation/tanglish.txt
python generate.py --prompt "Vanakkam! How are you?"
```

The API's `requirements.txt` intentionally does not install PyTorch, so the large training dependency stays out of the Vercel backend deployment. The model starts from random weights; Groq is a separate temporary assistant provider, not part of model training.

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

## Native Android voice-control app (starter)

A native Android app is being added under `android/` (separate from the GitHub Pages PWA). It uses Android speech recognition for English (India) and Tamil (India), Groq to interpret a command, and an Accessibility Service for a small allowlist of phone-navigation actions.

### Build the debug APK

The GitHub Actions workflow **Build JARVIS Android APK** builds `android/app/build/outputs/apk/debug/app-debug.apk` and uploads it as the `jarvis-voice-control-debug` artifact. Download the artifact from the successful workflow run and install the APK on your own Android device.

### First-run setup

1. Add Cloudflare Worker secrets named `GROQ_API_KEY` and `JARVIS_CLIENT_TOKEN` to the `jarvis-groq-proxy` Worker.
2. Open JARVIS Voice Control and paste the client token into its private connection setting; it is encrypted using Android Keystore on that device.
3. Grant microphone permission.
4. Enable **JARVIS Phone Control** under Android Settings → Accessibility.
5. Speak or type a command, review the proposed action, and tap **Approve and execute**.

The first build supports opening an installed app, Back, Home, and scrolling. It does not listen in the background or perform messages, calls, payments, purchases, or destructive actions. The shared Worker token is for personal testing only; do not distribute this APK as a public app. Android Keystore protects local token storage, but a token used by a client app is not a permanent secret.
