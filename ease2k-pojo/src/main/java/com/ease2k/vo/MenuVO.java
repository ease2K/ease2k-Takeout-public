package com.ease2k.vo;

import com.ease2k.entity.Category;
import com.ease2k.entity.Setmeal;
import java.util.List;

/** 顾客端一次加载的分类、菜品和套餐。 */
public record MenuVO(List<Category> categories, List<DishVO> dishes, List<Setmeal> setmeals) {}
