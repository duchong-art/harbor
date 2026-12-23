package dev.duchong.harbor.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/** 剧本流量：确定性地把鉴权/限流/熔断全链路演一遍，事件走同一条审计流。 */
@Component
public class DemoRunner {

    private final Registry registry;
    private final Gateway gateway;
    private final Audit audit;
    private final ObjectMapper om = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();
    private final AtomicBoolean running = new AtomicBoolean();

    public DemoRunner(Registry registry, Gateway gateway, Audit audit) {
        this.registry = registry; this.gateway = gateway; this.audit = audit;
    }

    public boolean running() { return running.get(); }

    public String start() {
        if (!running.compareAndSet(false, true)) return "already-running";
        Thread t = new Thread(this::run, "harbor-demo");
        t.setDaemon(true);
        t.start();
        return "started";
    }

    private void run() {
        try {
            var full = registry.key("demo-full");
            var weatherOnly = registry.key("weather-only");
            var tiny = registry.key("tiny");

            note("剧本 1/7：正常调用——天气查询应 200 ok");
            call(full, "weather__get_weather", args("city", "福州"));
            sleep(400);

            note("剧本 2/7：正常调用——订单查询");
            call(full, "orders__lookup_order", args("orderNo", "SO-3121"));
            sleep(400);

            note("剧本 3/7：scope 拦截——「仅限天气」Key 调用退款工具，应 403");
            call(weatherOnly, "orders__refund_order", args("orderNo", "SO-3121"));
            sleep(400);

            note("剧本 4/7：限流打爆——小桶 Key 连发 6 次，应出现 429 + Retry-After");
            for (int i = 0; i < 6; i++) call(tiny, "kb__search_docs", args("query", "熔断器演示" + i));
            sleep(600);

            note("剧本 5/7：注入故障——知识库上游变慢 5s，连打 3 次触发超时");
            chaos("http://127.0.0.1:8803/admin/chaos", 5000);
            for (int i = 0; i < 3; i++) call(full, "kb__search_docs", args("query", "慢查询" + i));
            sleep(300);

            note("剧本 6/7：熔断打开——再次调用应 503 快速失败，不打到上游");
            call(full, "kb__search_docs", args("query", "熔断期间请求"));
            sleep(6500);

            note("剧本 7/7：半开恢复——冷却期后自动放行探测，上游已恢复，应 200 且熔断闭合");
            chaos("http://127.0.0.1:8803/admin/chaos", 0);
            call(full, "kb__search_docs", args("query", "半开探测"));
            note("剧本播放完毕：七类结局全部落审计");
        } finally {
            running.set(false);
        }
    }

    private void call(Registry.ApiKey key, String tool, ObjectNode args) {
        gateway.invoke(key, tool, args);
    }

    private ObjectNode args(String k, String v) {
        ObjectNode n = om.createObjectNode();
        n.put(k, v);
        return n;
    }

    private void note(String text) {
        audit.record("demo", "剧本", "-", "-", "{}", "demo_note", 0, text);
    }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    private void chaos(String url, int slowMs) {
        try {
            http.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"slowMs\":" + slowMs + "}"))
                    .build(), HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {}
    }
}
