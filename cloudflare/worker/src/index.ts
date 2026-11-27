export interface Env {
  GROQ_API_KEY: string;
  JARVIS_CLIENT_TOKEN: string;
  RELAY: DurableObjectNamespace;
}

const GROQ_BASE = "https://api.groq.com/openai/v1";
const ALLOWED_ORIGINS = new Set([
  "https://gokulmaniraj2008-collab.github.io",
]);
const CHAT_MODELS = new Set([
  "openai/gpt-oss-20b",
  "openai/gpt-oss-120b",
]);
const MAX_CHAT_BYTES = 256 * 1024;
const MAX_AUDIO_BYTES = 25 * 1024 * 1024;

function json(data: unknown, status = 200, headers: HeadersInit = {}): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...headers },
  });
}

function corsHeaders(origin: string | null): Headers {
  const headers = new Headers({
    "Vary": "Origin",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Access-Control-Max-Age": "86400",
  });
  if (origin && ALLOWED_ORIGINS.has(origin)) {
    headers.set("Access-Control-Allow-Origin", origin);
  }
  return headers;
}

async function safeEqual(a: string, b: string): Promise<boolean> {
  const encoder = new TextEncoder();
  const [hashA, hashB] = await Promise.all([
    crypto.subtle.digest("SHA-256", encoder.encode(a)),
    crypto.subtle.digest("SHA-256", encoder.encode(b)),
  ]);
  let difference = 0;
  const a = new Uint8Array(hashA);
  const b = new Uint8Array(hashB);
  for (let i = 0; i < a.length; i++) difference |= a[i] ^ b[i];
  return difference === 0;
}

async function authorized(request: Request, env: Env): Promise<boolean> {
  const header = request.headers.get("Authorization") || "";
  if (!header.startsWith("Bearer ") || !env.JARVIS_CLIENT_TOKEN) return false;
  return safeEqual(header.slice(7), env.JARVIS_CLIENT_TOKEN);
}

