# Harbor

**MCP 网关 / 工具平台** —— 一个把「Agent 接上一堆工具之后，流量怎么管」全部摊开看的演示系统。

不做第 N 个 MCP demo。Harbor 站在 Agent 和上游 MCP 服务中间，用三个虚构上游（天气 / 订单 / 知识库）当剧本，演示工具平台真正要解决的四件事：

1. **鉴权与授权** —— 每个请求先过 API Key，再按 Key 的 scope 过滤：未授权的工具连 `tools/list` 都看不见，调用时在发起任何网络请求之前就被 403 拦下。吊销的 Key 与缺 Key 分别终结，三种失败各有各的审计结局。
2. **限流怎么给出退避依据** —— 每把 Key 一个令牌桶：容量=允许突发，回填=稳态吞吐。打爆之后 429 携带 `Retry-After`，客户端拿到明确的退避时间，而不是自己瞎猜。
3. **上游坏了怎么不拖垮全网** —— 熔断器按上游隔离（kb 熔断不拖累 weather）：连续 3 次失败打开，冷却期内 503 快速失败、一个请求都不打到上游；半开只放行一次探测，失败立即回 OPEN 重新计时。
4. **每一次调用都留痕** —— 鉴权失败、限流、熔断、超时、RPC 错误、工具业务错误、成功放行——所有结局走同一条审计写入路径，内存环形缓冲 + JSONL 落盘 + SSE 实时推流是同一事件流的三个投影，前端「审计流量」页逐条直播。

另外，**Harbor 自己就是一个标准 MCP Server**：下游任何 Agent 只需接一个端点 `POST /mcp` + 一把 Key，就拿到聚合后的全部工具（`upstream__tool` 命名空间解决重名），协议层完整支持 initialize / ping / tools/list / tools/call。

## 快速开始

```bash
npm run setup            # 前端依赖
npm run dev              # 3 个 Python 上游 + Java 网关 :8899 + Web :5175
```

打开 http://127.0.0.1:5175 ：

- **服务注册** —— 三个上游的握手状态、工具数、熔断器实时状态；一键全量刷新工具目录。
- **工具目录** —— 聚合后的工具清单，破坏性 / 只读标注，Schema 展开，搜索过滤。
- **调用台** —— 换 Key、选工具、填参数直接打；403 / 429 / 502 / 503 现场复现。
- **审计流量** —— SSE 实时流 + 「播放七步剧本」按钮：正常放行 → scope 拦截 → 令牌桶打爆 → 上游变慢超时 → 熔断打开 → 503 快速失败 → 半开探测恢复，16 秒讲完全部机制。
- **Key 管理** —— 现场签发（容量 / 回填速率随便填）、吊销、重置桶，实时显示桶内余量。
- **怎么讲** —— 三分钟演示脚本和追问应答。

```bash
npm test                 # JUnit：令牌桶 / 熔断器 / 网关鉴权限流路径 / 命名空间
npm run typecheck        # 前端 tsc --noEmit
```

## 直接 curl 验证网关即 MCP Server

```bash
curl -s -X POST http://127.0.0.1:8899/mcp \
  -H 'Content-Type: application/json' -H 'X-API-Key: hk-demo-full' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
```

换 `hk-weather-only` 再打一次：`orders__*` 工具直接从列表里消失——scope 过滤发生在发现层，不只是调用层。

## 架构

```
backend/src/main/java/dev/duchong/harbor/
  core/TokenBucket.java      每 Key 一个桶：capacity=突发，refillPerSec=稳态，429 带 Retry-After
  core/CircuitBreaker.java   每上游一个：CLOSED →(3 连败)→ OPEN →(冷却 6s)→ HALF_OPEN →(探测)→ CLOSED/OPEN
  core/Registry.java         上游与 Key 的注册表，scope 匹配，var/state.json 持久化
  core/McpClient.java        最小 MCP-over-HTTP 客户端：initialize 握手 + JSON-RPC POST，错误分类
  core/ToolCatalog.java      聚合 tools/list，upstream__tool 命名空间，读 destructiveHint
  core/Audit.java            环形缓冲 + JSONL 追加 + SSE 广播，同一事件三个投影
  core/Gateway.java          主管线：404 → 401 → 403 → 429 → 503 → 502 → 200，每条路径都落审计
  core/DemoRunner.java       七步剧本，含混沌注入（让 kb 变慢触发超时与熔断）
  api/ApiController.java     /api 管理面（前端用）
  api/McpEndpoint.java       /mcp 数据面（下游 Agent 用），标准 JSON-RPC 2.0
upstreams/                   三个零依赖 Python stdlib MCP mock，带 /admin/chaos 注入
web/src/views/               React 18 + TS + Vite，6 个页面，无 UI 框架
```

设计约束：

- **网关是收口点** —— 上游协议差异、鉴权、限流、熔断、审计全部在网关一处终结；上游和下游 Agent 都不需要知道彼此的存在。
- **故障域按上游隔离** —— 熔断器绑定上游实例而不是工具或 Key，一个上游烂掉不影响其它路由。
- **审计不允许旁路** —— Gateway 的每条 return 路径都经过同一个 `finish()`，不存在「失败就不记」的分支。
- **最小依赖** —— 后端只有 Spring Boot starter-web + JDK HttpClient；上游 mock 零第三方依赖；前端零组件库。
- **状态可重启** —— 上游 / Key / 桶配置持久化到 `var/state.json`，审计追加到 `var/audit.jsonl`，仓库不携带运行时数据。

## 说明

天气、订单、知识库及所有 Key 均为虚构剧本，用于演示网关机制，与任何真实业务无关。
