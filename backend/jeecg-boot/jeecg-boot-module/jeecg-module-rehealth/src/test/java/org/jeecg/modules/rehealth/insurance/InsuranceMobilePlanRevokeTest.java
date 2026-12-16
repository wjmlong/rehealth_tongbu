package org.jeecg.modules.rehealth.insurance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.jeecg.common.api.vo.Result;
import org.jeecg.common.system.vo.LoginUser;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceAuditEventEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceConsentRecordEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePlanBindingEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePolicyEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePolicyLinkEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceSubjectEntity;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceAuditEventMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceConsentRecordMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceInterventionFeedbackMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePlanBindingMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePolicyLinkMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePolicyMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceSubjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InsuranceMobilePlanRevokeTest {
    private final InsuranceSubjectMapper subjects = mock(InsuranceSubjectMapper.class);
    private final InsurancePolicyMapper policies = mock(InsurancePolicyMapper.class);
    private final InsurancePolicyLinkMapper links = mock(InsurancePolicyLinkMapper.class);
    private final InsuranceConsentRecordMapper consents = mock(InsuranceConsentRecordMapper.class);
    private final InsurancePlanBindingMapper bindings = mock(InsurancePlanBindingMapper.class);
    private final InsuranceInterventionFeedbackMapper feedback = mock(InsuranceInterventionFeedbackMapper.class);
    private final InsuranceAuditEventMapper audits = mock(InsuranceAuditEventMapper.class);
    private final InsuranceMobilePlanService service = new InsuranceMobilePlanService(
            subjects, policies, links, consents, bindings, feedback, new ObjectMapper(), null, audits
    );

    @AfterEach
    void clearSubject() {
        ThreadContext.unbindSubject();
    }

    @Test
    void revokeTerminatesBindingWritesConsentRevokedAtSyncsSubjectAndLogsAudit() {
        InsurancePlanBindingEntity binding = activeBinding("binding-1", 1001, "subject-1", "consent-1", "PLAN-1");
        InsuranceSubjectEntity subject = subject("sub-row-1", 1001, "subject-1", "app-user-1", "granted");
        InsuranceConsentRecordEntity consent = consent("consent-1", 1001, "subject-1", "granted", null);
        when(bindings.selectById("binding-1")).thenReturn(binding);
        when(subjects.selectOne(any())).thenReturn(subject);
        when(consents.selectOne(any())).thenReturn(consent);
        when(bindings.selectCount(any())).thenReturn(0L);

        InsuranceMobilePlanRevokeResponse response = service.revoke(
                "app-user-1", "binding-1", new InsuranceMobilePlanRequest.Revoke("不再参与")
        );

        assertEquals(1001, response.tenantId());
        assertEquals("binding-1", response.bindingId());
        assertEquals("PLAN-1", response.planId());
        assertEquals("unbound", response.status());
        assertNotNull(response.consentRevokedAt());
        assertNotNull(response.unboundAt());
        assertFalse(response.idempotentReplay());

        assertEquals("unbound", binding.getStatus());
        assertNotNull(binding.getUnboundAt());
        assertEquals("revoked", consent.getStatus());
        assertNotNull(consent.getRevokedAt());
        assertEquals("revoked", subject.getConsentStatus());

        verify(bindings).updateById(binding);
        verify(consents).updateById(consent);
        verify(subjects).updateById(subject);
        verify(subjects).revokeEnrollmentConsent(eq(1001), eq("subject-1"), any(LocalDateTime.class));

        ArgumentCaptor<InsuranceAuditEventEntity> auditCaptor = ArgumentCaptor.forClass(InsuranceAuditEventEntity.class);
        verify(audits).insert(auditCaptor.capture());
        assertEquals(1001, auditCaptor.getValue().getTenantId());
        assertEquals("app-user-1", auditCaptor.getValue().getActorUserId());
        assertEquals("consent.revoke", auditCaptor.getValue().getAction());
        assertEquals("insurance_plan_binding", auditCaptor.getValue().getResourceType());
        assertEquals("binding-1", auditCaptor.getValue().getResourceId());
    }

    @Test
    void revokedBindingIsExcludedFromActiveAndCurrentAndCanBeRebound() {
        InsurancePlanBindingEntity binding = activeBinding("binding-1", 1001, "subject-1", "consent-1", "PLAN-1");
        InsuranceSubjectEntity subject = subject("sub-row-1", 1001, "subject-1", "app-user-1", "granted");
        InsuranceConsentRecordEntity consent = consent("consent-1", 1001, "subject-1", "granted", null);
        InsurancePolicyEntity policy = new InsurancePolicyEntity();
        policy.setId("policy-1");
        policy.setTenantId(1001);
        policy.setPolicyNo("POL-001");
        policy.setStatus("active");
        policy.setDefaultPlanId("PLAN-1");
        InsurancePolicyLinkEntity link = new InsurancePolicyLinkEntity();
        link.setTenantId(1001);
        link.setPolicyNo("POL-001");
        link.setSubjectRef("subject-1");
        link.setStatus("assigned");

        when(bindings.selectById("binding-1")).thenReturn(binding);
        when(subjects.selectOne(any())).thenReturn(subject);
        when(subjects.selectList(any())).thenReturn(List.of(subject));
        when(subjects.countActiveTenant(1001)).thenReturn(1);
        when(consents.selectOne(any())).thenReturn(consent);
        when(bindings.selectCount(any())).thenReturn(0L);
        when(links.selectOne(any())).thenReturn(link);
        when(policies.selectOne(any())).thenReturn(policy);

        service.revoke("app-user-1", "binding-1", null);

        // Once unbound and consent revoked, active() returns empty and current() rejects.
        when(bindings.selectList(any())).thenReturn(List.of());
        when(bindings.selectOne(any())).thenReturn(null);
        assertTrue(service.active("app-user-1").isEmpty());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(InsuranceApiException.class, () -> service.current("app-user-1", "1001")).status());

        // User can later consent again and re-bind the same policy/plan cleanly.
        when(bindings.selectOne(any())).thenReturn(binding);
        InsuranceMobilePlanResponse rebound = service.bind("app-user-1", new InsuranceMobilePlanRequest.Bind(
                "1001", "POL-001", "PLAN-1", "v1.0", null, "app_consent_checkbox", null, "rebind-1", Map.of()
        ));
        assertEquals("active", rebound.status());
        assertEquals("granted", consent.getStatus());
        assertNull(consent.getRevokedAt());
        assertNull(binding.getUnboundAt());
        assertEquals("granted", subject.getConsentStatus());
        verify(subjects).grantEnrollmentConsent(eq(1001), eq("subject-1"), eq("v1.0"), any(), any());
    }

    @Test
    void repeatedRevokeIsIdempotentWithoutDuplicateWrites() {
        LocalDateTime priorTime = LocalDateTime.of(2026, 8, 28, 10, 0);
        InsurancePlanBindingEntity binding = activeBinding("binding-1", 1001, "subject-1", "consent-1", "PLAN-1");
        binding.setStatus("unbound");
        binding.setUnboundAt(priorTime);
        InsuranceSubjectEntity subject = subject("sub-row-1", 1001, "subject-1", "app-user-1", "revoked");
        InsuranceConsentRecordEntity consent = consent("consent-1", 1001, "subject-1", "revoked", priorTime);

        when(bindings.selectById("binding-1")).thenReturn(binding);
        when(subjects.selectOne(any())).thenReturn(subject);
        when(consents.selectOne(any())).thenReturn(consent);

        InsuranceMobilePlanRevokeResponse replay = service.revoke("app-user-1", "binding-1", null);

        assertEquals("unbound", replay.status());
        assertEquals(priorTime, replay.consentRevokedAt());
        assertEquals(priorTime, replay.unboundAt());
        assertTrue(replay.idempotentReplay());
        verify(bindings, never()).updateById(any(InsurancePlanBindingEntity.class));
        verify(consents, never()).updateById(any(InsuranceConsentRecordEntity.class));
        verify(subjects, never()).updateById(any(InsuranceSubjectEntity.class));
        verifyNoInteractions(audits);
    }

    @Test
    void revokeRejectsCrossUserAccessAndMissingBinding() {
        InsurancePlanBindingEntity binding = activeBinding("binding-1", 1001, "subject-owner", "consent-1", "PLAN-1");
        when(bindings.selectById("binding-1")).thenReturn(binding);
        when(subjects.selectOne(any())).thenReturn(null);

        InsuranceApiException forbidden = assertThrows(
                InsuranceApiException.class,
                () -> service.revoke("attacker-user", "binding-1", new InsuranceMobilePlanRequest.Revoke("probe"))
        );
        assertEquals(HttpStatus.FORBIDDEN, forbidden.status());
        verify(bindings, never()).updateById(any(InsurancePlanBindingEntity.class));
        verifyNoInteractions(consents, audits);

        when(bindings.selectById("missing-binding")).thenReturn(null);
        InsuranceApiException notFound = assertThrows(
                InsuranceApiException.class,
                () -> service.revoke("app-user-1", "missing-binding", null)
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.status());
    }

    @Test
    void revokeKeepsSharedConsentActiveWhenAnotherBindingInSameTenantRemainsActive() {
        InsurancePlanBindingEntity binding = activeBinding("binding-1", 1001, "subject-1", "consent-1", "PLAN-1");
        InsuranceSubjectEntity subject = subject("sub-row-1", 1001, "subject-1", "app-user-1", "granted");
        InsuranceConsentRecordEntity consent = consent("consent-1", 1001, "subject-1", "granted", null);

        when(bindings.selectById("binding-1")).thenReturn(binding);
        when(subjects.selectOne(any())).thenReturn(subject);
        when(consents.selectOne(any())).thenReturn(consent);
        when(bindings.selectCount(any())).thenReturn(1L);

        InsuranceMobilePlanRevokeResponse response = service.revoke("app-user-1", "binding-1", null);

        assertEquals("unbound", response.status());
        assertNull(response.consentRevokedAt());
        assertFalse(response.idempotentReplay());
        assertEquals("granted", consent.getStatus());
        assertEquals("granted", subject.getConsentStatus());
        verify(bindings).updateById(binding);
        verify(consents, never()).updateById(any(InsuranceConsentRecordEntity.class));
        verify(subjects, never()).updateById(any(InsuranceSubjectEntity.class));
        verify(audits).insert(any(InsuranceAuditEventEntity.class));
    }

    @Test
    void controllerExposesPostRevokeRouteAndMapsServiceErrors() throws Exception {
        RequestMapping classMapping = InsuranceMobilePlanController.class.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping);
        assertEquals("/rehealth/mobile/insurance", classMapping.value()[0]);

        Method revokeMethod = InsuranceMobilePlanController.class.getMethod(
                "revoke", String.class, InsuranceMobilePlanRequest.Revoke.class
        );
        PostMapping postMapping = revokeMethod.getAnnotation(PostMapping.class);
        assertNotNull(postMapping);
        assertEquals("/plans/{bindingId}/revoke", postMapping.value()[0]);

        InsuranceMobilePlanService mockService = mock(InsuranceMobilePlanService.class);
        InsuranceMobilePlanController controller = new InsuranceMobilePlanController(
                mockService, mock(InsuranceMobileCarePlanService.class)
        );
        Subject shiroSubject = mock(Subject.class);
        when(shiroSubject.getPrincipal()).thenReturn(new LoginUser().setId("app-user-1"));
        ThreadContext.bind(shiroSubject);

        LocalDateTime now = LocalDateTime.of(2026, 12, 16, 10, 0);
        when(mockService.revoke("app-user-1", "binding-1", null))
                .thenReturn(new InsuranceMobilePlanRevokeResponse(
                        1001, "binding-1", "PLAN-1", "unbound", now, now, false));

        ResponseEntity<Result<InsuranceMobilePlanRevokeResponse>> ok = controller.revoke("binding-1", null);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertNotNull(ok.getBody());
        assertEquals("unbound", ok.getBody().getResult().status());
        assertEquals("binding-1", ok.getBody().getResult().bindingId());

        when(mockService.revoke("app-user-1", "other-binding", null))
                .thenThrow(InsuranceApiException.forbidden("binding does not belong to the current user"));
        ResponseEntity<Result<InsuranceMobilePlanRevokeResponse>> forbidden = controller.revoke("other-binding", null);
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
    }

    private static InsurancePlanBindingEntity activeBinding(
            String id, int tenantId, String subjectRef, String consentId, String planId
    ) {
        InsurancePlanBindingEntity entity = new InsurancePlanBindingEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setSubjectRef(subjectRef);
        entity.setPolicyId("policy-1");
        entity.setPlanId(planId);
        entity.setConsentId(consentId);
        entity.setStatus("active");
        entity.setBoundAt(LocalDateTime.of(2026, 8, 25, 9, 0));
        return entity;
    }

    private static InsuranceSubjectEntity subject(
            String id, int tenantId, String subjectRef, String userId, String consentStatus
    ) {
        InsuranceSubjectEntity entity = new InsuranceSubjectEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setSubjectRef(subjectRef);
        entity.setRehealthUserId(userId);
        entity.setEnrollmentStatus("active");
        entity.setConsentStatus(consentStatus);
        return entity;
    }

    private static InsuranceConsentRecordEntity consent(
            String id, int tenantId, String subjectRef, String status, LocalDateTime revokedAt
    ) {
        InsuranceConsentRecordEntity entity = new InsuranceConsentRecordEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setSubjectRef(subjectRef);
        entity.setConsentType("insurance_program");
        entity.setConsentVersion("v1.0");
        entity.setStatus(status);
        entity.setGrantedAt(LocalDateTime.of(2026, 8, 25, 9, 0));
        entity.setRevokedAt(revokedAt);
        return entity;
    }
}
