const PROTOCOL_VERSION = "2025-03-26";
const REPO = "gokulmaniraj2008-collab/JARVIS-LLM";

function rpc(id, result) {
  return Response.json({ jsonrpc: "2.0", id, result }, {
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}
function error(id, code, message) {
  return Response.json({ jsonrpc: "2.0", id, error: { code, message } }, {
    status: 400, headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}
const tools = [
  {
    name: "jarvis_status",
    description: "Get the public status and capabilities of the JARVIS-LLM project. Read-only.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
  {
    name: "jarvis_project_info",
    description: "Read public GitHub metadata for the JARVIS-LLM repository, including its default branch and visibility. Read-only.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
  {
    name: "jarvis_cloud_health",
    description: "Check whether the configured JARVIS Cloud Worker is reachable and report its public health status. Does not expose secrets.",
    inputSchema: { type: "object", properties: {}, additionalProperties: false },
  },
];

async function callTool(name, requestUrl) {
  if (name === "jarvis_status") {
    return {
      content: [{ type: "text", text: JSON.stringify({
        project: "JARVIS-LLM",
        purpose: "English, Tamil and Tanglish assistant and from-scratch small language-model learning project",
        mcp: "connected",
        access: "read-only starter",
        availableTools: tools.map((tool) => tool.name),
        writeActions: "Not enabled; GitHub changes, deployments and phone actions require authenticated, explicit approval workflows.",
      }, null, 2) }],
    };
  }
  if (name === "jarvis_project_info") {
    const response = await fetch(`https://api.github.com/repos/${REPO}`, {
      headers: { Accept: "application/vnd.github+json", "User-Agent": "JARVIS-MCP" },
    });
    if (!response.ok) throw new Error("GitHub repository lookup failed");
    const repo = await response.json();
    return { content: [{ type: "text", text: JSON.stringify({
      name: repo.full_name, description: repo.description, defaultBranch: repo.default_branch,
      visibility: repo.visibility, url: repo.html_url, updatedAt: repo.updated_at,
    }, null, 2) }] };
  }
  if (name === "jarvis_cloud_health") {
    const healthUrl = new URL("/health", requestUrl);
    const response = await fetch(healthUrl, { headers: { Accept: "application/json" } });
    if (!response.ok) throw new Error("JARVIS Cloud health endpoint is unavailable");
    const health = await response.json();
    return { content: [{ type: "text", text: JSON.stringify(health, null, 2) }] };
  }
  throw new Error("Unknown tool");
}

export async function handleMcp(request) {
  if (request.method !== "POST") {
    return new Response("MCP endpoint accepts POST JSON-RPC requests.", {
      status: 405, headers: { Allow: "POST", "Content-Type": "text/plain; charset=utf-8" },
    });
  }
  let body;
  try { body = await request.json(); } catch { return error(null, -32700, "Parse error"); }
  if (!body || body.jsonrpc !== "2.0" || typeof body.method !== "string") {
    return error(body?.id ?? null, -32600, "Invalid JSON-RPC request");
  }
  if (body.method === "notifications/initialized" || body.method === "notifications/cancelled") {
    return new Response(null, { status: 202 });
  }
  if (body.method === "initialize") {
    return rpc(body.id, {
      protocolVersion: PROTOCOL_VERSION,
      capabilities: { tools: { listChanged: false } },
      serverInfo: { name: "jarvis-cloud-mcp", version: "0.1.0" },
      instructions: "JARVIS-LLM read-only MCP bridge. It can report project and cloud status. It cannot modify GitHub, deploy services, or control a phone.",
    });
  }
  if (body.method === "ping") return rpc(body.id, {});
  if (body.method === "tools/list") return rpc(body.id, { tools });
  if (body.method === "tools/call") {
    const name = body.params?.name;
    try {
      const result = await callTool(name, request.url);
      return rpc(body.id, { ...result, isError: false });
    } catch (e) {
      return rpc(body.id, {
        content: [{ type: "text", text: e instanceof Error ? e.message : "Tool failed" }],
        isError: true,
      });
    }
  }
  return error(body.id ?? null, -32601, "Method not found");
}
