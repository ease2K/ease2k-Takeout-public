# 本地消息基础设施

默认不开启。当前仅提供 Outbox、两套发布器、数据库消费去重和独立探针测试。下单、支付、定时任务与 WebSocket 仍走原有路径。没有生产业务消费者，也不会自动投递真实订单。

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
| MQ_KAFKA_ENABLED | 设置为 true 才创建 Kafka 发布器 |
| MQ_KAFKA_SERVERS | 默认 127.0.0.1:9092 |

两个子开关可独立控制。关闭后不再领取相应目标的任务，已入库的记录保留。总开关 `EASE2K_MESSAGING_ENABLED=false` 可覆盖 mq 配置。启动前应预先建立所需交换机、绑定、队列和 Topic，集成测试自行声明探针资源并依赖 Kafka 自动建 Topic。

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
