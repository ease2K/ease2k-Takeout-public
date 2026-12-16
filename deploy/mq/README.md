# 本地消息基础设施

默认不开启。启用 RabbitMQ 后，订单超时检查、来单和催单任务会写入 Outbox 并由本应用消费。仅开启 Kafka 时，超时扫描和本地通知仍工作，订单事件通过 Outbox 异步投递。

## 使用 Compose

在仓库根目录运行。首次启动前将 `deploy/mq/.env.example` 复制为同目录的 `.env`，填写随机生成的本地 RabbitMQ 口令，保留该文件仅供本机使用。已有数据卷的账号不会随环境变量自动修改。

```sh
docker compose -f deploy/mq/compose.yml up -d --wait
docker compose -f deploy/mq/compose.yml ps
```

可在 `up -d --wait` 后追加 `rabbitmq` 或 `kafka` 单独启动。需要只读 Kafka UI 时运行 `docker compose -f deploy/mq/compose.yml --profile ui up -d --wait`。管理页分别位于 `http://127.0.0.1:15672` 和 `http://127.0.0.1:8088`。使用 `docker compose -f deploy/mq/compose.yml --profile ui stop` 停止本地容器并保留数据。

该配置使用本机明文连接、单副本 Kafka，限本地开发。保持默认端口时，RabbitMQ 使用 5672，Kafka 使用 9092。

## 启用应用发布器

先按 [数据库说明](../../database/README.md) 初始化消息表。在原有开发环境上追加 `SPRING_PROFILES_INCLUDE=mq`。Compose 的环境文件不会自动传给 Java，需在 IDE 或启动终端另外设置变量。

| 变量 | 说明 |
| --- | --- |
| MQ_RABBIT_ENABLED | 设置为 true 才创建 RabbitMQ 发布器 |
| MQ_RABBIT_USER、MQ_RABBIT_PASSWORD | 与本地 RabbitMQ 用户匹配 |
| MQ_RABBIT_HOST、MQ_RABBIT_PORT | 默认 127.0.0.1 和 5672 |
| MQ_KAFKA_ENABLED | 设置为 true 时启用订单事件发布器和两个消费组 |
| MQ_KAFKA_SERVERS | 默认 127.0.0.1:9092 |

两个子开关可独立控制。关闭后不再领取相应目标的任务，已入库的记录保留。总开关 `EASE2K_MESSAGING_ENABLED=false` 可覆盖 mq 配置。订单交换机与队列由应用自动声明，需要相应声明权限。其他业务目标须自行预建，集成测试自行声明探针资源并依赖 Kafka 自动建 Topic。

## 事务与恢复

- 在 MySQL 业务事务中调用 `OutboxService.save`。每个目标用不同的 messageId，同一事件共享 eventId。Kafka Key 传业务对象 ID。消息采用 UTF-8 JSON，限制 256 KiB，只携带必要业务字段，金额建议使用整数分。
- 每个目标单独轮询，默认每轮最多 50 条，轮次间隔 1 秒。每条用短事务和 SKIP LOCKED 领取，提交后发送。收到确认后才写入状态 2。状态 2 仅表示中间件已确认，消费结果另查。
- 发送失败或 60 秒租约到期，按 5、15、30、60、300 秒加最多约 20% 抖动重试。耗尽或格式错误进入状态 4。通过 [查询与单条补发脚本](retry.sql) 核查原因，修复后选择一条失败记录手工补发。保留去重记录，避免重放时再次产生业务效果。
- 投递至少一次，失败重试可能改变顺序。后续接入订单需按业务版本检查过期事件。消费方调用 `OutboxService.consume`，同库写操作在回调内完成，方法成功返回后再确认 ACK 或提交 Offset。重复返回 false 也可确认。回调异常会回滚去重记录，消费端负责重试和隔离。Redis、外部调用和推送需要独立幂等方案。

## 真实集成测试

使用独立本机测试实例。创建空库 `ease_mq_test` 后，在该库执行一次 `scripts/messaging.sql`。测试会领取此库中的消息，并在本地中间件留下带随机后缀的探针资源，禁止连接业务库或共用中间件。

在当前终端配置 `EASE2K_TEST_PORT`、`EASE2K_TEST_USER`、`EASE2K_TEST_PASSWORD`、`MQ_RABBIT_USER` 和 `MQ_RABBIT_PASSWORD`，然后执行

```sh
MQ_TEST_RABBIT_PORT=5672 MQ_TEST_KAFKA_PORT=9092 mvn -pl ease2k-server -am \
  -Dtest=MessagingTest,MessagingIT -Dsurefire.failIfNoSpecifiedTests=false test
```

