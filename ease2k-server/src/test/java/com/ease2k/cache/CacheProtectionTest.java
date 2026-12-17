package com.ease2k.cache;

import com.ease2k.constant.CacheMessageConstant;
import com.ease2k.exception.CacheBusyException;
import com.ease2k.handler.CacheBusyExceptionHandler;
import com.ease2k.handler.GlobalExceptionHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.serializer.SerializationException;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 模拟缓存超时及数据库繁忙，验证单实例保护边界。
 */
class CacheProtectionTest {
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

    /**
     * 模拟超时、熔断跳过、探测失败和连续两次恢复成功。
     * @throws InterruptedException 等待冷却时中断
     */
    @Test
    void breakerTransitions() throws InterruptedException {
        var guard = new CacheProtection(metrics, 6, 4, 2, 100, 2, 80);
        var state = metrics.get("takeout.cache.breaker.state").gauge();
        assertThrows(SerializationException.class, () -> guard.redis("menu", "get", () -> {
            throw new SerializationException("test");
        }, null));
        for (int i = 0; i < 2; i++) {
            assertFalse(guard.redis("menu", "get", () -> { throw new QueryTimeoutException("test"); }, false));
        }
        assertEquals(1, state.value());
        assertFalse(guard.redis("menu", "get", () -> fail("熔断期间不应调用 Redis"), false));
        Thread.sleep(100);
        assertFalse(guard.redis("menu", "get", () -> { throw new QueryTimeoutException("test"); }, false));
        assertEquals(1, state.value());
        Thread.sleep(100);
        assertTrue(guard.redis("menu", "get", () -> true, false));
        assertEquals(2, state.value());
        assertTrue(guard.redis("menu", "get", () -> true, false));
        assertEquals(0, state.value());
    }

    /**
     * 一百个独立回源任务占满四个菜单许可，验证全局上限和限流响应。
     * @throws Exception 并发等待失败或超时
     */
    @Test
    void limitAndReleasePermits() throws Exception {
        var guard = new CacheProtection(metrics, 5, 4, 2, 10, 5, 10000);
        var release = new CountDownLatch(1);
        var entered = new CountDownLatch(4);
        var rejected = new CountDownLatch(96);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = IntStream.range(0, 100).mapToObj(i -> pool.submit(() -> {
                try {
                    return guard.load("dish:list", () -> {
                        entered.countDown();
                        try {
                            assertTrue(release.await(5, TimeUnit.SECONDS));
                        } catch (InterruptedException failure) {
                            throw new AssertionError(failure);
                        }
                        return true;
                    });
                } catch (CacheBusyException busy) {
                    rejected.countDown();
                    return false;
                }
            })).toList();
            try {
                assertTrue(entered.await(3, TimeUnit.SECONDS));
                assertTrue(rejected.await(3, TimeUnit.SECONDS));
                guard.load("report:users", () -> {
                    var busy = assertThrows(CacheBusyException.class, () -> guard.load("menu:sales", () -> true));
                    var response = new CacheBusyExceptionHandler().busy(busy);
                    assertEquals(0, response.getCode());
                    assertEquals(CacheMessageConstant.BUSY, response.getMsg());
                    assertEquals(0, new GlobalExceptionHandler().integrityViolation().getCode());
                    return true;
                });
            } finally {
                release.countDown();
            }
            int accepted = 0;
            for (var job : jobs) {
                if (job.get()) {
                    accepted++;
                }
            }
            assertEquals(4, accepted);
        }
        assertEquals(96, metrics.get("takeout.cache.events").tag("cache", "dish:list").counter().count());
        assertThrows(IllegalArgumentException.class, () -> guard.load("menu:sales", () -> {
            throw new IllegalArgumentException();
        }));
        assertTrue(guard.load("menu:sales", () -> true));
    }
}
