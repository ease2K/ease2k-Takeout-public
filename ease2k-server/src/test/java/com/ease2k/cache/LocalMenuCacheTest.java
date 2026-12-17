package com.ease2k.cache;

import com.ease2k.entity.DishFlavor;
import com.ease2k.service.CategoryCache;
import com.ease2k.service.DishCache;
import com.ease2k.service.SetmealCache;
import com.ease2k.vo.DishVO;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 使用可控时钟验证菜单快照生命周期与请求间隔离。
 */
class LocalMenuCacheTest {
    // 模拟自启动以来的纳秒数，避免依赖线程调度推进过期时间。
    private final AtomicLong nanos = new AtomicLong();

    /**
     * 创建共享容量受限的测试缓存。
     * @param enabled 是否启用菜单缓存
     * @param size 允许保留的最大条目数
     * @return 使用模拟时钟的缓存
     */
    private LocalMenuCache cache(boolean enabled, int size) {
        var policy = new LocalCachePolicy(enabled, size, Duration.ofSeconds(30), Duration.ofSeconds(10),
                Duration.ofSeconds(10), Duration.ofSeconds(5), Duration.ofSeconds(3));
        return new LocalMenuCache(policy, new SimpleMeterRegistry(), nanos::get);
    }

    /**
     * 各类型在写入期限到达时立即失效，临近过期的命中不会续期。
     */
    @Test
    void expiresAfterWrite() {
        var cache = cache(true, 8);
        var names = List.of(CategoryCache.LIST, DishCache.LIST, SetmealCache.LIST, SetmealCache.DRINK_OPTIONS);
        for (String name : names) {
            int seconds = name.equals(CategoryCache.LIST) ? 30 : name.equals(SetmealCache.DRINK_OPTIONS) ? 5 : 10;
            for (boolean degraded : List.of(false, true)) {
                cache.store(name, "all", List.of(), degraded);
                nanos.addAndGet(Duration.ofSeconds(degraded ? 3 : seconds).toNanos() - 1);
                assertNotNull(cache.lookup(name, "all"));
                nanos.incrementAndGet();
                assertNull(cache.lookup(name, "all"));
            }
        }
    }

    /**
     * 禁用开关或访问非菜单键时不保留数据。
     */
    @Test
    void ignoresDisabledAndUnlistedKeys() {
        var disabled = cache(false, 1);
        disabled.store(DishCache.LIST, "all", List.of(), false);
        assertNull(disabled.lookup(DishCache.LIST, "all"));
        var enabled = cache(true, 1);
        enabled.store(DishCache.ADMIN_PAGE, "default", List.of(), false);
        assertNull(enabled.lookup(DishCache.ADMIN_PAGE, "default"));
    }

    /**
     * 两类菜单争用同一容量，等待异步维护完成后仅剩一项。
     * @throws InterruptedException 等待淘汰时被中断
     */
    @Test
    void sharesCapacity() throws InterruptedException {
        var cache = cache(true, 1);
        cache.store(DishCache.LIST, "all", List.of(), false);
        cache.store(CategoryCache.LIST, "all", List.of(), false);
        for (int i = 0; i < 200; i++) {
            if ((cache.lookup(DishCache.LIST, "all") == null) != (cache.lookup(CategoryCache.LIST, "all") == null)) {
                return;
            }
            Thread.sleep(10);
        }
        fail("菜单条目未按共享容量淘汰");
    }

    /**
     * 修改原始口味与第一份响应，验证后一位等待者读到写入时的值。
     */
    @Test
    void isolatesNestedFlavors() {
        var cache = cache(true, 2);
        var flavor = DishFlavor.builder().name("份量").build();
        var dish = DishVO.builder().name("饭").flavors(List.of(flavor)).build();
        cache.store(DishCache.LIST, "all", List.of(dish), false);
        flavor.setName("原始对象已修改");
        var copies = cache.lookup(DishCache.LIST, "all");
        var first = (DishVO) ((List<?>) copies.get()).getFirst();
        assertEquals("份量", first.getFlavors().getFirst().getName());
        first.setName("响应已修改");
        first.getFlavors().getFirst().setName("辣度");
        var second = (DishVO) ((List<?>) copies.get()).getFirst();
        assertEquals("饭", second.getName());
        assertEquals("份量", second.getFlavors().getFirst().getName());
    }
}
