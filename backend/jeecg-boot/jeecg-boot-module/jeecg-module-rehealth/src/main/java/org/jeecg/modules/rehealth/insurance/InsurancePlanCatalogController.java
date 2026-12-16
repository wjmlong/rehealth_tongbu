package org.jeecg.modules.rehealth.insurance;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.jeecg.common.api.vo.Result;
import org.jeecg.common.constant.CommonConstant;
import org.jeecg.common.system.vo.LoginUser;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePlanCatalogEntity;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePlanCatalogMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Insurance-side plan catalog: product-level health programs referenced by
 * policy default_plan_id, with user-facing names shown in the App.
 */
//update-begin---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】新增计划目录接口-----------
@Tag(name = "ReHealth Insurance Plan Catalog API")
@RestController
@RequestMapping("/rehealth/insurance/v1/plans")
@ConditionalOnProperty(name = "rehealth.software-db.enabled", havingValue = "true")
public class InsurancePlanCatalogController {
    private static final String VIEW_PERMISSION = "rehealth:insurance:care-plan:view";
    private static final String MANAGE_PERMISSION = "rehealth:insurance:care-plan:manage";

    private final InsurancePlanCatalogMapper mapper;
    private final InsuranceTenantAccessGuard tenantAccessGuard;

    public InsurancePlanCatalogController(
            InsurancePlanCatalogMapper mapper,
            InsuranceTenantAccessGuard tenantAccessGuard
    ) {
        this.mapper = mapper;
        this.tenantAccessGuard = tenantAccessGuard;
    }

    @GetMapping
    @RequiresPermissions(VIEW_PERMISSION)
    @Operation(summary = "List the tenant plan catalog with display names")
    public ResponseEntity<Result<List<InsurancePlanCatalog.Plan>>> list(
            @RequestHeader(value = CommonConstant.TENANT_ID, required = false) String tenantId,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        return respond(() -> {
            int tenant = tenantAccessGuard.requireTenant(currentUser(), tenantId);
            LambdaQueryWrapper<InsurancePlanCatalogEntity> query = new LambdaQueryWrapper<InsurancePlanCatalogEntity>()
                    .eq(InsurancePlanCatalogEntity::getTenantId, tenant);
            if (!includeInactive) {
                query.eq(InsurancePlanCatalogEntity::getStatus, "active");
            }
            query.orderByAsc(InsurancePlanCatalogEntity::getPlanId);
            return mapper.selectList(query)
                    .stream()
                    .map(this::toPlan)
                    .toList();
        });
    }

    @PostMapping
    @RequiresPermissions(MANAGE_PERMISSION)
    @Operation(summary = "Create a tenant plan with a display name")
    public ResponseEntity<Result<InsurancePlanCatalog.Plan>> create(
            @RequestHeader(value = CommonConstant.TENANT_ID, required = false) String tenantId,
            @RequestBody InsurancePlanCatalog.CreateRequest request
    ) {
        return respond(() -> {
            int tenant = tenantAccessGuard.requireTenant(currentUser(), tenantId);
            if (request == null || request.planId() == null || request.planId().isBlank() || request.planId().trim().length() > 128) {
                throw InsuranceApiException.badRequest("planId is required and must be at most 128 characters");
            }
            if (request.name() == null || request.name().isBlank() || request.name().trim().length() > 255) {
                throw InsuranceApiException.badRequest("name is required and must be at most 255 characters");
            }
            String description = normalizeDescription(request.description());
            String planId = request.planId().trim();
            Long existing = mapper.selectCount(new LambdaQueryWrapper<InsurancePlanCatalogEntity>()
                    .eq(InsurancePlanCatalogEntity::getTenantId, tenant)
                    .eq(InsurancePlanCatalogEntity::getPlanId, planId));
            if (existing != null && existing > 0) {
                throw InsuranceApiException.conflict("该计划标识已存在");
            }
            LocalDateTime now = LocalDateTime.now();
            InsurancePlanCatalogEntity entity = new InsurancePlanCatalogEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setTenantId(tenant);
            entity.setPlanId(planId);
            entity.setName(request.name().trim());
            entity.setDescription(description);
            entity.setStatus("active");
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            mapper.insert(entity);
            return toPlan(entity);
        });
    }

    @RequestMapping(value = "/{planId}", method = {RequestMethod.PATCH, RequestMethod.PUT})
    @RequiresPermissions(MANAGE_PERMISSION)
    @Operation(summary = "Update a tenant plan display name, description, or active/inactive status")
    public ResponseEntity<Result<InsurancePlanCatalog.Plan>> update(
            @RequestHeader(value = CommonConstant.TENANT_ID, required = false) String tenantId,
            @PathVariable String planId,
            @RequestBody InsurancePlanCatalog.UpdateRequest request
    ) {
        return respond(() -> {
            int tenant = tenantAccessGuard.requireTenant(currentUser(), tenantId);
            if (planId == null || planId.isBlank() || planId.trim().length() > 128) {
                throw InsuranceApiException.badRequest("planId is required and must be at most 128 characters");
            }
            if (request == null || (request.name() == null && request.description() == null && request.status() == null)) {
                throw InsuranceApiException.badRequest("at least one of name, description, or status must be provided");
            }
            String normalizedPlanId = planId.trim();
            InsurancePlanCatalogEntity entity = mapper.selectOne(new LambdaQueryWrapper<InsurancePlanCatalogEntity>()
                    .eq(InsurancePlanCatalogEntity::getTenantId, tenant)
                    .eq(InsurancePlanCatalogEntity::getPlanId, normalizedPlanId)
                    .last("LIMIT 1"));
            if (entity == null) {
                throw InsuranceApiException.notFound("计划不存在");
            }
            if (request.name() != null) {
                if (request.name().isBlank() || request.name().trim().length() > 255) {
                    throw InsuranceApiException.badRequest("name must not be blank and must be at most 255 characters");
                }
                entity.setName(request.name().trim());
            }
            if (request.description() != null) {
                entity.setDescription(normalizeDescription(request.description()));
            }
            if (request.status() != null) {
                String normalizedStatus = request.status().trim().toLowerCase(Locale.ROOT);
                if (!"active".equals(normalizedStatus) && !"inactive".equals(normalizedStatus)) {
                    throw InsuranceApiException.badRequest("status must be active or inactive");
                }
                entity.setStatus(normalizedStatus);
            }
            entity.setUpdatedAt(LocalDateTime.now());
            mapper.updateById(entity);
            return toPlan(entity);
        });
    }

    private InsurancePlanCatalog.Plan toPlan(InsurancePlanCatalogEntity entity) {
        return new InsurancePlanCatalog.Plan(
                entity.getPlanId(), entity.getName(), entity.getDescription(), entity.getStatus());
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.length() > 1000) {
            throw InsuranceApiException.badRequest("description must be at most 1000 characters");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private LoginUser currentUser() {
        Object principal = SecurityUtils.getSubject().getPrincipal();
        if (principal instanceof LoginUser loginUser) {
            return loginUser;
        }
        throw InsuranceApiException.forbidden("authenticated service account is required");
    }

    private <T> ResponseEntity<Result<T>> respond(Supplier<T> action) {
        try {
            return ResponseEntity.ok(Result.OK(action.get()));
        } catch (InsuranceApiException e) {
            return ResponseEntity.status(e.status()).body(Result.error(e.status().value(), e.getMessage()));
        }
    }
}
//update-end---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】新增计划目录接口-----------
