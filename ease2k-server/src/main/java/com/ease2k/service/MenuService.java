package com.ease2k.service;

import com.ease2k.constant.StatusConstant;
import com.ease2k.entity.Category;
import com.ease2k.entity.Dish;
import com.ease2k.entity.Setmeal;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.vo.DishVO;
import com.ease2k.vo.MenuVO;
import com.ease2k.vo.SetmealDrinkOptionVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MenuService {
    private final CategoryService categoryService;
    private final DishService dishService;
    private final SetmealService setmealService;
    private final MenuSalesService menuSalesService;

    /** 按商品类型批量加载，过滤停用分类，查询次数与分类数量无关。 */
    public MenuVO menu() {
        List<Category> categories = categoryService.list(null);
        var types = categories.stream().collect(Collectors.toMap(Category::getId, Category::getType));
        // 整份菜单只读取一次销量缓存，保证两类商品使用同一份统计。
        var sales = menuSalesService.getLast30Days();
        return new MenuVO(categories,
                dishes(null, sales.dishes()).stream().filter(item -> Integer.valueOf(1).equals(types.get(item.getCategoryId()))).toList(),
                setmeals(null, sales.setmeals()).stream().filter(item -> Integer.valueOf(2).equals(types.get(item.getCategoryId()))).toList());
    }

    /** 查询在售菜品及口味，分类为空时用于整份菜单。 */
    public List<DishVO> dishes(Long categoryId) {
        return dishes(categoryId, menuSalesService.getLast30Days().dishes());
    }

    /** 组装展示数据，避免改写分类缓存。 */
    private List<DishVO> dishes(Long categoryId, Map<Long, Long> salesById) {
        Dish dish = Dish.builder().categoryId(categoryId).status(StatusConstant.ENABLE).build();
        List<DishVO> list = categoryId == null ? dishService.listMenuWithFlavor() : dishService.listWithFlavor(dish);
        if (list.isEmpty()) {
            return list;
        }
        return list.stream().map(item -> {
            DishVO menuItem = new DishVO();
            BeanUtils.copyProperties(item, menuItem);
            menuItem.setSalesLast30Days(salesById.getOrDefault(item.getId(), 0L));
            return menuItem;
        }).toList();
    }

    /** 查询在售套餐及可选饮品，分类为空时用于整份菜单。 */
    public List<Setmeal> setmeals(Long categoryId) {
        return setmeals(categoryId, menuSalesService.getLast30Days().setmeals());
    }

    /** 组装展示数据，避免改写分类缓存。 */
    private List<Setmeal> setmeals(Long categoryId, Map<Long, Long> salesById) {
        Setmeal setmeal = new Setmeal();
        setmeal.setCategoryId(categoryId);
        setmeal.setStatus(StatusConstant.ENABLE);

        List<Setmeal> list = setmealService.list(setmeal);
        if (list.isEmpty()) {
            return list;
        }
        var optionsBySetmeal = setmealService.listMenuDrinkOptions(categoryId)
                .stream().collect(Collectors.groupingBy(DrinkOption::setmealId));
        return list.stream().map(item -> {
            // 将饮品选项和销量组装到本次响应，避免修改套餐列表中的对象。
            Setmeal menuItem = new Setmeal();
            BeanUtils.copyProperties(item, menuItem);
            menuItem.setSalesLast30Days(salesById.getOrDefault(item.getId(), 0L));
            List<DrinkOption> options = optionsBySetmeal.getOrDefault(item.getId(), List.of());
            menuItem.setDrinkCount(options.isEmpty() ? 0 : options.getFirst().drinkCount());
            menuItem.setDrinkOptions(options.stream()
                    .filter(DrinkOption::available)
                    .map(option -> new SetmealDrinkOptionVO(option.name(), option.extraPrice()))
                    .toList());
            return menuItem;
        }).filter(item -> !optionsBySetmeal.containsKey(item.getId()) || !item.getDrinkOptions().isEmpty()).toList();
    }
}
