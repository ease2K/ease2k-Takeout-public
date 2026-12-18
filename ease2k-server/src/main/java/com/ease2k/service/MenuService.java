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
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MenuService {
    private final CategoryService categoryService;
    private final DishService dishService;
    private final SetmealService setmealService;

    /** 按商品类型批量加载，过滤停用分类，查询次数与分类数量无关。 */
    public MenuVO menu() {
        List<Category> categories = categoryService.list(null);
        var types = categories.stream().collect(Collectors.toMap(Category::getId, Category::getType));
        return new MenuVO(categories,
                dishes(null).stream().filter(item -> Integer.valueOf(1).equals(types.get(item.getCategoryId()))).toList(),
                setmeals(null).stream().filter(item -> Integer.valueOf(2).equals(types.get(item.getCategoryId()))).toList());
    }

    /** 查询在售菜品及口味，分类为空时用于整份菜单。 */
    public List<DishVO> dishes(Long categoryId) {
        Dish dish = Dish.builder().categoryId(categoryId).status(StatusConstant.ENABLE).build();
        return categoryId == null ? dishService.listMenuWithFlavor() : dishService.listWithFlavor(dish);
    }

    /** 查询在售套餐及可选饮品，分类为空时用于整份菜单。 */
    public List<Setmeal> setmeals(Long categoryId) {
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
            // 将饮品选项组装到本次响应，避免修改套餐列表中的对象。
            Setmeal menuItem = new Setmeal();
            BeanUtils.copyProperties(item, menuItem);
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
