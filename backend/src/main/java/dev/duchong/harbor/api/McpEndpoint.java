package dev.duchong.harbor.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.duchong.harbor.core.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** Harbor 自身即一个标准 MCP Server：聚合上游工具，鉴权/限流/熔断/审计全走同一条链路。 */
@RestController
public class McpEndpoint {

    private final Registry registry;
    private final Gateway gateway;
    private final ToolCatalog catalog;
    private final ObjectMapper om = new ObjectMapper();

    public McpEndpoint(Registry registry, Gateway gateway, ToolCatalog catalog) {
        this.registry = registry; this.gateway = gateway; this.catalog = catalog;
    }

    @PostMapping(value = "/mcp", produces = "application/json")
    public ResponseEntity<Object> handle(@RequestHeader(value = "X-API-Key", required = false) String apiKey,
                                         @RequestHeader(value = "Authorization", required = false) String authz,
                                         @RequestBody JsonNode req) {
        String secret = apiKey != null ? apiKey
                : (authz != null && authz.startsWith("Bearer ") ? authz.substring(7) : "");
        Registry.ApiKey key = registry.keyBySecret(secret);

        boolean isNotification = !req.has("id") || req.get("id").isNull();
        String method = req.path("method").asText("");
        JsonNode params = req.path("params");

        if (isNotification) {
            return ResponseEntity.accepted().header("Mcp-Session-Id", session(req)).build();
        }
        long id = req.path("id").asLong();

        switch (method) {
            case "initialize" -> {
                ObjectNode r = result(id);
                ObjectNode res = (ObjectNode) r.get("result");
                res.put("protocolVersion", "2025-03-26");
                res.set("capabilities", om.createObjectNode().set("tools", om.createObjectNode()));
                res.set("serverInfo", om.createObjectNode().put("name", "harbor-gateway").put("version", "0.1.0"));
                return ResponseEntity.ok().header("Mcp-Session-Id", session(req)).body(r);
            }
            case "ping" -> {
                return ResponseEntity.ok(result(id));
            }
            case "tools/list" -> {
                if (key == null || key.revoked()) return ResponseEntity.status(401).body(error(id, -32001, "缺少或无效的 API Key"));
                ObjectNode r = result(id);
                ArrayNode tools = ((ObjectNode) r.get("result")).putArray("tools");
                for (ToolCatalog.Tool t : catalog.all()) {
                    if (!key.allows(t.upstream())) continue;
                    ObjectNode tn = tools.addObject();
                    tn.put("name", t.qualified());
                    tn.put("description", "[" + t.upstream() + "] " + t.description());
                    tn.set("inputSchema", t.inputSchema());
                    ObjectNode ann = tn.putObject("annotations");
                    ann.put("destructiveHint", t.destructive());
                    ann.put("readOnlyHint", t.readOnly());
                }
                return ResponseEntity.ok(r);
            }
            case "tools/call" -> {
                if (key == null || key.revoked()) return ResponseEntity.status(401).body(error(id, -32001, "缺少或无效的 API Key"));
                String tool = params.path("name").asText("");
                JsonNode args = params.path("arguments");
                Gateway.Result r = gateway.invoke(key, tool, args);
                if (r.status() == 200 && r.body() != null) {
                    ObjectNode out = result(id);
                    ((ObjectNode) out.get("result")).set("content", r.body().path("content"));
                    ((ObjectNode) out.get("result")).put("isError", r.body().path("isError").asBoolean(false));
                    return ResponseEntity.ok(out);
                }
                return ResponseEntity.ok(error(id, -32002, r.outcome() + ": " + (r.error() != null ? r.error() : "调用失败")));
            }
            default -> {
                return ResponseEntity.ok(error(id, -32601, "method not found: " + method));
            }
        }
    }

    private ObjectNode result(long id) {
        ObjectNode n = om.createObjectNode();
        n.put("jsonrpc", "2.0");
        n.put("id", id);
        n.set("result", om.createObjectNode());
        return n;
    }

    private ObjectNode error(long id, int code, String message) {
        ObjectNode n = om.createObjectNode();
        n.put("jsonrpc", "2.0");
        n.put("id", id);
        n.set("error", om.createObjectNode().put("code", code).put("message", message));
        return n;
    }

    private String session(JsonNode req) {
        return UUID.nameUUIDFromBytes(Map.of("k", "harbor").toString().getBytes()).toString();
    }
}
