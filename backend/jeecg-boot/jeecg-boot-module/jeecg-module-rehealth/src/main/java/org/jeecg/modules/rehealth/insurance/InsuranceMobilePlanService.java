package org.jeecg.modules.rehealth.insurance;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceAuditEventEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceConsentRecordEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceInterventionFeedbackEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePlanBindingEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePlanCatalogEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePolicyEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsurancePolicyLinkEntity;
import org.jeecg.modules.rehealth.insurance.entity.InsuranceSubjectEntity;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceAuditEventMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceConsentRecordMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceInterventionFeedbackMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePlanBindingMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePlanCatalogMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePolicyLinkMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsurancePolicyMapper;
import org.jeecg.modules.rehealth.insurance.mapper.InsuranceSubjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "rehealth.software-db.enabled", havingValue = "true")
public class InsuranceMobilePlanService {
    private static final Logger log = LoggerFactory.getLogger(InsuranceMobilePlanService.class);
    private static final String ADHERENCE_CALCULATION_VERSION = "insurance-adherence-event-v1";
    private static final String NONE_PLAN_ID = "NONE";
    private static final Set<String> FEEDBACK_TYPES = Set.of(
            "completed", "partially_completed", "skipped", "not_applicable"
    );
    private static final Set<String> VERIFICATION_TYPES = Set.of(
            "self_report", "device_verified", "staff_confirmed"
    );
    private final InsuranceSubjectMapper subjectMapper;
    private final InsurancePolicyMapper policyMapper;
    //update-begin---author:ai-agent ---date:2026-08-26  for：【保险侧基础保单库】保单-用户关联 Mapper-----------
    private final InsurancePolicyLinkMapper linkMapper;
    //update-end---author:ai-agent ---date:2026-08-26  for：【保险侧基础保单库】保单-用户关联 Mapper-----------
    private final InsuranceConsentRecordMapper consentMapper;
    private final InsurancePlanBindingMapper bindingMapper;
    private final InsuranceInterventionFeedbackMapper feedbackMapper;
    private final ObjectMapper objectMapper;
    private final InsurancePlanCatalogMapper catalogMapper;
    private final InsuranceAuditEventMapper auditMapper;

    @Autowired
    public InsuranceMobilePlanService(
            InsuranceSubjectMapper subjectMapper,
            InsurancePolicyMapper policyMapper,
            InsurancePolicyLinkMapper linkMapper,
            InsuranceConsentRecordMapper consentMapper,
            InsurancePlanBindingMapper bindingMapper,
            InsuranceInterventionFeedbackMapper feedbackMapper,
            ObjectMapper objectMapper,
            InsurancePlanCatalogMapper catalogMapper,
            InsuranceAuditEventMapper auditMapper
    ) {
        this.subjectMapper = subjectMapper;
        this.policyMapper = policyMapper;
        this.linkMapper = linkMapper;
        this.consentMapper = consentMapper;
        this.bindingMapper = bindingMapper;
        this.feedbackMapper = feedbackMapper;
        this.objectMapper = objectMapper;
        this.catalogMapper = catalogMapper;
        this.auditMapper = auditMapper;
    }

    /** Constructor kept for focused service tests without an audit mapper. */
    public InsuranceMobilePlanService(
            InsuranceSubjectMapper subjectMapper,
            InsurancePolicyMapper policyMapper,
            InsurancePolicyLinkMapper linkMapper,
            InsuranceConsentRecordMapper consentMapper,
            InsurancePlanBindingMapper bindingMapper,
            InsuranceInterventionFeedbackMapper feedbackMapper,
            ObjectMapper objectMapper,
            InsurancePlanCatalogMapper catalogMapper
    ) {
        this(subjectMapper, policyMapper, linkMapper, consentMapper, bindingMapper, feedbackMapper,
                objectMapper, catalogMapper, null);
    }

    /** Constructor kept for focused service tests without the plan catalog and links. */
    public InsuranceMobilePlanService(
            InsuranceSubjectMapper subjectMapper,
            InsurancePolicyMapper policyMapper,
            InsuranceConsentRecordMapper consentMapper,
            InsurancePlanBindingMapper bindingMapper,
            InsuranceInterventionFeedbackMapper feedbackMapper,
            ObjectMapper objectMapper
    ) {
        this(subjectMapper, policyMapper, null, consentMapper, bindingMapper, feedbackMapper, objectMapper, null, null);
    }

