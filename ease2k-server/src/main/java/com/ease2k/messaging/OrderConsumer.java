package com.ease2k.messaging;

import com.ease2k.entity.Orders;
import com.ease2k.mapper.OrderMapper;
import com.ease2k.message.MessageEnvelope;
import com.ease2k.websocket.OrderNotice;
import com.ease2k.websocket.WebSocketServer;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static com.ease2k.messaging.OrderMessages.*;

@Slf4j
@RequiredArgsConstructor
class OrderConsumer implements ChannelAwareMessageListener {
    private final OutboxService outbox;
    private final OrderMapper orders;
    private final WebSocketServer sockets;
    private final OrderEventService orderEvents;

    /** 每次消费独立提交，确认失败交由 Broker 重投，避免在已提交后再次执行业务。 */
    @Override
    public void onMessage(Message message, Channel channel) throws Exception {
        var properties = message.getMessageProperties();
        long tag = properties.getDeliveryTag();
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        String route = properties.getReceivedRoutingKey();
        for (int attempt = 1; ; attempt++) {
            try {
                outbox.consume("ease.order." + route, body, event -> process(route, event));
                break;
            } catch (RuntimeException failure) {
                // 非法格式直接隔离，其他异常最多执行三次。
                if (attempt >= 3 || failure instanceof IllegalArgumentException
                        || failure instanceof tools.jackson.core.JacksonException) {
                    log.warn("订单任务进入失败队列，路由 {}，异常类型 {}", route, failure.getClass().getSimpleName());
                    channel.basicReject(tag, false);
                    return;
                }
                Thread.sleep(250L * attempt);
            }
        }
        channel.basicAck(tag, false);
    }

    /** 延迟消息死信转发后路由变为 check，消息体仍保留原来的 delay 类型。 */
    private void process(String route, MessageEnvelope event) {
        String type = CHECK.equals(route) ? DELAY : route;
        if (!"ORDER".equals(event.aggregateType()) || !event.messageType().equals(type)) {
            throw new IllegalArgumentException("订单消息类型不匹配");
        }
        long id = Long.parseLong(event.aggregateId());
        if (CHECK.equals(route)) {
            LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
            // 仅条件更新成功的一方写入取消事件。
            if (orders.cancelUnpaidOrder(id, now.minus(PAYMENT_WINDOW), now) == 1 && orderEvents.enabled()) {
                orderEvents.record(orders.findById(id), "ORDER_CANCELLED", Orders.PENDING_PAYMENT, now);
            }
            return;
        }
        if (!NEW.equals(route) && !REMINDER.equals(route)) {
            throw new IllegalArgumentException("未知订单通知");
        }
        Orders order = orders.findById(id);
        // 断线补发时订单可能已经被接单或取消，保留通知历史但不再响铃。
        if (order != null && Orders.PAID.equals(order.getPayStatus()) && Orders.TO_BE_CONFIRMED.equals(order.getStatus())) {
            sockets.broadcast(NEW.equals(route) ? OrderNotice.newOrder(order, order.getNumber()) : OrderNotice.reminder(order));
        }
    }
}
