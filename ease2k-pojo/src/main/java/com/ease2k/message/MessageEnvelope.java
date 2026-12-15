package com.ease2k.message;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/** 投递重试沿用 messageId，同一业务事件的不同投递共享 eventId。 */
public record MessageEnvelope(String messageId, String eventId, String messageType,
                              String aggregateType, String aggregateId, long aggregateVersion,
                              int schemaVersion, Instant occurredAt, Map<String, Object> payload) {
    public enum Destination { RABBITMQ, KAFKA }

    /** 当前只接收第一版消息，避免未知结构直接进入业务回调。 */
    public MessageEnvelope {
        for (String value : new String[]{messageId, eventId, messageType, aggregateType, aggregateId}) {
            if (value == null || value.isBlank() || value.length() > 64) {
                throw new IllegalArgumentException("消息标识或类型无效");
            }
        }
        if (schemaVersion != 1 || aggregateVersion < 0) {
            throw new IllegalArgumentException("不支持的消息版本");
        }
        Objects.requireNonNull(occurredAt);
        payload = Map.copyOf(payload);
    }
}