    @Transactional
    public InsuranceMobilePlanResponse bind(String userId, InsuranceMobilePlanRequest.Bind request) {
        //update-begin---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】零输入绑定：自动选租户/保单/计划-----------
        int tenantId = resolveBindTenant(userId, request.tenantId());
        requireActiveTenant(tenantId);
        InsuranceSubjectEntity subject = subjectMapper.selectOne(new LambdaQueryWrapper<InsuranceSubjectEntity>()
                .eq(InsuranceSubjectEntity::getTenantId, tenantId)
                .eq(InsuranceSubjectEntity::getRehealthUserId, userId)
                .eq(InsuranceSubjectEntity::getEnrollmentStatus, "active")
                .last("LIMIT 1"));
        if (subject == null || !"active".equals(subject.getEnrollmentStatus())) {
            throw InsuranceApiException.forbidden("current user is not enrolled in the requested insurance tenant");
        }
        InsurancePolicyEntity policy = resolveBindPolicy(tenantId, subject.getSubjectRef(), request.policyNo());
        //update-begin---author:ai-agent ---date:2026-08-26  for：【折中方案】允许无计划的纯授权绑定：无计划时绑定 NONE-----------
        String planId = request.planId() == null || request.planId().isBlank()
                ? (policy.getDefaultPlanId() == null || policy.getDefaultPlanId().isBlank()
                        ? NONE_PLAN_ID
                        : policy.getDefaultPlanId().trim())
                : request.planId().trim();
        //update-end---author:ai-agent ---date:2026-08-26  for：【折中方案】允许无计划的纯授权绑定：无计划时绑定 NONE-----------
        //update-end---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】零输入绑定：自动选租户/保单/计划-----------
        String consentType = optional(request.consentType(), "insurance_program", 64);
        String consentVersion = required(request.consentVersion(), "consentVersion", 64);
        LocalDateTime now = LocalDateTime.now();
        InsuranceConsentRecordEntity consent = consentMapper.selectOne(
                new LambdaQueryWrapper<InsuranceConsentRecordEntity>()
                        .eq(InsuranceConsentRecordEntity::getTenantId, tenantId)
                        .eq(InsuranceConsentRecordEntity::getSubjectRef, subject.getSubjectRef())
                        .eq(InsuranceConsentRecordEntity::getConsentType, consentType)
                        .eq(InsuranceConsentRecordEntity::getConsentVersion, consentVersion)
                        .last("LIMIT 1"));
        if (consent == null) {
            consent = new InsuranceConsentRecordEntity();
            consent.setId(uuid());
            consent.setTenantId(tenantId);
            consent.setSubjectRef(subject.getSubjectRef());
            consent.setConsentType(consentType);
            consent.setConsentVersion(consentVersion);
            consent.setCreatedAt(now);
        }
        consent.setStatus("granted");
        consent.setGrantedAt(now);
        consent.setRevokedAt(null);
        consent.setEvidenceRef(trim(request.evidenceRef(), 128));
        consent.setEvidenceHash(trim(request.evidenceHash(), 64));
        consent.setSourceSystem("rehealth_app");
        consent.setSourceRecordId(trim(request.sourceRecordId(), 128));
        consent.setMetadataJson(json(request.metadata()));
        consent.setUpdatedAt(now);
        if (consentMapper.selectById(consent.getId()) == null) consentMapper.insert(consent); else consentMapper.updateById(consent);

        InsurancePlanBindingEntity binding = bindingMapper.selectOne(new LambdaQueryWrapper<InsurancePlanBindingEntity>()
                .eq(InsurancePlanBindingEntity::getTenantId, tenantId)
                .eq(InsurancePlanBindingEntity::getSubjectRef, subject.getSubjectRef())
                .eq(InsurancePlanBindingEntity::getPolicyId, policy.getId())
                .eq(InsurancePlanBindingEntity::getPlanId, planId)
                .last("LIMIT 1"));
        if (binding == null) {
            binding = new InsurancePlanBindingEntity();
            binding.setId(uuid());
            binding.setTenantId(tenantId);
            binding.setSubjectRef(subject.getSubjectRef());
            binding.setPolicyId(policy.getId());
            binding.setPlanId(planId);
            binding.setCreatedAt(now);
        }
        boolean wasActive = "active".equalsIgnoreCase(binding.getStatus());
        binding.setConsentId(consent.getId());
        binding.setStatus("active");
        binding.setBoundAt(binding.getBoundAt() == null || !wasActive ? now : binding.getBoundAt());
        binding.setUnboundAt(null);
        binding.setSourceSystem("rehealth_app");
        binding.setSourceRecordId(trim(request.sourceRecordId(), 128));
        binding.setMetadataJson(json(request.metadata()));
        binding.setUpdatedAt(now);
        if (bindingMapper.selectById(binding.getId()) == null) bindingMapper.insert(binding); else bindingMapper.updateById(binding);

        subject.setConsentStatus("granted");
        subject.setConsentVersion(consentVersion);
        subject.setConsentedAt(now);
        subject.setUpdatedAt(now);
        subjectMapper.updateById(subject);
        subjectMapper.grantEnrollmentConsent(tenantId, subject.getSubjectRef(), consentVersion, now, now);
        return response(binding, policy, consent);
    }

