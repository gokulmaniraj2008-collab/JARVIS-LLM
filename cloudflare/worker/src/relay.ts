export interface RelayEnv {
  RELAY: DurableObjectNamespace;
}

type SafeAction =
  | { type: "back" }
  | { type: "home" }
  | { type: "scroll_down" }
  | { type: "scroll_up" }
  | { type: "open_app"; package_name: string };

type Device = {
  id: string;
  label: string;
  token_hash: string;
  created_at: number;
  last_seen_at: number;
  revoked: boolean;
};

type Command = {
  id: string;
  action: SafeAction;
  status: "pending_approval" | "approved" | "delivered" | "completed" | "failed" | "rejected" | "expired";
  created_at: number;
  expires_at: number;
  device_id: string;
  approved_at?: number;
  delivered_at?: number;
  finished_at?: number;
  result?: string;
};

const JSON_HEADERS = { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" };
const ALLOWED_ACTIONS = new Set(["back", "home", "scroll_down", "scroll_up", "open_app"]);
const ALLOWED_PACKAGES = new Set([
  "com.google.android.youtube",
  "com.android.chrome",
  "com.google.android.apps.maps",
  "com.whatsapp",
  "com.google.android.dialer",
  "com.android.settings",
]);

function reply(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}
function randomToken(bytes = 32): string {
  const data = crypto.getRandomValues(new Uint8Array(bytes));
  return Array.from(data, (v) => v.toString(16).padStart(2, "0")).join("");
}
async function digest(value: string): Promise<string> {
  const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(hash), (v) => v.toString(16).padStart(2, "0")).join("");
}
function bearer(request: Request): string {
  const value = request.headers.get("Authorization") || "";
  return value.startsWith("Bearer ") ? value.slice(7) : "";
}
function validAction(value: unknown): SafeAction | null {
  if (!value || typeof value !== "object") return null;
  const v = value as Record<string, unknown>;
  if (typeof v.type !== "string" || !ALLOWED_ACTIONS.has(v.type)) return null;
  if (v.type === "open_app") {
    if (typeof v.package_name !== "string" || !ALLOWED_PACKAGES.has(v.package_name)) return null;
    return { type: "open_app", package_name: v.package_name };
  }
  return { type: v.type } as SafeAction;
}

/**
 * One account-scoped queue. The outer Worker authenticates owner requests with
 * JARVIS_CLIENT_TOKEN; this object separately authenticates paired devices.
 * No arbitrary text, shell commands, URLs, or accessibility selectors are accepted.
 */
export class JarvisRelay {
  private queue: Promise<void> = Promise.resolve();

  constructor(private readonly state: DurableObjectState) {}

  fetch(request: Request): Promise<Response> {
    const task = this.queue.then(() => this.handle(request));
    this.queue = task.then(() => undefined, () => undefined);
    return task;
  }

  private async handle(request: Request): Promise<Response> {
    const url = new URL(request.url);
    const now = Date.now();

    if (request.method === "POST" && url.pathname === "/pair/start") {
      const code = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1_000_000).padStart(6, "0");
      await this.state.storage.put("pairing", { code, expires_at: now + 5 * 60_000, attempts: 0 });
      return reply({ code, expires_in_seconds: 300 });
    }

    if (request.method === "POST" && url.pathname === "/pair/complete") {
      const body = await request.json().catch(() => null) as Record<string, unknown> | null;
      const pairing = await this.state.storage.get<{code:string;expires_at:number;attempts:number}>("pairing");
      if (!body || !pairing || pairing.expires_at < now || pairing.attempts >= 5 ||
          typeof body.code !== "string" || body.code !== pairing.code ||
          typeof body.label !== "string" || body.label.trim().length < 1 || body.label.length > 50) {
        if (pairing) await this.state.storage.put("pairing", { ...pairing, attempts: pairing.attempts + 1 });
        return reply({ error: "Pairing code invalid or expired" }, 401);
      }
      const deviceId = randomToken(12);
      const token = randomToken(32);
      const devices = await this.state.storage.get<Record<string, Device>>("devices") || {};
      devices[deviceId] = {
        id: deviceId, label: body.label.trim(), token_hash: await digest(token),
        created_at: now, last_seen_at: now, revoked: false,
      };
      await this.state.storage.put("devices", devices);
      await this.state.storage.delete("pairing");
      return reply({ device_id: deviceId, device_token: token, message: "Store this token securely; it is shown only once." });
    }

