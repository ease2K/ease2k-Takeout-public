package com.ease2k.controller.admin;

import com.ease2k.authorization.AdminPermission;
import com.ease2k.authorization.RequiresAdminPermission;
import com.ease2k.dto.OrdersCancelDTO;
import com.ease2k.dto.OrdersConfirmDTO;
import com.ease2k.dto.OrdersPageQueryDTO;
import com.ease2k.dto.OrdersRejectionDTO;
import com.ease2k.result.PageResult;
import com.ease2k.result.Result;
import com.ease2k.service.OrderService;
import com.ease2k.service.OrderEventQueryService;
import com.ease2k.vo.OrderEventVO;
import com.ease2k.vo.OrderStatisticsVO;
import com.ease2k.vo.OrderVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController("adminOrderController")
@RequestMapping("/admin/order")
@RequiresAdminPermission(AdminPermission.ORDERS)
@Tag(name = "订单管理接口")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderEventQueryService orderEventQueryService;

    /**
     * 管理端按条件分页查询订单
     * @param query
     * @return
     */
    @GetMapping("/conditionSearch")
    @Operation(summary = "订单搜索")
    public Result<PageResult> conditionSearch(@ModelAttribute OrdersPageQueryDTO query) {
        return Result.success(orderService.adminOrderSearch(query));
    }

    /**
     * 统计各个状态的订单数量
     * @return
     */
    @GetMapping("/statistics")
    @Operation(summary = "各个状态的订单数量统计")
    public Result<OrderStatisticsVO> statistics() {
        return Result.success(orderService.adminOrderStatistics());
    }

    /**
     * 查询订单详情
     * @param id
     * @return
     */
    @GetMapping("/details/{id}")
    @Operation(summary = "查询订单详情")
    public Result<OrderVO> details(@PathVariable Long id) {
        return Result.success(orderService.adminOrderDetail(id));
    }

    /** 查询订单状态事件历史。 */
    @GetMapping("/timeline/{id}")
    public Result<java.util.List<OrderEventVO>> timeline(@PathVariable Long id) {
        return Result.success(orderEventQueryService.adminTimeline(id));
    }

    /**
     * 管理端接单，将已支付且待接单的订单转为待派送。
     * @param request
     * @return
     */
    @PutMapping("/confirm")
    @Operation(summary = "接单")
    public Result<Void> confirm(@RequestBody OrdersConfirmDTO request) {
        orderService.adminConfirmOrder(request.getId());
        return Result.success();
    }

    /**
     * 管理端派送订单，将已接单的订单转为派送中。
     * @param id
     * @return
     */
    @PutMapping("/delivery/{id}")
    @Operation(summary = "派送订单")
    public Result<Void> delivery(@PathVariable Long id) {
        orderService.adminDeliverOrder(id);
        return Result.success();
    }

    /**
     * 管理端完成订单，将派送中的订单转为已完成。
     * @param id
     * @return
     */
    @PutMapping("/complete/{id}")
    @Operation(summary = "完成订单")
    public Result<Void> complete(@PathVariable Long id) {
        orderService.adminCompleteOrder(id);
        return Result.success();
    }

    /**
     * 管理端拒单，将已接单的订单转为已拒单。
     * @param request
     * @return
     */
    @PutMapping("/rejection")
    @Operation(summary = "拒单")
    public Result<Void> rejection(@RequestBody OrdersRejectionDTO request) {
        orderService.adminRejectOrder(request.getId(), request.getRejectionReason());
        return Result.success();
    }

    /**
     * 管理端取消订单，将已接单的订单转为已取消。
     * @param request
     * @return
     */
    @PutMapping("/cancel")
    @Operation(summary = "取消订单")
    public Result<Void> cancel(@RequestBody OrdersCancelDTO request) {
        orderService.adminCancelOrder(request.getId(), request.getCancelReason());
        return Result.success();
    }
}
