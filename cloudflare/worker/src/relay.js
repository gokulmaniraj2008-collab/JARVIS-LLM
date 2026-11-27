const JSON_HEADERS = { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" };
const ALLOWED = new Set(["back", "home", "scroll_down", "scroll_up", "open_app"]);
const PACKAGES = new Set(["com.google.android.youtube","com.android.chrome","com.google.android.apps.maps","com.whatsapp","com.google.android.dialer","com.android.settings"]);
const out = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
const random = (bytes = 32) => Array.from(crypto.getRandomValues(new Uint8Array(bytes)), x => x.toString(16).padStart(2,"0")).join("");
async function hash(value) {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(bytes), x => x.toString(16).padStart(2,"0")).join("");
}
function token(request) {
  const h = request.headers.get("Authorization") || "";
  return h.startsWith("Bearer ") ? h.slice(7) : "";
}
function safeAction(value) {
  if (!value || typeof value !== "object" || !ALLOWED.has(value.type)) return null;
  if (value.type === "open_app") return typeof value.package_name === "string" && PACKAGES.has(value.package_name) ? {type:"open_app",package_name:value.package_name} : null;
  return {type:value.type};
}
export class JarvisRelay {
  constructor(state) { this.state = state; this.queue = Promise.resolve(); }
  fetch(request) {
    const task = this.queue.then(() => this.handle(request));
    this.queue = task.catch(() => {});
    return task;
  }
  async handle(request) {
    const url = new URL(request.url), now = Date.now();
    if (request.method === "POST" && url.pathname === "/pair/start") {
      const code = String(crypto.getRandomValues(new Uint32Array(1))[0] % 1000000).padStart(6,"0");
      await this.state.storage.put("pairing",{code,expires_at:now+300000,attempts:0});
      return out({code,expires_in_seconds:300});
    }
    if (request.method === "POST" && url.pathname === "/pair/complete") {
      const b = await request.json().catch(()=>null), p = await this.state.storage.get("pairing");
      if (!b || !p || p.expires_at < now || p.attempts >= 5 || b.code !== p.code || typeof b.label !== "string" || !b.label.trim() || b.label.length > 50) {
        if (p) await this.state.storage.put("pairing",{...p,attempts:p.attempts+1});
        return out({error:"Pairing code invalid or expired"},401);
      }
      const id=random(12), secret=random(), devices=await this.state.storage.get("devices")||{};
      devices[id]={id,label:b.label.trim(),token_hash:await hash(secret),created_at:now,last_seen_at:now,revoked:false};
      await this.state.storage.put("devices",devices); await this.state.storage.delete("pairing");
      return out({device_id:id,device_token:secret,message:"Save this token securely; it is shown only once."});
    }
    if (request.method === "GET" && url.pathname === "/device/poll") {
      const device=await this.device(request,now);
      if (!device) return out({error:"Unauthorized device"},401);
      const commands=await this.state.storage.get("commands")||[], c=commands.find(x=>x.device_id===device.id&&x.status==="approved"&&x.expires_at>now);
      if (!c) return out({command:null});
      c.status="delivered"; c.delivered_at=now; await this.state.storage.put("commands",commands);
      return out({command:{id:c.id,action:c.action,expires_at:c.expires_at}});
    }
    if (request.method === "POST" && url.pathname === "/device/result") {
      const device=await this.device(request,now);
      if (!device) return out({error:"Unauthorized device"},401);
      const b=await request.json().catch(()=>null);
      if (!b || typeof b.id!=="string" || typeof b.ok!=="boolean") return out({error:"Invalid result"},400);
      const commands=await this.state.storage.get("commands")||[], c=commands.find(x=>x.id===b.id&&x.device_id===device.id);
      if (!c || c.status!=="delivered" || c.expires_at<now) return out({error:"Command unavailable"},409);
      c.status=b.ok?"completed":"failed"; c.finished_at=now; c.result=typeof b.message==="string"?b.message.slice(0,240):"";
      await this.state.storage.put("commands",commands); return out({ok:true});
    }
    if (request.method === "POST" && url.pathname === "/commands/create") {
      const b=await request.json().catch(()=>null), action=safeAction(b?.action);
      if (!action) return out({error:"Action is not allowlisted"},400);
      const devices=await this.state.storage.get("devices")||{};
      const device=devices[b?.device_id];
      if (!device || device.revoked) return out({error:"Target device is not paired or has been revoked"},409);
      const commands=await this.state.storage.get("commands")||[], c={id:random(16),device_id:device.id,action,status:"pending_approval",created_at:now,expires_at:now+120000};
      commands.push(c); await this.state.storage.put("commands",commands.slice(-100));
      return out({id:c.id,status:c.status,expires_at:c.expires_at},201);
    }
    if (request.method === "POST" && (url.pathname==="/commands/approve" || url.pathname==="/commands/reject")) {
      const b=await request.json().catch(()=>null);
      if (!b || typeof b.id!=="string") return out({error:"Command id required"},400);
      const commands=await this.state.storage.get("commands")||[], c=commands.find(x=>x.id===b.id);
      if (!c || c.status!=="pending_approval" || c.expires_at<now) return out({error:"Command unavailable"},409);
      c.status=url.pathname.endsWith("/approve")?"approved":"rejected"; if(c.status==="approved") c.approved_at=now;
      await this.state.storage.put("commands",commands); return out({id:c.id,status:c.status});
    }
    if (request.method === "GET" && url.pathname === "/status") {
      const devices=await this.state.storage.get("devices")||{}, commands=await this.state.storage.get("commands")||[];
      return out({devices:Object.values(devices).map(({token_hash,...d})=>({...d,online:now-d.last_seen_at<90000})),commands:commands.filter(c=>c.expires_at>now).slice(-30)});
    }
    if (request.method === "POST" && url.pathname === "/device/revoke") {
      const b=await request.json().catch(()=>null);
      if (!b || typeof b.device_id!=="string") return out({error:"Device id required"},400);
      const devices=await this.state.storage.get("devices")||{}, d=devices[b.device_id];
      if(!d) return out({error:"Device not found"},404);
      d.revoked=true; await this.state.storage.put("devices",devices); return out({ok:true});
    }
    return out({error:"Not found"},404);
  }
  async device(request,now) {
    const raw=token(request); if(!raw) return null;
    const h=await hash(raw), devices=await this.state.storage.get("devices")||{};
    const d=Object.values(devices).find(x=>!x.revoked&&x.token_hash===h);
    if(!d) return null;
    d.last_seen_at=now; await this.state.storage.put("devices",devices); return {id:d.id,label:d.label};
  }
}
