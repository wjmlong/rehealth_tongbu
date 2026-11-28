package org.jeecg.modules.rehealth.insurance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.DriverManager;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "p0.mysql.port", matches = "[0-9]+")
class InsuranceWorkbenchMysqlIT {
    private static long selects(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SHOW SESSION STATUS LIKE 'Com_select'", (rs, index) -> rs.getLong(2));
    }

    @Test
    void viewsPageAfterScopeAndFilterWithConstantSelects() throws Exception {
        String url = "jdbc:mysql://127.0.0.1:" + System.getProperty("p0.mysql.port")
                + "/p0_test?useSSL=false&allowPublicKeyRetrieval=true";
        try (var conn = DriverManager.getConnection(url, "fixture", "fixture_only")) {
            conn.setAutoCommit(false);
            try {
                var jdbc = new JdbcTemplate(new SingleConnectionDataSource(conn, true));
                var service = new InsuranceInterventionWorkbenchService(jdbc, new ObjectMapper());
                var expected = new ArrayList<String>();
                for (int i=0; i<14; i++) {
                    String ref = "%064d".formatted(i);
                    int tenant = i==12 ? 902 : 901;
                    String employee = i==13 ? "other" : "manager";
                    jdbc.update("""
                        INSERT INTO rehealth_insurance_subject
                        (id,tenant_id,subject_ref,rehealth_user_id,consent_status,created_at,updated_at)
                        VALUES (?,?,?,?,'granted',NOW(),NOW())
                        """, "s"+i,tenant,ref,"u"+i);
                    jdbc.update("""
                        INSERT INTO rehealth_insurance_enrollment
                        (id,tenant_id,project_id,subject_ref,rehealth_user_id,enrollment_status,consent_status,created_at,updated_at)
                        VALUES (?,?,'project',?,?,'active','granted',NOW(),NOW())
                        """, "e"+i,tenant,ref,"u"+i);
                    jdbc.update("""
                        INSERT INTO rehealth_insurance_user_assignment
                        (id,tenant_id,enrollment_id,employee_id,start_time,created_at)
                        VALUES (?,?,?,?,NOW(),NOW())
                        """, "a"+i,tenant,"e"+i,employee);
                    if (i<12) expected.add(ref);
                    if (i==2 || i==11) {
                        long before = selects(jdbc);
                        // Original subjects() sequence, using its unchanged detail readers.
                        var baseline = service.identities(901,"manager",null,Integer.MAX_VALUE,0).stream()
                                .map(id -> service.summary(901,id)).toList();
                        long baselineCalls = selects(jdbc)-before;
                        before = selects(jdbc);
                        var page = service.subjects(901,"manager",1,3,null,"pending_review");
                        long pageCalls = selects(jdbc)-before;
                        assertEquals(baseline.size(),page.total());
                        assertEquals(baseline.subList(0,3),page.records());
                        assertEquals(1,pageCalls);
                        System.out.printf("workbench subjects=%d baseline_selects=%d page_selects=%d%n",
                                baseline.size(),baselineCalls,pageCalls);
                    }
                }
                var actual = new ArrayList<String>();
                for (int page=1; page<=5; page++) {
                    var result = service.subjects(901,"manager",page,3,null,null);
                    assertEquals(12,result.total());
                    result.records().forEach(row -> actual.add(row.subjectId()));
                }
                assertEquals(expected,actual);
                String subject = expected.get(0);
                jdbc.update("""
                        INSERT INTO rehealth_care_plan
                        (id,tenant_id,owner_type,owner_org_ref,subject_ref,rehealth_user_id,created_by,updated_by,created_at,updated_at)
                        VALUES ('plan',901,'insurance','org',?,'u0','manager','manager',NOW(),NOW())
                        """, subject);
                jdbc.update("""
                        INSERT INTO rehealth_care_plan_execution
                        (id,tenant_id,occurrence_id,plan_id,revision_id,plan_item_id,logical_item_id,subject_ref,
                         feedback_type,score_value,occurred_at,source_record_id,created_at)
                        VALUES ('execution',901,'occ','plan','rev','item','logical',?,'completed',1,NOW(),'same',NOW())
                        """, subject);
                for (String source : java.util.List.of("same", "old-only")) {
                    jdbc.update("""
                            INSERT INTO rehealth_insurance_intervention_feedback
                            (id,tenant_id,binding_id,subject_ref,feedback_type,occurred_at,source_record_id,created_at)
                            VALUES (?,901,'legacy-binding',?,'self_report',NOW()-INTERVAL 1 DAY,?,NOW())
                            """, source,subject,source);
                }
                assertEquals(java.util.List.of("execution","old-only"),
                        service.feedback(901,subject,"u0").stream().map(row -> row.id()).toList());
                assertTrue(service.feedback(902,subject,"u0").isEmpty());
                assertEquals(12,service.dashboard(901,"manager").pendingReview());
                assertEquals(0,service.subjects(901,"manager",1,3,null,"improved").total());
                assertEquals(0,service.subjects(901,"manager",1,3,"no match",null).total());
                jdbc.update("""
                        INSERT INTO rehealth_patient_profile(id,user_id,name,created_at,updated_at)
                        VALUES ('p5','u5','fixture person',NOW(),NOW())
                        """);
                jdbc.update("""
                        INSERT INTO rehealth_cvd_feature_vector
                        (id,user_id,request_id,feature_schema_version,feature_json,payload_json,created_at)
                        VALUES ('v5','u5','req5','v1','{}','{}',NOW())
                        """);
                jdbc.update("""
                        INSERT INTO rehealth_cvd_risk_result
                        (id,feature_vector_id,user_id,request_id,feature_schema_version,model_version,
                         risk_score,risk_level,is_mock,response_json,evaluated_at,created_at)
                        VALUES ('r5','v5','u5','req','v1','fixture',0.72,'high',0,'{}',NOW(),NOW())
                        """);
                var filtered = service.subjects(901,"manager",1,3,"fixture","pending_action");
                assertEquals(1,filtered.total());
                assertEquals(expected.get(5),filtered.records().get(0).subjectId());
                assertEquals(0.72,filtered.records().get(0).riskScore());
                assertEquals(expected.get(5),service.subjects(901,"manager",1,3,null,null).records().get(0).subjectId());
                jdbc.update("UPDATE rehealth_insurance_enrollment SET consent_status='revoked' WHERE id='e5'");
                assertEquals(11,service.subjects(901,"manager",1,3,null,null).total());
                assertEquals(0,service.subjects(901,"manager",1,3,"fixture",null).total());
            } finally {
                conn.rollback();
            }
        }
    }
}
