-- AC-NFR-6 性能造数脚本：向单项目（默认 R27001）插入 10,000 条「已支付核销」费用申请。
-- 可重复执行：先清理 remark='perf-seed' 的历史造数，再写入；仅供自测 / 性能验证，演示结算前请执行末尾清理 SQL。
-- 用法：mysql -h 127.0.0.1 -P 33061 -uroot -proot123 rd_budget < scripts/perf/seed-10000-expenses.sql

SET SESSION cte_max_recursion_depth = 20000;

START TRANSACTION;

DELETE FROM expense_request WHERE remark = 'perf-seed';

INSERT INTO expense_request
    (project_id, subject_code, amount, applicant, dept, status, insufficient_flag,
     remark, created_at, approved_at, paid_at, approver, paid_by)
WITH RECURSIVE seq(n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 10000
),
enabled_subjects AS (
    SELECT subject_code,
           ROW_NUMBER() OVER (ORDER BY subject_code) - 1 AS idx,
           COUNT(*) OVER () AS total
    FROM subject
    WHERE enabled = 1
)
SELECT
    'R27001' AS project_id,
    s.subject_code,
    1.00 AS amount,
    'perf_user' AS applicant,
    '研发部' AS dept,
    '已支付核销' AS status,
    0 AS insufficient_flag,
    'perf-seed' AS remark,
    TIMESTAMP('2026-01-01 00:00:00') + INTERVAL (n % 12) MONTH + INTERVAL (n % 28) DAY AS created_at,
    TIMESTAMP('2026-01-01 00:00:00') + INTERVAL (n % 12) MONTH + INTERVAL (n % 28) DAY + INTERVAL 1 DAY AS approved_at,
    TIMESTAMP('2026-01-01 00:00:00') + INTERVAL (n % 12) MONTH + INTERVAL (n % 28) DAY + INTERVAL 2 DAY AS paid_at,
    'finlead' AS approver,
    'finlead' AS paid_by
FROM seq
JOIN enabled_subjects s ON s.idx = (seq.n - 1) % s.total;

SELECT COUNT(*) AS perf_seed_count
FROM expense_request
WHERE remark = 'perf-seed';

COMMIT;

-- 清理 SQL（演示或结算前手动执行）：
-- DELETE FROM expense_request WHERE remark = 'perf-seed';
