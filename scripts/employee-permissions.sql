-- 在升级后端前执行。权限位依次对应工作台、订单、菜单、报表、营业状态。
-- 仅旧账号尚未初始化的 NULL 权限会补齐，重复执行会保留管理员设置。
SET @employee_permissions_ddl = IF(
    EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'employee' AND COLUMN_NAME = 'permission_mask'
    ),
    'SELECT 1',
    'ALTER TABLE employee ADD COLUMN permission_mask INT UNSIGNED NULL'
);
PREPARE employee_permissions_stmt FROM @employee_permissions_ddl;
EXECUTE employee_permissions_stmt;
DEALLOCATE PREPARE employee_permissions_stmt;

UPDATE employee SET permission_mask = 31 WHERE permission_mask IS NULL;

SET @employee_permissions_ddl = IF(
    EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'employee'
          AND COLUMN_NAME = 'permission_mask' AND (IS_NULLABLE = 'YES' OR COLUMN_DEFAULT IS NULL OR COLUMN_DEFAULT <> '0')
    ),
    'ALTER TABLE employee MODIFY COLUMN permission_mask INT UNSIGNED NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE employee_permissions_stmt FROM @employee_permissions_ddl;
EXECUTE employee_permissions_stmt;
DEALLOCATE PREPARE employee_permissions_stmt;
