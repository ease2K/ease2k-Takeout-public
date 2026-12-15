-- 在同一个会话中先查看失败记录，核对目标并修复原因后再设置 @retry_id。
SELECT id, message_id, destination_type, destination, retry_count, last_error, updated_at
FROM message_outbox WHERE status = 4 ORDER BY id DESC LIMIT 50;

-- 默认未选择任何消息。只允许重新投递单条失败记录，保留原消息编号。
SET @retry_id = NULL;
UPDATE message_outbox
SET status = 0, retry_count = 0, next_retry_time = UTC_TIMESTAMP(3),
    updated_at = UTC_TIMESTAMP(3), last_error = NULL
WHERE id = @retry_id AND status = 4;