    //update-begin---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】零输入绑定：自动选租户/保单/计划-----------
    /** Zero-input binding helpers: resolve tenant, policy and plan automatically. */
    private int resolveBindTenant(String userId, String tenantValue) {
        if (tenantValue != null && !tenantValue.isBlank()) {
            return positiveTenant(tenantValue);
        }
        List<InsuranceSubjectEntity> subjects = subjectMapper.selectList(
                new LambdaQueryWrapper<InsuranceSubjectEntity>()
                        .eq(InsuranceSubjectEntity::getRehealthUserId, userId)
                        .eq(InsuranceSubjectEntity::getEnrollmentStatus, "active"));
        List<Integer> tenants = subjects.stream()
                .map(InsuranceSubjectEntity::getTenantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (tenants.isEmpty()) {
            throw InsuranceApiException.forbidden("当前用户没有有效的保险参保关系");
        }
        if (tenants.size() > 1) {
            throw InsuranceApiException.badRequest("当前用户关联多个保险机构，请先选择机构");
        }
        return tenants.get(0);
    }

    //update-begin---author:ai-agent ---date:2026-08-26  for：【保险侧基础保单库】绑定候选与自动选保单改走保单-用户关联表-----------
    private InsurancePolicyEntity resolveBindPolicy(int tenantId, String subjectRef, String policyNo) {
        if (policyNo != null && !policyNo.isBlank()) {
            InsurancePolicyLinkEntity link = linkMapper.selectOne(new LambdaQueryWrapper<InsurancePolicyLinkEntity>()
                    .eq(InsurancePolicyLinkEntity::getTenantId, tenantId)
                    .eq(InsurancePolicyLinkEntity::getSubjectRef, subjectRef)
                    .eq(InsurancePolicyLinkEntity::getPolicyNo, policyNo.trim())
                    .eq(InsurancePolicyLinkEntity::getStatus, "assigned")
                    .last("LIMIT 1"));
            if (link == null) {
                throw InsuranceApiException.notFound("active policy was not found for the current user");
            }
            InsurancePolicyEntity policy = policyMapper.selectOne(new LambdaQueryWrapper<InsurancePolicyEntity>()
                    .eq(InsurancePolicyEntity::getTenantId, tenantId)
                    .eq(InsurancePolicyEntity::getPolicyNo, policyNo.trim())
                    .eq(InsurancePolicyEntity::getStatus, "active")
                    .last("LIMIT 1"));
            if (policy == null) {
                throw InsuranceApiException.notFound("active policy was not found for the current user");
            }
            return policy;
        }
        List<InsurancePolicyEntity> candidates = linkedPolicies(tenantId, subjectRef);
        if (candidates.isEmpty()) {
            throw InsuranceApiException.notFound("当前用户没有有效保单，请联系保险机构");
        }
        if (candidates.size() > 1) {
            throw InsuranceApiException.badRequest("存在多张有效保单，请先选择保单");
        }
        return candidates.get(0);
    }

    /** Active policies linked to the subject, newest effective date first. */
    private List<InsurancePolicyEntity> linkedPolicies(int tenantId, String subjectRef) {
        List<InsurancePolicyLinkEntity> links = linkMapper.selectList(
                new LambdaQueryWrapper<InsurancePolicyLinkEntity>()
                        .eq(InsurancePolicyLinkEntity::getTenantId, tenantId)
                        .eq(InsurancePolicyLinkEntity::getSubjectRef, subjectRef)
                        .eq(InsurancePolicyLinkEntity::getStatus, "assigned"));
        if (links.isEmpty()) {
            return List.of();
        }
        return policyMapper.selectList(new LambdaQueryWrapper<InsurancePolicyEntity>()
                .eq(InsurancePolicyEntity::getTenantId, tenantId)
                .in(InsurancePolicyEntity::getPolicyNo,
                        links.stream().map(InsurancePolicyLinkEntity::getPolicyNo).toList())
                .eq(InsurancePolicyEntity::getStatus, "active")
                .orderByDesc(InsurancePolicyEntity::getEffectiveOn));
    }

    public List<InsuranceMobileBindablePolicy> bindablePolicies(String userId) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        List<InsuranceMobileBindablePolicy> result = new ArrayList<>();
        List<InsuranceSubjectEntity> subjects = subjectMapper.selectList(
                new LambdaQueryWrapper<InsuranceSubjectEntity>()
                        .eq(InsuranceSubjectEntity::getRehealthUserId, userId)
                        .eq(InsuranceSubjectEntity::getEnrollmentStatus, "active"));
        for (InsuranceSubjectEntity subject : subjects) {
            if (subject.getTenantId() == null || subjectMapper.countActiveTenant(subject.getTenantId()) < 1) {
                continue;
            }
            List<InsurancePolicyEntity> policies = linkedPolicies(subject.getTenantId(), subject.getSubjectRef());
            for (InsurancePolicyEntity policy : policies) {
                String policyNo = policy.getPolicyNo() == null ? "" : policy.getPolicyNo();
                String masked = policyNo.length() > 4 ? "尾号 " + policyNo.substring(policyNo.length() - 4) : policyNo;
                result.add(new InsuranceMobileBindablePolicy(
                        subject.getTenantId(),
                        policyNo,
                        masked,
                        policy.getProductName(),
                        policy.getDefaultPlanId(),
                        planName(subject.getTenantId(), policy.getDefaultPlanId()),
                        policy.getDefaultPlanId() != null && !policy.getDefaultPlanId().isBlank()));
            }
        }
        return result;
    }
    //update-end---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】零输入绑定：自动选租户/保单/计划-----------

