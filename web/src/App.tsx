import { useEffect, useState } from "react";
import { api } from "./api";
import ServersView from "./views/ServersView";
import ToolsView from "./views/ToolsView";
import PlaygroundView from "./views/PlaygroundView";
import AuditView from "./views/AuditView";
import KeysView from "./views/KeysView";
import GuideView from "./views/GuideView";

const TABS = [
  { key: "servers", label: "服务注册" },
  { key: "tools", label: "工具目录" },
  { key: "playground", label: "调用台" },
  { key: "audit", label: "审计流量" },
  { key: "keys", label: "Key 管理" },
  { key: "guide", label: "怎么讲" },
] as const;

export default function App() {
  const initial = TABS.find(t => location.hash === `#${t.key}`)?.key ?? "servers";
  const [tab, setTabState] = useState<string>(initial);
  const [online, setOnline] = useState(false);

  const setTab = (key: string) => {
    setTabState(key);
    location.hash = key;
  };

  useEffect(() => {
    const onHash = () => {
      const t = TABS.find(x => location.hash === `#${x.key}`);
      if (t) setTabState(t.key);
    };
    window.addEventListener("hashchange", onHash);
    return () => window.removeEventListener("hashchange", onHash);
  }, []);

  useEffect(() => {
    const tick = async () => {
      try { await api.health(); setOnline(true); } catch { setOnline(false); }
    };
    tick();
    const t = setInterval(tick, 5000);
    return () => clearInterval(t);
  }, []);

  return (
    <>
      <header className="topbar">
        <span className="brand">Harbor</span>
        {TABS.map(t => (
          <button key={t.key} className={`nav-btn ${tab === t.key ? "active" : ""}`} onClick={() => setTab(t.key)}>
            {t.label}
          </button>
        ))}
        <span className="health"><span className={`dot ${online ? "on" : "off"}`} />网关 {online ? "在线" : "离线"}</span>
      </header>
      <main className="wrap">
        {tab === "servers" && <ServersView />}
        {tab === "tools" && <ToolsView />}
        {tab === "playground" && <PlaygroundView online={online} />}
        {tab === "audit" && <AuditView />}
        {tab === "keys" && <KeysView />}
        {tab === "guide" && <GuideView />}
      </main>
    </>
  );
}
