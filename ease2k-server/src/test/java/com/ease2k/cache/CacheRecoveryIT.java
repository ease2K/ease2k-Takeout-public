package com.ease2k.cache;

import com.ease2k.config.RedisConfiguration;
import com.ease2k.controller.user.OrderController;
import com.ease2k.exception.ShopStatusException;
import com.ease2k.service.H5SessionService;
import com.ease2k.service.ShopStatusService;
import com.ease2k.service.OrderService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.RedisConnectionFailureException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import com.ease2k.service.DishCache;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 仅在独立的本机 p3_test 和临时 Redis 上验证事务与故障恢复。
 */
class CacheRecoveryIT {
    /**
     * 使用无监听端口产生真实连接失败，重建队列和缓存管理器模拟进程重启。
     * @throws Exception 并发任务执行失败或超时
     */
    @Test
    void recoverAfterRedisOutage() throws Exception {
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + System.getenv("EASE2K_TEST_PORT")
                + "/p3_test", System.getenv("EASE2K_TEST_USER"), System.getenv("EASE2K_TEST_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        var transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
        var config = new RedisConfiguration();
        var metrics = new SimpleMeterRegistry();
        var guard = new CacheProtection(metrics, 6, 4, 2, 100, 5, 10000);
        var policy = new LocalCachePolicy(true, 512, java.time.Duration.ofSeconds(30), java.time.Duration.ofSeconds(10),
                java.time.Duration.ofSeconds(10), java.time.Duration.ofSeconds(5), java.time.Duration.ofSeconds(3));
        var local = config.localMenuCache(policy, metrics);
        var queue = new CacheInvalidations(jdbc, guard, metrics);
        // 与应用配置一致，避免默认的连接等待时间超过降级缓存的有效期。
        var client = LettuceClientConfiguration.builder()
                .commandTimeout(Duration.ofMillis(500))
                .clientOptions(ClientOptions.builder().socketOptions(SocketOptions.builder()
                        .connectTimeout(Duration.ofMillis(500)).build()).build())
                .build();
        var offline = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration("127.0.0.1", Integer.getInteger("cache.test.offline")), client);
        var online = new LettuceConnectionFactory("127.0.0.1", Integer.getInteger("menu.test.redis.port"));
        offline.afterPropertiesSet();
        online.afterPropertiesSet();
        try {
            var manager = config.cacheManager(offline, JsonMapper.builder().build(), guard, queue, local);
            manager.afterPropertiesSet();
            var cache = manager.getCache(DishCache.LIST);
            var loads = new AtomicInteger();
            assertEquals(List.of(), cache.get("fault", () -> {
                loads.incrementAndGet();
                return List.of();
            }));
            // Redis 写入失败时短期复用本地结果。
            assertEquals(List.of(), cache.get("fault", () -> fail("不应重复回源")));
            assertEquals(1, loads.get());
            assertEquals(2, metrics.get("takeout.cache.events").tag("event", "failure").counter().count());

            transaction.executeWithoutResult(status -> {
                cache.evict("fault");
                assertTrue(queue.blocked(DishCache.LIST, "fault"));
                // 即使本地还保留旧快照，待补偿键也必须跳过命中和回填。
                assertNotNull(local.lookup(DishCache.LIST, "fault"));
                cache.get("fault", () -> {
                    loads.incrementAndGet();
                    return List.of();
                });
                assertEquals(2, loads.get());
                status.setRollbackOnly();
            });
            assertFalse(queue.blocked(DishCache.LIST, "fault"));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM cache_invalidation", Integer.class));
            transaction.executeWithoutResult(status -> cache.evict("fault"));
            queue.retry();
            assertEquals(1, jdbc.queryForObject("SELECT attempts FROM cache_invalidation", Integer.class));

            // 重启后即便旧值仍存在，也必须绕开它直到重试成功。
            var restored = new CacheInvalidations(jdbc, guard, new SimpleMeterRegistry());
            var recovered = config.cacheManager(online, JsonMapper.builder().build(), guard, restored, config.localMenuCache(policy, new SimpleMeterRegistry()));
            recovered.afterPropertiesSet();
            var live = recovered.getCache(DishCache.LIST);
            live.put("fault", List.of());
            assertTrue(restored.blocked(DishCache.LIST, "fault"));
            assertNull(live.get("fault"));
            jdbc.update("UPDATE cache_invalidation SET retry_at = NOW(3) WHERE cache_key = 'fault'");
            restored.retry();
            assertFalse(restored.blocked(DishCache.LIST, "fault"));
            assertNull(live.get("fault"));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM cache_invalidation", Integer.class));
            live.put("fault", List.of());
            assertNotNull(live.get("fault"));
            transaction.executeWithoutResult(status -> live.evict("fault"));
            assertNull(live.get("fault"));
            restored.retry();
            // 在旧查询返回前提交删除，旧结果不得重新进入 Redis 或本地缓存。
            var started = new java.util.concurrent.CountDownLatch(1);
            var release = new java.util.concurrent.CountDownLatch(1);
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var old = pool.submit(() -> live.get("race", () -> {
                    started.countDown();
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                    return List.of();
                }));
                try {
                    assertTrue(started.await(5, TimeUnit.SECONDS));
                    transaction.executeWithoutResult(status -> live.evict("race"));
                } finally {
                    release.countDown();
                }
                old.get(5, TimeUnit.SECONDS);
                assertNull(live.get("race"));
                live.get("race", () -> {
                    loads.incrementAndGet();
                    return List.of();
                });
                assertEquals(3, loads.get());
                restored.retry();
            }
            verifySharedLoad(cache, metrics);

            // 连接故障不可放行配对或下单，缓存熔断器不接管这些业务状态。
            var template = new StringRedisTemplate(offline);
            var orders = mock(OrderService.class);
            var controller = new OrderController(orders, new ShopStatusService(template, orders), null);
            assertThrows(ShopStatusException.class, () -> controller.submmit(null));
            assertThrows(RedisConnectionFailureException.class, () -> new H5SessionService(template, null).start("local"));
            verifyNoInteractions(orders);
        } finally {
            online.destroy();
            offline.destroy();
        }
    }

    /**
     * 挂起回源直到其余九十九个请求都进入等待，验证 Redis 不可用时仍共享查询。
     * @param cache 连接到无监听端口的缓存
     * @param metrics 记录合并请求数的注册表
     * @throws Exception 并发任务等待超时或查询异常
     */
    private void verifySharedLoad(org.springframework.cache.Cache cache, SimpleMeterRegistry metrics) throws Exception {
        var loads = new AtomicInteger();
        var joined = metrics.counter("takeout.cache.events", "cache", DishCache.LIST, "event", "joined");
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = IntStream.range(0, 100).mapToObj(i -> pool.submit(() -> cache.get("overlap", () -> {
                loads.incrementAndGet();
                long start = System.nanoTime();
                while (joined.count() < 99 && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5)) {
                    Thread.sleep(5);
                }
                return List.of();
            }))).toList();
            for (var job : jobs) {
                assertEquals(List.of(), job.get(8, TimeUnit.SECONDS));
            }
        }
        assertEquals(99, joined.count());
        assertEquals(1, loads.get());
    }
}
