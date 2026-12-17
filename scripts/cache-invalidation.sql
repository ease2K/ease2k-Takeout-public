-- 存量库升级前执行。每次失效独立编号，旧任务完成不能覆盖后续更新。
CREATE TABLE IF NOT EXISTS cache_invalidation (
    id CHAR(36) PRIMARY KEY,
    cache_name VARCHAR(80) NOT NULL,
    cache_key VARCHAR(128) NOT NULL,
    attempts INT UNSIGNED NOT NULL DEFAULT 0,
    retry_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_cache_retry (retry_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
