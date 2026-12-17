package com.ease2k.config;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

/**
 * 为同步加载的 Redis 缓存提供本地并发保护和命中日志。
 */
@Slf4j
class LoggingRedisCacheManager extends RedisCacheManager {

    /**
     * 初始化项目各业务缓存。
     * @param cacheWriter Redis 读写器
     * @param cacheConfigurations 按缓存名称配置的序列化与过期策略
     */
    LoggingRedisCacheManager(RedisCacheWriter cacheWriter, Map<String, RedisCacheConfiguration> cacheConfigurations) {
        super(cacheWriter, RedisCacheConfiguration.defaultCacheConfig(), cacheConfigurations);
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
        return new RedisCache(name, getCacheWriter(), configuration) {
            // 每个缓存独立分段，避免为不断变化的商品编号永久保留锁。
            private final ReentrantLock[] locks = Stream.generate(ReentrantLock::new)
                    .limit(256).toArray(ReentrantLock[]::new);

            /**
             * 将重建与事务提交后的删除映射到同一把本地锁。
             * @param key 缓存键
             * @return 当前实例的分段锁
             */
            private ReentrantLock lockFor(Object key) {
                return locks[Math.floorMod(key.toString().hashCode(), locks.length)];
            }

            /**
             * 命中时直接返回，未命中时在锁内复查 Redis 并完成回填。
             * @param key 缓存键
             * @param loader 回源查询
             * @param <T> 缓存值类型
             * @return 缓存值或本次重建结果
             * @throws ValueRetrievalException 回源查询失败时抛出
             */
            @Override
            @SuppressWarnings("unchecked")
            public <T> @Nullable T get(Object key, Callable<T> loader) {
                Object hit = lookup(key);
                if (hit != null) {
                    return (T) hit;
                }
                var lock = lockFor(key);
                lock.lock();
                try {
                    return super.get(key, loader);
                } finally {
                    lock.unlock();
                }
            }

            /**
             * 等待本实例进行中的重建结束，防止删除后旧查询再写回。
             * @param key 待删除的缓存键
             */
            @Override
            public void evict(Object key) {
                var lock = lockFor(key);
                lock.lock();
                try {
                    super.evict(key);
                } finally {
                    lock.unlock();
                }
            }

            /**
             * 查询已缓存的数据并记录命中情况。
             * @param key 缓存键
             * @return 缓存内容，未命中时为空
             */
            @Override
            protected @Nullable Object lookup(Object key) {
                Object value = super.lookup(key);
                if (value != null) {
                    // 高频操作仅在调试时记录。
                    log.debug("来源=Redis 缓存={} 键={}", getName(), key);
                }
                return value;
            }
        };
    }
}
