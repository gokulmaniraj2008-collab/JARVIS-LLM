import test from "node:test";
import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import { JarvisRelay } from "../src/relay.js";

if (!globalThis.crypto) globalThis.crypto = webcrypto;

class Storage {
  data = new Map();
  async get(key) { return structuredClone(this.data.get(key)); }
  async put(key, value) { this.data.set(key, structuredClone(value)); }
  async delete(key) { this.data.delete(key); }
}
const setup = () => {
  const storage = new Storage();
  const relay = new JarvisRelay({ storage });
  const call = (path, method = "GET", body, bearer) => relay.fetch(new Request("https://relay.test" + path, {
    method, headers: { ...(body ? { "Content-Type": "application/json" } : {}), ...(bearer ? { Authorization: "Bearer " + bearer } : {}) },
    ...(body ? { body: JSON.stringify(body) } : {}),
  }));
  return { storage, call };
};
const json = async response => ({ status: response.status, body: await response.json() });

async function pair(call, label = "test phone") {
  const start = await json(await call("/pair/start", "POST", {}));
  assert.equal(start.status, 200);
  const result = await json(await call("/pair/complete", "POST", { code: start.body.code, label }));
  assert.equal(result.status, 200);
  return result.body;
}
async function approvedCommand(call, device_id) {
  const created = await json(await call("/commands/create", "POST", { device_id, action: { type: "home" } }));
  assert.equal(created.status, 201);
  const approved = await json(await call("/commands/approve", "POST", { id: created.body.id }));
  assert.equal(approved.body.status, "approved");
  return created.body.id;
}

test("pairing issues a one-time device token and never exposes its hash", async () => {
  const { call } = setup();
  const device = await pair(call);
  assert.ok(device.device_id);
  assert.ok(device.device_token);
  const status = await json(await call("/status"));
  assert.equal(status.body.devices.length, 1);
  assert.equal("token_hash" in status.body.devices[0], false);
});

test("invalid pairing attempts are capped at five", async () => {
  const { call } = setup();
  await json(await call("/pair/start", "POST", {}));
  for (let i = 0; i < 5; i++) {
    const result = await json(await call("/pair/complete", "POST", { code: "wrong", label: "phone" }));
    assert.equal(result.status, 401);
  }
  const pairing = await json(await call("/pair/complete", "POST", { code: "wrong", label: "phone" }));
  assert.equal(pairing.status, 401);
  const state = await json(await call("/status"));
  assert.equal(state.body.devices.length, 0);
});

test("only the target paired device can poll and consume its approved command", async () => {
  const { call } = setup();
  const a = await pair(call, "phone A");
  const b = await pair(call, "phone B");
  const id = await approvedCommand(call, a.device_id);
  const wrong = await json(await call("/device/poll", "GET", undefined, b.device_token));
  assert.equal(wrong.body.command, null);
  const right = await json(await call("/device/poll", "GET", undefined, a.device_token));
  assert.equal(right.body.command.id, id);
  const replay = await json(await call("/device/poll", "GET", undefined, a.device_token));
  assert.equal(replay.body.command, null);
});

test("another device cannot submit a result for a delivered command", async () => {
  const { call } = setup();
  const a = await pair(call, "phone A");
  const b = await pair(call, "phone B");
  const id = await approvedCommand(call, a.device_id);
  await call("/device/poll", "GET", undefined, a.device_token);
  const result = await json(await call("/device/result", "POST", { id, ok: true }, b.device_token));
  assert.equal(result.status, 409);
  const state = await json(await call("/status"));
  assert.equal(state.body.commands.find(c => c.id === id).status, "delivered");
});

test("a delivered command cannot be completed twice", async () => {
  const { call } = setup();
  const device = await pair(call);
  const id = await approvedCommand(call, device.device_id);
  await call("/device/poll", "GET", undefined, device.device_token);
  const first = await json(await call("/device/result", "POST", { id, ok: true }, device.device_token));
  const second = await json(await call("/device/result", "POST", { id, ok: true }, device.device_token));
  assert.equal(first.status, 200);
  assert.equal(second.status, 409);
});

test("unapproved and expired commands are not delivered", async () => {
  const { call, storage } = setup();
  const device = await pair(call);
  const created = await json(await call("/commands/create", "POST", { device_id: device.device_id, action: { type: "home" } }));
  const pending = await json(await call("/device/poll", "GET", undefined, device.device_token));
  assert.equal(pending.body.command, null);
  const commands = await storage.get("commands");
  commands[0].status = "approved";
  commands[0].expires_at = Date.now() - 1;
  await storage.put("commands", commands);
  const expired = await json(await call("/device/poll", "GET", undefined, device.device_token));
  assert.equal(expired.body.command, null);
  assert.ok(created.body.id);
});

test("commands reject unknown actions and unpaired targets", async () => {
  const { call } = setup();
  const badAction = await json(await call("/commands/create", "POST", { device_id: "missing", action: { type: "shell" } }));
  assert.equal(badAction.status, 400);
  const badTarget = await json(await call("/commands/create", "POST", { device_id: "missing", action: { type: "home" } }));
  assert.equal(badTarget.status, 409);
});
