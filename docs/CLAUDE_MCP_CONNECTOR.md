# Claude Free ↔ JARVIS MCP Integration

## Goal

Allow Claude Free to call a single custom remote MCP connector that securely relays approved actions to the user's paired JARVIS Android app.

## Existing components (reuse; do not duplicate)

- Android app: native voice-control client with an Accessibility Service and a small allowlist of phone-navigation actions.
- Vercel: existing FastAPI API in `api/index.py`.
- Neon: existing persistent conversation and memory database.
- Cloudflare Worker: existing Groq proxy / Android client connection described in the project README.

Do not introduce another database or AI provider. Groq remains the selected JARVIS AI provider; Claude is the MCP client/orchestrator, not a replacement backend model.

## Target request path

Claude Free remote MCP connector (HTTPS, port 443)
  -> authenticated MCP endpoint
  -> per-user authorization and action policy
  -> existing JARVIS command queue / relay
  -> paired Android app
  -> Android Accessibility Service
  -> action result returned through relay to Claude

The cloud MCP server cannot directly control an Android device. The phone must be online, paired, and have the JARVIS Accessibility Service enabled.

## Initial read-only tools

1. `jarvis_device_status`: paired/online state and accessibility permission state.
2. `jarvis_read_screen`: return a bounded, privacy-conscious accessibility snapshot only after an explicit user request.
3. `jarvis_list_allowed_actions`: describe supported actions and their limits.

## Controlled action tools

4. `jarvis_open_app`: open an installed app by an allowlisted package/app identifier.
5. `jarvis_press_back`: Android Back.
6. `jarvis_go_home`: Android Home.
7. `jarvis_scroll`: bounded vertical scroll.
8. `jarvis_tap_target`: tap a visible, unambiguous accessibility node by label; do not claim arbitrary coordinate tapping.
9. `jarvis_type_text`: type into a focused editable field only after user approval.

## Security requirements (must be implemented before public use)

- Require TLS and authenticate every MCP request.
- Pair each Android installation with a unique, revocable device credential; do not reuse a shared public token.
- Scope every command to the authenticated user and paired device.
- Use short-lived, single-use action IDs/nonces; reject replayed or expired commands.
- Require explicit confirmation for typing, submitting forms, sending messages, calls, payments, purchases, deleting data, and other consequential actions.
- Keep an audit trail without storing passwords, message contents, or unnecessary screen data.
- Enforce payload size, request rate, command timeout, and a strict action allowlist.
- Fail closed when the phone is offline, permission is missing, or identity cannot be verified.

## Deployment constraints

- Keep the existing Vercel + Neon setup for API and memory.
- Reuse the existing Cloudflare Worker only if its current protocol and security model support a durable command/result relay; otherwise add a narrowly scoped relay endpoint there.
- Vercel serverless functions must not assume a permanently open WebSocket or in-memory queue. Use durable shared storage/queue semantics and bounded polling or another supported transport.
- Claude's remote MCP URL must be publicly reachable over HTTPS on port 443.
- Free-tier availability, quotas, sleep behavior, and request limits must be tested; do not promise unlimited or permanent free operation.

## Build order

1. Inspect and document the current Android ↔ Worker protocol and authentication.
2. Implement the paired-device command/result relay with replay protection.
3. Add MCP over Streamable HTTP and expose only the read-only tools first.
4. Add approved navigation actions and test end-to-end on the Vivo Y29.
5. Add the remote MCP URL in Claude: Settings/Customize → Connectors → Add custom connector.
6. Verify phone-offline, expired-token, replay, missing-permission, and denied-approval cases.

## Current status

This document is an integration plan, not a claim that an MCP server or phone relay has already been implemented or deployed.