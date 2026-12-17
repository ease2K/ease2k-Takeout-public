-- 仅用于 MySQL 8.0+ 空库。已有表时直接报错，避免混用不同版本的结构。
SET NAMES utf8mb4;
SET default_storage_engine = InnoDB;

CREATE TABLE employee (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(64) NOT NULL,
    password VARCHAR(128) NOT NULL,
    phone VARCHAR(32), sex CHAR(1), id_number VARCHAR(32),
    status TINYINT NOT NULL DEFAULT 1,
    permission_mask INT UNSIGNED NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    create_user BIGINT, update_user BIGINT,
    KEY idx_employee_created (create_time)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    openid VARCHAR(128) COLLATE utf8mb4_bin NOT NULL UNIQUE,
    name VARCHAR(128), phone VARCHAR(32), sex CHAR(1), id_number VARCHAR(32),
    avatar VARCHAR(1024), create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_user_created (create_time)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE address_book (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL, consignee VARCHAR(64), phone VARCHAR(32), sex CHAR(1),
    province_code VARCHAR(32), province_name VARCHAR(64),
    city_code VARCHAR(32), city_name VARCHAR(64),
    district_code VARCHAR(32), district_name VARCHAR(64),
    detail VARCHAR(512), label VARCHAR(64), is_default TINYINT DEFAULT 0,
    KEY idx_address_default (user_id, is_default)
) DEFAULT CHARSET=utf8mb4;

-- 分类、菜品、套餐停用时仍保留关联，供后台编辑和恢复。
CREATE TABLE category (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    type INT NOT NULL, name VARCHAR(64) NOT NULL UNIQUE,
    sort INT NOT NULL DEFAULT 0, status TINYINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    create_user BIGINT, update_user BIGINT,
    -- 在售分类按排序号升序，同序时优先展示新建分类。
    KEY idx_category_menu (status, sort ASC, create_time DESC)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE dish (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    category_id BIGINT NOT NULL, name VARCHAR(128) NOT NULL UNIQUE,
    price DECIMAL(10,2) NOT NULL, image VARCHAR(1024), description VARCHAR(1024),
    status TINYINT NOT NULL DEFAULT 0,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    create_user BIGINT, update_user BIGINT,
    KEY idx_dish_category (category_id, status),
    KEY idx_dish_status (status)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE dish_flavor (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    dish_id BIGINT NOT NULL, name VARCHAR(64) NOT NULL, value TEXT NOT NULL,
    KEY idx_flavor_dish (dish_id)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE setmeal (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    category_id BIGINT NOT NULL, name VARCHAR(128) NOT NULL UNIQUE,
    price DECIMAL(10,2) NOT NULL, image VARCHAR(1024), description VARCHAR(1024),
    status TINYINT NOT NULL DEFAULT 0, auto_resume TINYINT(1) NOT NULL DEFAULT 0,
    drink_count INT NOT NULL DEFAULT 1,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    create_user BIGINT, update_user BIGINT,
    KEY idx_setmeal_category (category_id, status),
    KEY idx_setmeal_status (status)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE setmeal_dish (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    setmeal_id BIGINT NOT NULL, dish_id BIGINT NOT NULL,
    name VARCHAR(128), price DECIMAL(10,2), copies INT NOT NULL DEFAULT 1,
    KEY idx_component_setmeal (setmeal_id),
    -- 按菜品反查关联套餐时可直接从索引读取套餐 ID。
    KEY idx_component_dish (dish_id, setmeal_id)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE setmeal_drink_option (
    setmeal_id BIGINT NOT NULL,
    dish_id BIGINT NOT NULL,
    name VARCHAR(50) NOT NULL,
    extra_price DECIMAL(10,2) NOT NULL,
    sort INT NOT NULL,
    PRIMARY KEY (setmeal_id, name),
    UNIQUE KEY uk_setmeal_drink_sort (setmeal_id, sort),
    -- 菜品删除校验和饮品状态变更时按菜品反查套餐。
    KEY idx_setmeal_drink_dish (dish_id, setmeal_id),
    CONSTRAINT fk_setmeal_drink_setmeal FOREIGN KEY (setmeal_id) REFERENCES setmeal (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- 购物车按用户加锁。单份加购的 INSERT 依赖数量默认值。
CREATE TABLE shopping_cart (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL, dish_id BIGINT, setmeal_id BIGINT,
    name VARCHAR(128) NOT NULL, image VARCHAR(1024), dish_flavor VARCHAR(1024),
    number INT NOT NULL DEFAULT 1, amount DECIMAL(10,2) NOT NULL,
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_cart_user (user_id, id)
) DEFAULT CHARSET=utf8mb4;

-- 地址、商品与价格保留下单快照，历史记录不随菜单删除。
CREATE TABLE orders (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    number VARCHAR(64) NOT NULL UNIQUE, status INT NOT NULL,
    user_id BIGINT NOT NULL, address_book_id BIGINT NOT NULL,
    order_time DATETIME NOT NULL, checkout_time DATETIME,
    pay_method INT, pay_status INT NOT NULL DEFAULT 0,
    amount DECIMAL(12,2) NOT NULL, remark VARCHAR(1024),
    user_name VARCHAR(128), phone VARCHAR(32), address VARCHAR(1024), consignee VARCHAR(64),
    cancel_reason VARCHAR(512), rejection_reason VARCHAR(512), cancel_time DATETIME,
    estimated_delivery_time DATETIME, delivery_status INT, delivery_time DATETIME,
    pack_amount INT, tableware_number INT, tableware_status INT,
    KEY idx_orders_user (user_id, order_time, id),
    KEY idx_orders_time (order_time, id),
    -- 管理端按手机号精确查单，时间相同时按隐含的主键倒序。
    KEY idx_orders_phone_time (phone, order_time),
    KEY idx_orders_status (status, order_time)
) DEFAULT CHARSET=utf8mb4;

CREATE TABLE order_detail (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_id BIGINT NOT NULL, dish_id BIGINT, setmeal_id BIGINT,
    name VARCHAR(128) NOT NULL, image VARCHAR(1024), dish_flavor VARCHAR(1024),
    number INT NOT NULL, amount DECIMAL(10,2) NOT NULL,
    KEY idx_detail_order (order_id)
) DEFAULT CHARSET=utf8mb4;

-- 已读状态以通知和员工组成联合主键。
CREATE TABLE notification (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type TINYINT NOT NULL,
    order_id BIGINT NOT NULL,
    content VARCHAR(255) NOT NULL,
    create_time DATETIME(6) NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE notification_read (
    notification_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    read_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (notification_id, employee_id),
    CONSTRAINT fk_notification_read_notification FOREIGN KEY (notification_id)
        REFERENCES notification (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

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

-- 订单生命周期事件供顾客时间线、管理端审计与统计校验读取。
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

-- 商品变更与失效任务同事务提交，删除成功后清理任务。
CREATE TABLE cache_invalidation (
    id CHAR(36) PRIMARY KEY,
    cache_name VARCHAR(80) NOT NULL,
    cache_key VARCHAR(128) NOT NULL,
    attempts INT UNSIGNED NOT NULL DEFAULT 0,
    retry_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_cache_retry (retry_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
