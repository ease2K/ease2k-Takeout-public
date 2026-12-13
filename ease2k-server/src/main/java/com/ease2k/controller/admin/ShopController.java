package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.result.Result;
import com.ease2k.service.ShopStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController("adminShopController")
@RequestMapping("/admin/shop")
@RequiresAdminPermission(AdminPermission.SHOP_STATUS)
@Tag(name = "Shop", description = "商店管理")
@Slf4j
@RequiredArgsConstructor
public class ShopController {

    // 必需依赖由构造器统一注入。
    private final ShopStatusService shopStatusService;

    /**
     * 设置商店状态
     * @param status
     * @return
     */
    @PutMapping("/{status}")
    @Operation(summary = "设置商店状态", description = "设置商店的状态，例如开启或关闭。")
    public Result setStatus(@PathVariable Integer status) {
        log.info("设置商店状态为: {}", status == 1 ? "营业中" : "打烊中");
        shopStatusService.setStatus(status);
        return Result.success();
    }

    /**
     * 获取商店状态
     * @return
     */
    @Operation(summary = "获取商店状态", description = "获取商店的当前状态，0 表示打烊中，1 表示营业中。")
    @GetMapping("/status")
    @RequiresAdminPermission(AdminPermission.ACCOUNT)
    public Result<Integer> getStatus() {
        Integer status = shopStatusService.getStatus();
        // 高频操作仅在调试时记录。
        log.debug("获取商店状态: {}", status == 1 ? "营业中" : "打烊中");
        return Result.success(status);
    }
}
