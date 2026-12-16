package com.ease2k.task;

import com.ease2k.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class OrderTask {

    private final OrderService orderService;

    /**
     * 取消超时未支付订单
     */
    @Scheduled(cron = "*/30 * * * * ?", zone = "Asia/Shanghai")
    public void processTimeoutOrder() {
        // 补偿延迟任务遗漏，启用 Kafka 时逐笔记录取消事件。
        orderService.cancelOverdueUnpaidOrders();
    }

    /**
     * 每日凌晨自动完成超时配送订单
     */
    @Scheduled(cron = "0 0 3 * * ?", zone = "Asia/Shanghai")
    public void processOverdueDeliveryOrders() {
        int completed = orderService.completeOverdueDeliveryOrders();
        log.info("凌晨自动完成订单 {} 笔", completed);
    }
}
