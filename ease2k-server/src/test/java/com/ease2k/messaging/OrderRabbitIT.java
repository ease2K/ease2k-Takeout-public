package com.ease2k.messaging;

import com.ease2k.context.BaseContext;
import com.ease2k.dto.OrdersSubmitDTO;
import com.ease2k.entity.AddressBook;
import com.ease2k.entity.Orders;
import com.ease2k.entity.ShoppingCart;
import com.ease2k.mapper.*;
import com.ease2k.service.OrderPricingService;
import com.ease2k.service.OrderQueryService;
import com.ease2k.service.OrderReminderService;
import com.ease2k.service.impl.NotificationServiceImpl;
import com.ease2k.service.impl.OrderServiceImpl;
import com.ease2k.websocket.OrderNotice;
import com.ease2k.websocket.WebSocketServer;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

import static com.ease2k.messaging.OrderMessages.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅在专用本机库和隔离的 RabbitMQ 实例上显式运行。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OrderRabbitIT {
    @EnableTransactionManagement
    static class Transactions {}

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final WebSocketServer sockets = mock(WebSocketServer.class);
    private final ZoneId zone = ZoneId.of("Asia/Shanghai");
    private OrderMapper orders;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private OrderMessages messages;
    private RabbitTemplate rabbit;
    private SqlSessionTemplate session;

    /** 生产映射、发送调度器、队列绑定和消费者一同启动。 */
    @BeforeAll
    void setup() throws Exception {
        int port = Integer.parseInt(System.getenv("EASE2K_TEST_PORT"));
        var source = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + port + "/ease_order_mq_test",
                System.getenv("EASE2K_TEST_USER"), System.getenv("EASE2K_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(source);
        var manager = new DataSourceTransactionManager(source);
        tx = new TransactionTemplate(manager);
        var bean = new SqlSessionFactoryBean();
        bean.setDataSource(source);
        var config = new org.apache.ibatis.session.Configuration();
        config.setMapUnderscoreToCamelCase(true);
        config.getTypeAliasRegistry().registerAliases("com.ease2k.entity");
        bean.setConfiguration(config);
        bean.setMapperLocations(new ClassPathResource("mapper/OrderMapper.xml"),
                new ClassPathResource("mapper/NotificationMapper.xml"), new ClassPathResource("mapper/OutboxMapper.xml"));
        session = new SqlSessionTemplate(bean.getObject());
        orders = session.getMapper(OrderMapper.class);
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "ease2k.messaging.enabled=true", "ease2k.messaging.rabbitmq.enabled=true",
                "ease2k.messaging.outbox.poll-interval=100",
                "ease2k.messaging.rabbitmq.port=" + Integer.parseInt(System.getenv("MQ_TEST_RABBIT_PORT")),
                "ease2k.messaging.rabbitmq.username=" + System.getenv("MQ_RABBIT_USER"),
                "ease2k.messaging.rabbitmq.password=" + System.getenv("MQ_RABBIT_PASSWORD"));
        context.registerBean(DataSourceTransactionManager.class, () -> manager);
        context.registerBean(JsonMapper.class, () -> JsonMapper.builder().build());
        // 仅启用 RabbitMQ 时不依赖 Kafka。
        context.registerBean(OrderEventService.class, () -> mock(OrderEventService.class));
        context.registerBean(OrderMapper.class, () -> orders);
        context.registerBean(WebSocketServer.class, () -> sockets);
        context.registerBean(OutboxMapper.class, () -> session.getMapper(OutboxMapper.class));
        context.register(Transactions.class, MessagingConfig.class, OrderRabbitConfig.class, OrderMessages.class);
        context.refresh();
        messages = context.getBean(OrderMessages.class);
        rabbit = new RabbitTemplate(context.getBean(CachingConnectionFactory.class));
    }

    @AfterAll
    void close() {
        context.close();
    }

    private Orders pending(LocalDateTime time) {
        Orders row = Orders.builder().orderTime(time.withNano(0)).number(UUID.randomUUID().toString())
                .userId(7L).addressBookId(1L).amount(BigDecimal.ONE).status(Orders.PENDING_PAYMENT)
                .payStatus(Orders.UN_PAID).payMethod(Orders.SIMULATED_PAYMENT).build();
        orders.insert(row);
        return row;
    }

    private void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(100);
        assertTrue(condition.getAsBoolean());
    }

    /** 预置接近截止的订单，真实经过剩余 TTL 和死信转发，不启动扫描任务。 */
    @Test
    @Order(1)
    void delayAndLateDelivery() throws Exception {
        var row = pending(LocalDateTime.now(zone).minus(PAYMENT_WINDOW).plusSeconds(5));
        tx.executeWithoutResult(t -> messages.created(row));
        await(() -> Boolean.TRUE.equals(rabbit.execute(ch -> ch.messageCount(OrderRabbitConfig.WAITING) > 0)));
        assertEquals(Orders.PENDING_PAYMENT, orders.findById(row.getId()).getStatus());
        await(() -> Orders.CANCELLED.equals(orders.findById(row.getId()).getStatus()));
        var late = pending(LocalDateTime.now(zone).minusMinutes(16));
        tx.executeWithoutResult(t -> messages.created(late));
        await(() -> Orders.CANCELLED.equals(orders.findById(late.getId()).getStatus()));
        assertEquals(0, orders.cancelUnpaidOrder(late.getId(), LocalDateTime.now(zone), LocalDateTime.now(zone)));
    }

    /** 先取得支付行锁，模拟截止前通过校验、截止后提交的支付。 */
    @Test
    @Order(2)
    void paymentWinsAgainstWaitingCancellation() throws Exception {
        var now = LocalDateTime.now(zone).withNano(0);
        var row = pending(now.minus(PAYMENT_WINDOW));
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var started = new CountDownLatch(1);
            Future<Integer> cancellation = tx.execute(t -> {
                var order = orders.findForPayment(row.getNumber(), 7L);
                Future<Integer> result = pool.submit(() -> {
                    started.countDown();
                    return orders.cancelUnpaidOrder(row.getId(), now.minus(PAYMENT_WINDOW), now);
                });
                assertDoesNotThrow(() -> assertTrue(started.await(3, TimeUnit.SECONDS)));
                assertThrows(TimeoutException.class, () -> result.get(200, TimeUnit.MILLISECONDS));
                order.setPayStatus(Orders.PAID);
                order.setStatus(Orders.TO_BE_CONFIRMED);
                order.setCheckoutTime(now.minusSeconds(1));
                orders.updatePayment(order);
                return result;
            });
            assertEquals(0, cancellation.get(3, TimeUnit.SECONDS));
            assertEquals(Orders.PAID, orders.findById(row.getId()).getPayStatus());
        }
        var expired = pending(now.minus(PAYMENT_WINDOW));
        assertEquals(1, orders.cancelUnpaidOrder(expired.getId(), now.minus(PAYMENT_WINDOW), now));
        assertEquals(Orders.CANCELLED, orders.findForPayment(expired.getNumber(), 7L).getStatus());
    }

    /** 暂时性处理失败应回滚消费标记，已接单的迟到催单不再广播。 */
    @Test
    @Order(3)
    void retryAndSkipStaleReminder() throws Exception {
        var row = pending(LocalDateTime.now(zone));
        var notice = OrderNotice.reminder(row);
        doThrow(new IllegalStateException()).doNothing().when(sockets).broadcast(notice);
        jdbc.update("UPDATE orders SET pay_status=1,status=2 WHERE id=?", row.getId());
        tx.executeWithoutResult(t -> messages.notifyMerchant(notice));
        verify(sockets, timeout(8000).times(2)).broadcast(notice);
        jdbc.update("UPDATE orders SET status=3 WHERE id=?", row.getId());
        tx.executeWithoutResult(t -> messages.notifyMerchant(notice));
        await(() -> consumed(row.getId()) == 2);
        verify(sockets, times(2)).broadcast(notice);
    }

    private int consumed(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM message_outbox o JOIN message_consume_record c " +
                "ON c.message_id=o.message_id WHERE o.aggregate_id=?", Integer.class, Long.toString(id));
    }

    /** 错误路由与消息体不匹配时拒绝并隔离。 */
    @Test
    @Order(4)
    void poisonMessage() {
        rabbit.convertAndSend(EXCHANGE, REMINDER, "{}");
        assertNotNull(rabbit.receive(OrderRabbitConfig.FAILED, 8000));
    }

    /** 下单、模拟支付与催单使用真实订单和通知表，仅模拟购物车、限频和推送边界。 */
    @Test
    @Order(5)
    @SuppressWarnings("unchecked")
    void submitPayRemindAndReplay() throws Exception {
        var addresses = mock(AddressBookMapper.class);
        when(addresses.getById(1L, 7L)).thenReturn(new AddressBook());
        var carts = mock(ShoppingCartMapper.class);
        var cart = new ShoppingCart();
        cart.setId(1L);
        when(carts.listByUserIdForUpdate(7L)).thenReturn(List.of(cart));
        var price = mock(OrderPricingService.class);
        doAnswer(call -> {
            call.getArgument(1, Orders.class).setAmount(BigDecimal.ONE);
            return null;
        }).when(price).calculateOrderAmount(any(), any());
        var queries = new OrderQueryService(orders, null);
        var notifications = new NotificationServiceImpl(session.getMapper(NotificationMapper.class));
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        var reminders = new OrderReminderService(queries, redis, messages, notifications);
        var service = new OrderServiceImpl(orders, mock(OrderDetailMapper.class), addresses, carts, messages,
                mock(OrderEventService.class), notifications, price, queries, reminders);
        BaseContext.setCurrentId(7L);
        try {
            var dto = new OrdersSubmitDTO();
            dto.setAddressBookId(1L);
            dto.setTablewareNumber(1);
            dto.setTablewareStatus(1);
            dto.setDeliveryStatus(Orders.DELIVERY_IMMEDIATE);
            var submitted = tx.execute(t -> {
                var order = service.submitOrder(dto);
                // 模拟错误提前到达的检查任务，避免测试留下阻塞下一轮的 15 分钟队头。
                jdbc.update("UPDATE message_outbox SET payload=JSON_SET(payload, '$.occurredAt', ?) " +
                        "WHERE aggregate_id=? AND routing_key=?", "2020-01-01T00:00:00Z", order.getId().toString(), DELAY);
                return order;
            });
            long id = submitted.getId();
            await(() -> consumed(id) == 1);
            tx.executeWithoutResult(t -> {
                service.simulatePayment(submitted.getOrderNumber());
                t.setRollbackOnly();
            });
            assertEquals(Orders.UN_PAID, orders.findById(id).getPayStatus());
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM message_outbox WHERE aggregate_id=?",
                    Integer.class, Long.toString(id)));
            tx.executeWithoutResult(t -> service.simulatePayment(submitted.getOrderNumber()));
            tx.executeWithoutResult(t -> service.simulatePayment(submitted.getOrderNumber()));
            tx.executeWithoutResult(t -> service.remindOrder(id));
            await(() -> consumed(id) == 3);
            var row = orders.findById(id);
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE order_id=?", Integer.class, id));
            String body = jdbc.queryForObject("SELECT payload FROM message_outbox WHERE aggregate_id=? AND routing_key=?",
                    String.class, Long.toString(id), NEW);
            rabbit.convertAndSend(EXCHANGE, NEW, body);
            verify(sockets, after(600).times(1)).broadcast(OrderNotice.newOrder(row, row.getNumber()));
            verify(sockets).broadcast(OrderNotice.reminder(row));
        } finally {
            BaseContext.removeCurrentId();
        }
    }
}