function upstreamHeaders(env: Env): Headers {
  return new Headers({
    "Authorization": `Bearer ${env.GROQ_API_KEY}`,
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const origin = request.headers.get("Origin");
    const cors = corsHeaders(origin);
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      if (origin && !ALLOWED_ORIGINS.has(origin)) return json({ error: "Origin not allowed" }, 403);
      return new Response(null, { status: 204, headers: cors });
    }

    if (origin && !ALLOWED_ORIGINS.has(origin)) {
      return json({ error: "Origin not allowed" }, 403);
    }

    // Relay endpoints are isolated from Groq routes. Pair completion and device
    // requests authenticate inside the Durable Object; all owner operations
    // require the existing private JARVIS_CLIENT_TOKEN.
    if (url.pathname.startsWith("/relay/")) {
      const publicPairCompletion = request.method === "POST" && url.pathname === "/relay/pair/complete";
      const deviceRequest =
        (request.method === "GET" && url.pathname === "/relay/device/poll") ||
        (request.method === "POST" && url.pathname === "/relay/device/result");
      if (!publicPairCompletion && !deviceRequest) {
        if (!env.JARVIS_CLIENT_TOKEN || !(await authorized(request, env))) {
          return json({ error: "Unauthorized" }, 401, cors);
        }
      }
      if (!env.RELAY) return json({ error: "Phone relay is not configured" }, 503, cors);
      const id = env.RELAY.idFromName("jarvis-primary");
      const relayPath = url.pathname.slice("/relay".length) + url.search;
      const relayResponse = await env.RELAY.get(id).fetch(new Request("https://relay.internal" + relayPath, request));
      const relayHeaders = new Headers(relayResponse.headers);
      for (const [key, value] of cors) relayHeaders.set(key, value);
      return new Response(relayResponse.body, { status: relayResponse.status, headers: relayHeaders });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return json({
        ok: true,
        provider: "groq",
        configured: Boolean(env.GROQ_API_KEY && env.JARVIS_CLIENT_TOKEN),
      }, 200, cors);
    }

    if (request.method !== "POST") return json({ error: "Method not allowed" }, 405, cors);

    if (!env.GROQ_API_KEY || !env.JARVIS_CLIENT_TOKEN) {
      return json({ error: "Server is not configured" }, 503, cors);
    }
    if (!(await authorized(request, env))) {
      return json({ error: "Unauthorized" }, 401, cors);
    }

    if (url.pathname === "/api/chat/completions") {
      const length = Number(request.headers.get("Content-Length") || 0);
      if (!length || length > MAX_CHAT_BYTES) {
        return json({ error: "Request body must be under 256 KB" }, 413, cors);
      }

      let body: Record<string, unknown>;
      try {
        body = await request.json() as Record<string, unknown>;
      } catch {
        return json({ error: "Invalid JSON body" }, 400, cors);
      }

      if (!Array.isArray(body.messages) || body.messages.length < 1 || body.messages.length > 30) {
        return json({ error: "messages must contain 1 to 30 items" }, 400, cors);
      }

      const requestedModel = typeof body.model === "string" ? body.model : "openai/gpt-oss-20b";
      if (!CHAT_MODELS.has(requestedModel)) {
        return json({ error: "Unsupported model" }, 400, cors);
      }

      const payload = {
        model: requestedModel,
        messages: body.messages,
        max_tokens: Math.min(
          Math.max(Number(body.max_tokens) || 700, 1),
          1200,
        ),
        temperature: Math.min(Math.max(Number(body.temperature) || 0.2, 0), 1.2),
        stream: false,
        response_format: body.response_format,
      };
      if (!payload.response_format) delete (payload as { response_format?: unknown }).response_format;

      try {
        const upstream = await fetch(`${GROQ_BASE}/chat/completions`, {
          method: "POST",
          headers: {
            ...Object.fromEntries(upstreamHeaders(env)),
            "Content-Type": "application/json",
          },
          body: JSON.stringify(payload),
          signal: AbortSignal.timeout(45_000),
        });
        const responseBody = await upstream.text();
        return new Response(responseBody, {
          status: upstream.status,
          headers: {
            ...Object.fromEntries(cors),
            "Content-Type": upstream.headers.get("Content-Type") || "application/json",
            "Cache-Control": "no-store",
          },
        });
      } catch {
        return json({ error: "Groq request failed or timed out" }, 502, cors);
      }
    }

    if (url.pathname === "/api/audio/transcriptions") {
      const length = Number(request.headers.get("Content-Length") || 0);
      if (!length || length > MAX_AUDIO_BYTES) {
        return json({ error: "Audio upload must be under 25 MB" }, 413, cors);
      }

      let incoming: FormData;
      try {
        incoming = await request.formData();
      } catch {
        return json({ error: "Invalid audio form data" }, 400, cors);
      }
      const file = incoming.get("file");
      if (!(file instanceof File) || file.size === 0 || file.size > MAX_AUDIO_BYTES) {
        return json({ error: "A valid audio file is required" }, 400, cors);
      }

      const outgoing = new FormData();
      outgoing.set("file", file, file.name || "voice.webm");
      outgoing.set("model", "whisper-large-v3-turbo");
      const language = incoming.get("language");
      const prompt = incoming.get("prompt");
      if (typeof language === "string" && /^[a-z]{2}$/.test(language)) outgoing.set("language", language);
      if (typeof prompt === "string") outgoing.set("prompt", prompt.slice(0, 500));
      outgoing.set("response_format", "json");

      try {
        const upstream = await fetch(`${GROQ_BASE}/audio/transcriptions`, {
          method: "POST",
          headers: upstreamHeaders(env),
          body: outgoing,
          signal: AbortSignal.timeout(60_000),
        });
        const responseBody = await upstream.text();
        return new Response(responseBody, {
          status: upstream.status,
          headers: {
            ...Object.fromEntries(cors),
            "Content-Type": upstream.headers.get("Content-Type") || "application/json",
            "Cache-Control": "no-store",
          },
        });
      } catch {
        return json({ error: "Groq transcription failed or timed out" }, 502, cors);
      }
    }

    return json({ error: "Not found" }, 404, cors);
  },
};

export { JarvisRelay } from "./relay";