    public InsuranceMobilePlanResponse current(String userId, String tenantValue) {
        int tenantId = positiveTenant(tenantValue);
        requireActiveTenant(tenantId);
        InsuranceSubjectEntity subject = subjectMapper.selectOne(new LambdaQueryWrapper<InsuranceSubjectEntity>()
                .eq(InsuranceSubjectEntity::getTenantId, tenantId)
                .eq(InsuranceSubjectEntity::getRehealthUserId, userId)
                .eq(InsuranceSubjectEntity::getEnrollmentStatus, "active")
                .last("LIMIT 1"));
        if (subject == null) {
            throw InsuranceApiException.notFound("insurance enrollment was not found");
        }
        InsurancePlanBindingEntity binding = bindingMapper.selectOne(new LambdaQueryWrapper<InsurancePlanBindingEntity>()
                .eq(InsurancePlanBindingEntity::getTenantId, tenantId)
                .eq(InsurancePlanBindingEntity::getSubjectRef, subject.getSubjectRef())
                .eq(InsurancePlanBindingEntity::getStatus, "active")
                .orderByDesc(InsurancePlanBindingEntity::getUpdatedAt)
                .last("LIMIT 1"));
        if (binding == null) {
            throw InsuranceApiException.notFound("active insurance plan binding was not found");
        }
        InsurancePolicyEntity policy = policyMapper.selectOne(new LambdaQueryWrapper<InsurancePolicyEntity>()
                .eq(InsurancePolicyEntity::getTenantId, tenantId)
                .eq(InsurancePolicyEntity::getId, binding.getPolicyId())
                .last("LIMIT 1"));
        InsuranceConsentRecordEntity consent = consentMapper.selectOne(
                new LambdaQueryWrapper<InsuranceConsentRecordEntity>()
                        .eq(InsuranceConsentRecordEntity::getTenantId, tenantId)
                        .eq(InsuranceConsentRecordEntity::getId, binding.getConsentId())
                        .last("LIMIT 1"));
        if (policy == null || !"active".equals(policy.getStatus())
                || consent == null || !"granted".equals(consent.getStatus())) {
            throw InsuranceApiException.notFound("tenant-scoped policy or consent was not found");
        }
        return response(binding, policy, consent);
    }

