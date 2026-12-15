-- MySQL 8.0+，先选中目标库。每张表独立升级，已满足查询的可见索引可直接复用。
-- 仅替换项目原有的普通索引，其他同名定义由 MySQL 报重名错误，避免误删自定义约束。

-- 手机号相同时按下单时间和主键倒序，二级索引末尾可隐含主键 id。
SET @orders_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'orders'
      AND is_visible = 'YES' AND index_type = 'BTREE'
    GROUP BY index_name
    HAVING COUNT(*) IN (2, 3)
       AND MAX(seq_in_index = 1 AND column_name = 'phone' AND sub_part IS NULL) = 1
       AND MAX(seq_in_index = 2 AND column_name = 'order_time' AND collation = 'A') = 1
       AND (COUNT(*) = 2 OR MAX(seq_in_index = 3 AND column_name = 'id' AND collation = 'A') = 1)
), 'DO 0', 'ALTER TABLE orders ADD INDEX idx_orders_phone_time (phone, order_time)');
PREPARE orders_stmt FROM @orders_ddl;
EXECUTE orders_stmt;
DEALLOCATE PREPARE orders_stmt;

-- 菜品反查只读取套餐 ID。旧索引与等效联合索引并存时，只移除原单列索引。
SELECT COALESCE(MAX(index_name = 'idx_component_dish' AND non_unique = 1 AND parts = 1 AND first_dish), 0),
       COALESCE(MAX(first_dish AND second_setmeal), 0)
INTO @old_component, @has_component
FROM (
    SELECT index_name, non_unique, COUNT(*) AS parts,
           MAX(seq_in_index = 1 AND column_name = 'dish_id') AS first_dish,
           MAX(seq_in_index = 2 AND column_name = 'setmeal_id') AS second_setmeal
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'setmeal_dish'
      AND is_visible = 'YES' AND index_type = 'BTREE'
    GROUP BY index_name, non_unique
) AS component_indexes;

-- 同表的删除与新增合并为一次 ALTER，避免中途失败留下缺失索引。
SET @component_ddl = IF(@has_component AND NOT @old_component, 'DO 0',
    CONCAT('ALTER TABLE setmeal_dish ', CONCAT_WS(', ',
        IF(@old_component, 'DROP INDEX idx_component_dish', NULL),
        IF(@has_component, NULL, 'ADD INDEX idx_component_dish (dish_id, setmeal_id)'))));
PREPARE component_stmt FROM @component_ddl;
EXECUTE component_stmt;
DEALLOCATE PREPARE component_stmt;

-- 在售分类按 sort 升序、create_time 降序展示，检查列顺序和实际排序方向。
SELECT COALESCE(MAX(index_name = 'idx_category_menu' AND non_unique = 1 AND parts = 3
                    AND status_first AND sort_asc AND time_asc), 0),
       COALESCE(MAX(status_first AND sort_asc AND time_desc), 0)
INTO @old_menu, @has_menu
FROM (
    SELECT index_name, non_unique, COUNT(*) AS parts,
           MAX(seq_in_index = 1 AND column_name = 'status') AS status_first,
           MAX(seq_in_index = 2 AND column_name = 'sort' AND collation = 'A') AS sort_asc,
           MAX(seq_in_index = 3 AND column_name = 'create_time' AND collation = 'A') AS time_asc,
           MAX(seq_in_index = 3 AND column_name = 'create_time' AND collation = 'D') AS time_desc
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'category'
      AND is_visible = 'YES' AND index_type = 'BTREE'
    GROUP BY index_name, non_unique
) AS menu_indexes;

SET @menu_ddl = IF(@has_menu AND NOT @old_menu, 'DO 0',
    CONCAT('ALTER TABLE category ', CONCAT_WS(', ',
        IF(@old_menu, 'DROP INDEX idx_category_menu', NULL),
        IF(@has_menu, NULL, 'ADD INDEX idx_category_menu (status, sort ASC, create_time DESC)'))));
PREPARE menu_stmt FROM @menu_ddl;
EXECUTE menu_stmt;
DEALLOCATE PREPARE menu_stmt;
