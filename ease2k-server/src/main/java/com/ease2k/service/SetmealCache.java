package com.ease2k.service;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Component;

@Component
public class SetmealCache {

    public static final String LIST = "setmeal:list:v2";
    public static final String DETAIL = "setmeal:detail:v2";
    public static final String DRINK_OPTIONS = "setmeal:drink-options";
    public static final String DRINK_OPTIONS_KEY = "#p0 == null ? 'all' : #p0";
    public static final String ADMIN_PAGE = "admin:setmeal:page";

    /** 清除套餐管理页默认分页的缓存。 */
    @CacheEvict(cacheNames = ADMIN_PAGE, key = "'default'")
    public void evictAdminPage() {
    }

    /**
     * 同时清除指定分类和完整菜单的套餐及饮品选项
     * @param categoryId 分类 ID，Redis 键示例为 setmeal:list:v2::59
     */
    @Caching(evict = {
            @CacheEvict(cacheNames = {LIST, DRINK_OPTIONS}, key = "#p0", condition = "#p0 != null"),
            @CacheEvict(cacheNames = {LIST, DRINK_OPTIONS}, key = "'all'")
    })
    public void evictList(Long categoryId) {
    }

    /** 饮品供应状态会影响所在分类以及未指定分类时的查询结果。 */
    @Caching(evict = {
            @CacheEvict(cacheNames = DRINK_OPTIONS, key = "#p0", condition = "#p0 != null"),
            @CacheEvict(cacheNames = DRINK_OPTIONS, key = "'all'")
    })
    public void evictDrinkOptions(Long categoryId) {
    }

    /**
     * 删除指定套餐的菜品详情缓存
     * @param setmealId 套餐 ID，Redis 键示例为 setmeal:detail:v2::501
     */
    @CacheEvict(cacheNames = DETAIL, key = "#p0", condition = "#p0 != null")
    public void evictDetail(Long setmealId) {
    }
}
