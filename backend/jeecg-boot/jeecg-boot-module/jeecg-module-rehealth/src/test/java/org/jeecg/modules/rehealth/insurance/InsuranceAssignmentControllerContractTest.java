package org.jeecg.modules.rehealth.insurance;

import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.jeecg.common.api.vo.Result;
import org.jeecg.common.system.vo.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InsuranceAssignmentControllerContractTest {
    @AfterEach
    void clearSubject() {
        ThreadContext.unbindSubject();
    }

    @Test
    void controllerIsMountedUnderTheInsuranceV1AssignmentPath() {
        RequestMapping mapping = InsuranceAssignmentController.class.getAnnotation(RequestMapping.class);
        assertNotNull(mapping);
        assertEquals("/rehealth/insurance/v1/assignments", mapping.value()[0]);
    }

    @Test
    void everyEndpointRequiresItsDedicatedPermission() throws Exception {
        assertPermission("claim", "rehealth:insurance:assignment:manage", PostMapping.class,
                String.class, InsuranceAssignmentRequest.Claim.class);
        assertPermission("inviteCodes", "rehealth:insurance:assignment:manage", PostMapping.class,
                String.class, InsuranceAssignmentRequest.InviteCode.class);
        assertPermission("transfer", "rehealth:insurance:assignment:transfer", PostMapping.class,
                String.class, InsuranceAssignmentRequest.Transfer.class);
        assertPermission("offboard", "rehealth:insurance:assignment:transfer", PostMapping.class,
                String.class, InsuranceAssignmentRequest.Offboard.class);
        assertPermission("expireTemporary", "rehealth:insurance:assignment:manage", PostMapping.class,
                String.class);
        assertPermission("end", "rehealth:insurance:assignment:manage", PostMapping.class,
                String.class, String.class, InsuranceAssignmentRequest.End.class);
        assertPermission("mine", "rehealth:insurance:assignment:view", GetMapping.class,
                String.class, int.class, int.class);
        assertPermission("enrollments", "rehealth:insurance:assignment:view", GetMapping.class,
                String.class, int.class, int.class, String.class);
        assertPermission("enrollUsers", "rehealth:insurance:assignment:manage", PostMapping.class,
                String.class, InsuranceAssignmentRequest.Enroll.class);
        assertPermission("history", "rehealth:insurance:assignment:view", GetMapping.class,
                String.class, String.class);
    }

    @Test
    void claimDelegatesToTheServiceWithTheResolvedTenant() {
        InsuranceAssignmentService service = mock(InsuranceAssignmentService.class);
        InsuranceTenantAccessGuard guard = mock(InsuranceTenantAccessGuard.class);
        InsuranceAssignmentController controller = new InsuranceAssignmentController(
                service, guard, mock(InsuranceScanLinkService.class));
        bindPrincipal("service-user");
        when(guard.requireTenant(any(LoginUser.class), eq("1000"))).thenReturn(1000);
        when(service.claim(eq(1000), eq("service-user"), any(InsuranceAssignmentRequest.Claim.class)))
                .thenReturn(new InsuranceAssignmentResponse.Claimed(
                        new InsuranceAssignmentResponse.Assignment(
                                "asg-1", 1000, "enr-1", "proj-1", "默认服务项目",
                                "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc",
                                "user-1", "张三", "service-user", "李四", "PRIMARY",
                                "2026-08-25T08:00:00", null, "active", "system", "assign"),
                        true));

        ResponseEntity<Result<InsuranceAssignmentResponse.Claimed>> response = controller.claim(
                "1000", new InsuranceAssignmentRequest.Claim("13800000000", null, null));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(true, response.getBody().getResult().created());
        assertEquals("李四", response.getBody().getResult().assignment().employeeName());
    }

    @Test
    void inviteCodesEndpointDelegatesToServiceAndReturnsCreatedInviteCode() {
        InsuranceAssignmentService service = mock(InsuranceAssignmentService.class);
        InsuranceTenantAccessGuard guard = mock(InsuranceTenantAccessGuard.class);
        InsuranceAssignmentController controller = new InsuranceAssignmentController(
                service, guard, mock(InsuranceScanLinkService.class));
        bindPrincipal("service-user");
        when(guard.requireTenant(any(LoginUser.class), eq("1000"))).thenReturn(1000);
        LocalDateTime expiresAt = LocalDateTime.of(2026, 8, 29, 12, 0);
        when(service.createInviteCode(eq(1000), eq("service-user"), any(InsuranceAssignmentRequest.InviteCode.class)))
                .thenReturn(new InsuranceAssignmentResponse.InviteCode(
                        "ABCD2EFGH3", "active", expiresAt, "138****0000"));

        ResponseEntity<Result<InsuranceAssignmentResponse.InviteCode>> response = controller.inviteCodes(
                "1000", new InsuranceAssignmentRequest.InviteCode("13800000000", 4320));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("ABCD2EFGH3", response.getBody().getResult().code());
        assertEquals("active", response.getBody().getResult().status());
        assertEquals("138****0000", response.getBody().getResult().targetPhoneMasked());
    }

    @Test
    void offboardEndpointDelegatesToServiceWithTransferPermission() {
        InsuranceAssignmentService service = mock(InsuranceAssignmentService.class);
        InsuranceTenantAccessGuard guard = mock(InsuranceTenantAccessGuard.class);
        InsuranceAssignmentController controller = new InsuranceAssignmentController(
                service, guard, mock(InsuranceScanLinkService.class));
        bindPrincipal("admin-user");
        when(guard.requireTenant(any(LoginUser.class), eq("1000"))).thenReturn(1000);
        when(service.offboard(eq(1000), eq("admin-user"), any(InsuranceAssignmentRequest.Offboard.class)))
                .thenReturn(new InsuranceAssignmentResponse.OffboardResult(3, 2, 1));

        ResponseEntity<Result<InsuranceAssignmentResponse.OffboardResult>> response = controller.offboard(
                "1000", new InsuranceAssignmentRequest.Offboard("emp-old", "TRANSFER", "emp-new", "离职交接"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(3, response.getBody().getResult().affectedCount());
        assertEquals(2, response.getBody().getResult().transferredCount());
        assertEquals(1, response.getBody().getResult().endedCount());
    }

    @Test
    void expireTemporaryEndpointTriggersServiceCleanup() {
        InsuranceAssignmentService service = mock(InsuranceAssignmentService.class);
        InsuranceTenantAccessGuard guard = mock(InsuranceTenantAccessGuard.class);
        InsuranceAssignmentController controller = new InsuranceAssignmentController(
                service, guard, mock(InsuranceScanLinkService.class));
        bindPrincipal("service-user");
        when(guard.requireTenant(any(LoginUser.class), eq("1000"))).thenReturn(1000);
        when(service.expireTemporaryAssignments(any(LocalDateTime.class))).thenReturn(2);

        ResponseEntity<Result<InsuranceAssignmentResponse.ExpireTemporaryResult>> response =
                controller.expireTemporary("1000");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(2, response.getBody().getResult().expiredCount());
    }

    @Test
    void mobileRedeemDelegatesToServiceWithLoggedInUser() {
        InsuranceAssignmentService service = mock(InsuranceAssignmentService.class);
        InsuranceMobileAssignmentController controller = new InsuranceMobileAssignmentController(
                service, mock(InsuranceScanLinkService.class));
        bindPrincipal("app-user-1");
        when(service.redeemInviteCode(eq("app-user-1"), any(InsuranceAssignmentRequest.RedeemInviteCode.class)))
                .thenReturn(new InsuranceAssignmentResponse.RedeemResult(
                        true, false, false, "陈立峰", "默认服务项目", null));

        ResponseEntity<Result<InsuranceAssignmentResponse.RedeemResult>> redeem = controller.redeem(
                new InsuranceAssignmentRequest.RedeemInviteCode(" abcd-2efg-h3 ", false));

        assertEquals(HttpStatus.OK, redeem.getStatusCode());
        assertNotNull(redeem.getBody());
        assertEquals(true, redeem.getBody().getResult().created());
        assertEquals("陈立峰", redeem.getBody().getResult().employeeName());
        assertEquals("默认服务项目", redeem.getBody().getResult().projectName());
    }

    @Test
    void mobileScanDelegatesToTheScanLinkServiceWithTheLoggedInUser() {
        InsuranceAssignmentService service = mock(InsuranceAssignmentService.class);
        InsuranceScanLinkService scanLink = mock(InsuranceScanLinkService.class);
        InsuranceMobileAssignmentController controller = new InsuranceMobileAssignmentController(service, scanLink);
        bindPrincipal("app-user-1");
        when(scanLink.scan(eq("EMP-CODE"), eq("app-user-1")))
                .thenReturn(new InsuranceScanLinkResponse.ScanPreview(
                        "session-1", null,
                        new InsuranceScanLinkResponse.ScanPreview.Employee("陈立峰", "康泰人寿", "健康险运营部", "陈"),
                        null));

        ResponseEntity<Result<InsuranceScanLinkResponse.ScanPreview>> scan = controller.scan(
                new InsuranceAssignmentRequest.Scan("EMP-CODE", "1000"));

        assertEquals(HttpStatus.OK, scan.getStatusCode());
        assertEquals("陈立峰", scan.getBody().getResult().employee().name());
        verify(scanLink).scan("EMP-CODE", "app-user-1");
    }

    private void assertPermission(
            String methodName, String expectedPermission, Class<? extends java.lang.annotation.Annotation> mappingType,
            Class<?>... parameterTypes
    ) throws Exception {
        Method method = InsuranceAssignmentController.class.getMethod(methodName, parameterTypes);
        assertNotNull(method.getAnnotation(mappingType), methodName + " mapping");
        RequiresPermissions permission = method.getAnnotation(RequiresPermissions.class);
        assertNotNull(permission, methodName + " permission");
        assertEquals(expectedPermission, permission.value()[0]);
    }

    private void bindPrincipal(String userId) {
        Subject subject = mock(Subject.class);
        when(subject.getPrincipal()).thenReturn(new LoginUser().setId(userId).setRelTenantIds("1000"));
        ThreadContext.bind(subject);
    }
}
