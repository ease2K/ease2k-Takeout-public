package com.ease2k.config;

import com.ease2k.cache.CacheInvalidations;
import com.ease2k.cache.LocalCachePolicy;
import com.ease2k.cache.LocalMenuCache;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.ease2k.cache.CacheProtection;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import com.ease2k.entity.Category;
import com.ease2k.entity.Setmeal;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.result.PageResult;
import com.ease2k.service.CategoryCache;
import com.ease2k.service.DishCache;
import com.ease2k.service.ReportCache;
import com.ease2k.service.SetmealCache;
import com.ease2k.vo.DishItemVO;
import com.ease2k.vo.DishVO;
import com.ease2k.vo.OrderReportVO;
import com.ease2k.vo.SalesTop10ReportVO;
import com.ease2k.vo.SetmealVO;
import com.ease2k.vo.TurnoverReportVO;
import com.ease2k.vo.UserReportVO;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static java.util.Map.entry;

// 菜单缓存与会话、营业状态使用独立的故障处理策略。
@Configuration
@EnableCaching
@EnableConfigurationProperties(LocalCachePolicy.class)
@Slf4j
public class RedisConfiguration {

    /**
     * 所有菜单业务共享一个容量上限。
     * @param policy 配置绑定的菜单策略
     * @param metrics 应用指标
     * @return 单实例短期缓存
     */
    @Bean
    public LocalMenuCache localMenuCache(LocalCachePolicy policy, MeterRegistry metrics) {
        return new LocalMenuCache(policy, metrics, Ticker.systemTicker());
    }

    /**
     * 配置单实例回源预算与熔断阈值。
     * @param metrics 监控注册表
     * @param total 总并发上限
     * @param menu 菜单与管理分页上限
     * @param reports 报表上限
     * @param wait 许可等待毫秒数
     * @param threshold 连续故障阈值
     * @param cooldown 冷却毫秒数
     * @return 实例共享的保护器
     */
    @Bean
    public CacheProtection cacheProtection(MeterRegistry metrics,
            @Value("${takeout.cache.total:6}") int total, @Value("${takeout.cache.menu:4}") int menu,
            @Value("${takeout.cache.reports:2}") int reports, @Value("${takeout.cache.wait-ms:100}") long wait,
            @Value("${takeout.cache.threshold:5}") int threshold, @Value("${takeout.cache.cooldown-ms:10000}") long cooldown) {
        return new CacheProtection(metrics, total, menu, reports, wait, threshold, cooldown);
    }

    /**
     * 恢复未完成的缓存删除任务。
     * @param jdbc 业务数据库
     * @param protection 故障保护器
     * @param metrics 指标注册表
     * @return 持久化补偿队列
     */
    @Bean
    public CacheInvalidations cacheInvalidations(JdbcTemplate jdbc, CacheProtection protection, MeterRegistry metrics) {
        return new CacheInvalidations(jdbc, protection, metrics);
    }

