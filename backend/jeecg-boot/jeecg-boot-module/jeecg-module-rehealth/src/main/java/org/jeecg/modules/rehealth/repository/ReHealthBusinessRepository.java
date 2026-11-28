package org.jeecg.modules.rehealth.repository;

import org.jeecg.modules.rehealth.mobile.dto.AttributionEventsRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.AttributionResponseDto;
import org.jeecg.modules.rehealth.mobile.dto.DeviceBindRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.DeviceBindResponseDto;
import org.jeecg.modules.rehealth.mobile.dto.FeedbackRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.InterventionGenerateResponseDto;
import org.jeecg.modules.rehealth.mobile.dto.HealthInterviewSubmitRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.PatientProfileDto;
import org.jeecg.modules.rehealth.mobile.dto.RiskEvaluateResponseDto;
import org.jeecg.modules.rehealth.mobile.dto.RiskEvaluateRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.RhiManualHealthInputDto;
import org.jeecg.modules.rehealth.model.ModelCallAudit;

import java.util.Optional;
import java.util.List;
import java.time.Instant;

public interface ReHealthBusinessRepository {
    PatientProfileDto savePatientProfile(String userId, PatientProfileDto profile);

    Optional<PatientProfileDto> findPatientProfile(String userId);

    RhiManualHealthInputDto saveRhiManualHealthInput(String userId, RhiManualHealthInputDto input);

    Optional<RhiManualHealthInputDto> findRhiManualHealthInput(String userId);

    HealthInterviewSubmitRequestDto saveHealthInterview(String userId, HealthInterviewSubmitRequestDto request);

    Optional<HealthInterviewSubmitRequestDto> findLatestHealthInterview(String userId);

    void recordModelRequest(String userId, ModelCallAudit audit);

    DeviceBindResponseDto recordDeviceBinding(String userId, DeviceBindRequestDto request);

    boolean hasActiveDeviceBinding(String userId, String deviceId);

    default List<String> activeViomiOwners(String deviceId) {
        return List.of();
    }

    void saveRiskResult(String userId, String requestId, RiskEvaluateRequestDto request, RiskEvaluateResponseDto response);

    Optional<RiskEvaluateResponseDto> findLatestRiskResult(String userId);

    List<AttributionEventsRequestDto.AttributionHistoryPointDto> findAttributionHistory(String userId);

    List<AttributionEventsRequestDto.AttributionHistoryPointDto> findRiskHistory(String userId, int limit);

    void saveInterventionPlan(String userId, InterventionGenerateResponseDto response);

    Optional<InterventionGenerateResponseDto> findLatestInterventionPlan(String userId);

    Optional<InterventionGenerateResponseDto> findInterventionPlanInWindow(
            String userId,
            Instant startInclusive,
            Instant endExclusive
    );

    void saveFeedback(String userId, String interventionId, FeedbackRequestDto request);

    void recordAttributionResult(String userId, AttributionEventsRequestDto request, AttributionResponseDto response);
}
