package com.ease2k.controller.user;

import com.ease2k.dto.OrdersPaymentDTO;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.result.PageResult;
import com.ease2k.result.Result;
import com.ease2k.service.OrderService;
import com.ease2k.service.ShopStatusService;
import com.ease2k.vo.OrderSubmitVO;
import com.ease2k.vo.OrderVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController("userOrderController")
@RequestMapping("/user/order")
@Tag(name = "用户订单接口", description = "用户订单相关接口")
@Slf4j
public class OrderController {

    @Autowired
    private OrderService orderService;

    @Autowired
    private ShopStatusService shopStatusService;

    /**
     * 订单提交
     * @param ordersSubmitDTO
     * @return
     */
    @RequestMapping("/submit")
    @Operation(summary = "订单提交", description = "订单提交")
    public Result<OrderSubmitVO> submmit(@RequestBody OrdersSubmitDTO ordersSubmitDTO) {
        if (shopStatusService.getStatus() != 1) {
            return Result.error("本店已打烊，暂时无法下单");
        }
        log.info("订单提交：{}", ordersSubmitDTO);
        OrderSubmitVO orderSubmitVO = orderService.submitOrder(ordersSubmitDTO);
        return Result.success(orderSubmitVO);
    }

    /**
     * 模拟支付
     * @param ordersPaymentDTO
     * @return
     */
    @PutMapping("/payment")
    @Operation(summary = "模拟支付")
    public Result<Void> payment(@RequestBody OrdersPaymentDTO ordersPaymentDTO) {
        orderService.simulatePayment(ordersPaymentDTO.getOrderNumber());
        return Result.success();
    }

    /**
     * 分页查询当前用户的历史订单
     * @param page
     * @param pageSize
     * @param status
     * @return
     */
    @GetMapping("/historyOrders")
    @Operation(summary = "分页查询当前用户的历史订单")
    public Result<PageResult> historyOrders(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int pageSize,
                                           @RequestParam(required = false) Integer status) {
        return Result.success(orderService.historyOrders(page, pageSize, status));
    }

    /**
     * 查询订单详情
     * @param id
     * @return
     */
    @GetMapping("/orderDetail/{id}")
    @Operation(summary = "查询订单详情")
    public Result<OrderVO> orderDetail(@PathVariable Long id) {
        return Result.success(orderService.orderDetail(id));
    }

    /**
     * 催促商家接单
     */
    @GetMapping("/reminder/{id}")
    @Operation(summary = "催单")
    public Result<Void> reminder(@PathVariable Long id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        orderService.remindOrder(id);
        return Result.success();
    }

    /**
     * 取消订单
     * @param id
     * @return
     */
    @PutMapping("/cancel/{id}")
    @Operation(summary = "取消订单")
    public Result<Void> cancel(@PathVariable Long id) {
        orderService.cancelOrder(id);
        return Result.success();
    }

    /**
     * 再来一单
     * @param id
     * @return
     */
    @PostMapping("/repetition/{id}")
    @Operation(summary = "再来一单")
    public Result<Void> repetition(@PathVariable Long id) {
        orderService.repeatOrder(id);
        return Result.success();
    }
}
