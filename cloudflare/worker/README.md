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

The Worker has been created in the connected Cloudflare account:

- Base URL: `https://jarvis-groq-proxy.gokulmaniraj2008.workers.dev`
- Health check: `GET /health`
- Chat: `POST /api/chat/completions`
- Transcription: `POST /api/audio/transcriptions`

Before using it, open Cloudflare Dashboard → Workers & Pages → `jarvis-groq-proxy` → Settings → Variables and Secrets, then add `GROQ_API_KEY` and `JARVIS_CLIENT_TOKEN` as **Secret** values. Generate a long random client token yourself; do not send either secret in chat. The same client token must be entered in JARVIS Settings when that client setting is implemented. The health route should then report `configured: true`.

Never add the Groq key to the PWA, APK, GitHub Actions logs, or source code. For code updates, deploy the source at `src/index.js` using Cloudflare Workers tooling.