    public List<InsuranceMobilePlanResponse> active(String userId) {
        if (userId == null || userId.isBlank()) return List.of();
        List<InsuranceMobilePlanResponse> result = new ArrayList<>();
        List<InsuranceSubjectEntity> subjects = subjectMapper.selectList(
                new LambdaQueryWrapper<InsuranceSubjectEntity>()
                        .eq(InsuranceSubjectEntity::getRehealthUserId, userId)
                        .eq(InsuranceSubjectEntity::getEnrollmentStatus, "active")
        );
        for (InsuranceSubjectEntity subject : subjects) {
            if (subject.getTenantId() == null || subjectMapper.countActiveTenant(subject.getTenantId()) < 1) continue;
            List<InsurancePlanBindingEntity> bindings = bindingMapper.selectList(
                    new LambdaQueryWrapper<InsurancePlanBindingEntity>()
                            .eq(InsurancePlanBindingEntity::getTenantId, subject.getTenantId())
                            .eq(InsurancePlanBindingEntity::getSubjectRef, subject.getSubjectRef())
                            .eq(InsurancePlanBindingEntity::getStatus, "active")
                            .orderByDesc(InsurancePlanBindingEntity::getUpdatedAt)
            );
            for (InsurancePlanBindingEntity binding : bindings) {
                InsurancePolicyEntity policy = policyMapper.selectOne(
                        new LambdaQueryWrapper<InsurancePolicyEntity>()
                                .eq(InsurancePolicyEntity::getTenantId, subject.getTenantId())
                                .eq(InsurancePolicyEntity::getId, binding.getPolicyId())
                                .eq(InsurancePolicyEntity::getStatus, "active")
                                .last("LIMIT 1")
                );
                InsuranceConsentRecordEntity consent = consentMapper.selectOne(
                        new LambdaQueryWrapper<InsuranceConsentRecordEntity>()
                                .eq(InsuranceConsentRecordEntity::getTenantId, subject.getTenantId())
                                .eq(InsuranceConsentRecordEntity::getId, binding.getConsentId())
                                .eq(InsuranceConsentRecordEntity::getStatus, "granted")
                                .last("LIMIT 1")
                );
                if (policy != null && consent != null) result.add(response(binding, policy, consent));
            }
        }
        return result;
    }

