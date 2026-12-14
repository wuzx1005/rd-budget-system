-- =============================================================
-- 迭代 1：工程骨架 + 登录/RBAC + 项目主数据 + 科目字典 + 预算基线
-- 表结构 + 种子数据（BR-01-5：不预置任何预算金额）
-- =============================================================

CREATE TABLE sys_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(50)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name  VARCHAR(50)  NOT NULL,
    role_code     VARCHAR(20)  NOT NULL,
    enabled       TINYINT(1)   NOT NULL DEFAULT 1,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '系统用户';

CREATE TABLE project (
    project_id     VARCHAR(20)  NOT NULL,
    project_name   VARCHAR(100) NOT NULL,
    platform       VARCHAR(50)  NULL,
    project_level  VARCHAR(20)  NULL,
    customer       VARCHAR(100) NULL,
    customer_grade VARCHAR(10)  NULL,
    charter_date   DATE         NULL,
    current_node   VARCHAR(20)  NULL,
    ewp_date       DATE         NULL,
    status         VARCHAR(20)  NOT NULL,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (project_id),
    KEY idx_project_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '项目主数据';

CREATE TABLE subject (
    subject_code       VARCHAR(30) NOT NULL,
    subject_name       VARCHAR(50) NOT NULL,
    category           VARCHAR(30) NOT NULL,
    owner_dept         VARCHAR(50) NULL,
    budget_controllable TINYINT(1) NOT NULL DEFAULT 1,
    enabled            TINYINT(1)  NOT NULL DEFAULT 1,
    PRIMARY KEY (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '科目字典';

CREATE TABLE budget_version (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    project_id  VARCHAR(20) NOT NULL,
    version     INT         NOT NULL,
    status      VARCHAR(20) NOT NULL,
    approved_by VARCHAR(50) NULL,
    approved_at DATETIME    NULL,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_version_project (project_id, version),
    KEY idx_version_status (status),
    CONSTRAINT fk_version_project FOREIGN KEY (project_id) REFERENCES project (project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '预算版本头（保存版本状态与空草稿）';

CREATE TABLE budget_baseline (
    budget_id    BIGINT        NOT NULL AUTO_INCREMENT,
    project_id   VARCHAR(20)   NOT NULL,
    version      INT           NOT NULL,
    subject_code VARCHAR(30)   NOT NULL,
    phase        VARCHAR(20)   NOT NULL,
    month        CHAR(7)       NOT NULL,
    bear_party   VARCHAR(20)   NOT NULL,
    amount       DECIMAL(14, 2) NOT NULL,
    status       VARCHAR(20)   NOT NULL,
    approved_by  VARCHAR(50)   NULL,
    approved_at  DATETIME      NULL,
    source       VARCHAR(20)   NOT NULL DEFAULT 'MANUAL',
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (budget_id),
    UNIQUE KEY uk_budget_dim (project_id, version, subject_code, phase, month, bear_party),
    KEY idx_budget_project_version (project_id, version),
    KEY idx_budget_status (status),
    CONSTRAINT fk_budget_project FOREIGN KEY (project_id) REFERENCES project (project_id),
    CONSTRAINT fk_budget_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '预算基线明细';

CREATE TABLE app_config (
    config_key   VARCHAR(100) NOT NULL,
    config_value VARCHAR(255) NOT NULL,
    description  VARCHAR(255) NULL,
    PRIMARY KEY (config_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '应用配置';

CREATE TABLE audit_log (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    action      VARCHAR(50) NOT NULL,
    entity_type VARCHAR(50) NULL,
    entity_id   VARCHAR(100) NULL,
    operator    VARCHAR(50) NOT NULL,
    ip          VARCHAR(64) NULL,
    detail_json TEXT        NULL,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_action (action),
    KEY idx_audit_created (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '审计日志';

-- -------------------------------------------------------------
-- 种子：账号（BCrypt，cost 10）
-- -------------------------------------------------------------
INSERT INTO sys_user (username, password_hash, display_name, role_code, enabled) VALUES
('admin',     '$2y$10$LKdf.tM/NEPoh5nTJD1owerihD6ig3SjMWbV2kPzhUzsJrnCjaeQ2', '系统管理员', 'ADMIN',     1),
('finance',   '$2y$10$4gwzPmx9J2606pvrj5XlO.OE4BAQOhrCIA0vNVw240sDQlevMQ2GS', '财务专员',   'FINANCE',   1),
('finlead',   '$2y$10$4gwzPmx9J2606pvrj5XlO.OE4BAQOhrCIA0vNVw240sDQlevMQ2GS', '财务负责人', 'FIN_LEAD',   1),
('applicant', '$2y$10$4gwzPmx9J2606pvrj5XlO.OE4BAQOhrCIA0vNVw240sDQlevMQ2GS', '申请人',     'APPLICANT', 1),
('pm',        '$2y$10$4gwzPmx9J2606pvrj5XlO.OE4BAQOhrCIA0vNVw240sDQlevMQ2GS', '项目经理',   'PM',        1),
('pmo',       '$2y$10$4gwzPmx9J2606pvrj5XlO.OE4BAQOhrCIA0vNVw240sDQlevMQ2GS', 'PMO',        'PMO',       1),
('auditor',   '$2y$10$4gwzPmx9J2606pvrj5XlO.OE4BAQOhrCIA0vNVw240sDQlevMQ2GS', '审计员',     'AUDITOR',   1);

-- -------------------------------------------------------------
-- 种子：科目（附录 A，14 个）
-- -------------------------------------------------------------
INSERT INTO subject (subject_code, subject_name, category, owner_dept, budget_controllable, enabled) VALUES
('HR',           '人力',        '人力',     '人力资源部', 1, 1),
('TOOL_PROTO',   '手板',        '样机手板', '研发部',     1, 1),
('SAMPLE',       '样机',        '样机手板', '研发部',     1, 1),
('MOLD_ORIG',    '原模',        '模具',     '制造工程部', 1, 1),
('MOLD_CHANGE',  '改模费',      '模具',     '制造工程部', 1, 1),
('MOLD_COPY',    '复制模',      '模具',     '制造工程部', 1, 1),
('CERT',         '认证费',      '认证测试', '质量部',     1, 1),
('FIXTURE',      '工装夹具',    '工装',     '制造工程部', 1, 1),
('TRANS_LAYOUT', '排版翻译费',  '翻译排版', '研发部',     1, 1),
('TEST',         '检验测试费',  '认证测试', '质量部',     1, 1),
('TRAVEL',       '差旅费',      '差旅',     '综合管理部', 0, 1),
('EXPRESS',      '快递费',      '物流',     '综合管理部', 0, 1),
('COMP_SAMPLE',  '竞品样机费',  '样机手板', '市场部',     1, 1),
('OTHER',        '其他',        '其他',     '财务部',     0, 1);

-- -------------------------------------------------------------
-- 种子：演示项目（2 个）
-- -------------------------------------------------------------
INSERT INTO project (project_id, project_name, platform, project_level, customer, customer_grade,
                     charter_date, current_node, ewp_date, status) VALUES
('R27001', 'R27001 智能终端研发项目', 'Android', 'TR4', '华为', 'A', '2026-01-15', 'TR4', '2026-12-31', '立项完成'),
('R27999', 'R27999 预研项目',         'Linux',   'TR3', '-',    '-', NULL,         '未立项', NULL,       '未立项');

-- -------------------------------------------------------------
-- 种子：配置项（3 个）
-- -------------------------------------------------------------
INSERT INTO app_config (config_key, config_value, description) VALUES
('balance.hard_block_enabled',        'false', '余额不足硬管控开关（迭代3生效）'),
('adjust.subject_transfer_cap_ratio', '0.20',  '科目间调拨比例上限（迭代2生效）'),
('report.execution_rate_threshold',   '1.00',  '执行率预警阈值（迭代4生效）');
