package dev.duchong.harbor.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** 极简 MCP-over-HTTP 客户端：JSON-RPC 2.0 + Mcp-Session-Id 会话。 */
@Component
public class McpClient {

    public static class UpstreamException extends Exception {
        public final String errorClass; // timeout | unreachable | rpc_error | bad_json
        public UpstreamException(String errorClass, String message) { super(message); this.errorClass = errorClass; }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapperHolder om;
    private final ConcurrentHashMap<String, String> sessions = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong();

    public McpClient(ObjectMapperHolder om) { this.om = om; }

    public JsonNode call(Registry.Upstream u, String method, JsonNode params) throws UpstreamException {
        ObjectNode req = om.mapper().createObjectNode();
        req.put("jsonrpc", "2.0");
        req.put("id", seq.incrementAndGet());
        req.put("method", method);
        req.set("params", params == null ? om.mapper().createObjectNode() : params);

        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(u.baseUrl()))
                .timeout(Duration.ofMillis(u.timeoutMs()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(req.toString()));
        String sid = sessions.get(u.id());
        if (sid != null) b.header("Mcp-Session-Id", sid);

        HttpResponse<String> resp;
        try {
            resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        } catch (java.net.http.HttpTimeoutException e) {
            throw new UpstreamException("timeout", "上游 " + u.id() + " 超时 >" + u.timeoutMs() + "ms");
        } catch (Exception e) {
            sessions.remove(u.id());
            throw new UpstreamException("unreachable", "上游 " + u.id() + " 不可达: " + e.getMessage());
        }
        String newSid = resp.headers().firstValue("Mcp-Session-Id").orElse(null);
        if (newSid != null) sessions.put(u.id(), newSid);

        JsonNode body;
        try { body = om.mapper().readTree(resp.body()); }
        catch (Exception e) { throw new UpstreamException("bad_json", "上游返回非 JSON 载荷"); }
        if (body.has("error")) {
            JsonNode err = body.get("error");
            throw new UpstreamException("rpc_error", err.path("code").asInt() + " " + err.path("message").asText());
        }
        return body.path("result");
    }

    /** initialize 握手并缓存会话；tools/list 前必须完成。 */
    public JsonNode initialize(Registry.Upstream u) throws UpstreamException {
        ObjectNode params = om.mapper().createObjectNode();
        params.put("protocolVersion", "2025-03-26");
        params.set("capabilities", om.mapper().createObjectNode());
        params.set("clientInfo", om.mapper().createObjectNode().put("name", "harbor-gateway").put("version", "0.1.0"));
        JsonNode r = call(u, "initialize", params);
        callNotification(u, "notifications/initialized");
        return r;
    }

    public void callNotification(Registry.Upstream u, String method) {
        try {
            ObjectNode req = om.mapper().createObjectNode();
            req.put("jsonrpc", "2.0");
            req.put("method", method);
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(u.baseUrl()))
                    .timeout(Duration.ofMillis(u.timeoutMs()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(req.toString()));
            String sid = sessions.get(u.id());
            if (sid != null) b.header("Mcp-Session-Id", sid);
            http.send(b.build(), HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) { /* 通知失败不影响主链路 */ }
    }

    public void dropSession(String upstreamId) { sessions.remove(upstreamId); }
}
