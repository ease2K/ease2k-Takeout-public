-- 已有饮品表单独执行本脚本，无需重新导入菜单。已有等效前缀索引时跳过。
SET @drink_index_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'setmeal_drink_option'
      AND is_visible = 'YES' AND index_type = 'BTREE'
    GROUP BY index_name
    HAVING MAX(seq_in_index = 1 AND column_name = 'dish_id') = 1
       AND MAX(seq_in_index = 2 AND column_name = 'setmeal_id') = 1
), 'DO 0', 'ALTER TABLE setmeal_drink_option ADD INDEX idx_setmeal_drink_dish (dish_id, setmeal_id)');
PREPARE drink_index_stmt FROM @drink_index_ddl;
EXECUTE drink_index_stmt;
DEALLOCATE PREPARE drink_index_stmt;
