package com.ease2k.controller.user;

import com.ease2k.constant.StatusConstant;
import com.ease2k.entity.Setmeal;
import com.ease2k.mapper.SetmealDrinkMapper.DrinkOption;
import com.ease2k.result.Result;
import com.ease2k.service.MenuSalesService;
import com.ease2k.service.SetmealService;
import com.ease2k.vo.DishItemVO;
import com.ease2k.vo.SetmealDrinkOptionVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController("userSetmealController")
@RequestMapping("/user/setmeal")
@Tag(name = "C端-套餐浏览接口")
public class SetmealController {
    @Autowired
    private SetmealService setmealService;
    @Autowired
    private MenuSalesService menuSalesService;

    /**
     * 条件查询
     *
     * @param categoryId
     * @return
     */
    @GetMapping("/list")
    @Operation(summary = "根据分类id查询套餐")
    public Result<List<Setmeal>> list(Long categoryId) {
        Setmeal setmeal = new Setmeal();
        setmeal.setCategoryId(categoryId);
        setmeal.setStatus(StatusConstant.ENABLE);

        List<Setmeal> list = setmealService.list(setmeal);
        if (list.isEmpty()) {
            return Result.success(list);
        }
        var optionsBySetmeal = setmealService.listMenuDrinkOptions(categoryId)
                .stream().collect(Collectors.groupingBy(DrinkOption::setmealId));
        Map<Long, Long> salesById = menuSalesService.getLast30Days().setmeals();
        return Result.success(list.stream().map(item -> {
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
        }).filter(item -> !optionsBySetmeal.containsKey(item.getId()) || !item.getDrinkOptions().isEmpty()).toList());
    }

    /**
     * 根据套餐id查询包含的菜品列表
     *
     * @param id
     * @return
     */
    @GetMapping("/dish/{id}")
    @Operation(summary = "根据套餐id查询包含的菜品列表")
    public Result<List<DishItemVO>> dishList(@PathVariable("id") Long id) {
        List<DishItemVO> list = setmealService.getDishItemById(id);
        return Result.success(list);
    }
}
