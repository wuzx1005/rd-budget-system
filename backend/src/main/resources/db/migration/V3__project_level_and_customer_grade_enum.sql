-- =============================================================
-- 迭代 1 返工（第 3 轮，V3）：修正项目等级/客户等级枚举口径
-- 说明：V1/V2 已执行，禁止修改；本脚本在旧库上增量迁移。
-- =============================================================

ALTER TABLE project
    MODIFY COLUMN project_level  VARCHAR(20) NULL COMMENT '项目等级：新平台/高难度定制/中等难度定制/低难度定制/纯衍生',
    MODIFY COLUMN customer_grade VARCHAR(10) NULL COMMENT '客户等级：S/A/B/C/D';

-- 种子数据修正：R27001 新平台（客户华为，客户等级 A 保持不变）
UPDATE project
SET project_level = '新平台',
    customer_grade = 'A'
WHERE project_id = 'R27001';

-- R27999 中等难度定制；客户等级修正为合法值 C
UPDATE project
SET project_level = '中等难度定制',
    customer_grade = 'C'
WHERE project_id = 'R27999';
