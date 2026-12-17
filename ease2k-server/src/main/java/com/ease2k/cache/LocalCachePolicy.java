package com.ease2k.cache;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * 单实例菜单缓存策略，读取不会延长有效期。
 * @param enabled 是否启用本地菜单及销量快照优先读取
 * @param maximumSize 全部菜单共享的条目上限
 * @param categoryTtl 分类有效期
 * @param dishTtl 菜品及口味有效期
 * @param setmealTtl 套餐有效期
 * @param drinkTtl 饮品选项有效期
 * @param degradedTtl Redis 不可用时的有效期上限
 */
@ConfigurationProperties("takeout.cache.local")
public record LocalCachePolicy(@DefaultValue("true") boolean enabled,
                               @DefaultValue("512") int maximumSize,
                               @DefaultValue("30s") Duration categoryTtl,
                               @DefaultValue("10s") Duration dishTtl,
                               @DefaultValue("10s") Duration setmealTtl,
                               @DefaultValue("5s") Duration drinkTtl,
                               @DefaultValue("3s") Duration degradedTtl) {
}
