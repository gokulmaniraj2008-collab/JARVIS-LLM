# ChatGPT → JARVIS Website → Secure Relay → Android Phone

## Decision and feasibility

Target experience:

```
ChatGPT (when a supported custom-app connection is available)
        |
        v
JARVIS remote tool/API endpoint
        |
        v
Cloudflare Worker + durable per-device command queue
        |
        v
Paired JARVIS Android app (Vivo Y29)
        |
        v
Android Accessibility Service
        |
        v
Action result -> relay -> ChatGPT
```

The website is the control plane and dashboard. It is not itself able to tap or read the Android screen. The paired Android app must be online, have the user-enabled Accessibility Service, and execute only locally permitted actions.

**Important ChatGPT plan limitation (checked 2026-11-27):** OpenAI's current Help Center says custom MCP server connections/full MCP support are available on ChatGPT Business and Enterprise/Edu; Pro is limited to read/fetch custom MCP access. Free is not listed as eligible for custom MCP write/action connections, and custom MCP setup is web-only. Therefore a Free ChatGPT account cannot currently invoke JARVIS phone-control tools directly from ChatGPT. Do not promise a direct ChatGPT-Free-to-phone connection.

Zero-cost paths:
1. Build and use the JARVIS website itself, with the existing Groq Worker as its AI command interpreter, within Groq/Cloudflare free limits.
2. For ChatGPT Free specifically, use a manual handoff: ask ChatGPT to produce a constrained JARVIS command, then paste/approve it in the JARVIS website. This is not autonomous ChatGPT control.
3. Add direct ChatGPT MCP write tools later only if the account gains an eligible plan; alternatively use the OpenAI API with a separately funded API account (not included in ChatGPT subscription).

## Existing repository audit (2026-11-27)

Repository: https://github.com/gokulmaniraj2008-collab/JARVIS-LLM

- GitHub Pages PWA already exists under `docs/web/`: https://gokulmaniraj2008-collab.github.io/JARVIS-LLM/
- Vercel FastAPI backend exists at `api/index.py`; it supports authenticated chat/history/memory routes and server-side provider keys.
- Neon project visible in the connected account: `jarvis-approval-store` (project id `morning-feather-39301783`), default branch `main`.
- That Neon database already contains `jarvis_llm.conversations`, `jarvis_llm.messages`, `jarvis_llm.memories`, plus `public.consumed_approvals` and `public.memories`. Reuse it; do not create another database.
- Cloudflare Worker `jarvis-groq-proxy` is deployed at `https://jarvis-groq-proxy.gokulmaniraj2008.workers.dev`. Its secret bindings are `GROQ_API_KEY` and `JARVIS_CLIENT_TOKEN`.
- Current Worker routes are `GET /health`, `POST /api/chat/completions`, and `POST /api/audio/transcriptions`. It is a Groq proxy, not yet a phone command relay. Current bindings show no Durable Object, KV, or D1 binding.
- Android app exists under `android/`; it has Android Keystore-backed token storage, voice recognition, a floating orb, and an Accessibility Service. Its current direct Groq flow interprets a command locally and requires the user to approve it.
- Draft PR #1 (`feature/unified-screen-aware-jarvis`) is open and not merged. Its description adds screen-aware action planning and semantic click/type features; it still requires real-device validation. Keep this PR separate; do not merge it as part of the relay work without review.
- The latest observed Android workflow run before the current PR head was successful, but that does not prove the latest PR commit or a real Vivo Y29 device test has passed.

## Recommended free architecture

### Frontend
Keep the existing GitHub Pages PWA and improve it into a JARVIS Control Center:
- Device paired/online status
- Command composer and manual ChatGPT handoff
- Pending approval queue and action result
- Allowed-action list, emergency stop, and connection diagnostics
- Never store Groq, relay, or admin secrets in browser JavaScript

### Backend and relay
Reuse the existing Cloudflare Worker, but add a separate authenticated relay API. Use Cloudflare Durable Objects (or another explicitly configured durable store) for per-device command/result state; do not use in-memory arrays or Vercel process memory as a queue.
- Pairing: one-time pairing code, short expiry, one paired device credential, revocation/rotation.
- Commands: unique ID, device/user scope, strict action enum, bounded arguments, expiry, one-time consumption.
- Phone polling: authenticated bounded polling; return only that device's pending command.
- Results: device posts success/failure and a small safe result payload.
- Replay protection: consumed command IDs and nonce/expiry checks.
- Rate limits, payload limits, audit events, and fail-closed behavior.

### Android
Reuse the existing native app and Accessibility Service:
- Poll the relay only while the user has explicitly enabled remote-control mode.
- Show a visible connected/remote-control indicator and a stop control.
- Validate each received command against the same local allowlist.
- Require explicit on-device approval for typing, form submission, messages, calls, payments, purchases, deleting data, settings/security changes, and other consequential actions.
- Return only minimal action status; do not upload full screen contents by default.

## Build sequence

1. Preserve the open screen-aware PR; audit its diff and keep it unmerged until reviewed.
2. Implement the Control Center UI in the existing `docs/web/` PWA.
3. Add Cloudflare Durable Object-backed pairing, command queue, result queue, and health routes.
4. Add Android pairing and foreground remote-control polling; keep local approval gates.
5. Test with harmless actions first: device status, open an allowlisted app, Back, Home, bounded scroll.
6. Test offline device, expired code, replay, wrong device, missing Accessibility permission, denied approval, timeout, and rate limits.
7. Deploy from GitHub and verify the live Pages/Worker endpoints; do not publish a direct ChatGPT MCP write endpoint until the account plan supports it.

## Explicit non-goals for the first version

- No silent/background microphone recording or wake-word always-on service.
- No arbitrary coordinates or unrestricted screen scraping.
- No sending messages, calls, payments, purchases, deleting files/data, or changing security settings without explicit on-device confirmation.
- No promise of unlimited free service. Cloudflare, GitHub, Neon, Groq, and hosting quotas/limits still apply.
- No claim that ChatGPT Free can directly invoke a custom MCP write tool.
