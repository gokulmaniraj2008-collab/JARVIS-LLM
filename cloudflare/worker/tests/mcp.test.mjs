import test from "node:test";
import assert from "node:assert/strict";
import { handleMcp } from "../src/mcp.js";

test("MCP initialize returns server capabilities", async () => {
  const response = await handleMcp(new Request("https://worker.test/mcp", {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "initialize", params: { protocolVersion: "2025-03-26" } }),
  }));
  const body = await response.json();
  assert.equal(body.result.serverInfo.name, "jarvis-cloud-mcp");
  assert.equal(body.result.protocolVersion, "2025-03-26");
});

test("MCP tools/list exposes only read-only tools", async () => {
  const response = await handleMcp(new Request("https://worker.test/mcp", {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 2, method: "tools/list" }),
  }));
  const body = await response.json();
  assert.deepEqual(body.result.tools.map((tool) => tool.name), [
    "jarvis_status", "jarvis_project_info", "jarvis_cloud_health",
  ]);
});

test("MCP unknown method returns JSON-RPC method error", async () => {
  const response = await handleMcp(new Request("https://worker.test/mcp", {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 3, method: "not/a/method" }),
  }));
  const body = await response.json();
  assert.equal(body.error.code, -32601);
});
