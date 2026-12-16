package org.jeecg.modules.rehealth.insurance;

import org.h2.jdbcx.JdbcDataSource;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceAuditEventEntity;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceAuditEventMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InsuranceAssignmentPhase2ServiceTest {
    private static final String SUBJECT_REF = "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc";
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final InsuranceAuditEventMapper auditMapper = mock(InsuranceAuditEventMapper.class);
    private final InsuranceAssignmentService service = new InsuranceAssignmentService(jdbc, auditMapper);

    private static String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void createInviteCodeHashesCodeMasksPhoneAndWritesAuditWithoutPlaintextCode() throws Exception {
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-1")))
                .thenReturn(1);

        InsuranceAssignmentResponse.InviteCode res = service.createInviteCode(
                1001, "emp-1", new InsuranceAssignmentRequest.InviteCode("13800001234", 60));

        assertNotNull(res.code());
        assertEquals(10, res.code().length());
        assertTrue(res.code().matches("^[A-Z2-9]{10}$"));
        assertEquals("active", res.status());
        assertEquals("138****1234", res.targetPhoneMasked());
        assertNotNull(res.expiresAt());

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(contains("INSERT INTO rehealth_insurance_assignment_invite_code"), args.capture());
        Object[] insertArgs = args.getValue();
        assertEquals(sha256(res.code()), insertArgs[3]);
        assertNotEquals(res.code(), insertArgs[3]);
        assertEquals(sha256("13800001234"), insertArgs[4]);
        assertEquals("138****1234", insertArgs[5]);

        ArgumentCaptor<InsuranceAuditEventEntity> auditCaptor = ArgumentCaptor.forClass(InsuranceAuditEventEntity.class);
        verify(auditMapper).insert(auditCaptor.capture());
        assertEquals("assignment_invite_code_create", auditCaptor.getValue().getAction());
        assertFalse(auditCaptor.getValue().getMetadataJson().contains(res.code()));
        assertFalse(auditCaptor.getValue().getMetadataJson().contains("13800001234"));
    }

    @Test
    void createInviteCodeValidatesTtlBoundsAndPhoneFormat() {
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-1")))
                .thenReturn(1);

        InsuranceApiException lowTtl = assertThrows(InsuranceApiException.class,
                () -> service.createInviteCode(1001, "emp-1", new InsuranceAssignmentRequest.InviteCode(null, 4)));
        assertEquals(HttpStatus.BAD_REQUEST, lowTtl.status());

        InsuranceApiException highTtl = assertThrows(InsuranceApiException.class,
                () -> service.createInviteCode(1001, "emp-1", new InsuranceAssignmentRequest.InviteCode(null, 43201)));
        assertEquals(HttpStatus.BAD_REQUEST, highTtl.status());

        InsuranceApiException badPhone = assertThrows(InsuranceApiException.class,
                () -> service.createInviteCode(1001, "emp-1", new InsuranceAssignmentRequest.InviteCode("abc!@#", 1440)));
        assertEquals(HttpStatus.BAD_REQUEST, badPhone.status());
    }

    @Test
    void redeemInviteCodeNormalizesInputAutoEnrollsAndCreatesPrimaryAssignment() throws Exception {
        String code = "ABCD2EFGH3";
        var codeRow = new InsuranceAssignmentService.InviteCodeRow(
                "inv-1", 1001, "emp-1", sha256("13800001234"), "138****1234",
                "active", LocalDateTime.now().plusHours(12), null, null);
        when(jdbc.query(contains("FROM rehealth_insurance_assignment_invite_code"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.InviteCodeRow>>any(),
                eq(sha256(code)))).thenReturn(List.of(codeRow));
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-1")))
                .thenReturn(1);
        when(jdbc.queryForObject(contains("SELECT u.phone"), eq(String.class), eq("user-1")))
                .thenReturn("13800001234");
        var enrollment = new InsuranceAssignmentService.EnrollmentRow(
                "enr-new", "default-project-1001", "默认服务项目", SUBJECT_REF, "user-1", "张三");
        when(jdbc.queryForObject(contains("FROM rehealth_insurance_enrollment e"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.EnrollmentRow>>any(),
                eq(1001), eq("user-1")))
                .thenThrow(new EmptyResultDataAccessException(1))
                .thenReturn(enrollment);
        when(jdbc.queryForObject(contains("SELECT COALESCE(realname, username)"), eq(String.class), eq("emp-1")))
                .thenReturn("陈立峰");
        when(jdbc.update(contains("UPDATE rehealth_insurance_assignment_invite_code"),
                eq("user-1"), any(LocalDateTime.class), any(LocalDateTime.class), eq("inv-1"), any(LocalDateTime.class)))
                .thenReturn(1);

        InsuranceAssignmentResponse.RedeemResult result = service.redeemInviteCode(
                "user-1", new InsuranceAssignmentRequest.RedeemInviteCode(" abcd-2efg-h3 ", null));

        assertTrue(result.created());
        assertFalse(result.alreadyServed());
        assertFalse(result.requiresConfirmation());
        assertEquals("陈立峰", result.employeeName());
        assertEquals("默认服务项目", result.projectName());
        assertNull(result.existingEmployeeName());

        verify(jdbc).update(contains("INSERT INTO rehealth_insurance_subject"), any(Object[].class));
        verify(jdbc).update(contains("INSERT INTO rehealth_insurance_enrollment"), any(Object[].class));
        verify(jdbc).update(contains("INSERT INTO rehealth_insurance_user_assignment"), any(Object[].class));
        verify(jdbc).update(contains("INSERT INTO rehealth_insurance_assignment_change_log"), any(Object[].class));
    }

    @Test
    void redeemInviteCodeReturnsRequiresConfirmationWithoutConsumingCodeAndReplacesOnConfirm() throws Exception {
        String code = "WXYZ234567";
        var codeRow = new InsuranceAssignmentService.InviteCodeRow(
                "inv-2", 1001, "emp-new", null, null,
                "active", LocalDateTime.now().plusHours(12), null, null);
        when(jdbc.query(contains("FROM rehealth_insurance_assignment_invite_code"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.InviteCodeRow>>any(),
                eq(sha256(code)))).thenReturn(List.of(codeRow));
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-new")))
                .thenReturn(1);
        var enrollment = new InsuranceAssignmentService.EnrollmentRow(
                "enr-1", "proj-1", "慢病服务项目", SUBJECT_REF, "user-1", "张三");
        when(jdbc.queryForObject(contains("FROM rehealth_insurance_enrollment e"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.EnrollmentRow>>any(),
                eq(1001), eq("user-1"))).thenReturn(enrollment);
        when(jdbc.query(contains("FROM rehealth_insurance_user_assignment"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.ActivePrimary>>any(),
                eq("enr-1"))).thenReturn(List.of(new InsuranceAssignmentService.ActivePrimary("asg-old", "emp-old")));
        when(jdbc.queryForObject(contains("SELECT COALESCE(realname, username)"), eq(String.class), eq("emp-new")))
                .thenReturn("新专员李四");
        when(jdbc.queryForObject(contains("SELECT COALESCE(realname, username)"), eq(String.class), eq("emp-old")))
                .thenReturn("现专员王五");

        InsuranceAssignmentResponse.RedeemResult firstAttempt = service.redeemInviteCode(
                "user-1", new InsuranceAssignmentRequest.RedeemInviteCode(code, false));

        assertFalse(firstAttempt.created());
        assertFalse(firstAttempt.alreadyServed());
        assertTrue(firstAttempt.requiresConfirmation());
        assertEquals("新专员李四", firstAttempt.employeeName());
        assertEquals("慢病服务项目", firstAttempt.projectName());
        assertEquals("现专员王五", firstAttempt.existingEmployeeName());
        verify(jdbc, never()).update(contains("UPDATE rehealth_insurance_assignment_invite_code"), any(Object[].class));
        verify(jdbc, never()).update(contains("INSERT INTO rehealth_insurance_user_assignment"), any(Object[].class));

        when(jdbc.update(contains("UPDATE rehealth_insurance_assignment_invite_code"),
                eq("user-1"), any(LocalDateTime.class), any(LocalDateTime.class), eq("inv-2"), any(LocalDateTime.class)))
                .thenReturn(1);
        when(jdbc.query(contains("FROM rehealth_insurance_user_assignment a"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.AssignmentRow>>any(),
                eq("asg-old"), eq(1001)))
                .thenReturn(List.of(new InsuranceAssignmentService.AssignmentRow(
                        "asg-old", "enr-1", "emp-old", "PRIMARY", LocalDateTime.now().minusDays(2), "assign")));

        InsuranceAssignmentResponse.RedeemResult confirmed = service.redeemInviteCode(
                "user-1", new InsuranceAssignmentRequest.RedeemInviteCode(code, true));

        assertTrue(confirmed.created());
        assertFalse(confirmed.alreadyServed());
        assertFalse(confirmed.requiresConfirmation());
        assertEquals("新专员李四", confirmed.employeeName());
        verify(jdbc).update(contains("UPDATE rehealth_insurance_user_assignment"),
                any(LocalDateTime.class), eq("transfer"), eq("asg-old"), eq(1001));
        verify(jdbc).update(contains("INSERT INTO rehealth_insurance_user_assignment"), any(Object[].class));
    }

    @Test
    void redeemInviteCodeRejectsReplayExpiredAndPhoneMismatch() throws Exception {
        String code = "REPLAY1234";
        when(jdbc.query(contains("FROM rehealth_insurance_assignment_invite_code"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.InviteCodeRow>>any(),
                eq(sha256(code)))).thenReturn(List.of(new InsuranceAssignmentService.InviteCodeRow(
                "inv-used", 1001, "emp-1", null, null,
                "redeemed", LocalDateTime.now().plusHours(1), "user-other", LocalDateTime.now().minusMinutes(5))));
        assertEquals(HttpStatus.CONFLICT, assertThrows(InsuranceApiException.class,
                () -> service.redeemInviteCode("user-1", new InsuranceAssignmentRequest.RedeemInviteCode(code, false))).status());

        when(jdbc.query(contains("FROM rehealth_insurance_assignment_invite_code"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.InviteCodeRow>>any(),
                eq(sha256(code)))).thenReturn(List.of(new InsuranceAssignmentService.InviteCodeRow(
                "inv-exp", 1001, "emp-1", null, null,
                "active", LocalDateTime.now().minusMinutes(1), null, null)));
        assertEquals(HttpStatus.GONE, assertThrows(InsuranceApiException.class,
                () -> service.redeemInviteCode("user-1", new InsuranceAssignmentRequest.RedeemInviteCode(code, false))).status());

        when(jdbc.query(contains("FROM rehealth_insurance_assignment_invite_code"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.InviteCodeRow>>any(),
                eq(sha256(code)))).thenReturn(List.of(new InsuranceAssignmentService.InviteCodeRow(
                "inv-phone", 1001, "emp-1", sha256("13800001234"), "138****1234",
                "active", LocalDateTime.now().plusHours(1), null, null)));
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-1")))
                .thenReturn(1);
        when(jdbc.queryForObject(contains("SELECT u.phone"), eq(String.class), eq("user-1")))
                .thenReturn("13900009999");
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(InsuranceApiException.class,
                () -> service.redeemInviteCode("user-1", new InsuranceAssignmentRequest.RedeemInviteCode(code, false))).status());
    }

    @Test
    void redeemInviteCodeIsIdempotentWhenAlreadyServedBySameEmployee() throws Exception {
        String code = "SAMEEMP123";
        when(jdbc.query(contains("FROM rehealth_insurance_assignment_invite_code"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.InviteCodeRow>>any(),
                eq(sha256(code)))).thenReturn(List.of(new InsuranceAssignmentService.InviteCodeRow(
                "inv-same", 1001, "emp-1", null, null,
                "active", LocalDateTime.now().plusHours(1), null, null)));
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-1")))
                .thenReturn(1);
        var enrollment = new InsuranceAssignmentService.EnrollmentRow(
                "enr-1", "proj-1", "默认服务项目", SUBJECT_REF, "user-1", "张三");
        when(jdbc.queryForObject(contains("FROM rehealth_insurance_enrollment e"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.EnrollmentRow>>any(),
                eq(1001), eq("user-1"))).thenReturn(enrollment);
        when(jdbc.query(contains("FROM rehealth_insurance_user_assignment"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.ActivePrimary>>any(),
                eq("enr-1"))).thenReturn(List.of(new InsuranceAssignmentService.ActivePrimary("asg-1", "emp-1")));
        when(jdbc.queryForObject(contains("SELECT COALESCE(realname, username)"), eq(String.class), eq("emp-1")))
                .thenReturn("陈立峰");
        when(jdbc.update(contains("UPDATE rehealth_insurance_assignment_invite_code"),
                eq("user-1"), any(LocalDateTime.class), any(LocalDateTime.class), eq("inv-same"), any(LocalDateTime.class)))
                .thenReturn(1);

        InsuranceAssignmentResponse.RedeemResult result = service.redeemInviteCode(
                "user-1", new InsuranceAssignmentRequest.RedeemInviteCode(code, false));

        assertFalse(result.created());
        assertTrue(result.alreadyServed());
        assertFalse(result.requiresConfirmation());
        verify(jdbc, never()).update(contains("INSERT INTO rehealth_insurance_user_assignment"), any(Object[].class));
    }

    @Test
    void offboardTransferHandlesRoleConflictWithoutDuplicateInsert() {
        when(jdbc.queryForObject(contains("FROM sys_user_tenant"), eq(Integer.class), eq(1001), eq("emp-to")))
                .thenReturn(1);
        var rowPrimary = new InsuranceAssignmentService.AssignmentRow(
                "asg-1", "enr-1", "emp-from", "PRIMARY", LocalDateTime.now().minusDays(3), "assign");
        var rowBackupConflict = new InsuranceAssignmentService.AssignmentRow(
                "asg-2", "enr-2", "emp-from", "BACKUP", LocalDateTime.now().minusDays(1), "assign");
        when(jdbc.query(contains("WHERE a.tenant_id = ? AND a.employee_id = ? AND a.status = 'active'"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.AssignmentRow>>any(),
                eq(1001), eq("emp-from"))).thenReturn(List.of(rowPrimary, rowBackupConflict));
        when(jdbc.queryForObject(contains("WHERE e.tenant_id = ? AND e.id = ?"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.EnrollmentRow>>any(),
                eq(1001), eq("enr-1")))
                .thenReturn(new InsuranceAssignmentService.EnrollmentRow("enr-1", "p1", "项目1", SUBJECT_REF, "u1", "张一"));
        when(jdbc.queryForObject(contains("WHERE e.tenant_id = ? AND e.id = ?"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.EnrollmentRow>>any(),
                eq(1001), eq("enr-2")))
                .thenReturn(new InsuranceAssignmentService.EnrollmentRow("enr-2", "p1", "项目1", SUBJECT_REF, "u2", "李二"));
        when(jdbc.query(contains("AND role_type = ? AND status = 'active'"),
                ArgumentMatchers.<RowMapper<String>>any(),
                eq(1001), eq("enr-1"), eq("emp-to"), eq("PRIMARY"))).thenReturn(List.of());
        when(jdbc.query(contains("AND role_type = ? AND status = 'active'"),
                ArgumentMatchers.<RowMapper<String>>any(),
                eq(1001), eq("enr-2"), eq("emp-to"), eq("BACKUP"))).thenReturn(List.of("existing-backup"));
        when(jdbc.query(contains("WHERE enrollment_id = ? AND status = 'active' AND role_type = 'PRIMARY'"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.ActivePrimary>>any(),
                eq("enr-1"))).thenReturn(List.of());
        when(jdbc.queryForObject(contains("SELECT COALESCE(realname, username)"), eq(String.class), eq("emp-to")))
                .thenReturn("接手专员");

        InsuranceAssignmentResponse.OffboardResult result = service.offboard(
                1001, "admin-1", new InsuranceAssignmentRequest.Offboard("emp-from", "TRANSFER", "emp-to", "离职交接"));

        assertEquals(2, result.affectedCount());
        assertEquals(1, result.transferredCount());
        assertEquals(1, result.endedCount());
        verify(jdbc, times(2)).update(contains("UPDATE rehealth_insurance_user_assignment"), any(Object[].class));
        verify(jdbc, times(1)).update(contains("INSERT INTO rehealth_insurance_user_assignment"), any(Object[].class));
    }

    @Test
    void offboardEndClosesAllActiveAssignments() {
        var row1 = new InsuranceAssignmentService.AssignmentRow(
                "asg-1", "enr-1", "emp-from", "PRIMARY", LocalDateTime.now().minusDays(3), "assign");
        when(jdbc.query(contains("WHERE a.tenant_id = ? AND a.employee_id = ? AND a.status = 'active'"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.AssignmentRow>>any(),
                eq(1001), eq("emp-from"))).thenReturn(List.of(row1));
        when(jdbc.queryForObject(contains("WHERE e.tenant_id = ? AND e.id = ?"),
                ArgumentMatchers.<RowMapper<InsuranceAssignmentService.EnrollmentRow>>any(),
                eq(1001), eq("enr-1")))
                .thenReturn(new InsuranceAssignmentService.EnrollmentRow("enr-1", "p1", "项目1", SUBJECT_REF, "u1", "张一"));

        InsuranceAssignmentResponse.OffboardResult result = service.offboard(
                1001, "admin-1", new InsuranceAssignmentRequest.Offboard("emp-from", "END", null, null));

        assertEquals(1, result.affectedCount());
        assertEquals(0, result.transferredCount());
        assertEquals(1, result.endedCount());
        verify(jdbc, never()).update(contains("INSERT INTO rehealth_insurance_user_assignment"), any(Object[].class));
        verify(jdbc, times(1)).update(contains("UPDATE rehealth_insurance_user_assignment"), any(Object[].class));
    }

    @Test
    void expireTemporaryAssignmentsClosesOverdueRowsIdempotentlyInRealSqlDatabase() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:temp-expiry-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        JdbcTemplate h2 = new JdbcTemplate(dataSource);
        h2.execute("""
                CREATE TABLE rehealth_insurance_enrollment (
                    id VARCHAR(64) PRIMARY KEY,
                    tenant_id INT NOT NULL,
                    project_id VARCHAR(64) NOT NULL,
                    subject_ref CHAR(64) NOT NULL,
                    rehealth_user_id VARCHAR(64) NOT NULL,
                    enrollment_status VARCHAR(32) NOT NULL
                )
                """);
        h2.execute("""
                CREATE TABLE rehealth_insurance_user_assignment (
                    id VARCHAR(64) PRIMARY KEY,
                    tenant_id INT NOT NULL,
                    enrollment_id VARCHAR(64) NOT NULL,
                    employee_id VARCHAR(64) NOT NULL,
                    role_type VARCHAR(32) NOT NULL,
                    start_time TIMESTAMP(3) NOT NULL,
                    end_time TIMESTAMP(3) NULL,
                    status VARCHAR(16) NOT NULL,
                    start_time_source VARCHAR(16) NOT NULL,
                    change_reason VARCHAR(64) NOT NULL,
                    operator_id VARCHAR(64) NULL,
                    created_at TIMESTAMP(3) NOT NULL
                )
                """);
        h2.execute("""
                CREATE TABLE rehealth_insurance_assignment_change_log (
                    id VARCHAR(64) PRIMARY KEY,
                    tenant_id INT NOT NULL,
                    enrollment_id VARCHAR(64) NOT NULL,
                    assignment_id VARCHAR(64) NULL,
                    change_type VARCHAR(32) NOT NULL,
                    before_json LONGTEXT NULL,
                    after_json LONGTEXT NULL,
                    reason VARCHAR(64) NOT NULL,
                    operator_id VARCHAR(64) NULL,
                    created_at TIMESTAMP(3) NOT NULL
                )
                """);
        LocalDateTime now = LocalDateTime.of(2026, 8, 28, 12, 0);
        h2.update("INSERT INTO rehealth_insurance_enrollment VALUES ('enr-1', 1001, 'proj-1', ?, 'user-1', 'active')", SUBJECT_REF);
        h2.update("""
                INSERT INTO rehealth_insurance_user_assignment VALUES
                ('asg-expired-temp', 1001, 'enr-1', 'emp-temp', 'TEMPORARY', ?, ?, 'active', 'system', 'assign', 'mgr-1', ?),
                ('asg-future-temp', 1001, 'enr-1', 'emp-temp-2', 'TEMPORARY', ?, ?, 'active', 'system', 'assign', 'mgr-1', ?),
                ('asg-open-primary', 1001, 'enr-1', 'emp-primary', 'PRIMARY', ?, NULL, 'active', 'system', 'assign', 'mgr-1', ?)
                """,
                Timestamp.valueOf(now.minusDays(2)), Timestamp.valueOf(now.minusMinutes(1)), Timestamp.valueOf(now.minusDays(2)),
                Timestamp.valueOf(now.minusDays(1)), Timestamp.valueOf(now.plusHours(4)), Timestamp.valueOf(now.minusDays(1)),
                Timestamp.valueOf(now.minusDays(5)), Timestamp.valueOf(now.minusDays(5)));

        InsuranceAssignmentService realSqlService = new InsuranceAssignmentService(h2, auditMapper);
        int firstClosed = realSqlService.expireTemporaryAssignments(now);
        int secondClosed = realSqlService.expireTemporaryAssignments(now);

        assertEquals(1, firstClosed);
        assertEquals(0, secondClosed);
        assertEquals("ended", h2.queryForObject(
                "SELECT status FROM rehealth_insurance_user_assignment WHERE id = 'asg-expired-temp'", String.class));
        assertEquals("EXPIRE", h2.queryForObject(
                "SELECT change_reason FROM rehealth_insurance_user_assignment WHERE id = 'asg-expired-temp'", String.class));
        assertEquals("active", h2.queryForObject(
                "SELECT status FROM rehealth_insurance_user_assignment WHERE id = 'asg-future-temp'", String.class));
        assertEquals("active", h2.queryForObject(
                "SELECT status FROM rehealth_insurance_user_assignment WHERE id = 'asg-open-primary'", String.class));
        assertEquals(1, h2.queryForObject(
                "SELECT COUNT(*) FROM rehealth_insurance_assignment_change_log WHERE assignment_id = 'asg-expired-temp' AND change_type = 'EXPIRE' AND operator_id = 'system:expiry-job'",
                Integer.class));
    }

    @Test
    void schedulerSwallowsExceptionsAndNeverBreaksSchedulingThread() {
        InsuranceAssignmentService failingService = mock(InsuranceAssignmentService.class);
        when(failingService.expireTemporaryAssignments(any(LocalDateTime.class)))
                .thenThrow(new RuntimeException("simulated db outage"));
        InsuranceAssignmentExpiryScheduler scheduler = new InsuranceAssignmentExpiryScheduler(failingService);

        scheduler.expireOverdueTemporaryAssignments();
        verify(failingService).expireTemporaryAssignments(any(LocalDateTime.class));
    }
}
