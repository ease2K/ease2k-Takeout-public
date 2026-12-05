package com.ease2k.service.impl;

import com.ease2k.context.BaseContext;
import com.ease2k.entity.Notification;
import com.ease2k.entity.Orders;
import com.ease2k.exception.OrderBusinessException;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.service.NotificationService;
import com.ease2k.websocket.OrderNotice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderReminderTest {

    @Mock private OrderMapper orderMapper;
    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> values;
    @Mock private ApplicationEventPublisher events;
    @Mock private NotificationService notifications;
    @InjectMocks private OrderServiceImpl orderService;

    @BeforeEach
    void login() {
        BaseContext.setCurrentId(7L);
    }

    @AfterEach
    void logout() {
        BaseContext.removeCurrentId();
    }

    @Test
    void sendsNewOrderNoticeOnlyOnceWhenPaymentIsRetried() {
        Orders order = order(Orders.PENDING_PAYMENT, Orders.UN_PAID);
        when(orderMapper.findForPayment("test-order", 7L)).thenReturn(order);

        orderService.simulatePayment("test-order");
        orderService.simulatePayment("test-order");

        verify(orderMapper).updatePayment(order);
        verify(notifications).record(Notification.NEW_ORDER, order.getId(),
                OrderNotice.newOrder(order, "test-order").content(), order.getCheckoutTime());
        verify(events).publishEvent(OrderNotice.newOrder(order, "test-order"));
    }

    @Test
    void acceptsReminderOncePerOrderWithinTheInterval() {
        Orders order = order(Orders.TO_BE_CONFIRMED, Orders.PAID);
        when(orderMapper.findByIdAndUser(10L, 7L, true)).thenReturn(order);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(eq("order:reminder:10"), anyString(), eq(Duration.ofSeconds(60))))
                .thenReturn(true, false);

        orderService.remindOrder(10L);
        assertThrows(OrderBusinessException.class, () -> orderService.remindOrder(10L));

        verify(notifications).record(eq(Notification.ORDER_REMINDER), eq(order.getId()),
                eq(OrderNotice.reminder(order).content()), any(LocalDateTime.class));
        verify(events).publishEvent(OrderNotice.reminder(order));
    }

    @Test
    void releasesItsOwnReminderLimitWhenTheNotificationWriteRollsBack() {
        Orders order = order(Orders.TO_BE_CONFIRMED, Orders.PAID);
        when(orderMapper.findByIdAndUser(10L, 7L, true)).thenReturn(order);
        when(redis.opsForValue()).thenReturn(values);
        String reminderKey = "order:reminder:10";
        when(values.setIfAbsent(eq(reminderKey), anyString(), eq(Duration.ofSeconds(60)))).thenReturn(true);
        doThrow(new DataAccessResourceFailureException("数据库暂时不可用"))
                .when(notifications).record(eq(Notification.ORDER_REMINDER), eq(order.getId()), anyString(), any());

        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThrows(DataAccessResourceFailureException.class, () -> orderService.remindOrder(10L));
            for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(values).setIfAbsent(eq(reminderKey), token.capture(), eq(Duration.ofSeconds(60)));
        verify(redis).execute(any(), eq(List.of(reminderKey)), eq(token.getValue()));
        verifyNoInteractions(events);
    }

    @Test
    void rejectsOrdersThatAreMissingOrNoLongerWaitingForTheMerchant() {
        when(orderMapper.findByIdAndUser(10L, 7L, true)).thenReturn(null);
        when(orderMapper.findByIdAndUser(11L, 7L, true)).thenReturn(order(Orders.CONFIRMED, Orders.PAID));

        assertThrows(OrderBusinessException.class, () -> orderService.remindOrder(10L));
        assertThrows(OrderBusinessException.class, () -> orderService.remindOrder(11L));

        verifyNoInteractions(redis, events, notifications);
    }

    private Orders order(Integer status, Integer payStatus) {
        Orders order = new Orders();
        order.setId(10L);
        order.setNumber("test-order");
        order.setStatus(status);
        order.setPayStatus(payStatus);
        order.setOrderTime(LocalDateTime.now(ZoneId.of("Asia/Shanghai")));
        return order;
    }
}
