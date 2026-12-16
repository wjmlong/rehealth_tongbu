package org.jeecg.modules.rehealth.insurance;

import java.util.List;

/**
 * Request payloads for the insurance user service assignment API.
 */
//update-begin---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】新增服务关系请求对象-----------
public final class InsuranceAssignmentRequest {
    private InsuranceAssignmentRequest() {
    }

    /** Claim an enrolled user as the current employee by phone or enrollment id. */
    public record Claim(String phone, String enrollmentId, String roleType, String endTime) {
        public Claim(String phone, String enrollmentId, String roleType) {
            this(phone, enrollmentId, roleType, null);
        }
    }

    /** Transfer one or more enrollments from one employee to another. */
    public record Transfer(
            List<String> enrollmentIds,
            String fromEmployeeId,
            String toEmployeeId,
            String roleType,
            String reason
    ) {
    }

    /** Batch-transfer or end all active assignments owned by an offboarding employee. */
    public record Offboard(
            String fromEmployeeId,
            String action,
            String toEmployeeId,
            String reason
    ) {
    }

    /** End a single active assignment. */
    public record End(String reason) {
    }

    /** Enroll one or more registered APP users into the tenant by phone. */
    public record Enroll(List<String> phones, String projectId) {
    }

    /** Generate a one-time invite code (optional phone restriction and TTL in minutes). */
    public record InviteCode(String phone, Integer expiresInMinutes) {
    }

    /** Mobile invite-code redemption request. */
    public record RedeemInviteCode(String inviteCode, Boolean replaceExisting) {
    }

    /** Employee QR scan flow. */
    public record Scan(String employeeCode, String tenantId) {
    }
}
//update-end---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】新增服务关系请求对象-----------
