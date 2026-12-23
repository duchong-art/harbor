package dev.duchong.harbor;

import dev.duchong.harbor.core.CircuitBreaker;
import dev.duchong.harbor.core.TokenBucket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoreTest {

    @Test
    void tokenBucketBurstsUpToCapacityThenRejects() {
        TokenBucket b = new TokenBucket(3, 1);
        assertEquals(0, b.tryAcquire());
        assertEquals(0, b.tryAcquire());
        assertEquals(0, b.tryAcquire());
        long retry = b.tryAcquire();
        assertTrue(retry > 0, "第四次应被限流并给出 Retry-After");
        assertTrue(retry <= 1000);
    }

    @Test
    void tokenBucketRefillsOverTime() throws InterruptedException {
        TokenBucket b = new TokenBucket(1, 50); // 每秒 50 个
        assertEquals(0, b.tryAcquire());
        assertTrue(b.tryAcquire() > 0);
        Thread.sleep(60);
        assertEquals(0, b.tryAcquire(), "回填后应重新放行");
    }

    @Test
    void breakerOpensAfterThresholdAndHalfOpenRecovers() {
        CircuitBreaker cb = new CircuitBreaker(3, 100);
        cb.recordFailure(0); cb.recordFailure(1);
        assertTrue(cb.allow(2)); // 2 次失败未达阈值
        cb.recordFailure(3);
        assertEquals(CircuitBreaker.State.OPEN, cb.state());
        assertFalse(cb.allow(50), "冷却期内拒绝");
        assertTrue(cb.allow(200), "冷却期后半开放行探测");
        cb.recordSuccess();
        assertEquals(CircuitBreaker.State.CLOSED, cb.state());
    }

    @Test
    void breakerHalfOpenFailureReopensImmediately() {
        CircuitBreaker cb = new CircuitBreaker(1, 100);
        cb.recordFailure(0);
        assertEquals(CircuitBreaker.State.OPEN, cb.state());
        assertTrue(cb.allow(150));
        cb.recordFailure(160);
        assertEquals(CircuitBreaker.State.OPEN, cb.state());
        assertFalse(cb.allow(200), "半开失败应回到打开且重新计时");
    }
}
