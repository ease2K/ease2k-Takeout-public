package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MessagingTest {
    /** 总开关关闭时，即使误配子开关也不创建客户端。 */
    @Test
    void offByDefault() {
        new ApplicationContextRunner().withUserConfiguration(MessagingConfig.class)
                .withPropertyValues("ease2k.messaging.kafka.enabled=true", "ease2k.messaging.rabbitmq.enabled=true")
                .run(context -> {
                    assertTrue(context.getBeansOfType(MessagePublisher.class).isEmpty());
                    assertTrue(context.getBeansOfType(OutboxDispatcher.class).isEmpty());
                });
    }

    /** 单独选择目标不应让另一套客户端随之启动。 */
    @Test
    void independentSwitches() {
        var runner = new ApplicationContextRunner().withUserConfiguration(MessagingConfig.class)
                .withBean(OutboxMapper.class, () -> mock(OutboxMapper.class))
                .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
                .withPropertyValues("ease2k.messaging.enabled=true");
        runner.run(context -> assertFalse(context.getBean(OutboxDispatcher.class).isRunning()));
        for (var type : MessageEnvelope.Destination.values()) {
            runner.withPropertyValues("ease2k.messaging." + type.name().toLowerCase() + ".enabled=true",
                            "ease2k.messaging.rabbitmq.username=test", "ease2k.messaging.rabbitmq.password=test")
                    .run(context -> assertEquals(type, context.getBean(MessagePublisher.class).type()));
        }
    }

    /** 过大消息与未知版本不允许入库。 */
    @Test
    void rejectsInvalidMessage() {
        var mapper = mock(OutboxMapper.class);
        var settings = new MessagingProperties(true, null, new MessagingProperties.Kafka(true, "local"), null);
        var service = new OutboxService(mapper, settings, JsonMapper.builder().build());
        assertThrows(IllegalArgumentException.class, () -> new MessageEnvelope(
                "1", "2", "TEST", "T", "3", 1, 2, Instant.now(), Map.of()));
        var large = new MessageEnvelope("1", "2", "TEST", "T", "3", 1, 1,
                Instant.now(), Map.of("text", "大".repeat(100000)));
        assertThrows(IllegalArgumentException.class, () -> service.save(large,
                MessageEnvelope.Destination.KAFKA, "test", "key"));
        verifyNoInteractions(mapper);
    }
}
