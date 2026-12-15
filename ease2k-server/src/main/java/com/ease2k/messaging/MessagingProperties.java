package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope.Destination;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("ease2k.messaging")
public record MessagingProperties(boolean enabled, @DefaultValue Rabbitmq rabbitmq,
                                  @DefaultValue Kafka kafka, @DefaultValue Outbox outbox) {
    public record Rabbitmq(boolean enabled, @DefaultValue("127.0.0.1") String host,
                           @DefaultValue("5672") int port, String username, String password) {
        /** 配置对象被诊断工具打印时隐藏账号和口令。 */
        @Override
        public String toString() {
            return "Rabbitmq[enabled=" + enabled + "]";
        }
    }

    public record Kafka(boolean enabled, @DefaultValue("127.0.0.1:9092") String bootstrapServers) {}

    public record Outbox(@DefaultValue("50") int batchSize, @DefaultValue("1000") int pollInterval,
                         @DefaultValue("5") int maxRetries, @DefaultValue("60") int leaseSeconds) {
        /** 租约应覆盖连接和发送确认等待时间。 */
        public Outbox {
            if (batchSize < 1 || pollInterval < 1 || maxRetries < 0 || leaseSeconds < 30) {
                throw new IllegalArgumentException("消息轮询或租约配置无效");
            }
        }
    }

    /** 禁止新消息写入已关闭的目标。 */
    public boolean accepts(Destination type) {
        return enabled && switch (type) {
            case RABBITMQ -> rabbitmq.enabled();
            case KAFKA -> kafka.enabled();
        };
    }
}
