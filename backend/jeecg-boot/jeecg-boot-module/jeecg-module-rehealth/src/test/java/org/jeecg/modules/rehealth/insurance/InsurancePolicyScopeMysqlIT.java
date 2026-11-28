package org.jeecg.modules.rehealth.insurance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.DriverManager;
import static org.junit.jupiter.api.Assertions.*;

/** Loopback-only disposable MySQL fixture with the software schema and assignment/policy migrations. */
@EnabledIfSystemProperty(named = "p0.mysql.port", matches = "[0-9]+")
class InsurancePolicyScopeMysqlIT {
    @Test
    void dashboardListAndDetailSharePolicyAndEmployeeScope() throws Exception {
        var url = "jdbc:mysql://127.0.0.1:" + System.getProperty("p0.mysql.port")
                + "/p0_test?useSSL=false&allowPublicKeyRetrieval=true";
        try (var conn = DriverManager.getConnection(url, "fixture", "fixture_only")) {
            conn.setAutoCommit(false);
            try {
                var jdbc = new JdbcTemplate(new SingleConnectionDataSource(conn, true));
                String ref = "a".repeat(64);
                jdbc.update("INSERT INTO sys_tenant (id,status,del_flag) VALUES (901,1,0),(902,1,0)");
                jdbc.update("INSERT INTO sys_user (id,status,del_flag) VALUES ('p0-user',1,0)");
                jdbc.update("INSERT INTO rehealth_patient_profile (id,user_id,created_at,updated_at) VALUES ('p0-profile','p0-user',NOW(),NOW())");
                jdbc.update("""
                        INSERT INTO rehealth_insurance_subject
                        (id,tenant_id,subject_ref,rehealth_user_id,consent_status,created_at,updated_at)
                        VALUES ('s1',901,?,'p0-user','granted',NOW(),NOW()),('s2',902,?,'p0-user','granted',NOW(),NOW())
                        """, ref, ref);
                jdbc.update("""
                        INSERT INTO rehealth_insurance_policy
                        (id,tenant_id,policy_no,insured_subject_ref,policy_type,source_system,created_at,updated_at)
                        VALUES ('p1',901,'shared-number',?,'health','test',NOW(),NOW())
                        """, ref);
                jdbc.update("""
                        INSERT INTO rehealth_insurance_policy_link (id,tenant_id,policy_no,subject_ref,created_at)
                        VALUES ('l1',901,'shared-number',?,NOW()),('l2',902,'shared-number',?,NOW())
                        """,ref,ref);
                jdbc.update("""
                        INSERT INTO rehealth_insurance_enrollment
                        (id,tenant_id,project_id,subject_ref,rehealth_user_id,enrollment_status,consent_status,created_at,updated_at)
                        VALUES ('e1',901,'project',?,'p0-user','active','pending',NOW(),NOW())
                        """,ref);
                jdbc.update("""
                        INSERT INTO rehealth_insurance_user_assignment
                        (id,tenant_id,enrollment_id,employee_id,start_time,created_at)
                        VALUES ('a1',901,'e1','employee',NOW(),NOW())
                        """);
                var repository = new JdbcInsuranceRiskRepository(jdbc, false, "production");
                assertEquals(1, repository.dashboard(901, "employee").totalInsured());
                assertEquals(1, repository.subjects(901, "employee", 1, 10, null, null).total());
                assertTrue(repository.subject(901, "employee", ref).isPresent());
                assertTrue(repository.subject(901, "another-employee", ref).isEmpty());
                assertEquals(0, repository.dashboard(902).totalInsured());
                assertTrue(repository.subject(902, ref).isEmpty());
                jdbc.update("UPDATE rehealth_insurance_enrollment SET enrollment_status='ended' WHERE id='e1'");
                assertTrue(repository.subject(901, "employee", ref).isEmpty());
                jdbc.update("UPDATE rehealth_insurance_policy SET expires_on = CURRENT_DATE - INTERVAL 1 DAY WHERE id='p1'");
                assertEquals(0, repository.subjects(901, 1, 10, null, null).total());
                jdbc.update("UPDATE rehealth_insurance_policy SET expires_on=NULL WHERE id='p1'");
                jdbc.update("UPDATE rehealth_insurance_subject SET consent_status='revoked' WHERE id='s1'");
                assertEquals(0, repository.dashboard(901).totalInsured());
            } finally {
                conn.rollback();
            }
        }
    }
}
