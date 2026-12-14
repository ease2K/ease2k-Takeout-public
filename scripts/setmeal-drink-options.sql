-- 使用 UTF-8 执行。导入麦当劳菜单后运行此脚本，将套餐中的固定可乐和雪碧改为可选饮品。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS setmeal_drink_option (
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

-- 原来已支持饮品规格的套餐都选一杯，新增规格时按原配数量更新杯数。
SET @add_drink_count = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'setmeal' AND column_name = 'drink_count'
), 'DO 0', 'ALTER TABLE setmeal ADD COLUMN drink_count INT NOT NULL DEFAULT 1');
PREPARE drink_count_ddl FROM @add_drink_count;
EXECUTE drink_count_ddl;
DEALLOCATE PREPARE drink_count_ddl;

START TRANSACTION;

SET @cola_id = (SELECT id FROM dish WHERE name = '可口可乐（中）');
SET @sprite_id = (SELECT id FROM dish WHERE name = '雪碧（中）');

CREATE TEMPORARY TABLE fixed_setmeal_drinks ENGINE=InnoDB AS
SELECT sd.setmeal_id,
       SUM(IF(sd.dish_id = @cola_id, sd.copies, 0)) AS cola_count,
       SUM(IF(sd.dish_id = @sprite_id, sd.copies, 0)) AS sprite_count
FROM setmeal_dish sd
JOIN setmeal s ON s.id = sd.setmeal_id
WHERE @cola_id IS NOT NULL AND @sprite_id IS NOT NULL
  AND sd.dish_id IN (@cola_id, @sprite_id)
GROUP BY sd.setmeal_id;

INSERT INTO setmeal_drink_option (setmeal_id, dish_id, name, extra_price, sort)
SELECT r.setmeal_id, IF(opt.is_cola, @cola_id, @sprite_id), opt.name, opt.extra_price, opt.sort
FROM fixed_setmeal_drinks r
CROSS JOIN (
    SELECT 1 AS sort, TRUE AS is_cola, '可口可乐（中杯）' AS name, 0.00 AS extra_price
    UNION ALL SELECT 2, TRUE, '可口可乐（大杯）', 3.00
    UNION ALL SELECT 3, FALSE, '雪碧（中杯）', 0.00
    UNION ALL SELECT 4, FALSE, '雪碧（大杯）', 3.00
) opt
WHERE r.cola_count + r.sprite_count > 0
ON DUPLICATE KEY UPDATE extra_price = opt.extra_price,
    dish_id = IF(opt.is_cola, @cola_id, @sprite_id);

-- 已在购物车的套餐保留原配的饮品、杯数和价格。
UPDATE shopping_cart cart
JOIN fixed_setmeal_drinks r ON r.setmeal_id = cart.setmeal_id
SET cart.dish_flavor = CONCAT_WS('、',
    NULLIF(TRIM(TRAILING '、' FROM REPEAT('可口可乐（中杯）、', r.cola_count)), ''),
    NULLIF(TRIM(TRAILING '、' FROM REPEAT('雪碧（中杯）、', r.sprite_count)), ''))
WHERE cart.dish_id IS NULL AND (cart.dish_flavor IS NULL OR cart.dish_flavor = '');

UPDATE setmeal s
JOIN fixed_setmeal_drinks r ON r.setmeal_id = s.id
SET s.drink_count = r.cola_count + r.sprite_count,
    s.description = REPLACE(
        REPLACE(s.description, CONCAT('可口可乐（中） × ', r.cola_count), CONCAT('可选饮品 × ', r.cola_count)),
        CONCAT('雪碧（中） × ', r.sprite_count), CONCAT('可选饮品 × ', r.sprite_count));

DELETE sd FROM setmeal_dish sd
JOIN fixed_setmeal_drinks r ON r.setmeal_id = sd.setmeal_id
WHERE sd.dish_id IN (@cola_id, @sprite_id);

COMMIT;
DROP TEMPORARY TABLE fixed_setmeal_drinks;
