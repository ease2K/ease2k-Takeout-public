package com.ease2k.messaging;

import com.ease2k.mapper.OrderMapper;
import com.ease2k.websocket.WebSocketServer;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static com.ease2k.messaging.OrderMessages.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "ease2k.messaging", name = {"enabled", "rabbitmq.enabled"}, havingValue = "true")
public class OrderRabbitConfig {
    static final String WAITING = "ease.order.payment.delay";
    static final String TIMEOUT = "ease.order.payment.check";
    static final String NOTICES = "ease.order.notices";
    static final String FAILED = "ease.order.failed";

    /** 连接建立或恢复时自动声明持久化交换机、队列和绑定。 */
    @Bean
    RabbitAdmin orderRabbitAdmin(CachingConnectionFactory connection) {
        return new RabbitAdmin(connection);
    }

    @Bean
    RabbitOrders rabbitOrders(OutboxService outbox) {
        return new RabbitOrders(outbox);
    }

    /** 到期任务只进入检查队列，消费失败走独立的终止队列，避免死信循环。 */
    @Bean
    Declarables orderBindings() {
        var exchange = new DirectExchange(EXCHANGE);
        var delay = QueueBuilder.durable(WAITING).ttl(Math.toIntExact(PAYMENT_WINDOW.toMillis()))
                .deadLetterExchange(EXCHANGE).deadLetterRoutingKey(CHECK).build();
        var checks = workQueue(TIMEOUT);
        var notices = workQueue(NOTICES);
        var failed = new Queue(FAILED);
        return new Declarables(exchange, delay, checks, notices, failed,
                BindingBuilder.bind(delay).to(exchange).with(DELAY),
                BindingBuilder.bind(checks).to(exchange).with(CHECK),
                BindingBuilder.bind(notices).to(exchange).with(NEW),
                BindingBuilder.bind(notices).to(exchange).with(REMINDER));
    }

    /** 使用默认交换机按队列名隔离消费失败的消息。 */
    private Queue workQueue(String name) {
        return QueueBuilder.durable(name).deadLetterExchange("").deadLetterRoutingKey(FAILED).build();
    }

    /** 超时检查与通知分开消费，慢连接不能占用取消任务的消费者。 */
    @Bean
    SimpleMessageListenerContainer orderTimeoutListener(CachingConnectionFactory factory, OutboxService outbox,
                                                         OrderMapper orders, WebSocketServer sockets, OrderEventService events) {
        return listener(factory, TIMEOUT, new OrderConsumer(outbox, orders, sockets, events));
    }

    @Bean
    SimpleMessageListenerContainer orderNoticeListener(CachingConnectionFactory factory, OutboxService outbox,
                                                        OrderMapper orders, WebSocketServer sockets, OrderEventService events) {
        return listener(factory, NOTICES, new OrderConsumer(outbox, orders, sockets, events));
    }

    /** 中间件暂时不可用时允许启动并后台重连，数据库仍可接受订单。 */
    private SimpleMessageListenerContainer listener(CachingConnectionFactory factory, String queue, OrderConsumer consumer) {
        var container = new SimpleMessageListenerContainer(factory);
        container.setQueueNames(queue);
        container.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        container.setPrefetchCount(1);
        container.setMissingQueuesFatal(false);
        container.setMessageListener(consumer);
        return container;
    }
}
