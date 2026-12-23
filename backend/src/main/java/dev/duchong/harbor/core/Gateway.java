package dev.duchong.harbor.core;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 调用主链路：鉴权 → 限流 → 熔断 → 转发 → 审计。 */
@Component
public class Gateway {

    public record Result(int status, String outcome, JsonNode body, String error, long latencyMs, long retryAfterMs) {}

    private final Registry registry;
    private final McpClient client;
    private final ToolCatalog catalog;
    private final Audit audit;
    private final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();

    public Gateway(Registry registry, McpClient client, ToolCatalog catalog, Audit audit) {
        this.registry = registry; this.client = client; this.catalog = catalog; this.audit = audit;
    }

    public CircuitBreaker breaker(String upstreamId) {
        return breakers.computeIfAbsent(upstreamId, id -> new CircuitBreaker(3, 6000));
    }

    public Result invoke(Registry.ApiKey key, String qualified, JsonNode args) {
        long t0 = System.nanoTime();
        String argsDigest = digest(args);
        int sep = qualified == null ? -1 : qualified.indexOf("__");
        String upId = sep < 0 ? String.valueOf(qualified) : qualified.substring(0, sep);
        String tool = sep < 0 ? "" : qualified.substring(sep + 2);
        String keyId = key == null ? "-" : key.id();
        String keyLabel = key == null ? "无效 Key" : key.label();

        Registry.Upstream u = registry.upstream(upId);
        if (u == null || !u.enabled() || sep < 0) {
            return finish(keyId, keyLabel, upId, qualified, argsDigest, "unknown_tool",
                    404, null, "工具不存在或上游已下线", t0, 0);
        }
        if (key == null) {
            return finish(keyId, keyLabel, upId, qualified, argsDigest, "unauthorized",
                    401, null, "缺少或无效的 API Key", t0, 0);
        }
        if (!key.allows(upId)) {
            return finish(key.id(), key.label(), upId, qualified, argsDigest, "scope_denied",
                    403, null, "Key 无 " + upId + " 授权（scope 拦截）", t0, 0);
        }
        long retryAfter = registry.bucket(key).tryAcquire();
        if (retryAfter > 0) {
            return finish(key.id(), key.label(), upId, qualified, argsDigest, "rate_limited",
                    429, null, "令牌桶耗尽，" + retryAfter + "ms 后可重试", t0, retryAfter);
        }
        CircuitBreaker cb = breaker(upId);
        if (!cb.allow(System.currentTimeMillis())) {
            return finish(key.id(), key.label(), upId, qualified, argsDigest, "breaker_open",
                    503, null, "熔断器打开，快速失败（不打下游）", t0, 0);
        }
        JsonNode body;
        try {
            var om = new com.fasterxml.jackson.databind.ObjectMapper();
            var call = om.createObjectNode();
            call.put("name", tool);
            call.set("arguments", args == null ? om.createObjectNode() : args);
            body = client.call(u, "tools/call", call);
        } catch (McpClient.UpstreamException e) {
            boolean timed = "timeout".equals(e.errorClass);
            cb.recordFailure(System.currentTimeMillis());
            String outcome = timed ? "timeout" : "upstream_error";
            if ("rpc_error".equals(e.errorClass)) outcome = "rpc_error";
            return finish(key.id(), key.label(), upId, qualified, argsDigest, outcome,
                    502, null, e.getMessage(), t0, 0);
        }
        cb.recordSuccess();
        boolean isError = body != null && body.path("isError").asBoolean(false);
        return finish(key.id(), key.label(), upId, qualified, argsDigest, isError ? "tool_error" : "ok",
                isError ? 502 : 200, body, isError ? "上游业务报错（isError=true）" : null, t0, 0);
    }

    private Result finish(String keyId, String keyLabel, String upId, String qualified, String argsDigest,
                          String outcome, int status, JsonNode body, String error, long t0, long retryAfter) {
        long ms = (System.nanoTime() - t0) / 1_000_000;
        audit.record(keyId, keyLabel, upId, qualified, argsDigest, outcome, ms, error);
        return new Result(status, outcome, body, error, ms, retryAfter);
    }

    private static String digest(JsonNode args) {
        if (args == null) return "{}";
        String s = args.toString();
        return s.length() > 120 ? s.substring(0, 117) + "..." : s;
    }
}
