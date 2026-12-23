import { useEffect, useMemo, useState } from "react";
import { api } from "../api";
import type { ApiKey, InvokeResult, Tool } from "../types";

export default function PlaygroundView({ online }: { online: boolean }) {
  const [tools, setTools] = useState<Tool[]>([]);
  const [keys, setKeys] = useState<ApiKey[]>([]);
  const [tool, setTool] = useState("");
  const [secret, setSecret] = useState("hk-demo-full");
  const [argsText, setArgsText] = useState("{}");
  const [result, setResult] = useState<InvokeResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState("");

  useEffect(() => {
    void (async () => {
      try {
        const [ts, ks] = await Promise.all([api.tools(), api.keys()]);
        setTools(ts); setKeys(ks);
        if (ts.length && !tool) setTool(ts[0].qualified);
      } catch { /* ignore */ }
    })();
  }, []);

  const cur = useMemo(() => tools.find(t => t.qualified === tool), [tools, tool]);

  function pickTool(q: string) {
    setTool(q); setResult(null);
    const t = tools.find(x => x.qualified === q);
    const req: string[] = t?.inputSchema?.required ?? [];
    const props = t?.inputSchema?.properties ?? {};
    const demo: Record<string, string> = { city: "福州", orderNo: "SO-3121", query: "熔断器" };
    setArgsText(JSON.stringify(Object.fromEntries(req.map(k => [k, demo[k] ?? ""])), null, 2));
  }

  async function run() {
    setBusy(true); setErr(""); setResult(null);
    try {
      const args = JSON.parse(argsText || "{}");
      setResult(await api.invoke({ secret, tool, args }));
    } catch (e) { setErr(String((e as Error).message)); }
    finally { setBusy(false); }
  }

  const outcomeChip = (r: InvokeResult) => {
    const tone = r.outcome === "ok" ? "green"
      : r.outcome === "rate_limited" || r.outcome === "breaker_open" ? "orange"
        : r.outcome === "demo_note" ? "blue" : "red";
    return <span className={`chip ${tone}`}>{r.status} · {r.outcome}</span>;
  };

  return (
    <div className="grid2">
      <div className="card">
        <h3>发起调用（走网关完整链路）</h3>
        <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          <label className="muted">API Key（secret）
            <select value={secret} onChange={e => setSecret(e.target.value)} style={{ marginTop: 4, width: "100%" }}>
              {keys.map(k => <option key={k.id} value={k.secret} disabled={k.revoked}>
                {k.label} · {k.secret}{k.revoked ? "（已吊销）" : ""}
              </option>)}
            </select>
          </label>
          <label className="muted">工具
            <select value={tool} onChange={e => pickTool(e.target.value)} style={{ marginTop: 4, width: "100%" }}>
              {tools.map(t => <option key={t.qualified} value={t.qualified}>{t.qualified}{t.destructive ? " ⚠" : ""}</option>)}
            </select>
          </label>
          {cur && <div className="muted">{cur.description}</div>}
          <label className="muted">参数 JSON
            <textarea value={argsText} onChange={e => setArgsText(e.target.value)} rows={5}
                      className="mono" style={{ marginTop: 4, resize: "vertical" }} />
          </label>
          <div><button className="btn" disabled={busy || !online || !tool} onClick={run}>{busy ? "调用中…" : "调用"}</button></div>
          {err && <div style={{ color: "var(--red)", fontSize: 12 }}>{err}</div>}
        </div>
      </div>
      <div className="card">
        <h3>响应</h3>
        {!result && !err && <div className="muted" style={{ padding: "30px 0", textAlign: "center" }}>
          选 Key + 工具点「调用」——401/403/429/503/502 都会带语义原样返回，并同步落审计流。
        </div>}
        {result && (
          <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
            <div className="row">
              {outcomeChip(result)}
              <span className="chip gray">{result.latencyMs}ms</span>
              {result.retryAfterMs > 0 && <span className="chip orange">Retry-After {result.retryAfterMs}ms</span>}
            </div>
            {result.error && <div style={{ color: "var(--red)", fontSize: 13 }}>{result.error}</div>}
            <pre className="mono" style={{ background: "#fafbfc", border: "1px solid var(--line)", borderRadius: 8, padding: 12, margin: 0, whiteSpace: "pre-wrap" }}>
              {JSON.stringify(result.body, null, 2)}
            </pre>
          </div>
        )}
      </div>
    </div>
  );
}
