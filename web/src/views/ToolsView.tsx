import { useEffect, useState } from "react";
import { api } from "../api";
import type { Tool } from "../types";

export default function ToolsView() {
  const [tools, setTools] = useState<Tool[]>([]);
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);

  useEffect(() => { void (async () => { try { setTools(await api.tools()); } catch { /* ignore */ } })(); }, []);

  const shown = tools.filter(t =>
    !q || t.qualified.includes(q) || t.description.includes(q));

  return (
    <div className="card">
      <div className="row" style={{ marginBottom: 12 }}>
        <h3 style={{ margin: 0 }}>聚合工具目录</h3>
        <input value={q} onChange={e => setQ(e.target.value)} placeholder="搜索工具名 / 描述" style={{ width: 260 }} />
        <span className="muted">{shown.length} / {tools.length} 个 · 命名空间 upstream__tool 解决重名冲突</span>
      </div>
      <table>
        <thead><tr><th style={{ width: 240 }}>工具</th><th>描述</th><th style={{ width: 120 }}>注解</th><th style={{ width: 110 }}>入参</th></tr></thead>
        <tbody>
          {shown.map(t => (
            <tr key={t.qualified}>
              <td className="mono"><b>{t.qualified}</b></td>
              <td>{t.description}</td>
              <td>
                {t.destructive && <span className="chip red">高危写</span>}{" "}
                {t.readOnly && <span className="chip green">只读</span>}
              </td>
              <td>
                <button className="btn ghost small" onClick={() => setOpen(open === t.qualified ? null : t.qualified)}>
                  {open === t.qualified ? "收起" : "Schema"}
                </button>
              </td>
            </tr>
          ))}
          {open && (
            <tr><td colSpan={4}><pre className="mono" style={{ margin: 0, whiteSpace: "pre-wrap" }}>
              {JSON.stringify(shown.find(t => t.qualified === open)?.inputSchema, null, 2)}
            </pre></td></tr>
          )}
          {!shown.length && <tr><td colSpan={4} className="muted">暂无工具，先去「服务注册」全量刷新</td></tr>}
        </tbody>
      </table>
    </div>
  );
}
