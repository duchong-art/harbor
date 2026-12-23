import type { ApiKey, AuditEvent, InvokeResult, Tool, Upstream } from "./types";

async function j<T>(url: string, init?: RequestInit): Promise<T> {
  const r = await fetch(url, init);
  if (!r.ok && r.status >= 500) throw new Error(`HTTP ${r.status}`);
  return r.json() as Promise<T>;
}

const JSON_HDR = { "Content-Type": "application/json" };

export const api = {
  health: () => j<{ ok: boolean }>("/api/health"),
  servers: () => j<Upstream[]>("/api/servers"),
  refreshAll: () => j<Record<string, string>>("/api/servers/refresh", { method: "POST" }),
  refreshOne: (id: string) => j<Record<string, string>>(`/api/servers/${id}/refresh`, { method: "POST" }),
  tools: () => j<Tool[]>("/api/tools"),
  keys: () => j<ApiKey[]>("/api/keys"),
  addKey: (body: object) => j<{ ok: boolean }>("/api/keys", { method: "POST", headers: JSON_HDR, body: JSON.stringify(body) }),
  revokeKey: (id: string) => j<{ ok: boolean }>(`/api/keys/${id}/revoke`, { method: "POST" }),
  resetBucket: (id: string) => j<{ ok: boolean }>(`/api/keys/${id}/reset-bucket`, { method: "POST" }),
  invoke: (body: object) => j<InvokeResult>("/api/invoke", { method: "POST", headers: JSON_HDR, body: JSON.stringify(body) }),
  audit: (n = 200) => j<AuditEvent[]>(`/api/audit?n=${n}`),
  demoRun: () => j<{ state: string }>("/api/demo/run", { method: "POST" }),
};

export function subscribeAudit(onEvent: (e: AuditEvent) => void): () => void {
  const es = new EventSource("/api/audit/stream");
  es.addEventListener("audit", (ev) => onEvent(JSON.parse((ev as MessageEvent).data)));
  return () => es.close();
}
