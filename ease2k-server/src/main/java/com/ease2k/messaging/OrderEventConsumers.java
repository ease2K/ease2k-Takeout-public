package com.ease2k.messaging;

import com.ease2k.mapper.OrderEventMapper;
import com.ease2k.message.MessageEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.core.*;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ContainerProperties;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.context.annotation.Bean;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;

/** 独立消费组分别维护可查询的状态历史和经营统计。 */
@Component
@EnableKafka
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "ease2k.messaging", name = {"enabled", "kafka.enabled"}, havingValue = "true")
public class OrderEventConsumers {
    private final OutboxService outbox;
    private final OrderEventMapper history;
    private final JsonMapper json;
    private final RealtimeStatsService stats;

    /** 声明主题与消费连接共用发布器所在集群。 */
    @Bean
    static KafkaAdmin kafkaAdmin(MessagingProperties settings) {
        return new KafkaAdmin(Map.of("bootstrap.servers", settings.kafka().bootstrapServers()));
    }

    /** 逐条处理成功后才提交偏移，首次启动从最早可用消息开始。 */
    @Bean
    static ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            MessagingProperties settings, CommonErrorHandler handler) {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, String>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(Map.of(
                "bootstrap.servers", settings.kafka().bootstrapServers(),
                "enable.auto.commit", false, "auto.offset.reset", "earliest"),
                new StringDeserializer(), new StringDeserializer()));
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setCommonErrorHandler(handler);
        return factory;
    }

    /** 历史写库与消费去重记录在同一事务提交。 */
    @KafkaListener(topics = OrderEventService.TOPIC, groupId = "order-event-history")
    public void history(String body) {
        outbox.consume("order-event-history", body, event -> {
            validate(event);
            var payload = event.payload();
            history.insert(event.eventId(), Long.valueOf(event.aggregateId()), event.messageType(),
                    number(payload.get("fromStatus")), number(payload.get("toStatus")),
                    LocalDateTime.ofInstant(event.occurredAt(), ZoneId.of("Asia/Shanghai")),
                    json.writeValueAsString(payload));
        });
    }

    /** 统计组使用独立幂等键，允许历史库和 Redis 各自恢复。 */
    @KafkaListener(topics = OrderEventService.TOPIC, groupId = "order-event-stats")
    public void statistics(String body) {
        // 去重与累计同在 Redis 内，重放时不受 MySQL 消费记录限制。
        var event = json.readValue(body, MessageEnvelope.class);
        validate(event);
        stats.apply(event);
    }

    /** 非订单消息或未识别的状态变化交由失败处理器隔离。 */
    static void validate(MessageEnvelope event) {
        int status = switch (event.messageType()) {
            case "ORDER_CREATED" -> 1;
            case "ORDER_PAID" -> 2;
            case "ORDER_CONFIRMED" -> 3;
            case "ORDER_DELIVERING" -> 4;
            case "ORDER_COMPLETED" -> 5;
            case "ORDER_CANCELLED", "ORDER_REJECTED" -> 6;
            default -> throw new IllegalArgumentException("未知订单事件");
        };
        if (!"ORDER".equals(event.aggregateType()) || Long.parseLong(event.aggregateId()) <= 0
                || !Integer.valueOf(status).equals(number(event.payload().get("toStatus")))) {
            throw new IllegalArgumentException("订单事件状态不匹配");
        }
        // Lua 运行错误不会回滚已执行的命令，写入前先校验金额与商品。
        if (status == 5) {
            long amount = Long.parseLong(String.valueOf(event.payload().get("amountFen")));
            if (amount < 0 || amount > 999999999999L
                    || !(event.payload().get("items") instanceof java.util.List<?> items)) {
                throw new IllegalArgumentException("完成订单金额或明细无效");
            }
            for (Object value : items) {
                if (!(value instanceof Map<?, ?> item) || !(item.get("sku") instanceof String sku)
                        || !sku.matches("(dish|setmeal):[1-9][0-9]*") || !(item.get("name") instanceof String)
                        || !(item.get("quantity") instanceof Integer quantity) || quantity <= 0) {
                    throw new IllegalArgumentException("商品明细无效");
                }
            }
        }
    }

    /** 转换 JSON 整数，避免小数或溢出被静默截断。 */
    private static Integer number(Object value) {
        return value instanceof Number n ? Integer.valueOf(n.toString()) : null;
    }
}
