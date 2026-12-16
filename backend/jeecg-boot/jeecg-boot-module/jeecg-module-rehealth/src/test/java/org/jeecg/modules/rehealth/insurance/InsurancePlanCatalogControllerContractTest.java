package org.jeecg.modules.rehealth.insurance;

import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.jeecg.common.api.vo.Result;
import org.jeecg.common.system.vo.LoginUser;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePlanCatalogEntity;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePlanCatalogMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InsurancePlanCatalogControllerContractTest {
    private final InsurancePlanCatalogMapper mapper = mock(InsurancePlanCatalogMapper.class);
    private final InsuranceTenantAccessGuard guard = mock(InsuranceTenantAccessGuard.class);
    private final InsurancePlanCatalogController controller = new InsurancePlanCatalogController(mapper, guard);

    @AfterEach
    void clearSubject() {
        ThreadContext.unbindSubject();
    }

    @Test
    void endpointsMountUnderInsuranceV1PlansWithLeastPrivilegePermissions() throws Exception {
        RequestMapping classMapping = InsurancePlanCatalogController.class.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping);
        assertEquals("/rehealth/insurance/v1/plans", classMapping.value()[0]);

        Method listMethod = InsurancePlanCatalogController.class.getMethod("list", String.class, boolean.class);
        assertNotNull(listMethod.getAnnotation(GetMapping.class));
        assertEquals("rehealth:insurance:care-plan:view", listMethod.getAnnotation(RequiresPermissions.class).value()[0]);

        Method createMethod = InsurancePlanCatalogController.class.getMethod(
                "create", String.class, InsurancePlanCatalog.CreateRequest.class);
        assertNotNull(createMethod.getAnnotation(PostMapping.class));
        assertEquals("rehealth:insurance:care-plan:manage", createMethod.getAnnotation(RequiresPermissions.class).value()[0]);

        Method updateMethod = InsurancePlanCatalogController.class.getMethod(
                "update", String.class, String.class, InsurancePlanCatalog.UpdateRequest.class);
        RequestMapping updateMapping = updateMethod.getAnnotation(RequestMapping.class);
        assertNotNull(updateMapping);
        assertEquals("/{planId}", updateMapping.value()[0]);
        assertEquals(List.of(RequestMethod.PATCH, RequestMethod.PUT), List.of(updateMapping.method()));
        assertEquals("rehealth:insurance:care-plan:manage", updateMethod.getAnnotation(RequiresPermissions.class).value()[0]);
    }

    @Test
    void listSupportsIncludeInactiveToggle() {
        bindPrincipal("staff-1");
        when(guard.requireTenant(any(LoginUser.class), any())).thenReturn(1000);
        InsurancePlanCatalogEntity activePlan = planEntity("id-1", 1000, "PLAN-A", "慢病计划", "active");
        InsurancePlanCatalogEntity inactivePlan = planEntity("id-2", 1000, "PLAN-B", "历史计划", "inactive");
        when(mapper.selectList(any())).thenReturn(List.of(activePlan), List.of(activePlan, inactivePlan));

        ResponseEntity<Result<List<InsurancePlanCatalog.Plan>>> activeOnly = controller.list("1000", false);
        assertEquals(HttpStatus.OK, activeOnly.getStatusCode());
        assertEquals(1, activeOnly.getBody().getResult().size());

        ResponseEntity<Result<List<InsurancePlanCatalog.Plan>>> withInactive = controller.list("1000", true);
        assertEquals(HttpStatus.OK, withInactive.getStatusCode());
        assertEquals(2, withInactive.getBody().getResult().size());
        assertEquals("inactive", withInactive.getBody().getResult().get(1).status());
    }

    @Test
    void updateEditsNameDescriptionAndStatusAndEnforcesTenantIsolationAndValidation() {
        bindPrincipal("staff-1");
        when(guard.requireTenant(any(LoginUser.class), any())).thenReturn(1000);
        InsurancePlanCatalogEntity existing = planEntity("id-1", 1000, "PLAN-A", "旧名称", "active");
        when(mapper.selectOne(any())).thenReturn(existing);

        ResponseEntity<Result<InsurancePlanCatalog.Plan>> updated = controller.update(
                "1000", "PLAN-A", new InsurancePlanCatalog.UpdateRequest("新计划名", "新说明", "inactive"));

        assertEquals(HttpStatus.OK, updated.getStatusCode());
        InsurancePlanCatalog.Plan plan = updated.getBody().getResult();
        assertEquals("PLAN-A", plan.planId());
        assertEquals("新计划名", plan.name());
        assertEquals("新说明", plan.description());
        assertEquals("inactive", plan.status());
        verify(mapper).updateById(existing);

        when(mapper.selectOne(any())).thenReturn(null);
        ResponseEntity<Result<InsurancePlanCatalog.Plan>> notFound = controller.update(
                "1000", "OTHER-TENANT-PLAN", new InsurancePlanCatalog.UpdateRequest("新名", null, null));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        when(mapper.selectOne(any())).thenReturn(existing);
        ResponseEntity<Result<InsurancePlanCatalog.Plan>> badStatus = controller.update(
                "1000", "PLAN-A", new InsurancePlanCatalog.UpdateRequest(null, null, "deleted"));
        assertEquals(HttpStatus.BAD_REQUEST, badStatus.getStatusCode());

        ResponseEntity<Result<InsurancePlanCatalog.Plan>> blankName = controller.update(
                "1000", "PLAN-A", new InsurancePlanCatalog.UpdateRequest("   ", null, null));
        assertEquals(HttpStatus.BAD_REQUEST, blankName.getStatusCode());
    }

    private InsurancePlanCatalogEntity planEntity(
            String id, int tenantId, String planId, String name, String status
    ) {
        InsurancePlanCatalogEntity entity = new InsurancePlanCatalogEntity();
        entity.setId(id);
        entity.setTenantId(tenantId);
        entity.setPlanId(planId);
        entity.setName(name);
        entity.setDescription("说明");
        entity.setStatus(status);
        entity.setCreatedAt(LocalDateTime.now().minusDays(1));
        entity.setUpdatedAt(LocalDateTime.now().minusDays(1));
        return entity;
    }

    private void bindPrincipal(String userId) {
        Subject subject = mock(Subject.class);
        when(subject.getPrincipal()).thenReturn(new LoginUser().setId(userId).setRelTenantIds("1000"));
        ThreadContext.bind(subject);
    }
}
