export default function GuideView() {
  return (
    <div className="card" style={{ maxWidth: 860 }}>
      <h3>三分钟演示脚本</h3>
      <ol style={{ lineHeight: 2 }}>
        <li><b>开场（服务注册）</b>：三个上游 MCP 服务，Harbor 通过标准 initialize → tools/list 握手聚合出 4 个工具，重名靠命名空间解决。</li>
        <li><b>审计页点「播放七步剧本」</b>，按序讲：正常放行 → scope 拦截（403）→ 令牌桶打爆（429 + Retry-After）→ 上游变慢触发超时 → 连续 3 次失败熔断打开（503 快速失败，不打上游）→ 冷却后半开探测恢复。</li>
        <li><b>调用台</b>：换 hk-weather-only 调 orders 工具现场复现 403；换 hk-tiny 连点复现 429。</li>
        <li><b>Key 管理</b>：现场签发一个容量 1 的桶，说明容量=突发上限、回填=稳态吞吐。</li>
      </ol>
      <h3 style={{ marginTop: 18 }}>追问应答</h3>
      <ul style={{ lineHeight: 2 }}>
        <li><b>为什么网关自己也是 MCP Server？</b>下游任何 Agent 只需接一个端点 /mcp + 一个 Key，就拿到全部工具；tools/list 还会按 Key 的 scope 过滤，未授权的工具连发现都发现不了。</li>
        <li><b>熔断为什么按上游隔离？</b>故障域是上游服务，kb 熔断不能拖累 weather；半开只放行一次探测，失败立即回 OPEN。</li>
        <li><b>限流为什么用令牌桶不用固定窗口？</b>允许受控突发（桶容量）同时限制稳态速率（回填），并且 429 带 Retry-After 给客户端明确的退避依据。</li>
        <li><b>审计怎么保证不漏？</b>鉴权失败、限流、熔断、超时、RPC 错误全部在网关侧终结，五种结局走同一条审计写入路径，SSE 与 JSONL 是同一事件的两个投影。</li>
        <li><b>上游协议不兼容怎么办？</b>当前实现 Streamable HTTP（JSON-RPC over POST）；stdio 型上游可以起一个本地代理进程注册进来，协议层在 McpClient 一处收口。</li>
      </ul>
      <h3 style={{ marginTop: 18 }}>直接 curl 验证网关即 MCP Server</h3>
      <pre className="mono" style={{ background: "#fafbfc", border: "1px solid var(--line)", borderRadius: 8, padding: 12, whiteSpace: "pre-wrap" }}>
{`curl -s -X POST http://127.0.0.1:8899/mcp \\
  -H 'Content-Type: application/json' -H 'X-API-Key: hk-demo-full' \\
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'`}
      </pre>
    </div>
  );
}