    /**
     * 配置菜单、管理页和统计报表的 Redis 缓存
     * @param connectionFactory Redis 连接工厂
     * @param jsonMapper 缓存值序列化配置
     * @param protection 回源保护器
     * @param invalidations 失效队列
     * @param local 本地菜单缓存
     * @return 支持事务提交后失效的缓存管理器
     */
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory, JsonMapper jsonMapper,
                                          CacheProtection protection, CacheInvalidations invalidations,
                                          LocalMenuCache local) {
        RedisCacheConfiguration cacheDefaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(jitter(240, 300))
                .disableCachingNullValues();
        // 报表、管理页和饮品选项最多缓存一分钟。
        RedisCacheConfiguration statisticsDefaults = cacheDefaults.entryTtl(jitter(45, 60));
        RedisCacheConfiguration adminPageDefaults = cacheDefaults.entryTtl(jitter(45, 60));

        //分类和菜品缓存保留时间字段的完整精度，HTTP 响应仍由应用的 JSON 格式控制
        JsonMapper preciseDateJsonMapper = jsonMapper.rebuild()
                .withConfigOverride(LocalDateTime.class, config -> config.setFormat(JsonFormat.Value.empty()))
                .build();
        //指定列表元素类型，使缓存命中时恢复为原有的 Java 类型
        JacksonJsonRedisSerializer<List<Category>> categoryListSerializer = new JacksonJsonRedisSerializer<>(
                preciseDateJsonMapper, preciseDateJsonMapper.getTypeFactory().constructCollectionType(List.class, Category.class));
        JacksonJsonRedisSerializer<List<DishVO>> dishListSerializer = new JacksonJsonRedisSerializer<>(
                preciseDateJsonMapper, preciseDateJsonMapper.getTypeFactory().constructCollectionType(List.class, DishVO.class));
        JacksonJsonRedisSerializer<DishVO> dishDetailSerializer = new JacksonJsonRedisSerializer<>(
                preciseDateJsonMapper, DishVO.class);
        JacksonJsonRedisSerializer<List<Setmeal>> setmealListSerializer = new JacksonJsonRedisSerializer<>(
                jsonMapper, jsonMapper.getTypeFactory().constructCollectionType(List.class, Setmeal.class));
        JacksonJsonRedisSerializer<List<DishItemVO>> setmealDetailSerializer = new JacksonJsonRedisSerializer<>(
                jsonMapper, jsonMapper.getTypeFactory().constructCollectionType(List.class, DishItemVO.class));
        JacksonJsonRedisSerializer<List<DrinkOption>> drinkOptionSerializer = new JacksonJsonRedisSerializer<>(
                jsonMapper, jsonMapper.getTypeFactory().constructCollectionType(List.class, DrinkOption.class));

        //写入和删除完成后再返回，避免紧接着的查询命中旧值
        RedisCacheWriter cacheWriter = RedisCacheWriter.create(connectionFactory,
                RedisCacheWriter.RedisCacheWriterConfigurer::immediateWrites);
        Map<String, RedisCacheConfiguration> cacheConfigurations = Map.ofEntries(
                entry(CategoryCache.LIST, cacheDefaults.serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(categoryListSerializer))),
                entry(DishCache.LIST, cacheDefaults.serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(dishListSerializer))),
                entry(DishCache.DETAIL, cacheDefaults.serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(dishDetailSerializer))),
                entry(SetmealCache.LIST, cacheDefaults.serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(setmealListSerializer))),
                entry(SetmealCache.DETAIL, cacheDefaults.serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(setmealDetailSerializer))),
                entry(SetmealCache.DRINK_OPTIONS, cacheDefaults.entryTtl(jitter(45, 60)).serializeValuesWith(
                        RedisSerializationContext.SerializationPair.fromSerializer(drinkOptionSerializer))),
                entry(CategoryCache.ADMIN_PAGE, withPageSerializer(adminPageDefaults, preciseDateJsonMapper, Category.class)),
                entry(DishCache.ADMIN_PAGE, withPageSerializer(adminPageDefaults, preciseDateJsonMapper, DishVO.class)),
                entry(SetmealCache.ADMIN_PAGE, withPageSerializer(adminPageDefaults, preciseDateJsonMapper, SetmealVO.class)),
                entry(ReportCache.TURNOVER, withReportSerializer(statisticsDefaults, jsonMapper, TurnoverReportVO.class)),
                entry(ReportCache.USERS, withReportSerializer(statisticsDefaults, jsonMapper, UserReportVO.class)),
                entry(ReportCache.ORDERS, withReportSerializer(statisticsDefaults, jsonMapper, OrderReportVO.class)),
                entry(ReportCache.SALES_TOP_10, withReportSerializer(statisticsDefaults, jsonMapper, SalesTop10ReportVO.class)));
        // 删除任务必须在事务内落库，由队列负责提交后删除，不能再延迟登记。
        return new LoggingRedisCacheManager(cacheWriter, cacheConfigurations, protection, invalidations, local);
    }

    /**
     * 每次写入独立抽取有效期，分散集中建缓存后的过期时间。
     * @param min 最短秒数（含）
     * @param max 最长秒数（含）
     * @return 按写入计算有效期的函数
     */
    private RedisCacheWriter.TtlFunction jitter(int min, int max) {
        return (key, value) -> Duration.ofSeconds(ThreadLocalRandom.current().nextInt(min, max + 1));
    }

    /** 按报表类型反序列化公开版的四类统计缓存。 */
    private RedisCacheConfiguration withReportSerializer(
            RedisCacheConfiguration configuration, JsonMapper jsonMapper, Class<?> reportType) {
        return configuration.serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                new JacksonJsonRedisSerializer<>(jsonMapper, reportType)));
    }

    // PageResult 的 records 没有泛型，反序列化时显式恢复每行的 Java 类型。
    private RedisCacheConfiguration withPageSerializer(
            RedisCacheConfiguration configuration, JsonMapper jsonMapper, Class<?> rowType) {
        JacksonJsonRedisSerializer<CachedPage<?>> jsonSerializer = new JacksonJsonRedisSerializer<>(
                jsonMapper, jsonMapper.getTypeFactory().constructParametricType(CachedPage.class, rowType));
        RedisSerializer<PageResult> serializer = new RedisSerializer<>() {
            @Override
            public byte[] serialize(PageResult page) {
                if (page == null) {
                    return jsonSerializer.serialize(null);
                }
                List<?> records = page.getRecords();
                return jsonSerializer.serialize(new CachedPage<>(page.getTotal(), records));
            }

            @Override
            public PageResult deserialize(byte[] bytes) {
                CachedPage<?> cachedPage = jsonSerializer.deserialize(bytes);
                return cachedPage == null ? null : new PageResult(cachedPage.total(), cachedPage.records());
            }
        };
        return configuration.serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer));
    }

    private record CachedPage<T>(long total, List<T> records) {
    }

    @Bean
    public RedisTemplate<String, JsonNode> jsonRedisTemplate(
            RedisConnectionFactory connectionFactory, JsonMapper jsonMapper) {
        RedisSerializer<String> stringSerializer = RedisSerializer.string();
        RedisSerializer<JsonNode> jsonSerializer = new JacksonJsonRedisSerializer<>(jsonMapper, JsonNode.class);

        RedisTemplate<String, JsonNode> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);
        return template;
    }
}
