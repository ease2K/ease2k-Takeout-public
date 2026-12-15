package com.ease2k.messaging;

import com.ease2k.entity.Orders;
import com.ease2k.message.MessageEnvelope;
import com.ease2k.websocket.OrderNotice;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static com.ease2k.messaging.OrderMessages.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderMessagesTest {
    /** 关闭总开关或仅开 Kafka 时，不能创建订单队列监听器。 */
    @Test
    void optionalRabbitInfrastructure() {
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(MessagingConfig.class, OrderRabbitConfig.class, OrderMessages.class)
                .withBean(OutboxMapper.class, () -> mock(OutboxMapper.class))
                .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .withBean(JsonMapper.class, () -> JsonMapper.builder().build());
        for (String properties : new String[]{"rabbitmq.enabled=true", "kafka.enabled=true"}) {
            runner.withPropertyValues("ease2k.messaging." + properties,
                            "ease2k.messaging.enabled=" + properties.startsWith("kafka"))
                    .run(context -> {
                        assertFalse(context.containsBean("orderNoticeListener"));
                        assertFalse(context.containsBean("orderTimeoutListener"));
                        context.getBean(OrderMessages.class).created(new Orders());
                    });
        }
    }

    /** 开启后只保存任务，消息体不包含订单号、手机号或完整提示文案。 */
    @Test
    void onlyEnqueueWhenEnabled() {
        var events = mock(ApplicationEventPublisher.class);
        var outbox = mock(OutboxService.class);
        var messages = new OrderMessages(events, Optional.of(new RabbitOrders(outbox)));
        var order = Orders.builder().id(7L).orderTime(LocalDateTime.now()).number("order-test").build();
        messages.created(order);
        messages.notifyMerchant(OrderNotice.newOrder(order, order.getNumber()));
        messages.notifyMerchant(OrderNotice.reminder(order));
        var captured = ArgumentCaptor.forClass(MessageEnvelope.class);
        verify(outbox, times(3)).save(captured.capture(), eq(MessageEnvelope.Destination.RABBITMQ),
                eq(EXCHANGE), anyString());
        var tasks = captured.getAllValues();
        assertEquals(order.getOrderTime().atZone(ZoneId.of("Asia/Shanghai")).toInstant(), tasks.getFirst().occurredAt());
        assertEquals(java.util.List.of(DELAY, NEW, REMINDER), tasks.stream().map(MessageEnvelope::messageType).toList());
        assertTrue(tasks.stream().allMatch(m -> m.aggregateId().equals("7") && m.payload().isEmpty()));
        assertEquals(3, tasks.stream().map(MessageEnvelope::messageId).distinct().count());
        verifyNoInteractions(events);
    }
}