    @Transactional
    public Map<String, Object> feedback(
            String userId, String bindingId, InsuranceMobilePlanRequest.Feedback request
    ) {
        InsurancePlanBindingEntity binding = bindingMapper.selectById(required(bindingId, "bindingId", 64));
        if (binding == null || !"active".equals(binding.getStatus())) {
            throw InsuranceApiException.notFound("active insurance plan binding was not found");
        }
        requireActiveTenant(binding.getTenantId());
        InsuranceSubjectEntity subject = subjectMapper.selectOne(new LambdaQueryWrapper<InsuranceSubjectEntity>()
                .eq(InsuranceSubjectEntity::getTenantId, binding.getTenantId())
                .eq(InsuranceSubjectEntity::getSubjectRef, binding.getSubjectRef())
                .eq(InsuranceSubjectEntity::getRehealthUserId, userId)
                .eq(InsuranceSubjectEntity::getEnrollmentStatus, "active")
                .last("LIMIT 1"));
        if (subject == null) {
            throw InsuranceApiException.forbidden("binding does not belong to the current user");
        }
        InsurancePolicyEntity policy = policyMapper.selectOne(new LambdaQueryWrapper<InsurancePolicyEntity>()
                .eq(InsurancePolicyEntity::getTenantId, binding.getTenantId())
                .eq(InsurancePolicyEntity::getId, binding.getPolicyId())
                .eq(InsurancePolicyEntity::getStatus, "active")
                .last("LIMIT 1"));
        InsuranceConsentRecordEntity consent = consentMapper.selectOne(
                new LambdaQueryWrapper<InsuranceConsentRecordEntity>()
                        .eq(InsuranceConsentRecordEntity::getTenantId, binding.getTenantId())
                        .eq(InsuranceConsentRecordEntity::getId, binding.getConsentId())
                        .eq(InsuranceConsentRecordEntity::getStatus, "granted")
                        .last("LIMIT 1"));
        if (policy == null || consent == null) {
            throw InsuranceApiException.forbidden("insurance policy or consent is no longer active");
        }
        String sourceRecordId = required(request.sourceRecordId(), "sourceRecordId", 128);
        InsuranceInterventionFeedbackEntity existing = feedbackMapper.selectOne(
                new LambdaQueryWrapper<InsuranceInterventionFeedbackEntity>()
                        .eq(InsuranceInterventionFeedbackEntity::getTenantId, binding.getTenantId())
                        .eq(InsuranceInterventionFeedbackEntity::getSourceSystem, "rehealth_app")
                        .eq(InsuranceInterventionFeedbackEntity::getSourceRecordId, sourceRecordId)
                        .last("LIMIT 1"));
        if (existing != null) {
            return Map.of("feedbackId", existing.getId(), "status", "accepted", "idempotentReplay", true);
        }
        String feedbackType = required(request.feedbackType(), "feedbackType", 64).toLowerCase();
        if (!FEEDBACK_TYPES.contains(feedbackType)) {
            throw InsuranceApiException.badRequest("feedbackType is unsupported");
        }
        String verificationType = optional(request.verificationType(), "self_report", 32).toLowerCase();
        if (!VERIFICATION_TYPES.contains(verificationType)) {
            throw InsuranceApiException.badRequest("verificationType is unsupported");
        }
        BigDecimal expectedCount = "not_applicable".equals(feedbackType)
                ? null : count(request.expectedCount(), BigDecimal.ONE, "expectedCount");
        BigDecimal completedCount = "not_applicable".equals(feedbackType)
                ? null : completed(request, feedbackType, expectedCount);
        BigDecimal completionRate = expectedCount == null ? null
                : completedCount.divide(expectedCount, 6, RoundingMode.HALF_UP);
        InsuranceInterventionFeedbackEntity entity = new InsuranceInterventionFeedbackEntity();
        entity.setId(uuid());
        entity.setTenantId(binding.getTenantId());
        entity.setBindingId(binding.getId());
        entity.setSubjectRef(binding.getSubjectRef());
        entity.setInterventionId(trim(request.interventionId(), 64));
        entity.setPlanItemId(required(request.planItemId(), "planItemId", 128));
        entity.setFeedbackType(feedbackType);
        entity.setOccurredAt(request.occurredAt() == null ? LocalDateTime.now() : request.occurredAt());
        entity.setCompletionRate(completionRate);
        entity.setAdherenceScore(completionRate);
        entity.setExpectedCount(expectedCount);
        entity.setCompletedCount(completedCount);
        entity.setVerificationType(verificationType);
        entity.setCalculationVersion(ADHERENCE_CALCULATION_VERSION);
        entity.setOutcomeSummaryJson(json(request.outcomeSummary()));
        entity.setSourceSystem("rehealth_app");
        entity.setSourceRecordId(sourceRecordId);
        entity.setCreatedAt(LocalDateTime.now());
        feedbackMapper.insert(entity);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("feedbackId", entity.getId());
        response.put("status", "accepted");
        response.put("idempotentReplay", false);
        response.put("calculationVersion", ADHERENCE_CALCULATION_VERSION);
        if (expectedCount != null) response.put("expectedCount", expectedCount);
        if (completedCount != null) response.put("completedCount", completedCount);
        if (completionRate != null) response.put("adherenceScore", completionRate);
        return response;
    }

