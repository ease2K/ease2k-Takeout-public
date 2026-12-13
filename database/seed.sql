-- 仅在空库初始化后执行。未提供 BCrypt 哈希时管理员保持禁用。
SET NAMES utf8mb4;
START TRANSACTION;
INSERT INTO employee (id, username, name, password, status)
VALUES (1, 'admin', '本地管理员', COALESCE(@admin_hash, ''),
        IF(REGEXP_LIKE(CONVERT(@admin_hash USING utf8mb4), '^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$', 'c'), 1, 0));

INSERT INTO category (id, type, name, sort, status)
VALUES (1, 1, '单品', 1, 1), (2, 2, '套餐', 2, 1);

INSERT INTO dish (id, category_id, name, price, status)
VALUES (1, 1, '番茄鸡蛋饭', 12.00, 1), (2, 1, '柠檬茶', 5.00, 1);
INSERT INTO dish_flavor (dish_id, name, value) VALUES (1, '份量', '["标准","少饭"]');

INSERT INTO setmeal (id, category_id, name, price, status)
VALUES (1, 2, '午餐套餐', 15.00, 1);
INSERT INTO setmeal_dish (setmeal_id, dish_id, name, price, copies)
VALUES (1, 1, '番茄鸡蛋饭', 12.00, 1);
INSERT INTO setmeal_drink_option (setmeal_id, dish_id, name, extra_price, sort)
VALUES (1, 2, '柠檬茶', 1.00, 1);
COMMIT;
