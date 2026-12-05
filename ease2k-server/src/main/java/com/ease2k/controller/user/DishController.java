package com.ease2k.controller.user;

import com.ease2k.constant.StatusConstant;
import com.ease2k.entity.Dish;
import com.ease2k.result.Result;
import com.ease2k.service.DishService;
import com.ease2k.service.MenuSalesService;
import com.ease2k.vo.DishVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController("userDishController")
@RequestMapping("/user/dish")
@Tag(name = "C端-菜品浏览接口")
public class DishController {
    @Autowired
    private DishService dishService;
    @Autowired
    private MenuSalesService menuSalesService;

    /**
     * 根据分类id查询菜品
     *
     * @param categoryId
     * @return
     */
    @GetMapping("/list")
    @Operation(summary = "根据分类id查询菜品")
    public Result<List<DishVO>> list(Long categoryId) {
        Dish dish = Dish.builder().categoryId(categoryId).status(StatusConstant.ENABLE).build();
        List<DishVO> list = dishService.listWithFlavor(dish);
        if (list.isEmpty()) {
            return Result.success(list);
        }
        Map<Long, Long> salesById = menuSalesService.getLast30Days().dishes();
        return Result.success(list.stream().map(item -> {
            DishVO menuItem = new DishVO();
            BeanUtils.copyProperties(item, menuItem);
            menuItem.setSalesLast30Days(salesById.getOrDefault(item.getId(), 0L));
            return menuItem;
        }).toList());
    }

}
