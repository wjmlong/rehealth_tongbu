package org.jeecg.modules.rehealth.insurance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InsuranceRiskServiceTest {
    private static final String SUBJECT_ONE = "1111111111111111111111111111111111111111111111111111111111111111";
    private static final String SUBJECT_TWO = "2222222222222222222222222222222222222222222222222222222222222222";
    private static final String MISSING_SUBJECT = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff";
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void scopeIsUnavailableUnlessTheExplicitDevFlagIsEnabled() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, false, "development");

        InsuranceApiException error = assertThrows(
                InsuranceApiException.class,
                () -> service.dashboard(1000)
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.status());
        verify(repository, never()).dashboard(1000);
    }

    @Test
    void dashboardExposesOnlyVerifiedRiskAndMarksUnsupportedMetricsNotConnected() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        InsuranceBusinessRepository businessRepository = mock(InsuranceBusinessRepository.class);
        Timestamp evaluatedAt = Timestamp.from(Instant.parse("2026-08-11T06:00:00Z"));
        when(repository.dashboard(1000)).thenReturn(new InsuranceRiskRepository.DashboardSnapshot(
                9, 5, 2, 2, 1, 3, 1, evaluatedAt
        ));
        when(businessRepository.tenant(1000)).thenReturn(new InsuranceRiskRepository.BusinessSnapshot(
                3, 4, 2, new BigDecimal("100.00"), new BigDecimal("25.00"), 1, evaluatedAt
        ));
        InsuranceRiskService service = new InsuranceRiskService(repository, businessRepository, objectMapper, true, "development");

        InsuranceRiskResponse.Dashboard dashboard = service.dashboard(1000);

        assertEquals(InsuranceRiskService.RESPONSIBILITY_SCOPE_MODE, dashboard.scopeMode());
        assertEquals(9, dashboard.totalInsured());
        assertEquals(5, dashboard.assessedInsured());
        assertEquals(2, dashboard.syntheticInsured());
        assertEquals(2, dashboard.unassessedInsured());
        assertEquals(1, dashboard.riskDistribution().high());
        assertEquals("2026-08-11T06:00:00Z", dashboard.latestEvaluatedAt());
        assertEquals("not_connected", dashboard.claims().status());
        assertNull(dashboard.claims().value());
        assertEquals("not_connected", dashboard.savings().status());
        assertEquals("not_connected", dashboard.psm().status());
        assertEquals("not_connected", dashboard.rwe().status());
        assertEquals(3, dashboard.businessSummary().activePolicies());
        assertEquals(new BigDecimal("25.00"), dashboard.businessSummary().paidAmount());
    }

    @Test
    void developmentScopeFailsClosedOutsideDevelopmentEvenWhenFlagIsTrue() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "staging");

        InsuranceApiException error = assertThrows(
                InsuranceApiException.class,
                () -> service.dashboard(1000)
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.status());
        verify(repository, never()).dashboard(1000);
    }

    @Test
    void protectedRuntimeUsesExistingTenantAndAssignmentScopesForDashboardListAndDetail() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        var team = new InsuranceAssignmentScope("manager-1", InsuranceAssignmentScope.MODE_TEAM);
        when(repository.dashboard(1000, team)).thenReturn(new InsuranceRiskRepository.DashboardSnapshot(
                2, 1, 0, 1, 1, 0, 0, null));
        when(repository.subjects(1000, team, 1, 20, null, null))
                .thenReturn(new InsuranceRiskRepository.SubjectPage(0, List.of()));
        when(repository.subject(1000, team, SUBJECT_ONE)).thenReturn(java.util.Optional.empty());

        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, false, "production");
        assertEquals(2, service.dashboard(1000, team).totalInsured());
        service.insureds(1000, team, 1, 20, null, null);
        InsuranceApiException error = assertThrows(InsuranceApiException.class,
                () -> service.insured(1000, team, SUBJECT_ONE));
        assertEquals(HttpStatus.NOT_FOUND, error.status());
        verify(repository).subjects(1000, team, 1, 20, null, null);
        verify(repository).subject(1000, team, SUBJECT_ONE);
    }

    @Test
    void latestMockRiskIsSyntheticAndNeverLeaksItsScoreLevelOrFactors() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        Timestamp evaluatedAt = Timestamp.from(Instant.parse("2026-08-11T06:00:00Z"));
        InsuranceRiskRepository.SubjectSnapshot synthetic = snapshot(
                SUBJECT_ONE,
                "张三丰",
                true,
                0.91,
                "high",
                evaluatedAt,
                "{\"smoking\":0.8}",
                true
        );
        when(repository.subjects(1000, 1, 20, null, null))
                .thenReturn(new InsuranceRiskRepository.SubjectPage(1, List.of(synthetic)));
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceRiskResponse.Subject subject = service.insureds(1000, 1, 20, null, null).records().get(0);

        assertEquals("张三丰", subject.displayName());
        assertEquals("synthetic", subject.risk().status());
        assertNull(subject.risk().score());
        assertNull(subject.risk().level());
        assertNull(subject.risk().positiveFactors());
        assertEquals("not_available", subject.intervention().status());
        assertNull(subject.intervention().summary());
    }

    @Test
    void verifiedRiskReturnsOnlyPositiveFactorsInDescendingOrder() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        Timestamp evaluatedAt = Timestamp.from(Instant.parse("2026-08-11T06:00:00Z"));
        InsuranceRiskRepository.SubjectSnapshot assessed = snapshot(
                SUBJECT_TWO,
                null,
                false,
                0.61,
                "moderate",
                evaluatedAt,
                "{\"age\":0.2,\"smoking\":-0.5,\"bmi\":0.4}",
                false
        );
        when(repository.subject(1000, SUBJECT_TWO)).thenReturn(Optional.of(assessed));
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceRiskResponse.Subject subject = service.insured(1000, SUBJECT_TWO).subject();

        assertEquals("未命名受保人", subject.displayName());
        assertEquals("assessed", subject.risk().status());
        assertEquals(0.61, subject.risk().score());
        assertEquals("medium", subject.risk().level());
        assertEquals(List.of("bmi", "age"), subject.risk().positiveFactors().stream()
                .map(InsuranceRiskResponse.PositiveFactor::key)
                .toList());
        assertEquals("available", subject.intervention().status());
        assertNull(subject.intervention().summary());
        assertEquals(0, subject.business().activePolicies());
    }

    @Test
    void missingTenantSubjectReturnsTrueNotFoundSemantics() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        when(repository.subject(1000, MISSING_SUBJECT)).thenReturn(Optional.empty());
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceApiException error = assertThrows(
                InsuranceApiException.class,
                () -> service.insured(1000, MISSING_SUBJECT)
        );

        assertEquals(HttpStatus.NOT_FOUND, error.status());
    }

    @Test
    void rawInternalUserIdCannotBeUsedAsAnInsurerSubjectReference() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceApiException error = assertThrows(
                InsuranceApiException.class,
                () -> service.insured(1000, "internal-user-id")
        );

        assertEquals(HttpStatus.BAD_REQUEST, error.status());
        verify(repository, never()).subject(1000, "internal-user-id");
    }

    @Test
    void databaseFailureBecomesServiceUnavailableWithoutReturningEmptyData() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        when(repository.dashboard(1000)).thenThrow(new DataAccessResourceFailureException("down"));
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceApiException error = assertThrows(
                InsuranceApiException.class,
                () -> service.dashboard(1000)
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.status());
    }

    @Test
    void memberFiltersAreNormalizedAndAppliedInsideTheResponsibilityScope() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        when(repository.subjects(1000, "manager-1", 2, 20, "张", "high", "代理人渠道", 40, 59))
                .thenReturn(new InsuranceRiskRepository.SubjectPage(0, List.of()));
        when(repository.filterOptions(1000, "manager-1"))
                .thenReturn(new InsuranceRiskRepository.FilterOptions(List.of("代理人渠道", "团险渠道"), 18, 76));
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceRiskResponse.InsuredPage page = service.insureds(
                1000, "manager-1", 2, 20, " 张 ", "HIGH", " 代理人渠道 ", 40, 59);
        InsuranceRiskResponse.InsuredFilterOptions options = service.filterOptions(1000, "manager-1");

        assertEquals(0, page.total());
        assertEquals(List.of("代理人渠道", "团险渠道"), options.channels());
        assertEquals(18, options.minAge());
        assertEquals(76, options.maxAge());
        verify(repository).subjects(1000, "manager-1", 2, 20, "张", "high", "代理人渠道", 40, 59);
    }

    @Test
    void invalidAgeRangeIsRejectedBeforeQueryingTheRepository() {
        InsuranceRiskRepository repository = mock(InsuranceRiskRepository.class);
        InsuranceRiskService service = new InsuranceRiskService(repository, objectMapper, true, "development");

        InsuranceApiException error = assertThrows(InsuranceApiException.class,
                () -> service.insureds(1000, "manager-1", 1, 20, null, null, null, 70, 40));

        assertEquals(HttpStatus.BAD_REQUEST, error.status());
    }

    private InsuranceRiskRepository.SubjectSnapshot snapshot(
            String subjectId,
            String name,
            Boolean riskMock,
            Double riskScore,
            String riskLevel,
            Timestamp evaluatedAt,
            String contributionJson,
            Boolean interventionMock
    ) {
        return new InsuranceRiskRepository.SubjectSnapshot(
                subjectId,
                name,
                42,
                "female",
                new BigDecimal("23.40"),
                riskMock,
                riskScore,
                riskLevel,
                "model-v1",
                evaluatedAt,
                contributionJson,
                interventionMock,
                "walk daily",
                evaluatedAt
        );
    }
}