    /**
     * Revokes the authenticated APP user's health data consent and terminates the
     * owned plan binding atomically. Repeated calls on an already-terminated
     * binding return the current terminated state idempotently.
     */
    @Transactional
    public InsuranceMobilePlanRevokeResponse revoke(
            String userId,
            String bindingId,
            InsuranceMobilePlanRequest.Revoke request
    ) {
        String normalizedUserId = required(userId, "userId", 64);
        String normalizedBindingId = required(bindingId, "bindingId", 64);
        String reason = request == null ? null : trim(request.reason(), 255);

        InsurancePlanBindingEntity binding = bindingMapper.selectById(normalizedBindingId);
        if (binding == null || binding.getTenantId() == null || binding.getSubjectRef() == null) {
            throw InsuranceApiException.notFound("insurance plan binding was not found");
        }
        InsuranceSubjectEntity subject = subjectMapper.selectOne(
                new LambdaQueryWrapper<InsuranceSubjectEntity>()
                        .eq(InsuranceSubjectEntity::getTenantId, binding.getTenantId())
                        .eq(InsuranceSubjectEntity::getSubjectRef, binding.getSubjectRef())
                        .eq(InsuranceSubjectEntity::getRehealthUserId, normalizedUserId)
                        .last("LIMIT 1"));
        if (subject == null) {
            throw InsuranceApiException.forbidden("binding does not belong to the current user");
        }

        InsuranceConsentRecordEntity consent = binding.getConsentId() == null ? null : consentMapper.selectOne(
                new LambdaQueryWrapper<InsuranceConsentRecordEntity>()
                        .eq(InsuranceConsentRecordEntity::getTenantId, binding.getTenantId())
                        .eq(InsuranceConsentRecordEntity::getId, binding.getConsentId())
                        .last("LIMIT 1"));

        if (!"active".equalsIgnoreCase(binding.getStatus())) {
            return new InsuranceMobilePlanRevokeResponse(
                    binding.getTenantId(),
                    binding.getId(),
                    binding.getPlanId(),
                    binding.getStatus(),
                    consent == null ? null : consent.getRevokedAt(),
                    binding.getUnboundAt(),
                    true
            );
        }

        LocalDateTime now = LocalDateTime.now();
        binding.setStatus("unbound");
        binding.setUnboundAt(now);
        binding.setUpdatedAt(now);
        bindingMapper.updateById(binding);

        boolean consentRevoked = false;
        LocalDateTime consentRevokedAt = consent == null ? null : consent.getRevokedAt();
        if (consent != null) {
            Long otherActiveUsingConsent = bindingMapper.selectCount(
                    new LambdaQueryWrapper<InsurancePlanBindingEntity>()
                            .eq(InsurancePlanBindingEntity::getTenantId, binding.getTenantId())
                            .eq(InsurancePlanBindingEntity::getSubjectRef, binding.getSubjectRef())
                            .eq(InsurancePlanBindingEntity::getConsentId, consent.getId())
                            .eq(InsurancePlanBindingEntity::getStatus, "active")
                            .ne(InsurancePlanBindingEntity::getId, binding.getId()));
            if (otherActiveUsingConsent == null || otherActiveUsingConsent < 1) {
                if (!"revoked".equalsIgnoreCase(consent.getStatus()) || consent.getRevokedAt() == null) {
                    consent.setStatus("revoked");
                    consent.setRevokedAt(now);
                    consent.setUpdatedAt(now);
                    consentMapper.updateById(consent);
                    consentRevoked = true;
                    consentRevokedAt = now;
                }
            }
        }

        Long remainingActiveBindings = bindingMapper.selectCount(
                new LambdaQueryWrapper<InsurancePlanBindingEntity>()
                        .eq(InsurancePlanBindingEntity::getTenantId, binding.getTenantId())
                        .eq(InsurancePlanBindingEntity::getSubjectRef, binding.getSubjectRef())
                        .eq(InsurancePlanBindingEntity::getStatus, "active")
                        .ne(InsurancePlanBindingEntity::getId, binding.getId()));
        boolean subjectConsentRevoked = false;
        if (remainingActiveBindings == null || remainingActiveBindings < 1) {
            subject.setConsentStatus("revoked");
            subject.setUpdatedAt(now);
            subjectMapper.updateById(subject);
            subjectMapper.revokeEnrollmentConsent(binding.getTenantId(), subject.getSubjectRef(), now);
            subjectConsentRevoked = true;
        }

        recordRevokeAudit(normalizedUserId, binding, consentRevoked, subjectConsentRevoked, reason, now);
        log.info("Insurance plan binding consent revoked: tenantId={}, bindingId={}, consentRevoked={}, subjectConsentRevoked={}",
                binding.getTenantId(), binding.getId(), consentRevoked, subjectConsentRevoked);

        return new InsuranceMobilePlanRevokeResponse(
                binding.getTenantId(),
                binding.getId(),
                binding.getPlanId(),
                binding.getStatus(),
                consentRevokedAt,
                now,
                false
        );
    }

