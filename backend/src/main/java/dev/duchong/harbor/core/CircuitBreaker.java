package dev.duchong.harbor.core;

/** 熔断器：连续失败达到阈值后打开；冷却期后放行一次半开探测，成功即恢复。 */
public final class CircuitBreaker {
    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final long openMs;
    private State state = State.CLOSED;
    private int consecutiveFailures;
    private long openedAt;

    public CircuitBreaker(int failureThreshold, long openMs) {
        this.failureThreshold = failureThreshold;
        this.openMs = openMs;
    }

    public synchronized boolean allow(long nowMs) {
        if (state == State.OPEN && nowMs - openedAt >= openMs) {
            state = State.HALF_OPEN;
            return true;
        }
        return state != State.OPEN;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        state = State.CLOSED;
    }

    public synchronized void recordFailure(long nowMs) {
        if (state == State.HALF_OPEN) {
            state = State.OPEN;
            openedAt = nowMs;
            return;
        }
        if (++consecutiveFailures >= failureThreshold) {
            state = State.OPEN;
            openedAt = nowMs;
        }
    }

    public synchronized State state() { return state; }
    public synchronized int consecutiveFailures() { return consecutiveFailures; }
}
