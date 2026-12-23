package dev.duchong.harbor.core;

/** 令牌桶：容量 capacity，每秒回填 refillPerSec。返回 retryAfterMs（0=放行）。 */
public final class TokenBucket {
    private final double capacity;
    private final double refillPerSec;
    private double tokens;
    private long lastNanos;

    public TokenBucket(double capacity, double refillPerSec) {
        this.capacity = capacity;
        this.refillPerSec = refillPerSec;
        this.tokens = capacity;
        this.lastNanos = System.nanoTime();
    }

    public synchronized long tryAcquire() {
        long now = System.nanoTime();
        tokens = Math.min(capacity, tokens + (now - lastNanos) / 1_000_000_000.0 * refillPerSec);
        lastNanos = now;
        if (tokens >= 1) {
            tokens -= 1;
            return 0;
        }
        return (long) Math.ceil((1 - tokens) / refillPerSec * 1000);
    }

    public synchronized double available() {
        long now = System.nanoTime();
        return Math.min(capacity, tokens + (now - lastNanos) / 1_000_000_000.0 * refillPerSec);
    }

    public double capacity() { return capacity; }
    public double refillPerSec() { return refillPerSec; }
}
