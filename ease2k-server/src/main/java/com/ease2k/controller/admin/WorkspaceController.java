package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.result.Result;
import com.ease2k.service.WorkspaceService;
import com.ease2k.vo.BusinessDataVO;
import com.ease2k.vo.DishOverViewVO;
import com.ease2k.vo.OrderOverViewVO;
import com.ease2k.vo.SetmealOverViewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/workspace")
@RequiresAdminPermission(AdminPermission.DASHBOARD)
@Tag(name = "工作台接口")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    public record Overview(BusinessDataVO business, OrderOverViewVO orders,
                           DishOverViewVO dishes, SetmealOverViewVO setmeals) {}

    /** 合并工作台指标，订单明细仍由具有订单权限的员工单独查询。 */
    @GetMapping("/overview")
    public Result<Overview> overview() {
        return Result.success(new Overview(workspaceService.getBusinessData(), workspaceService.getOrdersOverview(),
                workspaceService.getDishesOverview(), workspaceService.getSetmealsOverview()));
    }

    /**
     * 查询今日运营数据
     * @return
     */
    @GetMapping("/businessData")
    @Operation(summary = "查询今日运营数据")
    public Result<BusinessDataVO> businessData() {
        return Result.success(workspaceService.getBusinessData());
    }

    /**
     * 查询订单总览
     * @return
     */
    @GetMapping("/overviewOrders")
    @Operation(summary = "查询订单总览")
    public Result<OrderOverViewVO> overviewOrders() {
        return Result.success(workspaceService.getOrdersOverview());
    }

    /**
     * 查询菜品总览
     * @return
     */
    @GetMapping("/overviewDishes")
    @Operation(summary = "查询菜品总览")
    public Result<DishOverViewVO> overviewDishes() {
        return Result.success(workspaceService.getDishesOverview());
    }

    /**
     * 查询套餐总览
     * @return
     */
    @GetMapping("/overviewSetmeals")
    @Operation(summary = "查询套餐总览")
    public Result<SetmealOverViewVO> overviewSetmeals() {
        return Result.success(workspaceService.getSetmealsOverview());
    }
}
