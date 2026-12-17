package com.ease2k.config;

import com.ease2k.cache.CacheInvalidations;
import com.ease2k.cache.CacheProtection;
import com.ease2k.cache.LocalMenuCache;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 为同步加载的 Redis 缓存提供本地并发保护和命中日志。
 */
class LoggingRedisCacheManager extends RedisCacheManager {

    private final LocalMenuCache local;
    private final CacheProtection protection;
    private final CacheInvalidations invalidations;

    /**
     * 初始化项目各业务缓存。
     * @param cacheWriter Redis 读写器
     * @param cacheConfigurations 按缓存名称配置的序列化与过期策略
     * @param protection 回源与熔断控制
     * @param invalidations 持久化失效队列
     * @param local 本地菜单缓存
     */
    LoggingRedisCacheManager(RedisCacheWriter cacheWriter, Map<String, RedisCacheConfiguration> cacheConfigurations,
                             CacheProtection protection, CacheInvalidations invalidations, LocalMenuCache local) {
        super(cacheWriter, RedisCacheConfiguration.defaultCacheConfig(), cacheConfigurations);
        this.local = local;
        this.protection = protection;
        this.invalidations = invalidations;
    }

    /**
     * 创建各自独立管理重建锁的业务缓存。
     * @param name 缓存名称
     * @param cacheConfiguration 当前缓存配置，空值使用默认配置
     * @return 带重建保护的缓存
     */
    @Override
    protected RedisCache createRedisCache(String name, @Nullable RedisCacheConfiguration cacheConfiguration) {
        RedisCacheConfiguration configuration = cacheConfiguration == null
                ? getDefaultCacheConfiguration() : cacheConfiguration;
        var cache = new RedisCache(name, getCacheWriter(), configuration) {
            // 仅保存进行中的请求，完成后释放；同键等待者共享结果或异常。
            private final Map<String, FutureTask<Object>> flights = new ConcurrentHashMap<>();
            // 仅串行化同一段的回填与删除，不在锁内执行数据库查询。
            private final Object[] locks = Stream.generate(Object::new).limit(256).toArray();

            /**
             * 合并重叠读取，故障时即使无法回填也只执行一次业务查询。
             * @param key 业务键
             * @param loader 回源查询
             * @param <T> 缓存值类型
             * @return 缓存或回源结果
             * @throws ValueRetrievalException 查询失败或等待中断
             */
            @Override
            @SuppressWarnings("unchecked")
            public <T> T get(Object key, Callable<T> loader) {
                String id = key.toString();
                var owner = new AtomicReference<FutureTask<Object>>();
                var task = new FutureTask<Object>(() -> {
                    // 待补偿键绕开两级缓存。读取命中后仍需确认当前查询未被并发删除。
                    var cached = invalidations.blocked(name, key) ? null : local.lookup(name, id);
                    if (cached != null) {
                        return cached;
                    }
                    Object hit = lookup(key);
                    if (hit != null) {
                        synchronized (locks[Math.floorMod(id.hashCode(), locks.length)]) {
                            if (flights.get(id) == owner.get() && !invalidations.blocked(name, key)) {
                                local.store(name, id, hit, false);
                            }
                        }
                        return hit;
                    }
                    Object value = protection.load(name, () -> {
                        try {
                            return loader.call();
                        } catch (Exception failure) {
                            throw new ValueRetrievalException(key, loader, failure);
                        }
                    });
                    // 与删除协调，过时的查询不能在失效后重新写回。
                    synchronized (locks[Math.floorMod(id.hashCode(), locks.length)]) {
                        if (flights.get(id) == owner.get() && !invalidations.blocked(name, key) && value != null) {
                            boolean written = writeRedis(key, value);
                            local.store(name, id, value, !written);
                        }
                    }
                    return value;
                });
                owner.set(task);
                var existing = flights.putIfAbsent(id, task);
                try {
                    if (existing == null) {
                        task.run();
                    } else {
                        protection.count(name, "joined");
                    }
                    // 共享快照工厂，每个等待者独立复制一次，避免暴露缓存中的可变对象。
                    Object result = (existing == null ? task : existing).get();
                    return (T) (result instanceof Supplier<?> factory ? factory.get() : local.copy(name, result));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new ValueRetrievalException(key, loader, interrupted);
                } catch (ExecutionException failed) {
                    if (failed.getCause() instanceof RuntimeException runtime) {
                        throw runtime;
                    }
                    if (failed.getCause() instanceof Error error) {
                        throw error;
                    }
                    throw new ValueRetrievalException(key, loader, failed.getCause());
                } finally {
                    if (existing == null) {
                        flights.remove(id, task);
                    }
                }
            }

            /**
             * 仅将缓存写入连接故障降级，避免重复查询数据库。
             * @param key 缓存键
             * @param value 已查询成功的结果
             */
            @Override
            public void put(Object key, Object value) {
                String id = key.toString();
                synchronized (locks[Math.floorMod(id.hashCode(), locks.length)]) {
                    flights.remove(id);
                    local.invalidate(name, id);
                    writeRedis(key, value);
                }
            }

            /**
             * 区分正常回填与故障降级，以便限制本地快照寿命。
             * @param key 业务键
             * @param value 查询结果
             * @return Redis 是否确认写入
             */
            private boolean writeRedis(Object key, Object value) {
                return protection.redis(name, "put", () -> {
                    super.put(key, value);
                    return true;
                }, false);
            }

            /**
             * 业务更新时先持久化任务，提交后执行删除。
             * @param key 缓存键
             */
            @Override
            public void evict(Object key) {
                invalidations.enqueue(name, key.toString());
            }

            /**
             * 断开旧查询并执行幂等删除。
             * @param id 业务键
             * @return Redis 是否确认删除
             */
            boolean remove(String id) {
                synchronized (locks[Math.floorMod(id.hashCode(), locks.length)]) {
                    flights.remove(id);
                    local.invalidate(name, id);
                    return protection.redis(name, "evict", () -> {
                        super.evict(id);
                        return true;
                    }, false);
                }
            }

            /**
             * 待补偿键禁止命中旧值，连接异常交由回源逻辑处理。
             * @param key 缓存键
             * @return 命中值，未命中或不可用时为空
             */
            @Override
            protected @Nullable Object lookup(Object key) {
                if (invalidations.blocked(name, key)) {
                    return null;
                }
                return protection.redis(name, "get", () -> {
                    Object value = super.lookup(key);
                    protection.count(name, value == null ? "miss" : "hit");
                    return value;
                }, null);
            }
        };
        invalidations.register(name, cache::remove);
        return cache;
    }
}