常规 `mvn test` 不连接外部中间件。真实测试覆盖投递确认、退回、手动确认消费、事务回滚与并发领取。超时、租约过期和重复投递通过受控故障注入验证。

## 订单任务

仅在启用消息总开关和 RabbitMQ 子开关后生效。沿用第一阶段的两张消息表，无须再次建表。应用通过直连交换机 `ease.order` 分发任务。

| 队列 | 用途 |
| --- | --- |
| `ease.order.payment.delay` | 按原下单时间计算剩余 TTL，上限 15 分钟 |
| `ease.order.payment.check` | 到期转发或超时补发，按订单 ID、支付状态和截止时间条件更新 |
| `ease.order.notices` | 消费来单及催单，查询当前订单状态后推送 |
| `ease.order.failed` | 隔离不合法消息及连续三次处理失败的任务 |

延迟队列按队头过期，乱序补发可能延后检查。保留每 30 秒一次的扫描作为补偿，支付接口独立判断期限。发送端重试耗尽查 Outbox，消费端拒绝查失败队列。处理原因后按原业务路由重投并保留 messageId。超时检查使用 `payment.check`，通知使用 `notice.new` 或 `notice.reminder`。

消费者在数据库事务提交后确认消息。WebSocket 只推送到当前实例的在线授权连接，断线时可查通知中心。网络发送与数据库无法原子提交，极端故障下仍可能漏响或重复响铃。此方案适用于单实例。

### 订单集成测试

仅在本机独立 RabbitMQ 实例和专用空库 `ease_order_mq_test` 上运行，使用 `database/schema.sql` 初始化。测试声明与应用同名的队列，禁止与业务服务共用。沿用上面的 MySQL 与 RabbitMQ 环境变量，不需要 Kafka。

```sh
MQ_TEST_RABBIT_PORT=5672 mvn -pl ease2k-server -am -Dtest=OrderRabbitIT,OrderMessagesTest -Dsurefire.failIfNoSpecifiedTests=false test
```

测试使用接近截止时间的订单验证真实 TTL 与死信转发，并验证支付行锁、条件取消、事务回滚、重试及重复投递。购物车、计价、Redis 限频和 WebSocket 广播使用测试替身。

## Kafka 订单事件

先按[数据库说明](../../database/README.md)升级，再启用 mq profile 和 `MQ_KAFKA_ENABLED=true`。应用声明单分区单副本 `order-events` 和 `order-events.DLT`。订单 ID 作键，创建、支付、接单、派送、完成、拒单和取消在业务事务内写 Outbox。只记录启用后的变化，关闭后时间线返回空列表，工作台实时接口返回 enabled=false。

- `order-event-history` 以事件 ID 去重，保留 MySQL 脱敏历史。顾客仅能访问本人订单，员工需有订单权限。
- `order-event-stats` 在 Redis 用 Lua 按事件去重。上海时间按事件发生日统计，完成才累计金额（分）和 SKU 件数，拒单计入取消。每天的键在第八天后的零点过期。工作台需工作台权限，每 15 秒刷新。原报表按下单日汇总，跨日订单应按完成日另行核对。
- 消费成功逐条提交。可重试异常最多重试两次，失败转入 DLT，确认失败保留原偏移。排查时核对失败组、原始事件 ID 和依赖状态。Redis 丢失时可在停用统计消费者后从 Kafka 保留期内的完整自然日重放，保持原事件 ID，避免重复累计。部分键丢失需先隔离受损快照。超出保留期可核对历史表。

按事件发生日核对订单和金额，日期替换为需要核对的上海日期。两组追平后再比较。

```sql
SET @day = CURRENT_DATE;
SELECT SUM(event_type='ORDER_CREATED') AS created_orders,
       SUM(event_type='ORDER_COMPLETED') AS completed_orders,
       SUM(event_type IN ('ORDER_CANCELLED','ORDER_REJECTED')) AS cancelled_orders,
       SUM(IF(event_type='ORDER_COMPLETED', payload->>'$.amountFen', 0)) AS turnover_fen
FROM order_event_history WHERE occurred_at >= @day AND occurred_at < @day + INTERVAL 1 DAY;
```

真实测试需要独立本机 Kafka、Redis 和用 `database/schema.sql` 初始化的 `ease_kafka_test`。沿用上文 MySQL 环境变量，运行
`MQ_TEST_KAFKA_PORT=9092 MQ_TEST_REDIS_PORT=6379 mvn -pl ease2k-server -am -Dtest=OrderKafkaIT -Dsurefire.failIfNoSpecifiedTests=false test`。测试会消费专用主题并更新测试库中的到期订单。
