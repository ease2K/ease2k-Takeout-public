-- 仅新增消息表，已有业务库升级前核对表名。所有调度时间使用数据库 UTC 时钟。
CREATE TABLE message_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    message_id VARCHAR(64) NOT NULL,
    event_id VARCHAR(64) NOT NULL,
    aggregate_id VARCHAR(64) NOT NULL,
    aggregate_version BIGINT NOT NULL,
    message_type VARCHAR(64) NOT NULL,
    destination_type VARCHAR(16) NOT NULL,
    destination VARCHAR(128) NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    payload JSON NOT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0待发送 1发送中 2已发送 3待重试 4失败',
    retry_count INT NOT NULL DEFAULT 0,
    next_retry_time DATETIME(3) NOT NULL,
    lease_until DATETIME(3),
    claim_token CHAR(36),
    last_error VARCHAR(512),
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    sent_at DATETIME(3),
    UNIQUE KEY uk_message_id (message_id),
    KEY idx_dispatch (destination_type, status, next_retry_time, id),
    KEY idx_lease (destination_type, status, lease_until),
    KEY idx_event_id (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 同一消息可以被不同消费者组独立处理。
CREATE TABLE message_consume_record (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    message_id VARCHAR(64) NOT NULL,
    consumer_group VARCHAR(128) NOT NULL,
    message_type VARCHAR(64) NOT NULL,
    consumed_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_consumer_message (consumer_group, message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 状态事件只保存必要的状态字段和脱敏载荷，供时间线与统计校验使用。
CREATE TABLE order_event_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(64) NOT NULL,
    order_id BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    from_status INT,
    to_status INT,
    occurred_at DATETIME(3) NOT NULL,
    payload JSON NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_order_event_event_id (event_id),
    KEY idx_order_event_timeline (order_id, occurred_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
