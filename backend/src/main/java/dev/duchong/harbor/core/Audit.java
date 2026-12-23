package dev.duchong.harbor.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/** 审计：环形内存 + JSONL 落盘 + SSE 实时广播。 */
@Component
public class Audit {

    public record Event(long seq, long ts, String keyId, String keyLabel, String upstream, String tool,
                        String argsDigest, String outcome, long latencyMs, String note) {}

    private static final int RING = 500;
    private final Deque<Event> ring = new ConcurrentLinkedDeque<>();
    private final CopyOnWriteArrayList<SseEmitter> subs = new CopyOnWriteArrayList<>();
    private final AtomicLong seq = new AtomicLong();
    private final ObjectMapperHolder om;
    private static final Path LOG = Path.of("var/audit.jsonl");

    public Audit(ObjectMapperHolder om) {
        this.om = om;
        try { Files.createDirectories(LOG.getParent()); } catch (IOException ignored) {}
    }

    public Event record(String keyId, String keyLabel, String upstream, String tool,
                        String argsDigest, String outcome, long latencyMs, String note) {
        Event e = new Event(seq.incrementAndGet(), System.currentTimeMillis(), keyId, keyLabel,
                upstream, tool, argsDigest, outcome, latencyMs, note);
        ring.addLast(e);
        while (ring.size() > RING) ring.pollFirst();
        persist(e);
        broadcast(e);
        return e;
    }

    private void persist(Event e) {
        try {
            Files.writeString(LOG, om.mapper().writeValueAsString(e) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {}
    }

    private void broadcast(Event e) {
        for (SseEmitter s : subs) {
            try { s.send(SseEmitter.event().name("audit").data(om.mapper().writeValueAsString(e))); }
            catch (Exception ex) { subs.remove(s); }
        }
    }

    public List<Event> recent(int n) {
        List<Event> all = new ArrayList<>(ring);
        return all.subList(Math.max(0, all.size() - n), all.size());
    }

    public SseEmitter subscribe() {
        SseEmitter s = new SseEmitter(0L);
        s.onCompletion(() -> subs.remove(s));
        s.onTimeout(() -> subs.remove(s));
        try {
            ObjectMapper m = om.mapper();
            for (Event e : recent(200)) s.send(SseEmitter.event().name("audit").data(m.writeValueAsString(e)));
        } catch (Exception ignored) {}
        subs.add(s);
        return s;
    }

    public long total() { return seq.get(); }
}
