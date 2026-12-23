import { useEffect, useState } from "react";
import { api } from "../api";
import type { Upstream } from "../types";

export default function ServersView() {
  const [list, setList] = useState<Upstream[]>([]);
  const [refreshing, setRefreshing] = useState(false);
  const [msg, setMsg] = useState("");

  const load = async () => setList(await api.servers());
  useEffect(() => { void (async () => { try { await api.refreshAll(); await load(); } catch { /* 网关未起 */ } })(); }, []);

  async function refreshAll() {
    setRefreshing(true); setMsg("");
    try {
      const r = await api.refreshAll();
      await load();
      setMsg(Object.entries(r).map(([k, v]) => `${k}: ${v}`).join(" · "));
    } finally { setRefreshing(false); }
  }

  const breakerChip = (b: Upstream["breaker"]) =>
    b === "CLOSED" ? <span className="chip green">熔断闭合</span>
      : b === "HALF_OPEN" ? <span className="chip orange">半开探测</span>
        : <span className="chip red">熔断打开</span>;

  return (
    <div className="card">
      <div className="row" style={{ marginBottom: 12 }}>
        <h3 style={{ margin: 0 }}>上游 MCP 服务</h3>
        <button className="btn small" disabled={refreshing} onClick={refreshAll}>{refreshing ? "拉取中…" : "全量刷新工具目录"}</button>
        <span className="muted">{msg}</span>
      </div>
      <table>
        <thead>
          <tr><th>服务</th><th>端点</th><th>超时</th><th>工具数</th><th>熔断状态</th><th>连续失败</th><th>说明</th></tr>
        </thead>
        <tbody>
          {list.map(u => (
            <tr key={u.id}>
              <td><b className="mono">{u.id}</b><div className="muted">{u.name}</div></td>
              <td className="mono">{u.baseUrl}</td>
              <td>{u.timeoutMs}ms</td>
              <td>{u.toolCount === 0 ? <span className="chip red">0</span> : <span className="chip blue">{u.toolCount}</span>}</td>
              <td>{breakerChip(u.breaker)}</td>
              <td>{u.consecutiveFailures}</td>
              <td className="muted">{u.description}</td>
            </tr>
          ))}
          {!list.length && <tr><td colSpan={7} className="muted">网关未就绪，先运行 npm run dev</td></tr>}
        </tbody>
      </table>
      <p className="muted" style={{ marginBottom: 0 }}>
        工具目录来自各上游的 tools/list（标准 MCP 握手：initialize → notifications/initialized → tools/list）。
        上游掉线时这里显示 0 工具，熔断列反映运行时真实状态——去「审计流量」点剧本可当场触发。
      </p>
    </div>
  );
}
