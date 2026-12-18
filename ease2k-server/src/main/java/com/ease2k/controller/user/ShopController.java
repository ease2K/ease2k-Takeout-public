package com.ease2k.controller.user;

import com.ease2k.result.Result;
import com.ease2k.service.ShopStatusService;
import com.ease2k.vo.DeliverySettingsVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 顾客端门店状态和配送信息接口。
 */
@RestController("userShopController")
@RequestMapping("/user/shop")
@Slf4j
@Tag(name = "店铺相关接口", description = "提供营业状态和门店地址")
@RequiredArgsConstructor
public class ShopController {

    // 必需依赖由构造器统一注入。
    private final ShopStatusService shopStatusService;

    @Value("${ease2k.delivery.store-address}")
    private String storeAddress;

    /**
     * 获取商店状态，禁止客户端缓存营业状态。
     * @param response 用于设置禁止缓存响应头
     * @return 商店状态，0 表示打烊中，1 表示营业中
     */
    @Operation(summary = "获取商店状态", description = "获取商店的当前状态，0 表示打烊中，1 表示营业中。")
    @GetMapping("/status")
    public Result<Integer> getStatus(HttpServletResponse response) {
        // 营业状态直接影响下单，避免浏览器复用旧结果。
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Integer status = shopStatusService.getStatus();
        // 高频操作仅在调试时记录。
        log.debug("获取商店状态: {}", status == 1 ? "营业中" : "打烊中");
        return Result.success(status);
    }

    /**
     * 获取门店配送设置。
     * @return 门店配送信息
     */
    @Operation(summary = "获取门店地址")
    @GetMapping("/delivery")
    public Result<DeliverySettingsVO> deliverySettings() {
        return Result.success(new DeliverySettingsVO(storeAddress));
    }
}
