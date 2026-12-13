package com.ease2k.controller.user;

import com.ease2k.service.MenuService;
import com.ease2k.result.Result;
import com.ease2k.vo.DishVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("userDishController")
@RequestMapping("/user/dish")
@Tag(name = "C端-菜品浏览接口")
@RequiredArgsConstructor
public class DishController {
    // 必需依赖由构造器统一注入。
    private final MenuService menuService;

    /**
     * 根据分类id查询菜品
     *
     * @param categoryId
     * @return
     */
    @GetMapping("/list")
    @Operation(summary = "根据分类id查询菜品")
    public Result<List<DishVO>> list(Long categoryId) {
        // 分类接口沿用整份菜单的规格组装规则。
        return Result.success(categoryId == null ? List.of() : menuService.dishes(categoryId));
    }

}
