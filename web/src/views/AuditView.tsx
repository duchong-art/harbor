import { useEffect, useRef, useState } from "react";
import { api, subscribeAudit } from "../api";
import type { AuditEvent } from "../types";

const TONE: Record<string, string> = {
  ok: "green", tool_error: "orange", unauthorized: "red", scope_denied: "red",
  rate_limited: "orange", breaker_open: "red", timeout: "red", upstream_error: "red",
  rpc_error: "orange", unknown_tool: "gray", demo_note: "blue",
};

const LABEL: Record<string, string> = {
  ok: "放行", tool_error: "工具报错", unauthorized: "无 Key", scope_denied: "scope 拦截",
  rate_limited: "限流 429", breaker_open: "熔断 503", timeout: "上游超时", upstream_error: "上游异常",
  rpc_error: "RPC 错误", unknown_tool: "未知工具", demo_note: "剧本",
};

export default function AuditView() {
  const [events, setEvents] = useState<AuditEvent[]>([]);
  const [demoing, setDemoing] = useState(false);
  const box = useRef<HTMLDivElement>(null);

  useEffect(() => {
    void (async () => { try { setEvents(await api.audit(120)); } catch { /* ignore */ } })();
    const off = subscribeAudit(e => setEvents(prev => [...prev.slice(-400), e]));
    return off;
  }, []);

  useEffect(() => {
    if (box.current) box.current.scrollTop = box.current.scrollHeight;
  }, [events]);

  async function runDemo() {
    setDemoing(true);
    try { await api.demoRun(); setTimeout(() => setDemoing(false), 16000); }
    catch { setDemoing(false); }
  }

  return (
    <div className="card" style={{ display: "flex", flexDirection: "column", height: "calc(100vh - 130px)" }}>
      <div className="row" style={{ marginBottom: 8 }}>
        <h3 style={{ margin: 0 }}>审计流量（SSE 实时）</h3>
        <button className="btn small" disabled={demoing} onClick={runDemo}>{demoing ? "剧本播放中…" : "播放七步剧本"}</button>
        <span className="muted">鉴权 → 限流 → 熔断 → 转发 → 审计，每一步都留痕；剧本覆盖全部结局</span>
      </div>
      <div ref={box} style={{ flex: 1, overflow: "auto" }}>
        <table>
          <thead><tr>
            <th style={{ width: 46 }}>#</th><th style={{ width: 84 }}>结局</th><th style={{ width: 150 }}>Key</th>
            <th style={{ width: 200 }}>工具</th><th style={{ width: 70 }}>耗时</th><th>参数 / 备注</th>
          </tr></thead>
          <tbody>
            {events.map(e => (
              <tr key={e.seq} style={e.outcome === "demo_note" ? { background: "var(--blue-soft)" } : undefined}>
                <td className="muted">{e.seq}</td>
                <td><span className={`chip ${TONE[e.outcome] ?? "gray"}`}>{LABEL[e.outcome] ?? e.outcome}</span></td>
                <td className="mono">{e.keyId}</td>
                <td className="mono">{e.tool}</td>
                <td className="mono">{e.latencyMs}ms</td>
                <td className="muted mono">{e.note ?? e.argsDigest}</td>
              </tr>
            ))}
            {!events.length && <tr><td colSpan={6} className="muted" style={{ textAlign: "center", padding: 30 }}>
              暂无事件——点「播放七步剧本」或去调用台手动发起</td></tr>}
          </tbody>
        </table>
      </div>
    </div>
  );
}
