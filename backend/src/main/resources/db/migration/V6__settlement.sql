ALTER TABLE project
    MODIFY COLUMN status VARCHAR(20) NOT NULL
    COMMENT = '项目状态：未立项/立项中/立项完成/开发中/进行中/已结项/待结算/已结算';

CREATE TABLE settlement (
    settlement_id    BIGINT        NOT NULL AUTO_INCREMENT,
    project_id       VARCHAR(20)   NOT NULL,
    budget_total     DECIMAL(14,2) NOT NULL,
    adjustment_total DECIMAL(14,2) NOT NULL,
    actual_total     DECIMAL(14,2) NOT NULL,
    balance          DECIMAL(14,2) NOT NULL,
    detail_json      TEXT          NULL,
    created_by       VARCHAR(50)   NOT NULL,
    created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (settlement_id),
    KEY idx_settlement_project (project_id),
    KEY idx_settlement_created (created_at),
    CONSTRAINT fk_settlement_project FOREIGN KEY (project_id) REFERENCES project (project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'EWP 结算单（append-only，重开以审计留痕）';

INSERT IGNORE INTO app_config (config_key, config_value, description)
VALUES ('report.execution_rate_threshold', '1.00', '执行率预警阈值（迭代4生效）');
