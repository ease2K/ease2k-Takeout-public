package com.ease2k.service;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Component;

@Component
public class CategoryCache {

    public static final String LIST = "category:list";
    public static final String ADMIN_PAGE = "admin:category:page";

    /** 分类可能变更类型，因此同时清除全部分类、菜品分类和套餐分类的缓存。 */
    @Caching(evict = {
            @CacheEvict(cacheNames = LIST, key = "'all'"),
            @CacheEvict(cacheNames = LIST, key = "'1'"),
            @CacheEvict(cacheNames = LIST, key = "'2'"),
            @CacheEvict(cacheNames = ADMIN_PAGE, key = "'default'")
    })
    public void evictLists() {
    }

    // 菜品和套餐的管理页都联查分类名称。
    @CacheEvict(cacheNames = {DishCache.ADMIN_PAGE, SetmealCache.ADMIN_PAGE}, key = "'default'")
    public void evictProductPages() {
    }
}
