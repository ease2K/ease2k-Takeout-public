# MySQL 空库初始化

使用 MySQL 8.0 或更新版本，在项目根目录执行。请先确认目标是新建的本地空库。建表语句会自动提交，遇到已有表会报错。已有业务库请单独核对增量脚本。

```sh
mysql -u root -p -e 'CREATE DATABASE ease2k_take_out CHARACTER SET utf8mb4'
mysql -u root -p ease2k_take_out < database/schema.sql
mysql -u root -p ease2k_take_out < database/seed.sql
```

示例数据包含两个分类、两种单品、一份套餐及其饮品选项。默认禁用管理员，无通用密码。需要登录时，用本地 BCrypt 工具为自己的密码生成 60 字符的哈希。在 MySQL 交互会话内将变量 `@admin_hash` 设为该哈希，再执行 `source database/seed.sql`，替代上面的最后一步。请勿提交真实密码或哈希。

已有 `setmeal_drink_option` 表的库可单独执行 [饮品反查索引脚本](../scripts/setmeal-drink-index.sql)，无需重跑菜单转换脚本。

已有外卖库选中目标数据库后执行 `SOURCE scripts/query-indexes.sql`，升级手机号查单、菜品反查套餐和分类排序索引。脚本按表提交，可重复执行。若同名索引与预期定义冲突，请核对该表的 `SHOW INDEX` 后再重试。

## 可选消息表

空库的 `schema.sql` 已包含三张消息表。尚未安装消息表的旧库执行一次 `SOURCE scripts/messaging.sql`。已有 `message_outbox` 和 `message_consume_record` 的库，请仅执行该脚本末尾的 `CREATE TABLE order_event_history`，核对索引后再开启 Kafka。两项消息功能均关闭时无需升级。参见[本地验证说明](../deploy/mq/README.md)。

## 回归验证

使用独立的本机 MySQL 实例，将上述命令中的库名换成 `p3_test`，执行一次初始化。在当前终端设置 `EASE2K_TEST_PORT`、`EASE2K_TEST_USER` 和 `EASE2K_TEST_PASSWORD`，然后执行

```sh
mvn -Dtest=DatabaseIT -Dsurefire.failIfNoSpecifiedTests=false test
```

测试使用真实 Mapper 检查商品关联、购物车增减与导入、结算定价、订单明细和按日统计。事务结束后回滚，MySQL 自增序号仍可能递增。普通 `mvn test` 无需数据库。

需要验证缓存故障恢复和真实应用装配时，使用上述独立空库与种子数据，确认 `redis-server` 可用，再执行 `EASE2K_ISOLATED_TEST=yes bash scripts/check.sh integration`。脚本会启动并关闭独立临时 Redis，数据库账号和端口沿用前述环境变量。
