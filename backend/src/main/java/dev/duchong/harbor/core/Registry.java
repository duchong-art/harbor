package dev.duchong.harbor.core;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 网关状态：上游注册表 + API Key。内存为准，变更落 var/state.json。 */
@Component
public class Registry {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Upstream(String id, String name, String baseUrl, int timeoutMs, boolean enabled, String description) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApiKey(String id, String secret, String label, Set<String> scopes,
                         double capacity, double refillPerSec, boolean revoked) {
        public boolean allows(String upstreamId) {
            return !revoked && (scopes.contains("*") || scopes.contains(upstreamId));
        }
    }

    private static final Path STATE = Path.of("var/state.json");

    private final Map<String, Upstream> upstreams = new ConcurrentHashMap<>();
    private final Map<String, ApiKey> keys = new ConcurrentHashMap<>();
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final ObjectMapperHolder om;

    public Registry(ObjectMapperHolder om) {
        this.om = om;
        seed();
        load();
        for (ApiKey k : keys.values()) resetBucket(k);
    }

    private void seed() {
        if (!upstreams.isEmpty()) return;
        upstreams.put("weather", new Upstream("weather", "天气服务", "http://127.0.0.1:8801/mcp", 2000, true, "确定性虚构天气数据，支持故障注入"));
        upstreams.put("orders", new Upstream("orders", "订单服务", "http://127.0.0.1:8802/mcp", 2000, true, "订单查询与退款（退款带 destructive 注解）"));
        upstreams.put("kb", new Upstream("kb", "知识库检索", "http://127.0.0.1:8803/mcp", 1500, true, "文档检索，演示超时与熔断"));
        keys.put("demo-full", new ApiKey("demo-full", "hk-demo-full", "全量演示 Key", Set.of("*"), 100, 50, false));
        keys.put("weather-only", new ApiKey("weather-only", "hk-weather-only", "仅限天气", Set.of("weather"), 100, 50, false));
        keys.put("tiny", new ApiKey("tiny", "hk-tiny", "小桶限流演示", Set.of("*"), 2, 1, false));
    }

    private void load() {
        if (!Files.exists(STATE)) { save(); return; }
        try {
            Snapshot s = om.mapper().readValue(Files.readString(STATE), Snapshot.class);
            if (s.upstreams != null) for (Upstream u : s.upstreams) upstreams.put(u.id(), u);
            if (s.keys != null) for (ApiKey k : s.keys) keys.put(k.id(), k);
        } catch (IOException ignored) { /* 状态损坏则退回种子数据 */ }
    }

    public synchronized void save() {
        try {
            Files.createDirectories(STATE.getParent());
            Files.writeString(STATE, om.mapper().writeValueAsString(
                    new Snapshot(List.copyOf(upstreams.values()), List.copyOf(keys.values()))));
        } catch (IOException ignored) { /* 演示环境，落盘失败不影响内存态 */ }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Snapshot(List<Upstream> upstreams, List<ApiKey> keys) {}

    public Map<String, Upstream> upstreams() { return upstreams; }
    public Map<String, ApiKey> keys() { return keys; }

    public Upstream upstream(String id) { return upstreams.get(id); }

    public ApiKey keyBySecret(String secret) {
        for (ApiKey k : keys.values()) if (k.secret().equals(secret)) return k;
        return null;
    }

    public ApiKey key(String id) { return keys.get(id); }

    public void upsertUpstream(Upstream u) { upstreams.put(u.id(), u); save(); }
    public void removeUpstream(String id) { upstreams.remove(id); save(); }

    public ApiKey addKey(ApiKey k) { keys.put(k.id(), k); resetBucket(k); save(); return k; }
    public void revokeKey(String id) {
        ApiKey k = keys.get(id);
        if (k != null) { keys.put(id, new ApiKey(k.id(), k.secret(), k.label(), k.scopes(), k.capacity(), k.refillPerSec(), true)); save(); }
    }
    public void deleteKey(String id) { keys.remove(id); buckets.remove(id); save(); }

    public TokenBucket bucket(ApiKey k) {
        return buckets.computeIfAbsent(k.id(), id -> new TokenBucket(k.capacity(), k.refillPerSec()));
    }

    public void resetBucket(ApiKey k) {
        buckets.put(k.id(), new TokenBucket(k.capacity(), k.refillPerSec()));
    }

    /** 聚合工具目录用：id -> upstream 的稳定顺序副本 */
    public LinkedHashMap<String, Upstream> ordered() {
        var m = new LinkedHashMap<String, Upstream>();
        upstreams.keySet().stream().sorted().forEach(id -> m.put(id, upstreams.get(id)));
        return m;
    }
}
