package dev.duchong.harbor.core;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 工具目录：定期从各上游 tools/list 拉取，聚合命名空间名 upstream__tool。 */
@Component
public class ToolCatalog {

    public record Tool(String qualified, String upstream, String name, String description,
                       JsonNode inputSchema, boolean destructive, boolean readOnly, long fetchedAt) {}

    private final Map<String, List<Tool>> byUpstream = new ConcurrentHashMap<>();
    private final McpClient client;

    public ToolCatalog(McpClient client) { this.client = client; }

    public static String qualify(String upstream, String tool) { return upstream + "__" + tool; }

    public synchronized String refresh(Registry.Upstream u) {
        try {
            client.initialize(u);
            JsonNode r = client.call(u, "tools/list", null);
            List<Tool> out = new ArrayList<>();
            for (JsonNode t : r.path("tools")) {
                JsonNode ann = t.path("annotations");
                out.add(new Tool(qualify(u.id(), t.path("name").asText()), u.id(), t.path("name").asText(),
                        t.path("description").asText(""), t.path("inputSchema"),
                        ann.path("destructiveHint").asBoolean(false),
                        ann.path("readOnlyHint").asBoolean(false), System.currentTimeMillis()));
            }
            byUpstream.put(u.id(), out);
            return "ok(" + out.size() + ")";
        } catch (McpClient.UpstreamException e) {
            byUpstream.put(u.id(), List.of());
            return e.errorClass + ": " + e.getMessage();
        }
    }

    public List<Tool> all() {
        List<Tool> out = new ArrayList<>();
        byUpstream.values().forEach(out::addAll);
        out.sort((a, b) -> a.qualified().compareTo(b.qualified()));
        return out;
    }

    public Tool find(String qualified) {
        for (List<Tool> ts : byUpstream.values())
            for (Tool t : ts) if (t.qualified().equals(qualified)) return t;
        return null;
    }

    public List<Tool> of(String upstreamId) { return byUpstream.getOrDefault(upstreamId, List.of()); }
    public void drop(String upstreamId) { byUpstream.remove(upstreamId); }
}
