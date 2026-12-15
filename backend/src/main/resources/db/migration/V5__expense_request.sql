CREATE TABLE expense_request (
    request_id       BIGINT        NOT NULL AUTO_INCREMENT,
    project_id       VARCHAR(20)   NOT NULL,
    subject_code     VARCHAR(30)   NOT NULL,
    amount           DECIMAL(14, 2) NOT NULL,
    applicant        VARCHAR(50)   NOT NULL,
    dept             VARCHAR(50)   NOT NULL,
    status           VARCHAR(20)   NOT NULL,
    insufficient_flag TINYINT(1)   NOT NULL DEFAULT 0,
    remark           VARCHAR(500)  NULL,
    created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    approved_at      DATETIME      NULL,
    paid_at          DATETIME      NULL,
    approver         VARCHAR(50)   NULL,
    paid_by          VARCHAR(50)   NULL,
    approval_remark  VARCHAR(500)  NULL,
    PRIMARY KEY (request_id),
    KEY idx_expense_project_subject_status (project_id, subject_code, status),
    KEY idx_expense_status (status),
    KEY idx_expense_applicant (applicant),
    KEY idx_expense_created (created_at),
    CONSTRAINT fk_expense_project FOREIGN KEY (project_id) REFERENCES project (project_id),
    CONSTRAINT fk_expense_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '费用申请（草稿→提交待审→审批通过占用→已支付核销）';

CREATE TABLE balance_lock (
    project_id   VARCHAR(20) NOT NULL,
    subject_code VARCHAR(30) NOT NULL,
    PRIMARY KEY (project_id, subject_code),
    CONSTRAINT fk_balance_lock_project FOREIGN KEY (project_id) REFERENCES project (project_id),
    CONSTRAINT fk_balance_lock_subject FOREIGN KEY (subject_code) REFERENCES subject (subject_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '余额并发锁（提交事务 SELECT ... FOR UPDATE）';

INSERT IGNORE INTO app_config (config_key, config_value, description)
VALUES ('balance.hard_block_enabled', 'false', '余额不足硬拦截开关（迭代3生效）');
