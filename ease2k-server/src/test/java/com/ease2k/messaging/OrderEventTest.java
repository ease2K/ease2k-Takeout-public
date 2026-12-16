package com.ease2k.messaging;

import com.ease2k.context.BaseContext;
import com.ease2k.entity.Orders;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.mapper.OrderEventMapper;
import com.ease2k.message.MessageEnvelope;
import com.ease2k.service.OrderEventQueryService;
import com.ease2k.service.OrderQueryService;
import com.ease2k.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderEventTest {
    private final MessagingProperties settings = mock(MessagingProperties.class);
    private final OrderQueryService queries = mock(OrderQueryService.class);
    private final OrderEventMapper history = mock(OrderEventMapper.class);

    /** 总开关关闭时不依赖 Outbox，也不注册消费者。 */
    @Test
    void disabled() {
        new ApplicationContextRunner().withUserConfiguration(MessagingPropertiesConfig.class,
                        MessagingConfig.class, OrderEventService.class, OrderEventConsumers.class)
                .withBean(com.ease2k.mapper.OrderDetailMapper.class, () -> mock(com.ease2k.mapper.OrderDetailMapper.class))
                .withPropertyValues("ease2k.messaging.kafka.enabled=true")
                .run(context -> {
                    context.getBean(OrderEventService.class).record(null, "ORDER_CREATED", null, null);
                    assertTrue(context.getBeansOfType(OrderEventConsumers.class).isEmpty());
                });
    }

    /** 未通过订单归属校验时不能触达时间线。 */
    @Test
    void ownership() {
        when(settings.accepts(MessageEnvelope.Destination.KAFKA)).thenReturn(true);
        var service = new OrderEventQueryService(settings, queries, history);
        BaseContext.setCurrentId(7L);
        try {
            when(queries.requireOrder(8L, 7L, false)).thenThrow(new OrderBusinessException("订单不存在"));
            assertThrows(OrderBusinessException.class, () -> service.userTimeline(8L));
            verifyNoInteractions(history);
            when(queries.requireOrder(9L, 7L, false)).thenReturn(new Orders());
            service.userTimeline(9L);
            verify(history).listByOrderId(9L);
        } finally {
            BaseContext.removeCurrentId();
        }
    }

    /** 创建没有前置状态，消息只带状态与整数分。 */
    @Test
    void creation() {
        when(settings.accepts(MessageEnvelope.Destination.KAFKA)).thenReturn(true);
        var outbox = mock(OutboxService.class);
        var order = Orders.builder().id(1L).status(1).payStatus(0).phone("private")
                .amount(new BigDecimal("10.01")).remark("private").build();
        new OrderEventService(settings, Optional.of(outbox), null)
                .record(order, "ORDER_CREATED", null, LocalDateTime.now());
        var event = ArgumentCaptor.forClass(MessageEnvelope.class);
        verify(outbox).save(event.capture(), eq(MessageEnvelope.Destination.KAFKA), eq("order-events"), eq("1"));
        assertEquals(java.util.Map.of("toStatus", 1, "payStatus", 0, "amountFen", 1001L), event.getValue().payload());
    }

    /** 顾客退款后重复取消只记录一次，保留原订单状态。 */
    @Test
    void refund() {
        var events = mock(OrderEventService.class);
        var orders = mock(com.ease2k.mapper.OrderMapper.class);
        var service = new OrderServiceImpl(orders, null, null, null, null, events, null, null, queries, null);
        var row = Orders.builder().id(8L).status(2).payStatus(1).payMethod(Orders.SIMULATED_PAYMENT).build();
        when(queries.requireOrder(8L, 7L, true)).thenReturn(row);
        BaseContext.setCurrentId(7L);
        try {
            service.cancelOrder(8L);
            service.cancelOrder(8L);
            assertEquals(Orders.REFUND, row.getPayStatus());
            verify(events).record(row, "ORDER_CANCELLED", Orders.TO_BE_CONFIRMED, row.getCancelTime());
        } finally {
            BaseContext.removeCurrentId();
        }
    }
}
