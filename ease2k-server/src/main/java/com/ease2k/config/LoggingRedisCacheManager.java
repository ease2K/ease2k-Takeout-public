package com.ease2k.config;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;

import java.util.Map;

@Slf4j
class LoggingRedisCacheManager extends RedisCacheManager {

    LoggingRedisCacheManager(RedisCacheWriter cacheWriter, Map<String, RedisCacheConfiguration> cacheConfigurations) {
        super(cacheWriter, RedisCacheConfiguration.defaultCacheConfig(), cacheConfigurations);
    }

    @Override
    protected RedisCache createRedisCache(String name, @Nullable RedisCacheConfiguration cacheConfiguration) {
        RedisCacheConfiguration configuration = cacheConfiguration == null
                ? getDefaultCacheConfiguration() : cacheConfiguration;
        return new RedisCache(name, getCacheWriter(), configuration) {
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
