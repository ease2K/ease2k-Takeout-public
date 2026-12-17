package com.ease2k.service;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Component;

@Component
public class DishCache {

    public static final String LIST = "dish:list";
    public static final String DETAIL = "dish:detail";
    public static final String ADMIN_PAGE = "admin:dish:page";

    /** 清除菜品管理页默认分页的缓存。 */
    @CacheEvict(cacheNames = ADMIN_PAGE, key = "'default'")
    public void evictAdminPage() {
    }

    /**
     * 同时清除分类列表和完整菜单，避免改价或停售后展示旧菜品。
     * @param categoryId 受影响的分类编号
     */
    @Caching(evict = {
            @CacheEvict(cacheNames = LIST, key = "#p0", condition = "#p0 != null"),
            @CacheEvict(cacheNames = LIST, key = "'all'")
    })
    public void evictList(Long categoryId) {
    }

    /**
     * 清除菜品详情缓存
     * @param dishId
     */
    @CacheEvict(cacheNames = DETAIL, key = "#p0", condition = "#p0 != null")
    public void evictDetail(Long dishId) {
    }
}
