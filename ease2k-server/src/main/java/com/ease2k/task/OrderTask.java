package com.ease2k.task;

import com.ease2k.entity.Orders;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Component
@Slf4j
public class OrderTask {

    private static final String BUSINESS_TIME_ZONE = "Asia/Shanghai";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of(BUSINESS_TIME_ZONE);
    private static final long PAYMENT_WINDOW_MINUTES = 15;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private OrderService orderService;

    /**
     * 取消超时未支付订单
     */
    @Scheduled(cron = "*/30 * * * * ?", zone = BUSINESS_TIME_ZONE)
    public void processTimeoutOrder() {
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        LocalDateTime cutoff = now.minusMinutes(PAYMENT_WINDOW_MINUTES);
        List<Orders> ordersList = orderMapper.getByStatusAndTimeLT(Orders.PENDING_PAYMENT, cutoff);
        for (Orders order : ordersList) {
            orderMapper.cancelUnpaidOrder(order.getId(), cutoff, now);
        }
    }

    /**
     * 每日凌晨自动完成超时配送订单
     */
    @Scheduled(cron = "0 0 3 * * ?", zone = BUSINESS_TIME_ZONE)
    public void processOverdueDeliveryOrders() {
        int completed = orderService.completeOverdueDeliveryOrders();
        log.info("凌晨自动完成订单 {} 笔", completed);
    }
}
