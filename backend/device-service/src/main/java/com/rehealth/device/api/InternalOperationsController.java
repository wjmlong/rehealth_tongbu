package com.rehealth.device.api;

import com.rehealth.contracts.telemetry.v1.RecentTelemetryResponse;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchRequest;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchResponse;
import com.rehealth.device.application.InternalOperationsService;
import com.rehealth.device.application.InterventionTelemetryContext;
import com.rehealth.device.application.UserHealthSummary;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Hidden
@RestController
@RequestMapping("/rehealth/internal/v1/operations")
public class InternalOperationsController {
    private final InternalOperationsService operationsService;
    private final com.rehealth.device.application.DeviceTelemetryService telemetryService;

    public InternalOperationsController(InternalOperationsService operationsService,
            com.rehealth.device.application.DeviceTelemetryService telemetryService) {
        this.operationsService = operationsService;
        this.telemetryService = telemetryService;
    }

    @GetMapping("/status")
    public ResponseEntity<ApiEnvelope<Map<String, String>>> status(
            @RequestHeader(value = "X-ReHealth-Service-Credential", required = false) String credential
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(operationsService.status(credential)));
    }

    @GetMapping("/users/{userId}/health")
    public ResponseEntity<ApiEnvelope<UserHealthSummary>> userHealth(
            @RequestHeader(value = "X-ReHealth-Service-Credential", required = false) String credential,
            @PathVariable String userId,
            @RequestParam String tenantId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(operationsService.userHealth(credential, tenantId, userId)));
    }

    @GetMapping("/users/{userId}/insurance-recent")
    public ResponseEntity<ApiEnvelope<RecentTelemetryResponse>> insuranceRecent(
            @RequestHeader(value = "X-ReHealth-Service-Credential", required = false) String credential,
            @PathVariable String userId, @RequestParam String tenantId,
            @RequestParam(defaultValue = "200") int limit
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(operationsService.insuranceRecent(credential, tenantId, userId, limit)));
    }

    @PostMapping("/viomi/users/{userId}/batch")
    public ResponseEntity<ApiEnvelope<TelemetryBatchResponse>> writeViomi(
            @RequestHeader(value = "X-ReHealth-Service-Credential", required = false) String credential,
            @PathVariable String userId, @RequestBody TelemetryBatchRequest batch
    ) {
        operationsService.requireCredential(credential);
        return ResponseEntity.ok(ApiEnvelope.ok(telemetryService.acceptViomi(userId, batch)));
    }

    @GetMapping("/users/{userId}/intervention-context")
    public ResponseEntity<ApiEnvelope<InterventionTelemetryContext>> interventionContext(
            @RequestHeader(value = "X-ReHealth-Service-Credential", required = false) String credential,
            @PathVariable String userId,
            @RequestParam String tenantId,
            @RequestParam(defaultValue = "Asia/Shanghai") String timeZone
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                operationsService.interventionContext(credential, tenantId, userId, timeZone)
        ));
    }
}
