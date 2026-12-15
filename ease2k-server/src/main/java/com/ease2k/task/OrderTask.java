package com.ease2k.task;

import com.ease2k.mapper.OrderMapper;
import com.ease2k.messaging.OrderMessages;
import com.ease2k.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
@Slf4j
@RequiredArgsConstructor
public class OrderTask {

    private static final String BUSINESS_TIME_ZONE = "Asia/Shanghai";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of(BUSINESS_TIME_ZONE);

    // 必需依赖由构造器统一注入。
    private final OrderMapper orderMapper;

    private final OrderService orderService;

    /**
     * 取消超时未支付订单
     */
    @Scheduled(cron = "*/30 * * * * ?", zone = BUSINESS_TIME_ZONE)
    public void processTimeoutOrder() {
        LocalDateTime now = LocalDateTime.now(BUSINESS_ZONE);
        LocalDateTime cutoff = now.minus(OrderMessages.PAYMENT_WINDOW);
        // 保留批量扫描，覆盖未启用队列、投递延迟或死信转发失败的订单。
        orderMapper.cancelUnpaidOrders(cutoff, now);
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
