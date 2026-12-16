-- 保险服务关系二期：员工一次性邀请码表 + 临时代理到期检索索引。
-- 设计要点：
--   1. 邀请码明文仅在生成响应返回一次，落库只存 SHA-256 哈希（code_hash）；
--   2. 可选限定目标手机号，落库只存 target_phone_hash 与脱敏展示 target_phone_masked；
--   3. 状态流转：active -> redeemed / expired / revoked；
--   4. 为 rehealth_insurance_user_assignment 增加临时代理到期扫描索引。

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS rehealth_insurance_assignment_invite_code (
    id VARCHAR(64) NOT NULL COMMENT '邀请码记录主键',
    tenant_id INT NOT NULL COMMENT '租户（保险机构）ID',
    issuer_employee_id VARCHAR(64) NOT NULL COMMENT '签发员工用户 ID',
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '邀请码 SHA-256 哈希值（不存明文）',
    target_phone_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '指定目标手机号 SHA-256 哈希值（通用邀请码为空）',
    target_phone_masked VARCHAR(32) NULL COMMENT '脱敏目标手机号（通用邀请码为空）',
    status VARCHAR(32) NOT NULL DEFAULT 'active' COMMENT '状态：active/redeemed/expired/revoked',
    expires_at DATETIME(3) NOT NULL COMMENT '过期时间',
    redeemed_by_user_id VARCHAR(64) NULL COMMENT '核销该邀请码的 App 用户 ID',
    redeemed_at DATETIME(3) NULL COMMENT '核销时间',
    created_at DATETIME(3) NOT NULL COMMENT '创建时间',
    updated_at DATETIME(3) NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_invite_code_hash (code_hash),
    KEY idx_invite_code_tenant_issuer (tenant_id, issuer_employee_id, status, expires_at),
    KEY idx_invite_code_expires (status, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='保险服务关系一次性邀请码表';

DROP PROCEDURE IF EXISTS rehealth_add_index_if_missing_20260828;
DELIMITER $$
CREATE PROCEDURE rehealth_add_index_if_missing_20260828(
    IN target_table VARCHAR(64),
    IN target_index VARCHAR(64),
    IN index_columns VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = target_table
          AND INDEX_NAME = target_index
    ) THEN
        SET @sql_idx = CONCAT('ALTER TABLE `', target_table, '` ADD INDEX `', target_index, '` (', index_columns, ')');
        PREPARE stmt_idx FROM @sql_idx;
        EXECUTE stmt_idx;
        DEALLOCATE PREPARE stmt_idx;
    END IF;
END$$
DELIMITER ;

CALL rehealth_add_index_if_missing_20260828(
    'rehealth_insurance_user_assignment',
    'idx_assignment_temp_expiry',
    'status, role_type, end_time'
);

DROP PROCEDURE IF EXISTS rehealth_add_index_if_missing_20260828;

INSERT IGNORE INTO rehealth_schema_migration(version)
VALUES ('software-V20260828.1');