    if (request.method === "GET" && url.pathname === "/device/poll") {
      const device = await this.authenticateDevice(request, now);
      if (!device) return reply({ error: "Unauthorized device" }, 401);
      const commands = await this.state.storage.get<Command[]>("commands") || [];
      const next = commands.find((c) => c.device_id === device.id && c.status === "approved" && c.expires_at > now);
      if (!next) return reply({ command: null });
      next.status = "delivered";
      next.delivered_at = now;
      await this.state.storage.put("commands", commands);
      return reply({ command: { id: next.id, action: next.action, expires_at: next.expires_at } });
    }

    if (request.method === "POST" && url.pathname === "/device/result") {
      const device = await this.authenticateDevice(request, now);
      if (!device) return reply({ error: "Unauthorized device" }, 401);
      const body = await request.json().catch(() => null) as Record<string, unknown> | null;
      if (!body || typeof body.id !== "string" || typeof body.ok !== "boolean") return reply({ error: "Invalid result" }, 400);
      const commands = await this.state.storage.get<Command[]>("commands") || [];
      const command = commands.find((c) => c.id === body.id && c.device_id === device.id);
      if (!command || command.status !== "delivered" || command.expires_at < now) return reply({ error: "Command unavailable" }, 409);
      command.status = body.ok ? "completed" : "failed";
      command.finished_at = now;
      command.result = typeof body.message === "string" ? body.message.slice(0, 240) : "";
      await this.state.storage.put("commands", commands);
      return reply({ ok: true });
    }

    if (request.method === "POST" && url.pathname === "/commands/create") {
      const body = await request.json().catch(() => null) as Record<string, unknown> | null;
      const action = validAction(body?.action);
      if (!action) return reply({ error: "Action is not allowlisted" }, 400);
      const devices = await this.state.storage.get<Record<string, Device>>("devices") || {};
      const device = typeof body?.device_id === "string" ? devices[body.device_id] : undefined;
      if (!device || device.revoked) return reply({ error: "Target device is not paired or has been revoked" }, 409);
      const commands = await this.state.storage.get<Command[]>("commands") || [];
      const command: Command = {
        id: randomToken(16), device_id: device.id, action, status: "pending_approval",
        created_at: now, expires_at: now + 2 * 60_000,
      };
      commands.push(command);
      await this.state.storage.put("commands", commands.slice(-100));
      return reply({ id: command.id, status: command.status, expires_at: command.expires_at }, 201);
    }

    if (request.method === "POST" && (url.pathname === "/commands/approve" || url.pathname === "/commands/reject")) {
      const body = await request.json().catch(() => null) as Record<string, unknown> | null;
      if (!body || typeof body.id !== "string") return reply({ error: "Command id required" }, 400);
      const commands = await this.state.storage.get<Command[]>("commands") || [];
      const command = commands.find((c) => c.id === body.id);
      if (!command || command.status !== "pending_approval" || command.expires_at < now) return reply({ error: "Command unavailable" }, 409);
      command.status = url.pathname.endsWith("/approve") ? "approved" : "rejected";
      if (command.status === "approved") command.approved_at = now;
      await this.state.storage.put("commands", commands);
      return reply({ id: command.id, status: command.status });
    }

    if (request.method === "GET" && url.pathname === "/status") {
      const devices = await this.state.storage.get<Record<string, Device>>("devices") || {};
      const commands = await this.state.storage.get<Command[]>("commands") || [];
      return reply({
        devices: Object.values(devices).map(({ token_hash, ...d }) => ({ ...d, online: now - d.last_seen_at < 90_000 })),
        commands: commands.filter((c) => c.expires_at > now).slice(-30).map(({ action, ...c }) => ({ ...c, action })),
      });
    }

    if (request.method === "POST" && url.pathname === "/device/revoke") {
      const body = await request.json().catch(() => null) as Record<string, unknown> | null;
      if (!body || typeof body.device_id !== "string") return reply({ error: "Device id required" }, 400);
      const devices = await this.state.storage.get<Record<string, Device>>("devices") || {};
      const device = devices[body.device_id];
      if (!device) return reply({ error: "Device not found" }, 404);
      device.revoked = true;
      await this.state.storage.put("devices", devices);
      return reply({ ok: true });
    }

    return reply({ error: "Not found" }, 404);
  }

  private async authenticateDevice(request: Request, now: number): Promise<Device | null> {
    const token = bearer(request);
    if (!token) return null;
    const tokenHash = await digest(token);
    const devices = await this.state.storage.get<Record<string, Device>>("devices") || {};
    const device = Object.values(devices).find((d) => !d.revoked && d.token_hash === tokenHash);
    if (!device) return null;
    device.last_seen_at = now;
    await this.state.storage.put("devices", devices);
    return device;
  }
}
