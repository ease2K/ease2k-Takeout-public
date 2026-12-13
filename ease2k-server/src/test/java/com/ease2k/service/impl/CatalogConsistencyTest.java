package com.ease2k.service.impl;

import com.ease2k.constant.StatusConstant;
import com.ease2k.dto.DishDTO;
import com.ease2k.dto.SetmealDTO;
import com.ease2k.entity.Dish;
import com.ease2k.entity.DishFlavor;
import com.ease2k.entity.Setmeal;
import com.ease2k.entity.SetmealDish;
import com.ease2k.exception.BaseException;
import com.ease2k.exception.DeletionNotAllowedException;
import com.ease2k.mapper.CategoryMapper;
import com.ease2k.mapper.DishFlavorMapper;
import com.ease2k.mapper.DishMapper;
import com.ease2k.mapper.SetmealDishMapper;
import com.ease2k.mapper.SetmealDrinkMapper;
import com.ease2k.mapper.SetmealMapper;
import com.ease2k.service.DishCache;
import com.ease2k.service.SetmealCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CatalogConsistencyTest {
    @Mock private CategoryMapper categories;
    @Mock private DishMapper dishes;
    @Mock private DishFlavorMapper flavors;
    @Mock private SetmealMapper meals;
    @Mock private SetmealDrinkMapper drinks;
    @Mock private SetmealDishMapper links;
    @Mock private DishCache dishCache;
    @Mock private SetmealCache mealCache;
    @InjectMocks private DishServiceImpl dishService;
    @InjectMocks private SetmealServiceImpl mealService;
    @InjectMocks private CategoryServiceImpl categoryService;

    /** 菜品顺序取自菜单，口味按菜品 ID 归组。 */
    @Test
    void readsAllFlavorsInOneQuery() {
        Dish filter = new Dish();
        DishFlavor flavor = new DishFlavor();
        flavor.setDishId(2L);
        when(dishes.list(filter)).thenReturn(List.of(Dish.builder().id(2L).build(), Dish.builder().id(1L).build()));
        when(flavors.listByDishIds(List.of(2L, 1L))).thenReturn(List.of(flavor));
        var result = dishService.listWithFlavor(filter);
        assertThat(result.getFirst().getFlavors()).containsExactly(flavor);
        assertThat(result.getLast().getFlavors()).isEmpty();
        verify(flavors).listByDishIds(List.of(2L, 1L));
        verifyNoMoreInteractions(flavors);
    }

    /** 即使整批菜品已停售，只要饮品仍被套餐引用，就不能删除菜品或口味。 */
    @Test
    void protectsOptionalDrinks() {
        var ids = List.of(1L, 2L);
        when(dishes.listForUpdate(ids)).thenReturn(List.of(
                Dish.builder().id(1L).status(StatusConstant.DISABLE).build(),
                Dish.builder().id(2L).status(StatusConstant.DISABLE).build()));
        when(drinks.referencesDishes(ids)).thenReturn(true);
        assertThatThrownBy(() -> dishService.deleteBatch(List.of(2L, 1L, 2L)))
                .isInstanceOf(DeletionNotAllowedException.class).hasMessageContaining("饮品");
        verify(dishes, never()).deleteByIds(any());
        verifyNoInteractions(flavors, dishCache);
    }

    /** 整批只执行一次关联删除和一次主表删除。 */
    @Test
    void deletesDistinctDishesInBatches() {
        var ids = List.of(1L, 2L);
        when(dishes.listForUpdate(ids)).thenReturn(List.of(
                Dish.builder().id(1L).status(StatusConstant.DISABLE).categoryId(4L).build(),
                Dish.builder().id(2L).status(StatusConstant.DISABLE).categoryId(4L).build()));
        dishService.deleteBatch(List.of(2L, 1L, 2L));
        var calls = inOrder(flavors, dishes);
        calls.verify(flavors).deleteByDishIds(ids);
        calls.verify(dishes).deleteByIds(ids);
        verify(dishCache).evictList(4L);
    }

    /** 套餐主记录和组成关系分别批量删除，重复 ID 不重复写库。 */
    @Test
    void deletesSetmealsInBatches() {
        var ids = List.of(1L, 2L);
        when(meals.listForUpdate(ids)).thenReturn(List.of(
                Setmeal.builder().id(1L).status(StatusConstant.DISABLE).categoryId(3L).build(),
                Setmeal.builder().id(2L).status(StatusConstant.DISABLE).categoryId(3L).build()));
        mealService.deleteBatch(List.of(2L, 1L, 2L));
        var calls = inOrder(links, meals);
        calls.verify(links).deleteBySetmealIds(ids);
        calls.verify(meals).deleteByIds(ids);
        verify(mealCache).evictList(3L);
    }

    /** 缺失的套餐使整批删除失败。 */
    @Test
    void rejectsPartialSetmealBatch() {
        when(meals.listForUpdate(List.of(1L, 2L))).thenReturn(List.of(Setmeal.builder().id(1L).status(StatusConstant.DISABLE).build()));
        assertThatThrownBy(() -> mealService.deleteBatch(List.of(2L, 1L))).isInstanceOf(BaseException.class);
        verifyNoInteractions(links, mealCache);
        verify(meals, never()).deleteByIds(any());
    }

    /** 空套餐默认以停售状态保存，补齐菜品前不能启售。 */
    @Test
    void acceptsEmptyDraftAndBlocksEnablingIt() {
        SetmealDTO draft = new SetmealDTO();
        draft.setCategoryId(1L);
        when(categories.findIdForShare(1L)).thenReturn(1L);
        mealService.saveWithDish(draft);
        verify(meals).insert(argThat(item -> StatusConstant.DISABLE.equals(item.getStatus())));
        when(meals.getByIdForUpdate(5L)).thenReturn(Setmeal.builder().id(5L).status(StatusConstant.DISABLE).build());
        assertThatThrownBy(() -> mealService.startOrStop(StatusConstant.ENABLE, 5L))
                .isInstanceOf(BaseException.class).hasMessageContaining("至少");
        verify(meals, never()).update(any());
    }

    /** 份数无效或菜品重复时不能插入关联。 */
    @Test
    void rejectsInvalidCompositionBeforeWritingLinks() {
        SetmealDTO draft = new SetmealDTO();
        draft.setCategoryId(1L);
        when(categories.findIdForShare(1L)).thenReturn(1L);
        SetmealDish dish = SetmealDish.builder().dishId(9L).copies(0).build();
        draft.setSetmealDishes(List.of(dish));
        assertThatThrownBy(() -> mealService.saveWithDish(draft)).hasMessageContaining("份数");
        dish.setCopies(1);
        draft.setSetmealDishes(List.of(dish, dish));
        assertThatThrownBy(() -> mealService.saveWithDish(draft)).hasMessageContaining("重复");
        verify(links, never()).insertBatch(any());
    }

    /** 已删除的目标分类不能再接收商品。 */
    @Test
    void requiresExistingCategoryBeforeWriting() {
        DishDTO dish = new DishDTO();
        dish.setCategoryId(7L);
        // MyBatis 查不到行返回 null，显式覆盖 Mockito 的数字默认值。
        when(categories.findIdForShare(7L)).thenReturn(null);
        assertThatThrownBy(() -> dishService.saveWithFlavor(dish)).hasMessageContaining("分类不存在");
        verify(categories).findIdForShare(7L);
        verifyNoInteractions(dishes);
    }

    /** 删除先锁分类，再检查商品关联。 */
    @Test
    void refusesToDeleteCategoryWithProducts() {
        when(categories.findIdForUpdate(5L)).thenReturn(5L);
        when(dishes.existsByCategoryId(5L)).thenReturn(true);
        assertThatThrownBy(() -> categoryService.deleteById(5L)).isInstanceOf(DeletionNotAllowedException.class);
        var calls = inOrder(categories, dishes);
        calls.verify(categories).findIdForUpdate(5L);
        calls.verify(dishes).existsByCategoryId(5L);
        verify(categories, never()).deleteById(any());
    }
}
