package com.ease2k.controller.user;

import com.ease2k.dto.CartImportDTO;
import com.ease2k.dto.ShoppingCartDTO;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.result.Result;
import com.ease2k.service.ShoppingCartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/user/shoppingCart")
@Tag(name = "购物车接口", description = "购物车相关接口")
@Slf4j
public class ShoppingCartController {

    private final ShoppingCartService shoppingCartService;

    public ShoppingCartController(ShoppingCartService shoppingCartService) {
        this.shoppingCartService = shoppingCartService;
    }

    /**
     * 添加购物车
     * @param shoppingCartDTO
     * @return 当前用户最新购物车
     */
    @PostMapping("/add")
    @Operation(summary = "添加/修改购物车", description = "添加或修改购物车物品数量")
    public Result<List<ShoppingCart>> add(@RequestBody ShoppingCartDTO shoppingCartDTO) {
        // 高频操作仅在调试时记录。
        log.debug("添加购物车");
        return Result.success(shoppingCartService.add(shoppingCartDTO));
    }

    /**
     * 减少购物车中一个商品
     * @param shoppingCartDTO
     * @return 当前用户最新购物车
     */
    @PostMapping("/sub")
    @Operation(summary = "减少购物车商品数量", description = "减少购物车中一个商品")
    public Result<List<ShoppingCart>> sub(@RequestBody ShoppingCartDTO shoppingCartDTO) {
        log.debug("减少购物车商品");
        return Result.success(shoppingCartService.sub(shoppingCartDTO));
    }

    /** 一次提交本机选择，成功时返回合并后的购物车。 */
    @PostMapping("/batch")
    public Result<List<ShoppingCart>> batch(@RequestBody List<CartImportDTO> items) {
        return Result.success(shoppingCartService.importItems(items));
    }

    /**
     * 查询购物车
     * @return 当前用户最新购物车
     */
    @GetMapping("/list")
    @Operation(summary = "查询购物车")
    public Result<List<ShoppingCart>> showShoppingCart() {
        log.debug("查询购物车");
        return Result.success(shoppingCartService.showShoppingCart());
    }

    /**
     * 清空购物车
     * @return 当前用户最新购物车
     */
    @DeleteMapping("/clean")
    @Operation(summary = "清空购物车")
    public Result<List<ShoppingCart>> clean() {
        log.debug("清空购物车");
        return Result.success(shoppingCartService.cleanShoppingCart());
    }
}
