-- 1. Add missing PRIMARY KEY (id) constraints on V20260825_1 / V20260825_4 tables.
-- 2. Align subject_ref / insured_subject_ref columns introduced in V20260826_3 and V20260826_4
--    to CHAR(64) CHARACTER SET ascii COLLATE ascii_bin so joins against
--    rehealth_insurance_subject / rehealth_insurance_enrollment use indexes without collation mixing.
-- 3. Add missing query indexes for enrollment user lookup, scan rate limiting, and policy link counts.
-- 4. Idempotently seed sys_role('third_role') required by SysThirdAccountServiceImpl.createUser.

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS rehealth_add_pk_if_missing;
DROP PROCEDURE IF EXISTS rehealth_add_index_if_missing;
DELIMITER $$
CREATE PROCEDURE rehealth_add_pk_if_missing(IN target_table VARCHAR(64))
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = target_table
          AND CONSTRAINT_TYPE = 'PRIMARY KEY'
    ) THEN
        SET @sql_pk = CONCAT('ALTER TABLE `', target_table, '` ADD PRIMARY KEY (`id`)');
        PREPARE stmt_pk FROM @sql_pk;
        EXECUTE stmt_pk;
        DEALLOCATE PREPARE stmt_pk;
    END IF;
END$$

CREATE PROCEDURE rehealth_add_index_if_missing(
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

CALL rehealth_add_pk_if_missing('rehealth_insurance_project');
CALL rehealth_add_pk_if_missing('rehealth_insurance_enrollment');
CALL rehealth_add_pk_if_missing('rehealth_insurance_user_assignment');
CALL rehealth_add_pk_if_missing('rehealth_insurance_assignment_change_log');
CALL rehealth_add_pk_if_missing('rehealth_insurance_plan_catalog');

ALTER TABLE rehealth_insurance_policy
    MODIFY COLUMN insured_subject_ref CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL
        COMMENT '被保人假名（两步式派发：可空，分配时写入；sha256(tenantId:userId)）';

ALTER TABLE rehealth_insurance_policy_link
    MODIFY COLUMN subject_ref CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL
        COMMENT '被保人假名（关联 rehealth_insurance_subject.subject_ref）';

CALL rehealth_add_index_if_missing(
    'rehealth_insurance_enrollment',
    'idx_insurance_enrollment_tenant_user',
    'tenant_id, rehealth_user_id, enrollment_status'
);
CALL rehealth_add_index_if_missing(
    'rehealth_insurance_scan_session',
    'idx_scan_session_user_created',
    'user_id, created_at'
);
CALL rehealth_add_index_if_missing(
    'rehealth_insurance_policy_link',
    'idx_policy_link_tenant_status',
    'tenant_id, status, policy_no'
);

DROP PROCEDURE IF EXISTS rehealth_add_pk_if_missing;
DROP PROCEDURE IF EXISTS rehealth_add_index_if_missing;

INSERT INTO sys_role (id, role_name, role_code, description, create_by, create_time, tenant_id)
SELECT 'e8f9a1b2c3d44e5f8a6b7c8d9e0f1a2b', '第三方登录默认角色', 'third_role',
       '微信/第三方首次登录自动创建用户时的默认角色', 'migration', CURRENT_TIMESTAMP, 0
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role WHERE role_code = 'third_role'
);

INSERT IGNORE INTO rehealth_schema_migration(version)
VALUES ('software-V20260827.1');
