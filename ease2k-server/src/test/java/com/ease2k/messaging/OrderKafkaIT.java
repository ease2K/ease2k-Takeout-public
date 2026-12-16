package com.ease2k.messaging;

import com.ease2k.entity.Orders;
import com.ease2k.mapper.*;
import com.ease2k.service.impl.OrderServiceImpl;
import org.junit.jupiter.api.Test;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.kafka.core.KafkaTemplate;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 仅在隔离的 Kafka、Redis 和本机测试库中运行。 */
class OrderKafkaIT {
    @EnableTransactionManagement
    static class Transactions {}

    /** 检查状态回滚、真实投递、双组消费、重放去重和完成金额对账。 */
    @Test
    void lifecycle() throws Exception {
        int port = Integer.parseInt(System.getenv("EASE2K_TEST_PORT"));
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + port + "/ease_kafka_test",
                System.getenv("EASE2K_TEST_USER"), System.getenv("EASE2K_TEST_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        var manager = new DataSourceTransactionManager(source);
        var tx = new TransactionTemplate(manager);
        var bean = new SqlSessionFactoryBean();
        bean.setDataSource(source);
        var config = new org.apache.ibatis.session.Configuration();
        config.setMapUnderscoreToCamelCase(true);
        config.getTypeAliasRegistry().registerAliases("com.ease2k.entity");
        bean.setConfiguration(config);
        bean.setMapperLocations(new ClassPathResource("mapper/OrderMapper.xml"),
                new ClassPathResource("mapper/OrderEventMapper.xml"),
                new ClassPathResource("mapper/OrderDetailMapper.xml"), new ClassPathResource("mapper/OutboxMapper.xml"));
        var session = new SqlSessionTemplate(bean.getObject());
        var orders = session.getMapper(OrderMapper.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                    "ease2k.messaging.enabled=true", "ease2k.messaging.kafka.enabled=true",
                    "ease2k.messaging.outbox.poll-interval=100",
                    "ease2k.messaging.kafka.bootstrap-servers=127.0.0.1:" + Integer.parseInt(System.getenv("MQ_TEST_KAFKA_PORT")));
            context.registerBean(DataSourceTransactionManager.class, () -> manager);
            context.registerBean(JsonMapper.class, () -> JsonMapper.builder().build());
            context.registerBean(OutboxMapper.class, () -> session.getMapper(OutboxMapper.class));
            context.registerBean(OrderEventMapper.class, () -> session.getMapper(OrderEventMapper.class));
            context.registerBean(OrderDetailMapper.class, () -> session.getMapper(OrderDetailMapper.class));
            context.registerBean(LettuceConnectionFactory.class, () -> new LettuceConnectionFactory(
                    "127.0.0.1", Integer.parseInt(System.getenv("MQ_TEST_REDIS_PORT"))));
            context.registerBean(StringRedisTemplate.class, () -> new StringRedisTemplate(
                    context.getBean(LettuceConnectionFactory.class)));
            context.register(Transactions.class, MessagingConfig.class, OrderEventConsumers.class,
                    OrderEventService.class, RealtimeStatsService.class);
            context.refresh();
            // 先注入异常记录，后续有效订单仍应被两个消费组处理。
            checkDeadLetters(context);
            var events = context.getBean(OrderEventService.class);
            var stats = context.getBean(RealtimeStatsService.class);
            var before = stats.today();
            var history = context.getBean(OrderEventMapper.class);
            var service = new OrderServiceImpl(orders, null, null, null, null, events, null, null, null, null);
            var now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
            var row = Orders.builder().number(UUID.randomUUID().toString()).userId(7L).addressBookId(1L)
                    .amount(new BigDecimal("12.34")).status(4).payStatus(1).deliveryStatus(1)
                    .orderTime(now.minusHours(3)).build();
            orders.insert(row);
            jdbc.update("INSERT INTO order_detail(order_id,dish_id,name,number,amount) VALUES (?,23,'面条',2,6.17)", row.getId());
            tx.executeWithoutResult(t -> {
                service.completeOverdueDeliveryOrders();
                t.setRollbackOnly();
            });
            assertEquals(4, orders.findById(row.getId()).getStatus());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM message_outbox WHERE aggregate_id=?",
                    Integer.class, row.getId()));
            assertEquals(1, tx.execute(t -> service.completeOverdueDeliveryOrders()).intValue());
            Long completed = row.getId();
            row.setId(null);
            row.setNumber(UUID.randomUUID().toString());
            row.setStatus(1);
            row.setPayStatus(0);
            orders.insert(row);
            assertEquals(1, tx.execute(t -> service.cancelOverdueUnpaidOrders()).intValue());
            for (int i = 0; i < 200 && (history.listByOrderId(completed).isEmpty()
                    || history.listByOrderId(row.getId()).isEmpty()
                    || stats.today().cancelledOrders() == before.cancelledOrders()
                    || stats.today().completedOrders() == before.completedOrders()); i++) Thread.sleep(100);
            assertEquals("ORDER_CANCELLED", history.listByOrderId(row.getId()).getFirst().eventType());
            assertEquals(4, history.listByOrderId(completed).getFirst().fromStatus());
            String body = jdbc.queryForObject("SELECT payload FROM message_outbox WHERE aggregate_id=?", String.class, completed);
            var consumers = context.getBean(OrderEventConsumers.class);
            consumers.history(body);
            consumers.statistics(body);
            assertEquals(1, history.listByOrderId(completed).size());
            assertEquals(before.turnoverFen() + 1234, stats.today().turnoverFen());
            assertEquals(before.completedOrders() + 1, stats.today().completedOrders());
            assertEquals(before.cancelledOrders() + 1, stats.today().cancelledOrders());
            assertEquals(2 + before.topSales().stream().mapToLong(item -> item.quantity()).sum(),
                    stats.today().topSales().getFirst().quantity());
        }
    }

    /** 从当前死信末尾读取，两个组应各自隔离同一条非法消息。 */
    private void checkDeadLetters(AnnotationConfigApplicationContext context) throws Exception {
        String servers = context.getBean(MessagingProperties.class).kafka().bootstrapServers();
        var partition = new TopicPartition("order-events.DLT", 0);
        try (var consumer = new KafkaConsumer<String, String>(Map.of("bootstrap.servers", servers,
                "enable.auto.commit", false), new StringDeserializer(), new StringDeserializer())) {
            consumer.assign(List.of(partition));
            consumer.seek(partition, consumer.endOffsets(List.of(partition)).get(partition));
            String key = UUID.randomUUID().toString();
            context.getBean(KafkaTemplate.class).send("order-events", key, "{}").get();
            int found = 0;
            for (int i = 0; i < 40 && found < 2; i++) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(record.key())) found++;
                }
            }
            assertEquals(2, found);
        }
    }
}
