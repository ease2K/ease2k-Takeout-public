package com.ease2k.messaging;

import com.ease2k.entity.Orders;
import com.ease2k.mapper.OrderDetailMapper;
import com.ease2k.message.MessageEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 将订单状态变化记入 Kafka Outbox，与业务状态在同一数据库事务提交。 */
@Service
@RequiredArgsConstructor
public class OrderEventService {
    static final String TOPIC = "order-events";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final MessagingProperties settings;
    private final Optional<OutboxService> outbox;
    private final OrderDetailMapper details;

    /** 关闭时允许定时任务继续沿用原批量 SQL。 */
    public boolean enabled() {
        return settings.accepts(MessageEnvelope.Destination.KAFKA);
    }

    /** Kafka 关闭时跳过事件写入，维持已有业务的独立运行方式。 */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void record(Orders order, String type, Integer fromStatus, LocalDateTime occurredAt) {
        if (!enabled()) return;
        Map<String, Object> payload = new java.util.HashMap<>();
        if (fromStatus != null) payload.put("fromStatus", fromStatus);
        payload.put("toStatus", order.getStatus());
        payload.put("payStatus", order.getPayStatus());
        payload.put("amountFen", order.getAmount()
                .movePointRight(2).longValueExact());
        if ("ORDER_COMPLETED".equals(type)) {
            List<Map<String, Object>> items = details.listByOrderIds(List.of(order.getId())).stream()
                    .map(item -> Map.<String, Object>of(
                            "sku", (item.getSetmealId() == null ? "dish:" : "setmeal:")
                                    + (item.getSetmealId() == null ? item.getDishId() : item.getSetmealId()),
                            "name", item.getName(), "quantity", item.getNumber()))
                    .toList();
            payload.put("items", items);
        }
        String id = UUID.randomUUID().toString();
        var event = new MessageEnvelope(id, id, type, "ORDER", order.getId().toString(), 0, 1,
                occurredAt.atZone(BUSINESS_ZONE).toInstant(), payload);
        outbox.orElseThrow().save(event, MessageEnvelope.Destination.KAFKA, TOPIC, order.getId().toString());
    }
}
