-- 在启用套餐联动起售前，为目标外卖数据库执行一次。
-- 旧记录只有套餐状态，无法判断停售原因，迁移时默认不自动起售。
ALTER TABLE setmeal
    ADD COLUMN auto_resume TINYINT(1) NOT NULL DEFAULT 0 COMMENT '因菜品停售等待自动起售';
