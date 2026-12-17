package com.ease2k.cache;

import com.ease2k.Ease2kApplication;
import com.ease2k.context.BaseContext;
import com.ease2k.dto.DishDTO;
import com.ease2k.service.DishService;
import java.math.BigDecimal;
import io.micrometer.core.instrument.Timer;
import com.ease2k.service.MenuService;
import com.ease2k.service.DishCache;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 在独立测试库与本机 Redis 上验证应用装配、菜单缓存和内部指标。
 */
class CacheApplicationIT {
    /**
     * 在回环地址和独立端口启动测试服务。
     * @param enabled 是否开启一级缓存
     * @return 需要由调用方关闭的应用上下文
     */
    static org.springframework.context.ConfigurableApplicationContext start(boolean enabled) {
        return SpringApplication.run(Ease2kApplication.class,
                "--takeout.cache.local.enabled=" + enabled,
                "--spring.profiles.active=cache-test", "--server.address=127.0.0.1", "--server.port=0",
                "--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                "--spring.datasource.url=jdbc:mysql://127.0.0.1:" + System.getenv("EASE2K_TEST_PORT") + "/p3_test",
                "--spring.datasource.username=" + System.getenv("EASE2K_TEST_USER"),
                "--spring.datasource.password=" + System.getenv("EASE2K_TEST_PASSWORD"),
                // 独立逻辑库隔离真实菜单和模拟 Mapper 的样本，避免执行顺序影响断言。
                "--spring.data.redis.database=3",
                "--spring.data.redis.host=127.0.0.1", "--spring.data.redis.password=",
                "--spring.data.redis.port=" + System.getProperty("menu.test.redis.port"),
                "--ease2k.jwt.admin-secret-key=" + java.util.UUID.randomUUID(),
                "--ease2k.jwt.user-secret-key=" + java.util.UUID.randomUUID(),
                "--ease2k.wechat.id=test", "--ease2k.wechat.secret=test");
    }

    /**
     * 启动真实应用，验证第二次整份菜单读取命中缓存，失效后再次回源。
     */
    @Test
    void menuAndMetrics() {
        try (var context = start(true)) {
            var menu = context.getBean(MenuService.class);
            var metrics = context.getBean(MeterRegistry.class);
            var cache = context.getBean(DishCache.class);
            cache.evictList(1L);
            assertEquals(2, menu.menu().dishes().size());
            var timer = metrics.get("takeout.cache.load").tag("cache", DishCache.LIST).timer();
            assertEquals(1, timer.count());
            var redis = metrics.find("takeout.cache.redis");
            long operations = redis.timers().stream().mapToLong(Timer::count).sum();
            assertTrue(operations > 0);
            assertEquals(2, menu.menu().dishes().size());
            assertEquals(operations, redis.timers().stream().mapToLong(Timer::count).sum());
            assertEquals(1, timer.count());
            cache.evictList(1L);
            assertEquals(2, menu.menu().dishes().size());
            assertEquals(2, timer.count());
            // 通过真实事务改价和停售，整份菜单与分类页必须在提交后立即更新。
            var dishes = context.getBean(DishService.class);
            var change = new DishDTO();
            change.setId(1L);
            var original = menu.dishes(1L).stream().filter(d -> d.getId() == 1L).findFirst().orElseThrow();
            BaseContext.setCurrentId(1L);
            try {
                change.setPrice(original.getPrice().add(BigDecimal.ONE));
                dishes.updateWithFlavor(change);
                assertTrue(menu.menu().dishes().stream().anyMatch(d -> d.getId() == 1L && d.getPrice().equals(change.getPrice())));
                assertTrue(menu.dishes(1L).stream().anyMatch(d -> d.getId() == 1L && d.getPrice().equals(change.getPrice())));
                dishes.startOrStop(0, 1L);
                assertEquals(1, menu.menu().dishes().size());
                assertEquals(1, menu.dishes(1L).size());
                assertTrue(menu.menu().setmeals().isEmpty());
            } finally {
                try {
                    change.setPrice(original.getPrice());
                    change.setStatus(1);
                    dishes.updateWithFlavor(change);
                    context.getBean(CacheInvalidations.class).retry();
                } finally {
                    BaseContext.removeCurrentId();
                }
            }
        }
    }
}
