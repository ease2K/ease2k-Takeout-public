package com.ease2k.messaging;

import com.ease2k.message.MessageEnvelope;
import com.ease2k.message.OutboxMessage;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.ease2k.message.MessageEnvelope.Destination.*;
import static org.junit.jupiter.api.Assertions.*;

/** 显式执行，仅使用回环地址的独立 ease_mq_test 数据库与测试中间件。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MessagingIT {
    @EnableTransactionManagement
    static class Transactions {}

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final String servers = "127.0.0.1:" + Integer.parseInt(System.getenv("MQ_TEST_KAFKA_PORT"));
    private final String target = "ease.test." + UUID.randomUUID();
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private OutboxService service;
    private OutboxDispatcher dispatcher;
    private OutboxMapper mapper;
    private final JsonMapper json = JsonMapper.builder().build();

    /** 加载正式映射与事务代理，手动触发轮询以控制失败与恢复时机。 */
    @BeforeAll
    void setup() throws Exception {
        int port = Integer.parseInt(System.getenv("EASE2K_TEST_PORT"));
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + port + "/ease_mq_test",
                System.getenv("EASE2K_TEST_USER"), System.getenv("EASE2K_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        var manager = new DataSourceTransactionManager(source);
        tx = new TransactionTemplate(manager);
        var bean = new SqlSessionFactoryBean();
        bean.setDataSource(source);
        var config = new org.apache.ibatis.session.Configuration();
        config.setMapUnderscoreToCamelCase(true);
        bean.setConfiguration(config);
        bean.setMapperLocations(new ClassPathResource("mapper/OutboxMapper.xml"));
        mapper = new SqlSessionTemplate(bean.getObject()).getMapper(OutboxMapper.class);
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "ease2k.messaging.enabled=true", "ease2k.messaging.rabbitmq.enabled=true",
                "ease2k.messaging.rabbitmq.port=" + Integer.parseInt(System.getenv("MQ_TEST_RABBIT_PORT")),
                "ease2k.messaging.rabbitmq.username=" + System.getenv("MQ_RABBIT_USER"),
                "ease2k.messaging.rabbitmq.password=" + System.getenv("MQ_RABBIT_PASSWORD"),
                "ease2k.messaging.kafka.enabled=true", "ease2k.messaging.kafka.bootstrap-servers=" + servers);
        context.registerBean(DataSourceTransactionManager.class, () -> manager);
        context.registerBean(JsonMapper.class, () -> json);
        context.registerBean(OutboxMapper.class, () -> mapper);
        context.register(Transactions.class, MessagingConfig.class);
        context.refresh();
        dispatcher = context.getBean(OutboxDispatcher.class);
        dispatcher.stop();
        service = context.getBean(OutboxService.class);
    }

    @AfterAll
    void close() {
        context.close();
    }

    private MessageEnvelope probe() {
        return new MessageEnvelope(UUID.randomUUID().toString(), target, "PROBE", "TEST", target,
                1, 1, Instant.now(), Map.of("text", "测试"));
    }

    private int status(MessageEnvelope m) {
        return jdbc.queryForObject("SELECT status FROM message_outbox WHERE message_id=?", Integer.class, m.messageId());
    }

    /** 同一消费组失败可以重试，成功后重复投递不再执行回调。 */
    @Test
    void atomicWriteAndConsume() {
        var m = probe();
        assertThrows(IllegalTransactionStateException.class, () -> service.save(m, KAFKA, target, target));
        tx.executeWithoutResult(t -> {
            service.save(m, KAFKA, target, target);
            t.setRollbackOnly();
        });
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM message_outbox WHERE message_id=?",
                Integer.class, m.messageId()));
        String body = json.writeValueAsString(m);
        assertThrows(IllegalStateException.class, () -> service.consume("a", body, e -> {
            service.save(probe(), KAFKA, target, target);
            throw new IllegalStateException();
        }));
        assertTrue(service.consume("a", body, e -> assertEquals(m.messageId(), e.messageId())));
        assertFalse(service.consume("a", body, e -> fail()));
        assertTrue(service.consume("b", body, e -> assertEquals(m.eventId(), e.eventId())));
    }

    /** 使用真实 Broker，数据库提交后手动确认 RabbitMQ 和 Kafka 消费进度。 */
    @Test
    void brokerRoundTrip() throws Exception {
        var rabbit = context.getBean(CachingConnectionFactory.class).createConnection();
        try (var channel = rabbit.createChannel(false);
             var consumer = new KafkaConsumer<String, String>(Map.of("bootstrap.servers", servers,
                     "group.id", target, "enable.auto.commit", false, "auto.offset.reset", "earliest"),
                     new StringDeserializer(), new StringDeserializer())) {
            channel.exchangeDeclare(target, "direct", true);
            channel.queueDeclare(target, true, false, false, Map.of());
            channel.queueBind(target, target, "probe");
            var r = probe();
            var k = probe();
            var missing = probe();
            tx.executeWithoutResult(t -> {
                service.save(r, RABBITMQ, target, "probe");
                service.save(k, KAFKA, target, target);
                service.save(missing, RABBITMQ, target, "missing");
            });
            // 使用真实调度线程验证两个目标独立推进，结束后恢复手动轮询。
            dispatcher.start();
            try {
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                while ((status(r) != 2 || status(k) != 2 || status(missing) != 3) && System.nanoTime() < until) {
                    Thread.sleep(100);
                }
            } finally {
                dispatcher.stop();
            }
            assertEquals(2, status(r));
            assertEquals(2, status(k));
            assertEquals(3, status(missing));
            // 恢复缺失的绑定，保留原重试时间，验证调度器自动补发。
            channel.queueBind(target, target, "missing");
            dispatcher.start();
            try {
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                while (status(missing) != 2 && System.nanoTime() < until) {
                    Thread.sleep(100);
                }
                assertEquals(2, status(missing));
            } finally {
                dispatcher.stop();
            }
            var delivery = channel.basicGet(target, false);
            assertNotNull(delivery);
            service.consume("rabbit", new String(delivery.getBody(), StandardCharsets.UTF_8),
                    m -> assertEquals(r.messageId(), m.messageId()));
            channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
            var retry = channel.basicGet(target, false);
            assertNotNull(retry);
            service.consume("rabbit", new String(retry.getBody(), StandardCharsets.UTF_8),
                    m -> assertEquals(missing.messageId(), m.messageId()));
            channel.basicAck(retry.getEnvelope().getDeliveryTag(), false);
            consumer.subscribe(List.of(target));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    assertEquals(target, record.key());
                    service.consume("kafka", record.value(), m -> assertEquals(k.messageId(), m.messageId()));
                    consumer.commitSync();
                    return;
                }
            }
            fail("未收到 Kafka 测试消息");
        }
    }

    /** 模拟两个并发发布者，验证任务互斥、失败退避和过期确认隔离。 */
    @Test
    void leaseAndRetry() throws Exception {
        var m = probe();
        tx.executeWithoutResult(t -> service.save(m, KAFKA, target, target));
        AtomicInteger attempts = new AtomicInteger();
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        MessagePublisher publisher = new MessagePublisher() {
            public MessageEnvelope.Destination type() { return KAFKA; }

            public void publish(OutboxMessage row) throws Exception {
                if (!row.getMessageId().equals(m.messageId())) return;
                if (attempts.incrementAndGet() == 1) {
                    locked.countDown();
                    release.await(5, TimeUnit.SECONDS);
                    throw new TimeoutException();
                }
            }
        };
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> dispatcher.dispatch(publisher));
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            dispatcher.dispatch(publisher);
            assertEquals(1, attempts.get());
            release.countDown();
            first.get();
        }
        assertEquals(3, status(m));
        jdbc.update("UPDATE message_outbox SET status=1, claim_token='old', lease_until=UTC_TIMESTAMP(3) WHERE message_id=?", m.messageId());
        dispatcher.dispatch(publisher);
        assertEquals(3, status(m));
        jdbc.update("UPDATE message_outbox SET next_retry_time=UTC_TIMESTAMP(3) WHERE message_id=?", m.messageId());
        dispatcher.dispatch(publisher);
        assertEquals(2, attempts.get());
        assertEquals(2, status(m));
        var stale = new OutboxMessage();
        stale.setId(jdbc.queryForObject("SELECT id FROM message_outbox WHERE message_id=?", Long.class, m.messageId()));
        stale.setClaimToken("old");
        assertEquals(0, mapper.finish(stale, 3, 1, "LATE"));
    }

    /** 无效结构直接隔离，重试耗尽的投递不再自动领取。 */
    @Test
    void quarantineAndExhaustion() {
        var bad = probe();
        var last = probe();
        tx.executeWithoutResult(t -> {
            service.save(bad, KAFKA, target, target);
            service.save(last, KAFKA, target, target);
        });
        jdbc.update("UPDATE message_outbox SET payload=JSON_OBJECT() WHERE message_id=?", bad.messageId());
        jdbc.update("UPDATE message_outbox SET retry_count=5 WHERE message_id=?", last.messageId());
        AtomicInteger attempts = new AtomicInteger();
        var unavailable = new MessagePublisher() {
            public MessageEnvelope.Destination type() { return KAFKA; }

            public void publish(OutboxMessage row) throws Exception {
                if (row.getMessageId().equals(last.messageId())) attempts.incrementAndGet();
                throw new TimeoutException("不应落库的参数");
            }
        };
        dispatcher.dispatch(unavailable);
        dispatcher.dispatch(unavailable);
        assertEquals(1, attempts.get());
        assertEquals(4, status(bad));
        assertEquals(4, status(last));
        assertEquals("TimeoutException", jdbc.queryForObject(
                "SELECT last_error FROM message_outbox WHERE message_id=?", String.class, last.messageId()));
    }

    /** 首次投递已消费但发送端未能确认，重发时用同一个消息编号去重。 */
    @Test
    void uncertainDelivery() {
        var m = probe();
        tx.executeWithoutResult(t -> service.save(m, KAFKA, target, target));
        AtomicInteger calls = new AtomicInteger();
        var uncertain = new MessagePublisher() {
            public MessageEnvelope.Destination type() { return KAFKA; }

            public void publish(OutboxMessage row) throws Exception {
                if (!row.getMessageId().equals(m.messageId())) return;
                if (service.consume("uncertain", row.getPayload(), ignored -> calls.incrementAndGet())) {
                    throw new TimeoutException();
                }
            }
        };
        dispatcher.dispatch(uncertain);
        assertEquals(3, status(m));
        jdbc.update("UPDATE message_outbox SET next_retry_time=UTC_TIMESTAMP(3) WHERE message_id=?", m.messageId());
        dispatcher.dispatch(uncertain);
        assertEquals(2, status(m));
        assertEquals(1, calls.get());
    }
}
