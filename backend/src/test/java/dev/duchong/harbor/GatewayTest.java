package dev.duchong.harbor;

import dev.duchong.harbor.core.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GatewayTest {

    private final ObjectMapper om = new ObjectMapper();

    private Gateway newGateway() {
        ObjectMapperHolder holder = new ObjectMapperHolder();
        Registry registry = new Registry(holder);
        McpClient client = new McpClient(holder);
        ToolCatalog catalog = new ToolCatalog(client);
        Audit audit = new Audit(holder);
        return new Gateway(registry, client, catalog, audit);
    }

    @Test
    void missingKeyIsUnauthorized() {
        Gateway g = newGateway();
        Gateway.Result r = g.invoke(null, "weather__get_weather", om.createObjectNode().put("city", "福州"));
        assertEquals(401, r.status());
        assertEquals("unauthorized", r.outcome());
    }

    @Test
    void scopeDeniedBeforeAnyNetworkCall() {
        Gateway g = newGateway();
        ObjectMapperHolder holder = new ObjectMapperHolder();
        Registry.ApiKey weatherOnly = new Registry.ApiKey(
                "t-wo", "hk-t-wo", "test", Set.of("weather"), 10, 5, false);
        Gateway.Result r = g.invoke(weatherOnly, "orders__refund_order", om.createObjectNode());
        assertEquals(403, r.status());
        assertEquals("scope_denied", r.outcome());
    }

    @Test
    void revokedKeyFailsScope() {
        Gateway g = newGateway();
        Registry.ApiKey revoked = new Registry.ApiKey(
                "t-rv", "hk-t-rv", "test", Set.of("*"), 10, 5, true);
        Gateway.Result r = g.invoke(revoked, "weather__get_weather", om.createObjectNode());
        assertEquals(403, r.status());
    }

    @Test
    void unknownToolIs404() {
        Gateway g = newGateway();
        Registry.ApiKey any = new Registry.ApiKey("t-x", "hk-t-x", "test", Set.of("*"), 10, 5, false);
        Gateway.Result r = g.invoke(any, "nope__missing", om.createObjectNode());
        assertEquals(404, r.status());
        assertEquals("unknown_tool", r.outcome());
    }

    @Test
    void qualifiedNameNamespace() {
        assertEquals("weather__get_weather", ToolCatalog.qualify("weather", "get_weather"));
    }
}
