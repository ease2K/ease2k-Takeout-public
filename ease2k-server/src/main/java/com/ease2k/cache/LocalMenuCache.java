package com.ease2k.cache;

import com.ease2k.entity.Category;
import com.ease2k.entity.Setmeal;
import com.ease2k.service.CategoryCache;
import com.ease2k.service.DishCache;
import com.ease2k.service.SetmealCache;
import com.ease2k.vo.DishVO;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import io.micrometer.core.instrument.MeterRegistry;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 菜单专用一级缓存。只保留内部快照，业务层每次获得独立的可变元素。
 */
public final class LocalMenuCache {
    // 四类菜单数据共享容量，键由缓存名和业务编号组成。
    private final Cache<String, Entry> entries;
    private final Map<String, Duration> policies;
    // Redis 写入失败时限制本地副本的存活时间。
    private final Duration degradedTtl;
    private final MeterRegistry metrics;

    /**
     * 快照及其写入时选定的有效期。
     * @param value 内部菜单数据
     * @param ttl 正常或降级有效期
     */
    private record Entry(Object value, Duration ttl) {
    }

    /**
     * 初始化共享容量与按业务类型划分的写入有效期。
     * @param policy 本地缓存配置
     * @param metrics 指标注册表
     * @param ticker 单调时钟，测试可控制时间推进
     */
    public LocalMenuCache(LocalCachePolicy policy, MeterRegistry metrics, Ticker ticker) {
        this.metrics = metrics;
        policies = policy.enabled() ? Map.of(CategoryCache.LIST, policy.categoryTtl(),
                DishCache.LIST, policy.dishTtl(), SetmealCache.LIST, policy.setmealTtl(),
                SetmealCache.DRINK_OPTIONS, policy.drinkTtl()) : Map.of();
        degradedTtl = policy.degradedTtl();
        entries = Caffeine.newBuilder().maximumSize(policy.maximumSize()).ticker(ticker)
                .expireAfter(Expiry.<String, Entry>writing((key, entry) -> entry.ttl()))
                .recordStats().build();
        metrics.gauge("takeout.cache.local.size", entries, Cache::estimatedSize);
        metrics.more().counter("takeout.cache.local.evictions", List.of(), entries, c -> c.stats().evictionCount());
    }

    /**
     * 查询白名单内的菜单键，不记录具体商品编号。
     * @param name 缓存名
     * @param id 业务键
     * @return 每次调用均生成独立副本的工厂，未启用或未命中时为空
     */
    public Supplier<Object> lookup(String name, String id) {
        if (!policies.containsKey(name)) {
            return null;
        }
        Entry entry = entries.getIfPresent(name + "::" + id);
        metrics.counter("takeout.cache.local.read", "cache", name, "result", entry == null ? "miss" : "hit").increment();
        return entry == null ? null : () -> copy(name, entry.value());
    }

    /**
     * 在重建所有权校验通过后保存快照。
     * @param name 缓存名
     * @param id 业务键
     * @param value 查询结果
     * @param degraded 是否需要缩短有效期
     */
    public void store(String name, String id, Object value, boolean degraded) {
        Duration ttl = policies.get(name);
        if (ttl == null) {
            return;
        }
        if (degraded && degradedTtl.compareTo(ttl) < 0) {
            ttl = degradedTtl;
        }
        entries.put(name + "::" + id, new Entry(copy(name, value), ttl));
    }

    /**
     * 无论 Redis 是否可用都立即丢弃本地副本。
     * @param name 缓存名
     * @param id 业务键
     */
    public void invalidate(String name, String id) {
        if (policies.containsKey(name)) {
            entries.invalidate(name + "::" + id);
            metrics.counter("takeout.cache.local.invalidations", "cache", name).increment();
        }
    }

    /**
     * 对每位等待者分别复制嵌套可变对象，饮品记录只含不可变字段。
     * @param name 缓存名
     * @param value 内部快照或查询结果
     * @return 独立菜单对象，非菜单业务保持原样
     */
    public Object copy(String name, Object value) {
        if (!policies.containsKey(name) || !(value instanceof List<?> rows)) {
            return value;
        }
        return rows.stream().map(item -> switch (item) {
            case DishVO dish -> dish.toBuilder().flavors(dish.getFlavors() == null ? null :
                    dish.getFlavors().stream().map(flavor -> flavor.toBuilder().build()).toList()).build();
            case Category category -> category.toBuilder().build();
            case Setmeal meal -> meal.toBuilder().drinkOptions(meal.getDrinkOptions() == null ? null :
                    List.copyOf(meal.getDrinkOptions())).build();
            default -> item;
        }).toList();
    }
}
