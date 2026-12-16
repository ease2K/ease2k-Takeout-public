package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope.Destination;
import com.ease2k.message.OutboxMessage;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.util.backoff.FixedBackOff;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "ease2k.messaging", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(MessagingProperties.class)
public class MessagingConfig {
    /** 默认关闭，不注册发布器或轮询任务。 */
    @Bean
    OutboxService outboxService(OutboxMapper mapper, MessagingProperties settings, JsonMapper json) {
        return new OutboxService(mapper, settings, json);
    }

    /** 发布者集合由两个独立开关决定。 */
    @Bean
    OutboxDispatcher outboxDispatcher(List<MessagePublisher> publishers, MessagingProperties settings,
                                      OutboxMapper mapper, PlatformTransactionManager manager, JsonMapper json) {
        return new OutboxDispatcher(publishers, settings, mapper, manager, json);
    }

    /** 同时启用关联确认和退回通知，避免未路由的消息被误记成功。 */
    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.rabbitmq", name = "enabled", havingValue = "true")
    CachingConnectionFactory rabbitConnectionFactory(MessagingProperties settings) {
        var rabbit = settings.rabbitmq();
        var factory = new CachingConnectionFactory(rabbit.host(), rabbit.port());
        if (rabbit.username() == null || rabbit.username().isBlank()
                || rabbit.password() == null || rabbit.password().isBlank()) {
            throw new IllegalArgumentException("请设置 RabbitMQ 用户名和密码");
        }
        factory.setUsername(rabbit.username());
        factory.setPassword(rabbit.password());
        factory.setConnectionTimeout(5000);
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        return factory;
    }

    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.rabbitmq", name = "enabled", havingValue = "true")
    MessagePublisher rabbitPublisher(CachingConnectionFactory factory, JsonMapper json) {
        RabbitTemplate template = new RabbitTemplate(factory);
        template.setMandatory(true);
        return new RabbitPublisher(template, json);
    }

    /** 限制获取元数据和等待投递的时长，避免故障时长期占用租约。 */
    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.kafka", name = "enabled", havingValue = "true")
    DefaultKafkaProducerFactory<String, String> kafkaProducerFactory(MessagingProperties settings) {
        return new DefaultKafkaProducerFactory<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, settings.kafka().bootstrapServers(),
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.ACKS_CONFIG, "all",
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true,
                ProducerConfig.MAX_BLOCK_MS_CONFIG, 5000,
                ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000,
                ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15000));
    }

    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.kafka", name = "enabled", havingValue = "true")
    MessagePublisher kafkaPublisher(KafkaTemplate<String, String> template) {
        // 默认失败监听会打印消息正文，改由调度器记录脱敏错误。
        template.setProducerListener(null);
        return new KafkaPublisher(template);
    }

    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.kafka", name = "enabled", havingValue = "true")
    KafkaTemplate<String, String> kafkaTemplate(DefaultKafkaProducerFactory<String, String> factory) {
        return new KafkaTemplate<>(factory);
    }

    /** 最多重试两次后转入 DLT，避免坏消息阻塞分区。 */
    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.kafka", name = "enabled", havingValue = "true")
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (record, error) -> new org.apache.kafka.common.TopicPartition(OrderEventService.TOPIC + ".DLT", 0));
        // 死信发送未确认时保留原偏移量。
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 2L));
    }

    /** 单节点部署使用单副本主题，DLT 保留无法自动处理的消息供排查。 */
    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.kafka", name = "enabled", havingValue = "true")
    NewTopic orderEventsTopic() {
        return new NewTopic(OrderEventService.TOPIC, 1, (short) 1);
    }

    @Bean
    @ConditionalOnProperty(prefix = "ease2k.messaging.kafka", name = "enabled", havingValue = "true")
    NewTopic orderEventsDltTopic() {
        return new NewTopic(OrderEventService.TOPIC + ".DLT", 1, (short) 1);
    }

    record RabbitPublisher(RabbitTemplate template, JsonMapper json) implements MessagePublisher {
        public Destination type() {
            return Destination.RABBITMQ;
        }

        /** 每次尝试独立关联确认，消息编号在重试时不变。 */
        public void publish(OutboxMessage row) throws Exception {
            CorrelationData correlation = new CorrelationData(row.getClaimToken());
            var message = org.springframework.amqp.core.MessageBuilder
                    .withBody(row.getPayload().getBytes(StandardCharsets.UTF_8))
                    .setMessageId(row.getMessageId()).setContentType("application/json")
                    .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
            String route = row.getRoutingKey();
            // 以原下单时间计算剩余 TTL，过期补发直接进入检查队列。
            if (OrderMessages.EXCHANGE.equals(row.getDestination()) && OrderMessages.DELAY.equals(route)) {
                var event = json.readValue(row.getPayload(), com.ease2k.message.MessageEnvelope.class);
                long remaining = event.occurredAt().plus(OrderMessages.PAYMENT_WINDOW).toEpochMilli()
                        - System.currentTimeMillis();
                if (remaining > 0) {
                    message.getMessageProperties().setExpiration(Long.toString(remaining));
                } else {
                    route = OrderMessages.CHECK;
                }
            }
            template.send(row.getDestination(), route, message, correlation);
            var confirm = correlation.getFuture().get(10, TimeUnit.SECONDS);
            if (!confirm.ack() || correlation.getReturned() != null) {
                throw new IllegalStateException("RabbitMQ 未确认或消息被退回");
            }
        }
    }

    record KafkaPublisher(KafkaTemplate<String, String> template) implements MessagePublisher {
        public Destination type() {
            return Destination.KAFKA;
        }

        /** Kafka 的路由键应使用稳定的业务对象 ID。 */
        public void publish(OutboxMessage row) throws Exception {
            template.send(row.getDestination(), row.getRoutingKey(), row.getPayload()).get(16, TimeUnit.SECONDS);
        }
    }
}
