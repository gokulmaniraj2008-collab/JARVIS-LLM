# JARVIS Groq API Worker

This Worker is a small server-side proxy for JARVIS. It keeps the Groq API key out of the Android app and GitHub Pages frontend.

## Routes

- `GET /health` — reports whether the required secrets are configured (never returns secret values).
- `POST /api/chat/completions` — forwards validated chat requests to Groq.
- `POST /api/audio/transcriptions` — transcribes uploaded speech with Groq Whisper Large V3 Turbo.

Default chat model: `openai/gpt-oss-20b`. Optional larger model: `openai/gpt-oss-120b`.

## Required Worker secrets

Set these as encrypted Cloudflare Worker secrets, not plaintext variables and never in Git:

- `GROQ_API_KEY` — your Groq API key.
- `JARVIS_CLIENT_TOKEN` — a long random bearer token used by the app to authenticate to this private proxy.

Do not send either secret in chat or commit it to this repository. Set them in the Cloudflare dashboard under the Worker’s Settings → Variables and Secrets → Add → Secret.

## Client request

Send `Authorization: Bearer <JARVIS_CLIENT_TOKEN>` with each request. The Android app should keep the token in Android Keystore-backed encrypted preferences; this reduces casual exposure but does not make a shared app token impossible to extract from a compromised device.

Chat requests accept a JSON body with a `messages` array. Transcription requests use multipart form data with a `file` field and optional `language` / `prompt`.

## Security notes

- The Groq key stays server-side in Cloudflare.
- Browser CORS is restricted to the JARVIS GitHub Pages origin; native Android requests do not rely on browser CORS.
- Chat payloads and audio uploads have size limits; model IDs are allowlisted.
- This initial private-use proxy uses a shared bearer token. Before public distribution, add per-user authentication and Cloudflare rate limiting; do not treat a token embedded in a distributed APK as a permanent secret.
- The Worker only interprets AI requests. It does not execute phone actions; Android Accessibility Service performs local, user-approved actions.

## Deployment

Deploy the Worker source at `src/index.js` using the Cloudflare Workers tooling available in your account. Configure the two secrets before testing. Never add the Groq key to the PWA, APK, GitHub Actions logs, or source code.
