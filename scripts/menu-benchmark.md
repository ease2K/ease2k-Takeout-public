# 单实例菜单两级缓存对照压测

2026-12-18 本机测试，Spring Boot、HTTP 客户端、MySQL 和 Redis 同机运行。仅比较同一版本内的开关差异。完整版包含销量快照优先读取，公开版无销量统计。多实例部署前应关闭本地缓存或先实现跨实例失效通知。

## 复现

在对应版本根目录执行。使用独立的本机 MySQL 空库 `p3_test` 和独立的临时 Redis 实例，Redis 无密码，逻辑库 3 为空。不要连接业务数据库。依次导入 `database/schema.sql`、`database/seed.sql` 和 `scripts/cache-invalidation.sql`，再在该测试库执行以下 SQL，保留种子套餐并扩充到 100 道菜。

```sql
-- 生成编号 3 至 100 的在售菜品，每道附一种口味。
INSERT INTO dish(id, category_id, name, price, status)
WITH RECURSIVE nums(i) AS (
  SELECT 3 UNION ALL SELECT i + 1 FROM nums WHERE i < 100
)
SELECT i, 1, CONCAT('menu', i), 18, 1 FROM nums;
INSERT INTO dish_flavor(dish_id, name, value)
SELECT id, 'taste', '[]' FROM dish WHERE id BETWEEN 3 AND 100 ORDER BY id;
```

将测试库端口、用户名、密码分别放入环境变量 `EASE2K_TEST_PORT`、`EASE2K_TEST_USER`、`EASE2K_TEST_PASSWORD`，将临时 Redis 端口放入 `REDIS_TEST_PORT`。使用 JDK 21 和 Maven 运行。

```sh
mvn -B -Dtest=MenuBenchmarkIT -Dmenu.benchmark=true \
  -Dmenu.test.redis.port="$REDIS_TEST_PORT" -Dsurefire.failIfNoSpecifiedTests=false test
```

每轮重启应用，同一版本的四轮共用 JVM 和 Redis。16 个客户端循环请求 GET /user/menu，每轮先预热 3,200 次，再计量 160,000 次。每次校验 HTTP 200 和响应字节与本版首份样本一致。延迟包含读取完整响应的时间。筛选日志中含有 `BENCH` 和 `n=160000` 的行。

## 正式结果

| 版本 | 顺序 | 本地缓存 | QPS | P95 毫秒 | P99 毫秒 | Redis 调用 | 回源 |
| --- | ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 完整版 | 1 | 关 | 7166.4 | 3.273 | 4.633 | 249623 | 0 |
| 完整版 | 2 | 开 | 14625.2 | 1.735 | 2.789 | 4 | 0 |
| 完整版 | 3 | 开 | 15589.6 | 1.473 | 2.103 | 5 | 1 |
| 完整版 | 4 | 关 | 8126.0 | 2.534 | 3.204 | 244501 | 1 |
| 公开版 | 1 | 关 | 7575.8 | 3.317 | 5.033 | 67544 | 0 |
| 公开版 | 2 | 开 | 14927.9 | 1.480 | 2.189 | 4 | 0 |
| 公开版 | 3 | 开 | 15347.8 | 1.336 | 2.104 | 4 | 0 |
| 公开版 | 4 | 关 | 11085.7 | 1.979 | 2.526 | 60409 | 1 |

按同一开关两轮 QPS 算术平均，完整版提升 97.6%，公开版提升 62.2%。Redis 调用和回源取应用计时器 takeout.cache.redis、takeout.cache.load 的计数增量，不等同于 Redis 命令数或 SQL 条数。并发合并使关缓存时调用数也低于逐请求独立读取。

单轮约 10 至 22 秒，覆盖饮品、菜品和套餐的本地过期，未覆盖完整的 30 秒分类周期或 60 秒销量刷新周期。仅反映固定热菜单的短时表现，JVM 预热和本机调度会影响结果。没有模拟持续写入、跨机网络或生产混合流量。
