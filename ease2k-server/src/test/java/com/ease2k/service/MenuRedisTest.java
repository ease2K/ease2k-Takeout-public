package com.ease2k.service;

import com.ease2k.config.RedisConfiguration;
import com.ease2k.constant.StatusConstant;
import com.ease2k.entity.Dish;
import com.ease2k.entity.Setmeal;
import com.ease2k.mapper.DishFlavorMapper;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.service.impl.DishServiceImpl;
import com.ease2k.service.impl.SetmealServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 仅对显式指定的独立空 Redis 执行，使用真实 Spring 缓存代理和模拟的数据库查询。
 */
@EnabledIfSystemProperty(named = "menu.test.redis.port", matches = "[0-9]+")
class MenuRedisTest {

    /**
     * 验证完整菜单并发冷读只回源一次，商品变动后重新加载并检查实际有效期。
     * @throws Exception 并发读取失败或超时
     */
    @Test
    void concurrentMenuReadsAndEviction() throws Exception {
        var dishes = mock(DishMapper.class);
        var flavors = mock(DishFlavorMapper.class);
        var meals = mock(SetmealMapper.class);
        when(dishes.listMenu()).thenAnswer(call -> {
            // 延长冷读窗口，使多个请求同时遇到未命中。
            Thread.sleep(100);
            return List.of(Dish.builder().id(7L).build());
        });
        var query = new Setmeal();
        query.setStatus(StatusConstant.ENABLE);
        when(meals.list(query)).thenReturn(List.of(query));
        try (var context = new AnnotationConfigApplicationContext()) {
            // 该测试只验证 Redis 读写，持久化事务由独立 MySQL 测试覆盖。
            context.registerBean(io.micrometer.core.instrument.MeterRegistry.class,
                    () -> new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
            context.registerBean(org.springframework.jdbc.core.JdbcTemplate.class,
                    () -> mock(org.springframework.jdbc.core.JdbcTemplate.class));
            context.register(RedisConfiguration.class, DishCache.class, SetmealCache.class);
            context.registerBean(JsonMapper.class, () -> JsonMapper.builder().build());
            context.registerBean(LettuceConnectionFactory.class, () ->
                    new LettuceConnectionFactory("127.0.0.1", Integer.getInteger("menu.test.redis.port")));
            context.registerBean(DishService.class, () ->
                    new DishServiceImpl(null, dishes, flavors, null, null, null, null, null));
            context.registerBean(SetmealService.class, () ->
                    new SetmealServiceImpl(null, meals, null, null, null));
            context.refresh();
            var redis = new StringRedisTemplate(context.getBean(LettuceConnectionFactory.class));
            var dishService = context.getBean(DishService.class);
            var mealService = context.getBean(SetmealService.class);
            var gate = new CyclicBarrier(32);
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var jobs = IntStream.range(0, 32).mapToObj(i -> pool.submit(() -> {
                    gate.await(5, TimeUnit.SECONDS);
                    assertEquals(7L, dishService.listMenuWithFlavor().getFirst().getId());
                    assertEquals(1, mealService.list(query).size());
                    return true;
                })).toList();
                for (var job : jobs) {
                    assertTrue(job.get(10, TimeUnit.SECONDS));
                }
            }
            verify(dishes).listMenu();
            verify(flavors).listByDishIds(List.of(7L));
            verify(meals).list(query);
            assertTrue(redis.getExpire(DishCache.LIST + "::all") >= 239);
            context.getBean(DishCache.class).evictList(1L);
            context.getBean(SetmealCache.class).evictList(1L);
            dishService.listMenuWithFlavor();
            mealService.list(query);
            verify(dishes, times(2)).listMenu();
            verify(meals, times(2)).list(query);

            // 多次写同一个键，确认过期时间在写入时随机生成。
            var manager = context.getBean(CacheManager.class);
            for (String name : List.of(DishCache.LIST, SetmealCache.DRINK_OPTIONS)) {
                var durations = new HashSet<Long>();
                for (int i = 0; i < 24; i++) {
                    manager.getCache(name).put("sample", List.of());
                    long ttl = redis.getExpire(name + "::sample", TimeUnit.MILLISECONDS);
                    assertTrue(name.equals(DishCache.LIST) ? ttl >= 239000 && ttl <= 300000
                            : ttl >= 44000 && ttl <= 60000);
                    durations.add(Math.round(ttl / 1000.0));
                }
                assertTrue(durations.size() > 1);
            }
        }
    }
}
