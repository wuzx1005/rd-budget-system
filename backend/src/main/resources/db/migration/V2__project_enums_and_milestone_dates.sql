-- =============================================================
-- 迭代 1 返工（V2）：修正项目等级/当前节点枚举口径 + 里程碑日期字段
-- 说明：V1__init.sql 已执行，禁止修改；本脚本在旧库上增量迁移。
-- =============================================================

ALTER TABLE project
    MODIFY COLUMN project_level VARCHAR(20) NULL COMMENT '项目等级：S/A/B/C',
    MODIFY COLUMN current_node  VARCHAR(20) NULL COMMENT '当前节点：Charter/TR3/TR4/TR4a/TR5/TR6/EWP（未立项项目为「未立项」）',
    ADD COLUMN tr4_date DATE NULL COMMENT 'TR4 节点日期' AFTER charter_date,
    ADD COLUMN t0_date  DATE NULL COMMENT 'T0 节点日期' AFTER tr4_date,
    ADD COLUMN tr5_date DATE NULL COMMENT 'TR5 节点日期' AFTER t0_date;

-- 种子数据修正：R27001 等级 S、当前节点 TR4，并补充里程碑日期（2026-01~2026-12 共 12 个自然月分 4 个阶段）
UPDATE project
SET project_level = 'S',
    current_node  = 'TR4',
    tr4_date      = '2026-04-30',
    t0_date       = '2026-07-31',
    tr5_date      = '2026-09-30'
WHERE project_id = 'R27001';

-- R27999 未立项：等级 B，当前节点保持「未立项」，里程碑日期为空
UPDATE project
SET project_level = 'B',
    current_node  = '未立项',
    tr4_date      = NULL,
    t0_date       = NULL,
    tr5_date      = NULL
WHERE project_id = 'R27999';
