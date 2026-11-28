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

## Phone relay (implementation branch; not deployed yet)

The relay runtime is implemented in `src/relay.js`. It is wired into the Worker entrypoints on the `feature/cloudflare-phone-relay` branch, but it is **not live** until the Worker is uploaded with a Durable Object binding and the initial class migration.

Required binding when deploying:
- `RELAY` — Durable Object namespace bound to the exported class `JarvisRelay`.

The first migration must create the SQLite-backed Durable Object class `JarvisRelay` (migration tag `v1`). Do not upload only the entrypoint without the binding and migration; relay routes deliberately fail closed with HTTP 503 when the binding is missing.

### Relay routes

Owner routes require the existing `JARVIS_CLIENT_TOKEN`:
- `POST /relay/pair/start` — create a six-digit pairing code valid for five minutes.
- `POST /relay/commands/create` — create an allowlisted command in `pending_approval` state.
- `POST /relay/commands/approve` and `POST /relay/commands/reject` — explicit owner decision.
- `GET /relay/status` — list paired-device status and recent command states.
- `POST /relay/device/revoke` — revoke a paired device.

Device routes use a unique device token:
- `POST /relay/pair/complete` — exchange a valid pairing code for a one-time-displayed device token.
- `GET /relay/device/poll` — claim an approved, unexpired command.
- `POST /relay/device/result` — report the result of a claimed command.

Only a small action allowlist is accepted; arbitrary text, URLs, shell commands, messages, calls, payments and destructive actions are not supported. Pairing codes expire, invalid attempts are capped, device tokens are stored as SHA-256 hashes, commands expire after two minutes, and owner approval is required before delivery.

### Current limitations

- The Android app now has a manual six-digit pairing flow and stores the one-time device token with Android Keystore-backed encryption. On-demand command polling, local confirmation, result reporting, and background service integration remain to be completed.
- The relay code has not yet been deployed or end-to-end tested on a physical phone.
- Before deployment, verify the Worker Durable Object migration and test the relay. Before production use, add per-user isolation, stronger pairing rate limits, and tests for concurrency, revocation, expiry, replay, offline devices and emergency stop. Commands are now bound to a selected paired device; poll and result requests are authenticated against that device identity.


## ChatGPT MCP bridge (starter)

The same Worker exposes a read-only Model Context Protocol endpoint at `POST /mcp`.
Configure the remote MCP server URL in ChatGPT as:

```
https://jarvis-groq-proxy.gokulmaniraj2008.workers.dev/mcp
```

The starter implements MCP JSON-RPC initialization, tool discovery, and tool calls.
Available read-only tools:
- `jarvis_status` — project capabilities and access level.
- `jarvis_project_info` — public GitHub repository metadata.
- `jarvis_cloud_health` — public Worker health response.

This initial bridge deliberately does not expose GitHub writes, Vercel deployments,
memory mutation, or Android commands. Those actions need a proper per-user OAuth
authorization flow, scoped permissions, and explicit approval before they are enabled.
The MCP endpoint is read-only and exposes only public project metadata/status; do not
add private data or mutation tools to it without authentication and authorization.

After merging this branch, deploy the updated Worker from `cloudflare/worker`.
The endpoint is not live until that deployment succeeds. ChatGPT custom MCP availability
and setup options depend on the account/workspace plan and client.
