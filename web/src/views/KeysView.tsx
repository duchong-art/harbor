import { useEffect, useState } from "react";
import { api } from "../api";
import type { ApiKey } from "../types";

export default function KeysView() {
  const [keys, setKeys] = useState<ApiKey[]>([]);
  const [label, setLabel] = useState("");
  const [scope, setScope] = useState("*");
  const [cap, setCap] = useState(5);
  const [refill, setRefill] = useState(2);

  const load = async () => { try { setKeys(await api.keys()); } catch { /* ignore */ } };
  useEffect(() => { void load(); }, []);

  async function add() {
    if (!label) return;
    await api.addKey({ label, scopes: [scope], capacity: cap, refillPerSec: refill });
    setLabel(""); void load();
  }

  return (
    <div className="card">
      <h3>API Key · scope 授权 · 令牌桶</h3>
      <div className="row" style={{ marginBottom: 12 }}>
        <input value={label} onChange={e => setLabel(e.target.value)} placeholder="Key 名称" style={{ width: 160 }} />
        <select value={scope} onChange={e => setScope(e.target.value)}>
          <option value="*">全部上游（*）</option><option value="weather">仅 weather</option>
          <option value="orders">仅 orders</option><option value="kb">仅 kb</option>
        </select>
        <label className="muted">容量 <input type="number" min={1} value={cap} onChange={e => setCap(+e.target.value)} style={{ width: 64 }} /></label>
        <label className="muted">回填/秒 <input type="number" min={0.1} step={0.1} value={refill} onChange={e => setRefill(+e.target.value)} style={{ width: 70 }} /></label>
        <button className="btn small" onClick={add}>签发</button>
      </div>
      <table>
        <thead><tr><th>Key</th><th>secret</th><th>scope</th><th>桶容量</th><th>回填/秒</th><th>当前令牌</th><th>状态</th><th></th></tr></thead>
        <tbody>
          {keys.map(k => (
            <tr key={k.id}>
              <td><b>{k.label}</b><div className="muted mono">{k.id}</div></td>
              <td className="mono">{k.secret}</td>
              <td>{k.scopes.map(s => <span key={s} className="chip blue" style={{ marginRight: 4 }}>{s}</span>)}</td>
              <td>{k.capacity}</td>
              <td>{k.refillPerSec}</td>
              <td><span className={`chip ${k.tokensNow < 1 ? "red" : "green"}`}>{k.tokensNow}</span></td>
              <td>{k.revoked ? <span className="chip red">已吊销</span> : <span className="chip green">有效</span>}</td>
              <td>
                {!k.revoked && <button className="btn ghost small" onClick={() => { void api.revokeKey(k.id).then(load); }}>吊销</button>}{" "}
                <button className="btn ghost small" onClick={() => { void api.resetBucket(k.id).then(load); }}>重置桶</button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="muted" style={{ marginBottom: 0 }}>
        吊销只改状态不删记录，审计仍可回溯到 keyId。小桶 Key（hk-tiny）用于限流演示：容量 2、每秒回填 1。
      </p>
    </div>
  );
}
