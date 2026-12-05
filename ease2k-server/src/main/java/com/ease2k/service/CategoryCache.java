package com.ease2k.service;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Component;

@Component
public class CategoryCache {

    public static final String LIST = "category:list";

    /** 分类可能变更类型，因此同时清除全部分类、菜品分类和套餐分类的缓存。 */
    @Caching(evict = {
            @CacheEvict(cacheNames = LIST, key = "'all'"),
            @CacheEvict(cacheNames = LIST, key = "'1'"),
            @CacheEvict(cacheNames = LIST, key = "'2'")
    })
    public void evictLists() {
    }
}
