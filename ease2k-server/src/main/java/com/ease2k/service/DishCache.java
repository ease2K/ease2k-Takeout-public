package com.ease2k.service;

import org.springframework.cache.annotation.CacheEvict;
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
     * 清除菜品列表缓存
     * @param categoryId
     */
    @CacheEvict(cacheNames = LIST, key = "#p0", condition = "#p0 != null")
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
