CREATE TABLE budget_adjustment (
    adjust_id       BIGINT        NOT NULL AUTO_INCREMENT,
    project_id      VARCHAR(20)   NOT NULL,
    subject_code    VARCHAR(30)   NOT NULL,
    adjust_type     VARCHAR(20)   NOT NULL,
    before_amount   DECIMAL(14, 2) NOT NULL,
    after_amount    DECIMAL(14, 2) NOT NULL,
    delta           DECIMAL(14, 2) NOT NULL,
    reason          VARCHAR(500)  NOT NULL,
    evidence_doc    VARCHAR(255)  NULL,
    pair_group      VARCHAR(40)   NULL,
    status          VARCHAR(20)   NOT NULL,
    operator        VARCHAR(50)   NOT NULL,
    operated_at     DATETIME      NOT NULL,
    approver        VARCHAR(50)   NULL,
    approved_at     DATETIME      NULL,
    approval_remark VARCHAR(500)  NULL,
    PRIMARY KEY (adjust_id),
    KEY idx_adjust_project (project_id),
    KEY idx_adjust_subject (subject_code),
    KEY idx_adjust_status (status),
    KEY idx_adjust_operated (operated_at),
    KEY idx_adjust_pair (pair_group),
    CONSTRAINT fk_adjust_project FOREIGN KEY (project_id) REFERENCES project (project_id),
    CONSTRAINT fk_adjust_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '预算调整记录（append-only）';

INSERT IGNORE INTO app_config (config_key, config_value, description)
VALUES ('adjust.subject_transfer_cap_ratio', '0.20', '科目间调拨比例上限（迭代2生效）');
