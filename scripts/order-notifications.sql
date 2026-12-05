-- 在外卖数据库执行。重复执行时保留已有通知和已读记录。
CREATE TABLE IF NOT EXISTS notification (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type TINYINT NOT NULL,
    order_id BIGINT NOT NULL,
    content VARCHAR(255) NOT NULL,
    create_time DATETIME(6) NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS notification_read (
    notification_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    read_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (notification_id, employee_id),
    CONSTRAINT fk_notification_read_notification FOREIGN KEY (notification_id)
        REFERENCES notification (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
