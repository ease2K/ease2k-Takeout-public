package com.ease2k.controller.user;

import com.ease2k.result.Result;
import com.ease2k.service.MenuService;
import com.ease2k.vo.MenuVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MenuController {
    private final MenuService menuService;

    /** 返回公开菜单，浏览时无需创建顾客会话。 */
    @GetMapping("/user/menu")
    public Result<MenuVO> menu() {
        return Result.success(menuService.menu());
    }
}
