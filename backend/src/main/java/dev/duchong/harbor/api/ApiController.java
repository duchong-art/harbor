package dev.duchong.harbor.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.duchong.harbor.core.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final Registry registry;
    private final Gateway gateway;
    private final ToolCatalog catalog;
    private final Audit audit;
    private final DemoRunner demo;
    private final ObjectMapper om = new ObjectMapper();

    public ApiController(Registry registry, Gateway gateway, ToolCatalog catalog, Audit audit, DemoRunner demo) {
        this.registry = registry; this.gateway = gateway; this.catalog = catalog; this.audit = audit; this.demo = demo;
    }

    @GetMapping("/health")
    public Map<String, Object> health() { return Map.of("ok", true, "auditTotal", audit.total()); }

    @GetMapping("/servers")
    public List<Map<String, Object>> servers() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Registry.Upstream u : registry.ordered().values()) {
            out.add(Map.of(
                    "id", u.id(), "name", u.name(), "baseUrl", u.baseUrl(),
                    "timeoutMs", u.timeoutMs(), "enabled", u.enabled(), "description", u.description(),
                    "toolCount", catalog.of(u.id()).size(),
                    "breaker", gateway.breaker(u.id()).state().name(),
                    "consecutiveFailures", gateway.breaker(u.id()).consecutiveFailures()));
        }
        return out;
    }

    @PostMapping("/servers/refresh")
    public Map<String, Object> refreshAll() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Registry.Upstream u : registry.ordered().values()) out.put(u.id(), catalog.refresh(u));
        return out;
    }

    @PostMapping("/servers/{id}/refresh")
    public Map<String, Object> refreshOne(@PathVariable String id) {
        Registry.Upstream u = registry.upstream(id);
        if (u == null) return Map.of("error", "unknown upstream");
        return Map.of(id, catalog.refresh(u));
    }

    @PostMapping("/servers")
    public Map<String, Object> upsert(@RequestBody Registry.Upstream u) {
        registry.upsertUpstream(u);
        return Map.of("ok", true, "refresh", catalog.refresh(registry.upstream(u.id())));
    }

    @DeleteMapping("/servers/{id}")
    public Map<String, Object> remove(@PathVariable String id) {
        registry.removeUpstream(id);
        catalog.drop(id);
        return Map.of("ok", true);
    }

    @GetMapping("/tools")
    public List<Map<String, Object>> tools() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ToolCatalog.Tool t : catalog.all()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("qualified", t.qualified());
            m.put("upstream", t.upstream());
            m.put("name", t.name());
            m.put("description", t.description());
            m.put("destructive", t.destructive());
            m.put("readOnly", t.readOnly());
            m.put("inputSchema", t.inputSchema());
            out.add(m);
        }
        return out;
    }

    @GetMapping("/keys")
    public List<Map<String, Object>> keys() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Registry.ApiKey k : registry.keys().values()) {
            out.add(Map.of("id", k.id(), "secret", k.secret(), "label", k.label(),
                    "scopes", k.scopes(), "capacity", k.capacity(), "refillPerSec", k.refillPerSec(),
                    "revoked", k.revoked(), "tokensNow", Math.floor(registry.bucket(k).available())));
        }
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("id"))));
        return out;
    }

    @PostMapping("/keys")
    public Map<String, Object> addKey(@RequestBody Map<String, Object> body) {
        String id = "k-" + UUID.randomUUID().toString().substring(0, 6);
        Set<String> scopes = body.get("scopes") instanceof List<?> l
                ? new HashSet<>(l.stream().map(String::valueOf).toList()) : Set.of("*");
        double cap = ((Number) body.getOrDefault("capacity", 20)).doubleValue();
        double refill = ((Number) body.getOrDefault("refillPerSec", 10)).doubleValue();
        String label = String.valueOf(body.getOrDefault("label", "未命名 Key"));
        Registry.ApiKey k = new Registry.ApiKey(id, "hk-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16),
                label, scopes, cap, refill, false);
        registry.addKey(k);
        return Map.of("ok", true, "key", k);
    }

    @PostMapping("/keys/{id}/revoke")
    public Map<String, Object> revoke(@PathVariable String id) { registry.revokeKey(id); return Map.of("ok", true); }

    @PostMapping("/keys/{id}/reset-bucket")
    public Map<String, Object> resetBucket(@PathVariable String id) {
        Registry.ApiKey k = registry.key(id);
        if (k != null) registry.resetBucket(k);
        return Map.of("ok", true);
    }

    @PostMapping("/invoke")
    public ResponseEntity<Object> invoke(@RequestBody Map<String, Object> body) {
        String secret = String.valueOf(body.getOrDefault("secret", ""));
        String qualified = String.valueOf(body.getOrDefault("tool", ""));
        JsonNode args = om.valueToTree(body.getOrDefault("args", Map.of()));
        Registry.ApiKey key = registry.keyBySecret(secret);
        Gateway.Result r = gateway.invoke(key, qualified, args);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", r.status());
        out.put("outcome", r.outcome());
        out.put("latencyMs", r.latencyMs());
        out.put("retryAfterMs", r.retryAfterMs());
        out.put("error", r.error());
        out.put("body", r.body());
        return ResponseEntity.status(r.status()).body(out);
    }

    @GetMapping("/audit")
    public List<Audit.Event> audit(@RequestParam(defaultValue = "200") int n) { return audit.recent(n); }

    @GetMapping("/audit/stream")
    public SseEmitter stream() { return audit.subscribe(); }

    @PostMapping("/demo/run")
    public Map<String, Object> demoRun() { return Map.of("state", demo.start()); }

    @GetMapping("/demo/status")
    public Map<String, Object> demoStatus() { return Map.of("running", demo.running()); }
}
