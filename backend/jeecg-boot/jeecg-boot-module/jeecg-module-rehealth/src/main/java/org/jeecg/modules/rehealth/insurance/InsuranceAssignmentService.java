package org.jeecg.modules.rehealth.insurance;

import org.jeecg.modules.rehealth.insurance.entity.InsuranceAuditEventEntity;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceAuditEventMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Interval-based user service assignment (insurance employee ↔ enrolled user).
 *
 * <p>Every change ends the previous relationship row and creates a new one, so
 * the responsibility chain is preserved; a generated-column unique index keeps
 * at most one active PRIMARY per enrollment even under concurrency.
 */
//update-begin---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】新增服务关系服务-----------
@Service
@ConditionalOnProperty(name = "rehealth.software-db.enabled", havingValue = "true")
public class InsuranceAssignmentService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_BATCH_SIZE = 200;
    private static final int MAX_HISTORY_LOGS = 200;
    private static final String LEFT_ENROLLMENT_PREFIX = "enr-";
    private static final Set<String> ROLE_TYPES = Set.of("PRIMARY", "BACKUP", "TEMPORARY", "SUPERVISOR");
    private static final String INVITE_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int INVITE_CODE_LENGTH = 10;
    private static final int DEFAULT_INVITE_CODE_EXPIRES_MINUTES = 1440;
    private static final int MIN_INVITE_CODE_EXPIRES_MINUTES = 5;
    private static final int MAX_INVITE_CODE_EXPIRES_MINUTES = 43200;
    private static final String EXPIRY_JOB_OPERATOR_ID = "system:expiry-job";
    private static final DateTimeFormatter SPACE_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String EXCLUDE_PLATFORM_ADMINS = """
            AND NOT EXISTS (
                SELECT 1
                FROM sys_user_role platform_user_role
                INNER JOIN sys_role platform_role ON platform_role.id = platform_user_role.role_id
                WHERE platform_user_role.user_id = u.id
                  AND platform_role.role_code IN ('admin', 'super_admin')
            )
            """;

    private static final String ASSIGNMENT_SELECT = """
            SELECT a.id, a.tenant_id, a.enrollment_id, e.project_id, p.name AS project_name,
                   e.subject_ref, e.rehealth_user_id,
                   COALESCE(profile.name, u.realname, '未命名用户') AS user_name,
                   a.employee_id, emp.realname AS employee_name,
                   a.role_type, a.start_time, a.end_time, a.status, a.start_time_source, a.change_reason
            FROM rehealth_insurance_user_assignment a
            JOIN rehealth_insurance_enrollment e ON e.id = a.enrollment_id
            LEFT JOIN rehealth_insurance_project p ON p.id = e.project_id
            LEFT JOIN sys_user u ON u.id = CONVERT(e.rehealth_user_id USING utf8mb3) COLLATE utf8mb3_general_ci
            LEFT JOIN rehealth_patient_profile profile ON profile.user_id = e.rehealth_user_id COLLATE utf8mb4_0900_ai_ci
            LEFT JOIN sys_user emp ON emp.id = CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci
            """;

    private final JdbcTemplate jdbc;
    private final InsuranceAuditEventMapper auditMapper;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public InsuranceAssignmentService(
            @Qualifier("rehealthSoftwareJdbcTemplate") JdbcTemplate jdbc,
            InsuranceAuditEventMapper auditMapper
    ) {
        this.jdbc = jdbc;
        this.auditMapper = auditMapper;
    }

    /** Constructor kept for focused service tests that use a mocked JDBC template. */
    public InsuranceAssignmentService(JdbcTemplate jdbc) {
        this(jdbc, null);
    }

    @Transactional
    public InsuranceAssignmentResponse.Claimed claim(int tenantId, String operatorId, InsuranceAssignmentRequest.Claim request) {
        String roleType = roleType(request.roleType());
        LocalDateTime endTime = null;
        if (request.endTime() != null && !request.endTime().isBlank()) {
            if (!"TEMPORARY".equals(roleType)) {
                throw InsuranceApiException.badRequest("endTime is only supported for TEMPORARY assignments");
            }
            endTime = parseFutureDateTime(request.endTime());
        }
        EnrollmentRow enrollment;
        if (request.enrollmentId() != null && !request.enrollmentId().isBlank()) {
            enrollment = requireEnrollment(tenantId, required(request.enrollmentId(), "enrollmentId", 64));
        } else {
            String phone = required(request.phone(), "phone", 45);
            // APP users are enrolled through insurance subjects, not through
            // sys_user_tenant membership, so the phone path authorizes purely
            // on an active enrollment inside the requested tenant.
            enrollment = activeEnrollment(tenantId, userIdByPhone(phone));
        }

        if ("PRIMARY".equals(roleType)) {
            ActivePrimary existing = activePrimary(enrollment.id());
            if (existing != null) {
                if (operatorId.equals(existing.employeeId())) {
                    return new InsuranceAssignmentResponse.Claimed(assignment(existing.assignmentId()), false);
                }
                throw InsuranceApiException.conflict("该用户已有主负责人，请通过转移流程变更");
            }
        } else {
            String existingAssignmentId = activeAssignmentForRole(tenantId, enrollment.id(), operatorId, roleType);
            if (existingAssignmentId != null) {
                return new InsuranceAssignmentResponse.Claimed(assignment(existingAssignmentId), false);
            }
        }

        InsuranceAssignmentResponse.Assignment created = createAssignment(
                tenantId, operatorId, enrollment, operatorId, roleType, "assign", null, endTime);
        return new InsuranceAssignmentResponse.Claimed(created, true);
    }

    @Transactional
    public InsuranceAssignmentResponse.InviteCode createInviteCode(
            int tenantId, String employeeId, InsuranceAssignmentRequest.InviteCode request
    ) {
        String normalizedEmployeeId = required(employeeId, "employeeId", 64);
        requireActiveTenantMember(tenantId, normalizedEmployeeId, "当前员工不是当前保险租户的活跃成员");
        int ttlMinutes = request == null || request.expiresInMinutes() == null
                ? DEFAULT_INVITE_CODE_EXPIRES_MINUTES
                : request.expiresInMinutes();
        if (ttlMinutes < MIN_INVITE_CODE_EXPIRES_MINUTES || ttlMinutes > MAX_INVITE_CODE_EXPIRES_MINUTES) {
            throw InsuranceApiException.badRequest(
                    "expiresInMinutes must be between " + MIN_INVITE_CODE_EXPIRES_MINUTES
                            + " and " + MAX_INVITE_CODE_EXPIRES_MINUTES);
        }
        String targetPhoneHash = null;
        String targetPhoneMasked = null;
        String rawPhone = request == null ? null : request.phone();
        if (rawPhone != null && !rawPhone.isBlank()) {
            String normalizedPhone = rawPhone.trim();
            if (!normalizedPhone.matches("^[0-9+\\-]{5,32}$")) {
                throw InsuranceApiException.badRequest("phone format is invalid");
            }
            targetPhoneHash = sha256(normalizedPhone);
            targetPhoneMasked = maskPhone(normalizedPhone);
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusMinutes(ttlMinutes);
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = generateInviteCode();
            String codeHash = sha256(code);
            String id = uuid();
            try {
                jdbc.update("""
                        INSERT INTO rehealth_insurance_assignment_invite_code
                            (id, tenant_id, issuer_employee_id, code_hash, target_phone_hash, target_phone_masked,
                             status, expires_at, redeemed_by_user_id, redeemed_at, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, 'active', ?, NULL, NULL, ?, ?)
                        """, id, tenantId, normalizedEmployeeId, codeHash, targetPhoneHash, targetPhoneMasked,
                        expiresAt, now, now);
                audit(tenantId, normalizedEmployeeId, "assignment_invite_code_create",
                        "assignment_invite_code", id,
                        inviteCodeCreateMetadata(normalizedEmployeeId, targetPhoneMasked, ttlMinutes));
                return new InsuranceAssignmentResponse.InviteCode(code, "active", expiresAt, targetPhoneMasked);
            } catch (DuplicateKeyException ignored) {
                // Retry on unlikely SHA-256 code collision
            }
        }
        throw InsuranceApiException.serviceUnavailable("邀请码生成失败，请重试");
    }

    @Transactional
    public InsuranceAssignmentResponse.RedeemResult redeemInviteCode(
            String userId, InsuranceAssignmentRequest.RedeemInviteCode request
    ) {
        String normalizedUserId = required(userId, "userId", 64);
        if (request == null || request.inviteCode() == null || request.inviteCode().isBlank()) {
            throw InsuranceApiException.badRequest("inviteCode is required");
        }
        String normalizedCode = request.inviteCode().trim().replace("-", "").toUpperCase(Locale.ROOT);
        if (normalizedCode.isEmpty() || normalizedCode.length() > 32) {
            throw InsuranceApiException.badRequest("inviteCode is required and must be at most 32 characters");
        }
        boolean replaceExisting = Boolean.TRUE.equals(request.replaceExisting());

        InviteCodeRow codeRow = findInviteCodeByHash(sha256(normalizedCode));
        if (codeRow == null) {
            throw InsuranceApiException.notFound("邀请码无效或不存在");
        }
        if ("redeemed".equalsIgnoreCase(codeRow.status())) {
            throw InsuranceApiException.conflict("该邀请码已被核销");
        }
        if ("revoked".equalsIgnoreCase(codeRow.status())) {
            throw InsuranceApiException.notFound("该邀请码已失效");
        }
        LocalDateTime now = LocalDateTime.now();
        if ("expired".equalsIgnoreCase(codeRow.status())
                || codeRow.expiresAt() == null
                || !codeRow.expiresAt().isAfter(now)) {
            throw InsuranceApiException.gone("邀请码已过期");
        }
        if (!"active".equalsIgnoreCase(codeRow.status())) {
            throw InsuranceApiException.notFound("邀请码无效或已失效");
        }

        if (!isActiveTenantMember(codeRow.tenantId(), codeRow.issuerEmployeeId())) {
            throw InsuranceApiException.forbidden("签发该邀请码的员工已不在服务状态");
        }
        if (codeRow.targetPhoneHash() != null) {
            String userPhone = activeUserPhone(normalizedUserId);
            if (userPhone == null || !codeRow.targetPhoneHash().equals(sha256(userPhone.trim()))) {
                throw InsuranceApiException.forbidden("该邀请码限指定手机号账号核销");
            }
        }

        EnrollmentRow enrollment = findActiveEnrollment(codeRow.tenantId(), normalizedUserId);
        ActivePrimary existing = enrollment == null ? null : activePrimary(enrollment.id());
        String newEmployeeName = employeeName(codeRow.issuerEmployeeId());
        if (existing != null && !existing.employeeId().equals(codeRow.issuerEmployeeId()) && !replaceExisting) {
            return new InsuranceAssignmentResponse.RedeemResult(
                    false,
                    false,
                    true,
                    newEmployeeName,
                    enrollment.projectName(),
                    employeeName(existing.employeeId())
            );
        }

        int claimed = jdbc.update("""
                UPDATE rehealth_insurance_assignment_invite_code
                SET status = 'redeemed', redeemed_by_user_id = ?, redeemed_at = ?, updated_at = ?
                WHERE id = ? AND status = 'active' AND expires_at > ?
                """, normalizedUserId, now, now, codeRow.id(), now);
        if (claimed != 1) {
            throw InsuranceApiException.conflict("该邀请码已被核销或已过期");
        }

        if (enrollment == null) {
            enrollment = ensureUserEnrollment(codeRow.tenantId(), normalizedUserId, "rehealth_app");
        }
        if (existing != null && existing.employeeId().equals(codeRow.issuerEmployeeId())) {
            audit(codeRow.tenantId(), normalizedUserId, "assignment_invite_code_redeem",
                    "assignment_invite_code", codeRow.id(),
                    inviteCodeRedeemMetadata(codeRow.issuerEmployeeId(), enrollment.subjectRef(), true, false));
            return new InsuranceAssignmentResponse.RedeemResult(
                    false, true, false, newEmployeeName, enrollment.projectName(), null);
        }
        if (existing != null) {
            endAssignmentRow(codeRow.tenantId(), normalizedUserId, existing.assignmentId(), enrollment,
                    "transfer", "邀请码更换专员", existing.employeeId());
        }
        createAssignment(codeRow.tenantId(), normalizedUserId, enrollment, codeRow.issuerEmployeeId(),
                "PRIMARY", "邀请码关联", null);
        audit(codeRow.tenantId(), normalizedUserId, "assignment_invite_code_redeem",
                "assignment_invite_code", codeRow.id(),
                inviteCodeRedeemMetadata(codeRow.issuerEmployeeId(), enrollment.subjectRef(), false, existing != null));
        return new InsuranceAssignmentResponse.RedeemResult(
                true, false, false, newEmployeeName, enrollment.projectName(), null);
    }

    @Transactional
    public InsuranceAssignmentResponse.TransferResult transfer(
            int tenantId, String operatorId, InsuranceAssignmentRequest.Transfer request
    ) {
        List<String> enrollmentIds = request.enrollmentIds();
        if (enrollmentIds == null || enrollmentIds.isEmpty()) {
            throw InsuranceApiException.badRequest("enrollmentIds must contain at least one enrollment");
        }
        if (enrollmentIds.size() > MAX_BATCH_SIZE) {
            throw InsuranceApiException.badRequest("enrollmentIds must not exceed " + MAX_BATCH_SIZE + " records");
        }
        String toEmployeeId = required(request.toEmployeeId(), "toEmployeeId", 64);
        String roleType = roleType(request.roleType());
        String reason = required(request.reason(), "reason", 64);
        String fromEmployeeId = request.fromEmployeeId() == null || request.fromEmployeeId().isBlank()
                ? null : required(request.fromEmployeeId(), "fromEmployeeId", 64);
        requireActiveTenantMember(tenantId, toEmployeeId,
                "toEmployeeId 不是当前保险租户的活跃成员");

        int transferred = 0;
        List<String> errors = new ArrayList<>();
        for (String enrollmentId : enrollmentIds) {
            try {
                EnrollmentRow enrollment = requireEnrollment(tenantId, required(enrollmentId, "enrollmentId", 64));
                ActivePrimary existing = activePrimary(enrollment.id());
                if (existing == null) {
                    errors.add(enrollmentId + ": 没有活跃的主负责人，无需转移");
                    continue;
                }
                if (fromEmployeeId != null && !fromEmployeeId.equals(existing.employeeId())) {
                    errors.add(enrollmentId + ": 当前主负责人与 fromEmployeeId 不一致");
                    continue;
                }
                if (existing.employeeId().equals(toEmployeeId)) {
                    errors.add(enrollmentId + ": 目标员工已是当前主负责人");
                    continue;
                }
                endAssignmentRow(tenantId, operatorId, existing.assignmentId(), enrollment,
                        "transfer", reason, existing.employeeId());
                createAssignment(tenantId, operatorId, enrollment, toEmployeeId, roleType, "transfer", reason);
                transferred++;
            } catch (InsuranceApiException e) {
                errors.add(enrollmentId + ": " + e.getMessage());
            }
        }
        return new InsuranceAssignmentResponse.TransferResult(enrollmentIds.size(), transferred, errors);
    }

    @Transactional
    public InsuranceAssignmentResponse.OffboardResult offboard(
            int tenantId, String operatorId, InsuranceAssignmentRequest.Offboard request
    ) {
        if (request == null) {
            throw InsuranceApiException.badRequest("request body is required");
        }
        String normalizedOperatorId = required(operatorId, "operatorId", 64);
        String fromEmployeeId = required(request.fromEmployeeId(), "fromEmployeeId", 64);
        String action = required(request.action(), "action", 16).toUpperCase(Locale.ROOT);
        if (!"TRANSFER".equals(action) && !"END".equals(action)) {
            throw InsuranceApiException.badRequest("action must be TRANSFER or END");
        }
        String reason = request.reason() == null || request.reason().isBlank()
                ? "employee_offboarding"
                : required(request.reason(), "reason", 64);
        String toEmployeeId = null;
        if ("TRANSFER".equals(action)) {
            toEmployeeId = required(request.toEmployeeId(), "toEmployeeId", 64);
            if (fromEmployeeId.equals(toEmployeeId)) {
                throw InsuranceApiException.badRequest("toEmployeeId must be different from fromEmployeeId");
            }
            requireActiveTenantMember(tenantId, toEmployeeId, "toEmployeeId 不是当前保险租户的活跃成员");
        }

        expireTemporaryAssignmentsSafely();
        List<AssignmentRow> activeRows = jdbc.query("""
                SELECT a.id, a.enrollment_id, a.employee_id, a.role_type, a.start_time, a.change_reason
                FROM rehealth_insurance_user_assignment a
                WHERE a.tenant_id = ? AND a.employee_id = ? AND a.status = 'active'
                ORDER BY a.start_time ASC, a.id ASC
                """, (rs, rowNum) -> new AssignmentRow(
                rs.getString("id"),
                rs.getString("enrollment_id"),
                rs.getString("employee_id"),
                rs.getString("role_type"),
                rs.getTimestamp("start_time").toLocalDateTime(),
                rs.getString("change_reason")
        ), tenantId, fromEmployeeId);
        if (activeRows == null || activeRows.isEmpty()) {
            return new InsuranceAssignmentResponse.OffboardResult(0, 0, 0);
        }

        int affectedCount = activeRows.size();
        int transferredCount = 0;
        int endedCount = 0;
        for (AssignmentRow row : activeRows) {
            EnrollmentRow enrollment = requireEnrollment(tenantId, row.enrollmentId());
            if ("END".equals(action)) {
                endAssignmentRow(tenantId, normalizedOperatorId, row, enrollment, "end", reason);
                endedCount++;
            } else {
                endAssignmentRow(tenantId, normalizedOperatorId, row, enrollment, "transfer", reason);
                boolean targetAlreadyActive = activeAssignmentForRole(
                        tenantId, row.enrollmentId(), toEmployeeId, row.roleType()) != null;
                boolean primaryConflict = "PRIMARY".equals(row.roleType()) && activePrimary(row.enrollmentId()) != null;
                if (targetAlreadyActive || primaryConflict) {
                    endedCount++;
                } else {
                    createAssignment(tenantId, normalizedOperatorId, enrollment, toEmployeeId,
                            row.roleType(), "transfer", reason, null);
                    transferredCount++;
                }
            }
        }
        return new InsuranceAssignmentResponse.OffboardResult(affectedCount, transferredCount, endedCount);
    }

    @Transactional
    public int expireTemporaryAssignments(LocalDateTime now) {
        LocalDateTime effectiveNow = now == null ? LocalDateTime.now() : now;
        List<ExpiredTemporaryRow> dueRows = jdbc.query("""
                SELECT a.id, a.tenant_id, a.enrollment_id, a.employee_id, a.role_type,
                       a.start_time, a.end_time, a.change_reason, e.subject_ref
                FROM rehealth_insurance_user_assignment a
                LEFT JOIN rehealth_insurance_enrollment e ON e.id = a.enrollment_id
                WHERE a.status = 'active'
                  AND a.role_type = 'TEMPORARY'
                  AND a.end_time IS NOT NULL
                  AND a.end_time <= ?
                ORDER BY a.end_time ASC, a.id ASC
                """, (rs, rowNum) -> new ExpiredTemporaryRow(
                rs.getString("id"),
                rs.getInt("tenant_id"),
                rs.getString("enrollment_id"),
                rs.getString("employee_id"),
                rs.getString("role_type"),
                rs.getTimestamp("start_time").toLocalDateTime(),
                rs.getTimestamp("end_time").toLocalDateTime(),
                rs.getString("change_reason"),
                rs.getString("subject_ref")
        ), effectiveNow);
        if (dueRows == null || dueRows.isEmpty()) {
            return 0;
        }
        int expiredCount = 0;
        for (ExpiredTemporaryRow row : dueRows) {
            int updated = jdbc.update("""
                    UPDATE rehealth_insurance_user_assignment
                    SET status = 'ended', change_reason = 'EXPIRE'
                    WHERE id = ? AND tenant_id = ? AND status = 'active' AND role_type = 'TEMPORARY'
                    """, row.assignmentId(), row.tenantId());
            if (updated == 1) {
                logChange(
                        row.tenantId(),
                        EXPIRY_JOB_OPERATOR_ID,
                        row.enrollmentId(),
                        row.assignmentId(),
                        "EXPIRE",
                        assignmentJson(row.assignmentId(), row.employeeId(), row.roleType(),
                                row.startTime(), row.endTime(), "active", row.changeReason()),
                        assignmentJson(row.assignmentId(), row.employeeId(), row.roleType(),
                                row.startTime(), row.endTime(), "ended", "EXPIRE"),
                        "临时代理到期自动失效",
                        effectiveNow
                );
                audit(row.tenantId(), EXPIRY_JOB_OPERATOR_ID, "assignment_expire",
                        row.assignmentId(), metadata(row.subjectRef(), row.employeeId(), row.roleType()));
                expiredCount++;
            }
        }
        return expiredCount;
    }

    @Transactional
    public InsuranceAssignmentResponse.EndResult end(
            int tenantId, String operatorId, String assignmentId,
            InsuranceAssignmentScope scope, String reason
    ) {
        String normalizedReason = required(reason, "reason", 64);
        AssignmentRow row = activeAssignment(tenantId, required(assignmentId, "assignmentId", 64));
        if (!withinScope(tenantId, row.employeeId(), scope)) {
            throw InsuranceApiException.forbidden("当前账号无权结束该服务关系");
        }
        EnrollmentRow enrollment = requireEnrollment(tenantId, row.enrollmentId());
        endAssignmentRow(tenantId, operatorId, row.assignmentId(), enrollment, "end", normalizedReason, row.employeeId());
        return new InsuranceAssignmentResponse.EndResult(
                assignment(row.assignmentId()), "服务关系已结束，历史保留");
    }

    public InsuranceAssignmentResponse.Page mine(int tenantId, String operatorId, int pageNo, int pageSize) {
        expireTemporaryAssignmentsSafely();
        return page(tenantId, new InsuranceAssignmentScope(operatorId, InsuranceAssignmentScope.MODE_SELF),
                pageNo, pageSize, true);
    }

    /**
     * "My customers" for the current account. Unrestricted accounts
     * (organization administrator / auditor) see every active relationship in
     * the tenant; every other account sees only its own.
     */
    public InsuranceAssignmentResponse.Page mine(int tenantId, InsuranceAssignmentScope scope, int pageNo, int pageSize) {
        expireTemporaryAssignmentsSafely();
        InsuranceAssignmentScope self = scope == null
                ? null
                : new InsuranceAssignmentScope(scope.userId(), InsuranceAssignmentScope.MODE_SELF);
        return page(tenantId, self, pageNo, pageSize, true);
    }

    /**
     * Tenant enrollment pool: every project enrollment with its current active
     * PRIMARY owner (if any). Staff use this list to claim unowned users.
     */
    public InsuranceAssignmentResponse.EnrollmentPage enrollmentPool(
            int tenantId, int pageNo, int pageSize, String keyword
    ) {
        int normalizedPageNo = Math.max(1, pageNo);
        int normalizedPageSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        if (normalizedKeyword.length() > 100) {
            throw InsuranceApiException.badRequest("keyword must not exceed 100 characters");
        }
        boolean hasKeyword = !normalizedKeyword.isEmpty();
        String poolSelect = """
                SELECT e.id, e.project_id, p.name AS project_name, e.subject_ref,
                       COALESCE(profile.name, u.realname, '未命名用户') AS user_name,
                       e.enrollment_status,
                       a.employee_id AS owner_employee_id, emp.realname AS owner_employee_name
                FROM rehealth_insurance_enrollment e
                LEFT JOIN rehealth_insurance_project p ON p.id = e.project_id
                LEFT JOIN sys_user u ON u.id = CONVERT(e.rehealth_user_id USING utf8mb3) COLLATE utf8mb3_general_ci
                LEFT JOIN rehealth_patient_profile profile ON profile.user_id = e.rehealth_user_id COLLATE utf8mb4_0900_ai_ci
                LEFT JOIN rehealth_insurance_user_assignment a
                  ON a.enrollment_id = e.id AND a.status = 'active' AND a.role_type = 'PRIMARY'
                LEFT JOIN sys_user emp ON emp.id = CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci
                WHERE e.tenant_id = ?
                """;
        StringBuilder where = new StringBuilder();
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (hasKeyword) {
            // Name-only search against the utf8mb4 profile column: mixing the
            // utf8mb3 sys_user.realname into the same expression raises MySQL
            // collation errors with Chinese parameters.
            where.append(" AND LOWER(COALESCE(profile.name, '')) LIKE ?");
            args.add("%" + normalizedKeyword.toLowerCase(Locale.ROOT) + "%");
        }
        Long total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM (" + poolSelect + where + ") scoped_pool", Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(normalizedPageSize);
        pageArgs.add((normalizedPageNo - 1) * normalizedPageSize);
        List<InsuranceAssignmentResponse.Enrollment> records = jdbc.query(
                poolSelect + where
                        + " ORDER BY CASE WHEN a.id IS NULL THEN 0 ELSE 1 END, e.created_at DESC, e.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new InsuranceAssignmentResponse.Enrollment(
                        rs.getString("id"),
                        rs.getString("project_id"),
                        rs.getString("project_name"),
                        rs.getString("subject_ref"),
                        rs.getString("user_name"),
                        rs.getString("enrollment_status"),
                        rs.getString("owner_employee_id"),
                        rs.getString("owner_employee_name")
                ),
                pageArgs.toArray());
        return new InsuranceAssignmentResponse.EnrollmentPage(total == null ? 0 : total, records);
    }

    /**
     * Enroll registered APP users into the tenant by phone. For each phone this
     * upserts the insurance subject (pseudonym {@code sha256(tenantId:userId)})
     * and an active project enrollment, so the user appears in the enrollment
     * pool and can be claimed afterwards. Already-enrolled users are updated,
     * never duplicated.
     */
    @Transactional
    public InsuranceAssignmentResponse.EnrollResult enrollUsers(
            int tenantId, String operatorId, InsuranceAssignmentRequest.Enroll request
    ) {
        List<String> phones = request.phones();
        if (phones == null || phones.isEmpty()) {
            throw InsuranceApiException.badRequest("phones must contain at least one phone");
        }
        if (phones.size() > MAX_BATCH_SIZE) {
            throw InsuranceApiException.badRequest("phones must not exceed " + MAX_BATCH_SIZE + " records");
        }
        String projectId = request.projectId() == null || request.projectId().isBlank()
                ? ensureDefaultProject(tenantId)
                : requireActiveProject(tenantId, request.projectId());
        List<InsuranceAssignmentResponse.EnrollRecord> records = new ArrayList<>();
        for (String rawPhone : phones) {
            try {
                String phone = required(rawPhone, "phone", 45);
                String userId = userIdByPhone(phone);
                String enrollmentId = upsertSubjectAndEnrollment(tenantId, projectId, userId, "rehealth_website");
                records.add(new InsuranceAssignmentResponse.EnrollRecord(phone, enrollmentId, "created", null));
            } catch (InsuranceApiException e) {
                records.add(new InsuranceAssignmentResponse.EnrollRecord(rawPhone, null, "error", e.getMessage()));
            }
        }
        return new InsuranceAssignmentResponse.EnrollResult(phones.size(), records);
    }

    private String ensureDefaultProject(int tenantId) {
        String projectId = "default-project-" + tenantId;
        jdbc.update("""
                INSERT INTO rehealth_insurance_project
                    (id, tenant_id, project_no, name, status, start_date, end_date, created_at, updated_at)
                VALUES (?, ?, ?, '默认服务项目', 'active', NULL, NULL, ?, ?)
                ON DUPLICATE KEY UPDATE name = VALUES(name)
                """, projectId, tenantId, "DEFAULT-" + tenantId, LocalDateTime.now(), LocalDateTime.now());
        return projectId;
    }

    private String requireActiveProject(int tenantId, String projectId) {
        Integer valid = jdbc.queryForObject("""
                SELECT COUNT(*) FROM rehealth_insurance_project
                WHERE id = ? AND tenant_id = ? AND status = 'active'
                """, Integer.class, projectId, tenantId);
        if (valid == null || valid < 1) {
            throw InsuranceApiException.badRequest("projectId 不是当前租户的有效项目");
        }
        return projectId.trim();
    }

    public InsuranceAssignmentResponse.History history(
            int tenantId, String enrollmentId, InsuranceAssignmentScope scope
    ) {
        String normalizedEnrollmentId = required(enrollmentId, "enrollmentId", 64);
        requireEnrollment(tenantId, normalizedEnrollmentId);
        if (scope != null && !anyAssignmentWithinScope(tenantId, normalizedEnrollmentId, scope)) {
            throw InsuranceApiException.forbidden("当前账号无权查看该用户的服务关系历史");
        }
        List<InsuranceAssignmentResponse.Assignment> assignments = jdbc.query(
                ASSIGNMENT_SELECT + " WHERE a.tenant_id = ? AND a.enrollment_id = ? ORDER BY a.start_time DESC, a.id DESC",
                (rs, rowNum) -> mapAssignment(rs),
                tenantId, normalizedEnrollmentId);
        List<InsuranceAssignmentResponse.ChangeLog> logs = jdbc.query("""
                SELECT id, enrollment_id, assignment_id, change_type, before_json, after_json,
                       reason, operator_id, created_at
                FROM rehealth_insurance_assignment_change_log
                WHERE tenant_id = ? AND enrollment_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT ?
                """, (rs, rowNum) -> new InsuranceAssignmentResponse.ChangeLog(
                        rs.getString("id"),
                        rs.getString("enrollment_id"),
                        rs.getString("assignment_id"),
                        rs.getString("change_type"),
                        rs.getString("before_json"),
                        rs.getString("after_json"),
                        rs.getString("reason"),
                        rs.getString("operator_id"),
                        ts(rs.getTimestamp("created_at"))
                ), tenantId, normalizedEnrollmentId, MAX_HISTORY_LOGS);
        return new InsuranceAssignmentResponse.History(assignments, logs);
    }

    public InsuranceAssignmentResponse.MobileContact mobileContact(String userId) {
        expireTemporaryAssignmentsSafely();
        try {
            return jdbc.queryForObject("""
                    SELECT e.tenant_id, p.name AS project_name, emp.realname AS employee_name,
                           a.role_type, a.start_time
                    FROM rehealth_insurance_user_assignment a
                    JOIN rehealth_insurance_enrollment e ON e.id = a.enrollment_id
                    LEFT JOIN rehealth_insurance_project p ON p.id = e.project_id
                    LEFT JOIN sys_user emp ON emp.id = CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci
                    WHERE e.rehealth_user_id = ? AND a.status = 'active'
                      AND (a.role_type <> 'TEMPORARY' OR a.end_time IS NULL OR a.end_time > ?)
                    ORDER BY CASE WHEN a.role_type = 'PRIMARY' THEN 0 ELSE 1 END, a.start_time DESC, a.id DESC
                    LIMIT 1
                    """, (rs, rowNum) -> new InsuranceAssignmentResponse.MobileContact(
                            rs.getInt("tenant_id"),
                            rs.getString("project_name"),
                            rs.getString("employee_name"),
                            rs.getString("role_type"),
                            ts(rs.getTimestamp("start_time"))
                    ), userId, LocalDateTime.now());
        } catch (EmptyResultDataAccessException ignored) {
            return null;
        }
    }

    private InsuranceAssignmentResponse.Page page(
            int tenantId, InsuranceAssignmentScope scope, int pageNo, int pageSize, boolean activeOnly
    ) {
        int normalizedPageNo = Math.max(1, pageNo);
        int normalizedPageSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        StringBuilder sql = new StringBuilder(ASSIGNMENT_SELECT)
                .append(" WHERE a.tenant_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (scope != null) {
            sql.append(" AND (a.employee_id = ?");
            args.add(scope.userId());
            if (scope.team()) {
                sql.append(" OR EXISTS (SELECT 1 FROM sys_user_depart my_dept")
                        .append(" JOIN sys_user_depart assignee_dept ON assignee_dept.dep_id = my_dept.dep_id")
                        .append(" WHERE my_dept.user_id = ? AND assignee_dept.user_id = CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci)");
                args.add(scope.userId());
            }
            sql.append(")");
        }
        if (activeOnly) {
            sql.append(" AND a.status = 'active' AND (a.role_type <> 'TEMPORARY' OR a.end_time IS NULL OR a.end_time > ?)");
            args.add(LocalDateTime.now());
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM (" + sql + ") scoped_assignments",
                Long.class, args.toArray());
        List<InsuranceAssignmentResponse.Assignment> records = jdbc.query(
                sql + " ORDER BY a.start_time DESC, a.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapAssignment(rs),
                concat(args, normalizedPageSize, (normalizedPageNo - 1) * normalizedPageSize));
        return new InsuranceAssignmentResponse.Page(total == null ? 0 : total, records);
    }

    private InsuranceAssignmentResponse.Assignment createAssignment(
            int tenantId, String operatorId, EnrollmentRow enrollment, String employeeId, String roleType,
            String changeReason, String contextReason
    ) {
        return createAssignment(tenantId, operatorId, enrollment, employeeId, roleType, changeReason, contextReason, null);
    }

    private InsuranceAssignmentResponse.Assignment createAssignment(
            int tenantId, String operatorId, EnrollmentRow enrollment, String employeeId, String roleType,
            String changeReason, String contextReason, LocalDateTime endTime
    ) {
        String id = uuid();
        LocalDateTime now = LocalDateTime.now();
        try {
            jdbc.update("""
                    INSERT INTO rehealth_insurance_user_assignment
                        (id, tenant_id, enrollment_id, employee_id, role_type, start_time, end_time,
                         status, start_time_source, change_reason, operator_id, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'active', 'system', ?, ?, ?)
                    """, id, tenantId, enrollment.id(), employeeId, roleType, now, endTime, changeReason, operatorId, now);
        } catch (DuplicateKeyException e) {
            throw InsuranceApiException.conflict("该参与记录已存在活跃主负责人");
        }
        logChange(tenantId, operatorId, enrollment.id(), id, changeReason,
                null, assignmentJson(id, employeeId, roleType, now, endTime, "active", changeReason),
                contextReason == null ? changeReason : contextReason, now);
        audit(tenantId, operatorId, "assignment_" + changeReason, id,
                metadata(enrollment.subjectRef(), employeeId, roleType));
        return new InsuranceAssignmentResponse.Assignment(
                id, tenantId, enrollment.id(), enrollment.projectId(), enrollment.projectName(),
                enrollment.subjectRef(), enrollment.userId(), enrollment.userName(),
                employeeId, employeeName(employeeId), roleType, ts(now), ts(endTime), "active",
                "system", changeReason);
    }

    private void endAssignmentRow(
            int tenantId, String operatorId, String assignmentId, EnrollmentRow enrollment,
            String changeType, String reason, String ownedBy
    ) {
        AssignmentRow before = assignmentRow(tenantId, assignmentId);
        endAssignmentRow(tenantId, operatorId, before, enrollment, changeType, reason);
    }

    private void endAssignmentRow(
            int tenantId, String operatorId, AssignmentRow before, EnrollmentRow enrollment,
            String changeType, String reason
    ) {
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("""
                UPDATE rehealth_insurance_user_assignment
                SET end_time = ?, status = 'ended', change_reason = ?
                WHERE id = ? AND tenant_id = ? AND status = 'active'
                """, now, changeType, before.assignmentId(), tenantId);
        logChange(tenantId, operatorId, enrollment.id(), before.assignmentId(), changeType,
                assignmentJson(before.assignmentId(), before.employeeId(), before.roleType(), before.startTime(), null, "active", before.changeReason()),
                assignmentJson(before.assignmentId(), before.employeeId(), before.roleType(), before.startTime(), now, "ended", changeType),
                reason, now);
        audit(tenantId, operatorId, "assignment_" + changeType, before.assignmentId(),
                metadata(enrollment.subjectRef(), before.employeeId(), before.roleType()));
    }

    private void logChange(
            int tenantId, String operatorId, String enrollmentId, String assignmentId, String changeType,
            String beforeJson, String afterJson, String reason, LocalDateTime now
    ) {
        jdbc.update("""
                INSERT INTO rehealth_insurance_assignment_change_log
                    (id, tenant_id, enrollment_id, assignment_id, change_type,
                     before_json, after_json, reason, operator_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, uuid(), tenantId, enrollmentId, assignmentId, changeType,
                beforeJson, afterJson, reason, operatorId, now);
    }

    private void audit(int tenantId, String operatorId, String action, String resourceId, String metadataJson) {
        audit(tenantId, operatorId, action, "user_assignment", resourceId, metadataJson);
    }

    private void audit(
            int tenantId, String operatorId, String action, String resourceType, String resourceId, String metadataJson
    ) {
        if (auditMapper == null) {
            return;
        }
        InsuranceAuditEventEntity event = new InsuranceAuditEventEntity();
        event.setId(uuid());
        event.setTenantId(tenantId);
        event.setActorUserId(operatorId);
        event.setAction(action);
        event.setResourceType(resourceType);
        event.setResourceId(resourceId);
        event.setMetadataJson(metadataJson);
        event.setCreatedAt(LocalDateTime.now());
        auditMapper.insert(event);
    }

    private boolean withinScope(int tenantId, String employeeId, InsuranceAssignmentScope scope) {
        if (scope == null) {
            return true;
        }
        if (scope.userId().equals(employeeId)) {
            return true;
        }
        if (scope.team()) {
            Integer shared = jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM sys_user_depart my_dept
                    JOIN sys_user_depart assignee_dept ON assignee_dept.dep_id = my_dept.dep_id
                    WHERE my_dept.user_id = ? AND assignee_dept.user_id = ?
                    """, Integer.class, scope.userId(), employeeId);
            return shared != null && shared > 0;
        }
        return false;
    }

    private boolean anyAssignmentWithinScope(int tenantId, String enrollmentId, InsuranceAssignmentScope scope) {
        if (scope == null) {
            return true;
        }
        Integer visible = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM rehealth_insurance_user_assignment a
                WHERE a.tenant_id = ? AND a.enrollment_id = ?
                  AND (
                      a.employee_id = ?
                      OR EXISTS (
                          SELECT 1 FROM sys_user_depart my_dept
                          JOIN sys_user_depart assignee_dept ON assignee_dept.dep_id = my_dept.dep_id
                          WHERE my_dept.user_id = ? AND assignee_dept.user_id = CONVERT(a.employee_id USING utf8mb3) COLLATE utf8mb3_general_ci
                      )
                  )
                """, Integer.class, tenantId, enrollmentId, scope.userId(), scope.userId());
        return visible != null && visible > 0;
    }

    private void requireActiveTenantMember(int tenantId, String userId, String message) {
        if (!isActiveTenantMember(tenantId, userId)) {
            throw InsuranceApiException.notFound(message);
        }
    }

    private boolean isActiveTenantMember(int tenantId, String userId) {
        Integer active = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM sys_user_tenant membership
                JOIN sys_user account ON account.id = CONVERT(membership.user_id USING utf8mb3) COLLATE utf8mb3_general_ci
                JOIN sys_tenant tenant ON tenant.id = membership.tenant_id
                WHERE membership.tenant_id = ? AND membership.user_id = ?
                  AND membership.status = '1' AND account.status = 1 AND account.del_flag = 0
                  AND tenant.status = 1 AND tenant.del_flag = 0
                """, Integer.class, tenantId, userId);
        return active != null && active > 0;
    }

    private String activeUserPhone(String userId) {
        try {
            return jdbc.queryForObject("""
                    SELECT u.phone
                    FROM sys_user u
                    WHERE u.id = ? AND u.del_flag = 0
                    LIMIT 1
                    """, String.class, userId);
        } catch (EmptyResultDataAccessException ignored) {
            return null;
        }
    }

    private EnrollmentRow findActiveEnrollment(int tenantId, String userId) {
        try {
            return activeEnrollment(tenantId, userId);
        } catch (InsuranceApiException ignored) {
            return null;
        }
    }

    private EnrollmentRow ensureUserEnrollment(int tenantId, String userId, String sourceSystem) {
        String projectId = ensureDefaultProject(tenantId);
        upsertSubjectAndEnrollment(tenantId, projectId, userId, sourceSystem);
        return activeEnrollment(tenantId, userId);
    }

    private String upsertSubjectAndEnrollment(int tenantId, String projectId, String userId, String sourceSystem) {
        String literalSource = "rehealth_app".equals(sourceSystem) ? "rehealth_app" : "rehealth_website";
        String subjectRef = sha256(tenantId + ":" + userId);
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("""
                INSERT INTO rehealth_insurance_subject
                    (id, tenant_id, subject_ref, rehealth_user_id, enrollment_status, consent_status,
                     consent_version, consented_at, source_system, source_record_id, metadata_json,
                     created_at, updated_at)
                VALUES (?, ?, ?, ?, 'active', 'pending', NULL, NULL, '%s', NULL, NULL, ?, ?)
                ON DUPLICATE KEY UPDATE
                    enrollment_status = 'active', updated_at = VALUES(updated_at)
                """.formatted(literalSource), uuid(), tenantId, subjectRef, userId, now, now);
        String enrollmentId = LEFT_ENROLLMENT_PREFIX + subjectRef.substring(0, 60);
        jdbc.update("""
                INSERT INTO rehealth_insurance_enrollment
                    (id, tenant_id, project_id, subject_ref, rehealth_user_id, enrollment_status,
                     consent_status, consent_version, consented_at, source_system, source_record_id,
                     metadata_json, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'active', 'pending', NULL, NULL, '%s', NULL, NULL, ?, ?)
                ON DUPLICATE KEY UPDATE
                    project_id = VALUES(project_id), enrollment_status = 'active', updated_at = VALUES(updated_at)
                """.formatted(literalSource), enrollmentId, tenantId, projectId, subjectRef, userId, now, now);
        return enrollmentId;
    }

    private InviteCodeRow findInviteCodeByHash(String codeHash) {
        List<InviteCodeRow> rows = jdbc.query("""
                SELECT id, tenant_id, issuer_employee_id, target_phone_hash, target_phone_masked,
                       status, expires_at, redeemed_by_user_id, redeemed_at
                FROM rehealth_insurance_assignment_invite_code
                WHERE code_hash = ?
                LIMIT 1
                """, (rs, rowNum) -> {
            java.sql.Timestamp expiresTs = rs.getTimestamp("expires_at");
            java.sql.Timestamp redeemedTs = rs.getTimestamp("redeemed_at");
            return new InviteCodeRow(
                    rs.getString("id"),
                    rs.getInt("tenant_id"),
                    rs.getString("issuer_employee_id"),
                    rs.getString("target_phone_hash"),
                    rs.getString("target_phone_masked"),
                    rs.getString("status"),
                    expiresTs == null ? null : expiresTs.toLocalDateTime(),
                    rs.getString("redeemed_by_user_id"),
                    redeemedTs == null ? null : redeemedTs.toLocalDateTime()
            );
        }, codeHash);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void expireTemporaryAssignmentsSafely() {
        try {
            expireTemporaryAssignments(LocalDateTime.now());
        } catch (org.springframework.dao.DataAccessException ignored) {
            // Keep active read paths resilient if called inside minimal test stubs or read-only contexts.
        }
    }

    private String userIdByPhone(String phone) {
        try {
            return jdbc.queryForObject("""
                    SELECT u.id
                    FROM sys_user u
                    WHERE u.phone = ? AND u.del_flag = 0
                    """ + EXCLUDE_PLATFORM_ADMINS + " LIMIT 1",
                    String.class, phone);
        } catch (EmptyResultDataAccessException ignored) {
            throw InsuranceApiException.notFound("没有注册账号与该手机号匹配");
        }
    }

    private EnrollmentRow activeEnrollment(int tenantId, String userId) {
        try {
            return enrollmentRow("""
                    SELECT e.id, e.project_id, p.name AS project_name, e.subject_ref, e.rehealth_user_id,
                           COALESCE(profile.name, u.realname, '未命名用户') AS user_name
                    FROM rehealth_insurance_enrollment e
                    LEFT JOIN rehealth_insurance_project p ON p.id = e.project_id
                    LEFT JOIN sys_user u ON u.id = CONVERT(e.rehealth_user_id USING utf8mb3) COLLATE utf8mb3_general_ci
                    LEFT JOIN rehealth_patient_profile profile ON profile.user_id = e.rehealth_user_id COLLATE utf8mb4_0900_ai_ci
                    WHERE e.tenant_id = ? AND e.rehealth_user_id = ? AND e.enrollment_status = 'active'
                    ORDER BY e.created_at DESC, e.id DESC
                    LIMIT 1
                    """, tenantId, userId);
        } catch (EmptyResultDataAccessException ignored) {
            throw InsuranceApiException.notFound("该手机号用户尚未加入当前保险租户的保险项目，请先导入参保人");
        }
    }

    //update-begin---author:ai-agent ---date:2026-08-26  for：【保险侧扫码关联】扫码确认建立/更换服务关系-----------
    /**
     * Scan-association claim: after the APP user confirms, establish the
     * service relationship with the scanned employee. When the user already
     * has another active PRIMARY owner, {@code replaceExisting} must be true
     * (the APP shows a second confirmation dialog) and the old relationship
     * is ended before the new one starts; the history chain is preserved.
     */
    public InsuranceScanLinkResponse.ConfirmResult scanClaim(
            int tenantId, String employeeId, String userId, boolean replaceExisting
    ) {
        EnrollmentRow enrollment;
        try {
            enrollment = activeEnrollment(tenantId, userId);
        } catch (InsuranceApiException e) {
            throw InsuranceApiException.badRequest("该用户尚未在贵机构参保，请先导入参保");
        }
        ActivePrimary existing = activePrimary(enrollment.id());
        if (existing != null && existing.employeeId().equals(employeeId)) {
            return new InsuranceScanLinkResponse.ConfirmResult(false, true, employeeName(employeeId));
        }
        if (existing != null && !replaceExisting) {
            throw InsuranceApiException.conflict("您已有服务专员「" + employeeName(existing.employeeId()) + "」，是否确认更换？");
        }
        if (existing != null) {
            endAssignmentRow(tenantId, employeeId, existing.assignmentId(), enrollment,
                    "transfer", "扫码更换专员", existing.employeeId());
        }
        createAssignment(tenantId, employeeId, enrollment, employeeId, "PRIMARY", "扫码关联", null);
        return new InsuranceScanLinkResponse.ConfirmResult(true, false, employeeName(employeeId));
    }
    //update-end---author:ai-agent ---date:2026-08-26  for：【保险侧扫码关联】扫码确认建立/更换服务关系-----------

    private EnrollmentRow requireEnrollment(int tenantId, String enrollmentId) {
        try {
            return enrollmentRow("""
                    SELECT e.id, e.project_id, p.name AS project_name, e.subject_ref, e.rehealth_user_id,
                           COALESCE(profile.name, u.realname, '未命名用户') AS user_name
                    FROM rehealth_insurance_enrollment e
                    LEFT JOIN rehealth_insurance_project p ON p.id = e.project_id
                    LEFT JOIN sys_user u ON u.id = CONVERT(e.rehealth_user_id USING utf8mb3) COLLATE utf8mb3_general_ci
                    LEFT JOIN rehealth_patient_profile profile ON profile.user_id = e.rehealth_user_id COLLATE utf8mb4_0900_ai_ci
                    WHERE e.tenant_id = ? AND e.id = ?
                    LIMIT 1
                    """, tenantId, enrollmentId);
        } catch (EmptyResultDataAccessException ignored) {
            throw InsuranceApiException.notFound("参与记录不存在");
        }
    }

    private EnrollmentRow enrollmentRow(String sql, Object... args) {
        return jdbc.queryForObject(sql, (rs, rowNum) -> new EnrollmentRow(
                rs.getString("id"),
                rs.getString("project_id"),
                rs.getString("project_name"),
                rs.getString("subject_ref"),
                rs.getString("rehealth_user_id"),
                rs.getString("user_name")
        ), args);
    }

    /** Package-visible for focused service tests. */
    record EnrollmentRow(
            String id, String projectId, String projectName, String subjectRef, String userId, String userName
    ) {
    }

    /** Package-visible for focused service tests. */
    record ActivePrimary(String assignmentId, String employeeId) {
    }

    /** Package-visible for focused service tests. */
    record AssignmentRow(
            String assignmentId, String enrollmentId, String employeeId,
            String roleType, LocalDateTime startTime, String changeReason
    ) {
    }

    /** Package-visible for focused service tests. */
    record InviteCodeRow(
            String id, int tenantId, String issuerEmployeeId, String targetPhoneHash,
            String targetPhoneMasked, String status, LocalDateTime expiresAt,
            String redeemedByUserId, LocalDateTime redeemedAt
    ) {
    }

    /** Package-visible for focused service tests. */
    record ExpiredTemporaryRow(
            String assignmentId, int tenantId, String enrollmentId, String employeeId,
            String roleType, LocalDateTime startTime, LocalDateTime endTime,
            String changeReason, String subjectRef
    ) {
    }

    private ActivePrimary activePrimary(String enrollmentId) {
        List<ActivePrimary> rows = jdbc.query("""
                SELECT id, employee_id
                FROM rehealth_insurance_user_assignment
                WHERE enrollment_id = ? AND status = 'active' AND role_type = 'PRIMARY'
                LIMIT 1
                """, (rs, rowNum) -> new ActivePrimary(rs.getString("id"), rs.getString("employee_id")), enrollmentId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String activeAssignmentForRole(int tenantId, String enrollmentId, String employeeId, String roleType) {
        List<String> rows = jdbc.query("""
                SELECT id
                FROM rehealth_insurance_user_assignment
                WHERE tenant_id = ? AND enrollment_id = ? AND employee_id = ? AND role_type = ? AND status = 'active'
                LIMIT 1
                """, (rs, rowNum) -> rs.getString("id"), tenantId, enrollmentId, employeeId, roleType);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private AssignmentRow activeAssignment(int tenantId, String assignmentId) {
        return assignmentRow(tenantId, assignmentId, true);
    }

    private AssignmentRow assignmentRow(int tenantId, String assignmentId) {
        return assignmentRow(tenantId, assignmentId, false);
    }

    private AssignmentRow assignmentRow(int tenantId, String assignmentId, boolean activeOnly) {
        String statusClause = activeOnly ? " AND a.status = 'active'" : "";
        List<AssignmentRow> rows = jdbc.query("""
                SELECT a.id, a.enrollment_id, a.employee_id, a.role_type, a.start_time, a.change_reason
                FROM rehealth_insurance_user_assignment a
                WHERE a.id = ? AND a.tenant_id = ?
                """ + statusClause + " LIMIT 1",
                (rs, rowNum) -> new AssignmentRow(
                        rs.getString("id"),
                        rs.getString("enrollment_id"),
                        rs.getString("employee_id"),
                        rs.getString("role_type"),
                        rs.getTimestamp("start_time").toLocalDateTime(),
                        rs.getString("change_reason")
                ), assignmentId, tenantId);
        if (rows.isEmpty()) {
            throw InsuranceApiException.notFound(activeOnly ? "活跃的服务关系不存在" : "服务关系不存在");
        }
        return rows.get(0);
    }

    private InsuranceAssignmentResponse.Assignment assignment(String assignmentId) {
        List<InsuranceAssignmentResponse.Assignment> rows = jdbc.query(
                ASSIGNMENT_SELECT + " WHERE a.id = ?",
                (rs, rowNum) -> mapAssignment(rs), assignmentId);
        if (rows.isEmpty()) {
            throw InsuranceApiException.notFound("服务关系不存在");
        }
        return rows.get(0);
    }

    private InsuranceAssignmentResponse.Assignment mapAssignment(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new InsuranceAssignmentResponse.Assignment(
                rs.getString("id"),
                rs.getInt("tenant_id"),
                rs.getString("enrollment_id"),
                rs.getString("project_id"),
                rs.getString("project_name"),
                rs.getString("subject_ref"),
                rs.getString("rehealth_user_id"),
                rs.getString("user_name"),
                rs.getString("employee_id"),
                rs.getString("employee_name"),
                rs.getString("role_type"),
                ts(rs.getTimestamp("start_time")),
                ts(rs.getTimestamp("end_time")),
                rs.getString("status"),
                rs.getString("start_time_source"),
                rs.getString("change_reason")
        );
    }

    private String employeeName(String employeeId) {
        try {
            return jdbc.queryForObject("SELECT COALESCE(realname, username) FROM sys_user WHERE id = ? LIMIT 1",
                    String.class, employeeId);
        } catch (EmptyResultDataAccessException ignored) {
            return null;
        }
    }

    private String roleType(String roleType) {
        String normalized = roleType == null || roleType.isBlank() ? "PRIMARY" : roleType.trim().toUpperCase(Locale.ROOT);
        if (!ROLE_TYPES.contains(normalized)) {
            throw InsuranceApiException.badRequest("roleType must be one of PRIMARY, BACKUP, TEMPORARY, SUPERVISOR");
        }
        return normalized;
    }

    private String required(String value, String field, int maxLength) {
        if (value == null || value.isBlank() || value.trim().length() > maxLength) {
            throw InsuranceApiException.badRequest(field + " is required and must be at most " + maxLength + " characters");
        }
        return value.trim();
    }

    private static String uuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static String ts(java.sql.Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant().toString();
    }

    private static String ts(LocalDateTime time) {
        return time == null ? null : time.toString();
    }

    private static String assignmentJson(
            String assignmentId, String employeeId, String roleType,
            LocalDateTime startTime, LocalDateTime endTime, String status, String changeReason
    ) {
        return "{\"id\":\"" + assignmentId + "\",\"employeeId\":\"" + employeeId
                + "\",\"roleType\":\"" + roleType + "\",\"startTime\":\"" + ts(startTime)
                + "\",\"endTime\":\"" + ts(endTime) + "\",\"status\":\"" + status
                + "\",\"changeReason\":\"" + changeReason + "\"}";
    }

    private String generateInviteCode() {
        StringBuilder sb = new StringBuilder(INVITE_CODE_LENGTH);
        for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
            sb.append(INVITE_CODE_ALPHABET.charAt(secureRandom.nextInt(INVITE_CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String maskPhone(String phone) {
        if (phone.length() >= 7) {
            return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
        }
        if (phone.length() >= 3) {
            return phone.charAt(0) + "****" + phone.charAt(phone.length() - 1);
        }
        return "****";
    }

    private static LocalDateTime parseFutureDateTime(String raw) {
        String trimmed = raw.trim();
        LocalDateTime parsed;
        try {
            parsed = LocalDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                parsed = LocalDateTime.parse(trimmed, SPACE_DATE_TIME);
            } catch (DateTimeParseException e) {
                throw InsuranceApiException.badRequest("endTime must be an ISO-8601 or yyyy-MM-dd HH:mm:ss timestamp");
            }
        }
        if (!parsed.isAfter(LocalDateTime.now())) {
            throw InsuranceApiException.badRequest("endTime must be in the future");
        }
        return parsed;
    }

    private static String inviteCodeCreateMetadata(String issuerEmployeeId, String targetPhoneMasked, int ttlMinutes) {
        String maskedJson = targetPhoneMasked == null ? "null" : "\"" + targetPhoneMasked + "\"";
        return "{\"issuerEmployeeId\":\"" + issuerEmployeeId + "\",\"targetPhoneMasked\":" + maskedJson
                + ",\"expiresInMinutes\":" + ttlMinutes + "}";
    }

    private static String inviteCodeRedeemMetadata(
            String issuerEmployeeId, String subjectRef, boolean alreadyServed, boolean replacedExisting
    ) {
        return "{\"issuerEmployeeId\":\"" + issuerEmployeeId + "\",\"subjectRef\":\"" + subjectRef
                + "\",\"alreadyServed\":" + alreadyServed + ",\"replacedExisting\":" + replacedExisting + "}";
    }

    private static String metadata(String subjectRef, String employeeId, String roleType) {
        return "{\"subjectRef\":\"" + subjectRef + "\",\"employeeId\":\"" + employeeId
                + "\",\"roleType\":\"" + roleType + "\"}";
    }

    private static Object[] concat(List<Object> args, Object... tail) {
        Object[] result = new Object[args.size() + tail.length];
        for (int i = 0; i < args.size(); i++) {
            result[i] = args.get(i);
        }
        System.arraycopy(tail, 0, result, args.size(), tail.length);
        return result;
    }
}
//update-end---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】新增服务关系服务-----------
