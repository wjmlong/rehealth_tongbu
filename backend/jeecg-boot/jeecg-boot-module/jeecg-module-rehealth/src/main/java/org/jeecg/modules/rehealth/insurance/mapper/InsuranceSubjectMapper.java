package org.jeecg.modules.rehealth.insurance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceSubjectEntity;

import java.time.LocalDateTime;

@Mapper
public interface InsuranceSubjectMapper extends BaseMapper<InsuranceSubjectEntity> {
    @Select("""
            SELECT COUNT(*)
            FROM sys_user_tenant membership
            JOIN sys_user account
              ON account.id = CONVERT(membership.user_id USING utf8mb3) COLLATE utf8mb3_general_ci
            JOIN sys_tenant tenant ON tenant.id = membership.tenant_id
            WHERE membership.tenant_id = #{tenantId}
              AND membership.user_id = #{userId}
              AND membership.status = '1'
              AND account.status = 1
              AND account.del_flag = 0
              AND tenant.status = 1
              AND tenant.del_flag = 0
            """)
    int countActiveMember(@Param("tenantId") int tenantId, @Param("userId") String userId);

    @Select("""
            SELECT COUNT(*) FROM sys_tenant tenant
            WHERE tenant.id = #{tenantId}
              AND tenant.status = 1
              AND tenant.del_flag = 0
            """)
    int countActiveTenant(@Param("tenantId") int tenantId);

    @Update("""
            UPDATE rehealth_insurance_enrollment
            SET consent_status = 'granted',
                consent_version = #{consentVersion},
                consented_at = #{consentedAt},
                updated_at = #{updatedAt}
            WHERE tenant_id = #{tenantId}
              AND subject_ref = #{subjectRef}
              AND enrollment_status = 'active'
            """)
    int grantEnrollmentConsent(
            @Param("tenantId") int tenantId,
            @Param("subjectRef") String subjectRef,
            @Param("consentVersion") String consentVersion,
            @Param("consentedAt") LocalDateTime consentedAt,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE rehealth_insurance_enrollment
            SET consent_status = 'revoked',
                updated_at = #{updatedAt}
            WHERE tenant_id = #{tenantId}
              AND subject_ref = #{subjectRef}
              AND enrollment_status = 'active'
            """)
    int revokeEnrollmentConsent(
            @Param("tenantId") int tenantId,
            @Param("subjectRef") String subjectRef,
            @Param("updatedAt") LocalDateTime updatedAt
    );
}