    private void recordRevokeAudit(
            String actorUserId,
            InsurancePlanBindingEntity binding,
            boolean consentRevoked,
            boolean subjectConsentRevoked,
            String reason,
            LocalDateTime now
    ) {
        if (auditMapper == null) {
            return;
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("bindingId", binding.getId());
        metadata.put("planId", binding.getPlanId());
        metadata.put("consentId", binding.getConsentId());
        metadata.put("consentRevoked", consentRevoked);
        metadata.put("subjectConsentRevoked", subjectConsentRevoked);
        metadata.put("hasReason", reason != null);
        if (reason != null) {
            metadata.put("reason", reason);
        }
        InsuranceAuditEventEntity event = new InsuranceAuditEventEntity();
        event.setId(uuid());
        event.setTenantId(binding.getTenantId());
        event.setActorUserId(actorUserId);
        event.setAction("consent.revoke");
        event.setResourceType("insurance_plan_binding");
        event.setResourceId(binding.getId());
        event.setMetadataJson(json(metadata));
        event.setCreatedAt(now);
        auditMapper.insert(event);
    }

    private InsuranceMobilePlanResponse response(
            InsurancePlanBindingEntity binding, InsurancePolicyEntity policy, InsuranceConsentRecordEntity consent
    ) {
        return new InsuranceMobilePlanResponse(binding.getTenantId(), binding.getId(), binding.getSubjectRef(), binding.getPolicyId(),
                policy == null ? null : policy.getPolicyNo(), binding.getPlanId(),
                planName(binding.getTenantId(), binding.getPlanId()), binding.getConsentId(),
                consent == null ? null : consent.getConsentVersion(), binding.getStatus(), binding.getBoundAt());
    }

    //update-begin---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】绑定展示计划名称-----------
    private String planName(Integer tenantId, String planId) {
        if (catalogMapper == null || tenantId == null || planId == null || planId.isBlank() || NONE_PLAN_ID.equals(planId)) {
            return null;
        }
        InsurancePlanCatalogEntity entity = catalogMapper.selectOne(
                new LambdaQueryWrapper<InsurancePlanCatalogEntity>()
                        .eq(InsurancePlanCatalogEntity::getTenantId, tenantId)
                        .eq(InsurancePlanCatalogEntity::getPlanId, planId)
                        .last("LIMIT 1"));
        return entity == null ? null : entity.getName();
    }
    //update-end---author:ai-agent ---date:2026-08-25  for：【保险侧用户服务关系一期】绑定展示计划名称-----------

    private void requireActiveTenant(int tenantId) {
        if (subjectMapper.countActiveTenant(tenantId) < 1) {
            throw InsuranceApiException.forbidden("requested insurance tenant is not active");
        }
    }

    private static BigDecimal count(BigDecimal value, BigDecimal fallback, String field) {
        BigDecimal normalized = value == null ? fallback : value;
        if (normalized == null || normalized.signum() <= 0 || normalized.compareTo(BigDecimal.valueOf(366)) > 0) {
            throw InsuranceApiException.badRequest(field + " must be greater than 0 and at most 366");
        }
        return normalized;
    }

    private static BigDecimal completed(
            InsuranceMobilePlanRequest.Feedback request, String feedbackType, BigDecimal expectedCount
    ) {
        BigDecimal value = request.completedCount();
        if (value == null) {
            value = switch (feedbackType) {
                case "completed" -> expectedCount;
                case "partially_completed" -> expectedCount.multiply(BigDecimal.valueOf(0.5));
                default -> BigDecimal.ZERO;
            };
        }
        if (value.signum() < 0 || value.compareTo(expectedCount) > 0) {
            throw InsuranceApiException.badRequest("completedCount must be between 0 and expectedCount");
        }
        return value;
    }

    private static int positiveTenant(String value) {
        try {
            int tenant = Integer.parseInt(required(value, "tenantId", 16));
            if (tenant <= 0) throw new NumberFormatException();
            return tenant;
        } catch (NumberFormatException e) {
            throw InsuranceApiException.badRequest("tenantId must be a positive integer");
        }
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value == null ? Map.of() : value); }
        catch (JsonProcessingException e) { throw InsuranceApiException.badRequest("metadata is invalid"); }
    }

    private static String required(String value, String field, int max) {
        String normalized = trim(value, max);
        if (normalized == null) throw InsuranceApiException.badRequest(field + " is required");
        return normalized;
    }

    private static String optional(String value, String fallback, int max) {
        String normalized = trim(value, max);
        return normalized == null ? fallback : normalized;
    }

    private static String trim(String value, int max) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim();
        if (normalized.length() > max) throw InsuranceApiException.badRequest("value exceeds maximum length " + max);
        return normalized;
    }

    private static String uuid() { return UUID.randomUUID().toString().replace("-", ""); }
}
