package com.rehealth.device.application;

import com.rehealth.contracts.telemetry.v1.RecentTelemetryResponse;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchRequest;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchResponse;
import com.rehealth.contracts.telemetry.v1.TelemetryContractValidator;
import com.rehealth.contracts.telemetry.v1.TelemetryValidationResult;
import com.rehealth.device.domain.DeviceClaims;
import com.rehealth.device.port.IdentityAuthorizationPort;
import com.rehealth.device.port.TelemetryReadPort;
import com.rehealth.device.port.TelemetryWritePort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class DeviceTelemetryService {
    private final TelemetryContractValidator validator;
    private final IdentityAuthorizationPort identityAuthorization;
    private final TelemetryWritePort telemetryWriter;
    private final TelemetryReadPort telemetryReader;

    public DeviceTelemetryService(
            TelemetryContractValidator validator,
            IdentityAuthorizationPort identityAuthorization,
            TelemetryWritePort telemetryWriter,
            TelemetryReadPort telemetryReader
    ) {
        this.validator = validator;
        this.identityAuthorization = identityAuthorization;
        this.telemetryWriter = telemetryWriter;
        this.telemetryReader = telemetryReader;
    }

    public TelemetryBatchResponse accept(String accessToken, String tenantId, TelemetryBatchRequest request) {
        requireAuthenticationContext(accessToken);
        TelemetryValidationResult validation = validate(request);
        if (vendorSource(request.source) || containsVendor(request.measurements, r -> r.source)
                || containsVendor(request.sleepSessions, r -> r.source) || containsVendor(request.activitySessions, r -> r.source)
                || containsVendor(request.dietRecords, r -> r.source)) {
            throw new DeviceRequestException(HttpStatus.FORBIDDEN, "VIOMI_SERVER_SOURCE_REQUIRED");
        }
        DeviceClaims claims = identityAuthorization.authorize(accessToken, tenantId, request.deviceId);
        return telemetryWriter.write(claims, request, validation);
    }

    public TelemetryBatchResponse acceptViomi(String userId, TelemetryBatchRequest request) {
        TelemetryValidationResult validation = validate(request);
        if (!"viomi_cloud".equals(request.source) || !request.deviceId.matches("viomi-[a-f0-9]{24}")) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "VIOMI_CONTEXT_INVALID");
        }
        return telemetryWriter.writeViomi(new DeviceClaims(userId, "0", request.deviceId), request, validation);
    }

    private static boolean vendorSource(String source) {
        return source != null && "viomi_cloud".equalsIgnoreCase(source.trim());
    }

    private static <T> boolean containsVendor(java.util.List<T> rows, java.util.function.Function<T,String> source) {
        return rows != null && rows.stream().anyMatch(row -> row != null && vendorSource(source.apply(row)));
    }

    private TelemetryValidationResult validate(TelemetryBatchRequest request) {
        TelemetryValidationResult validation = validator.validateClientRequest(request);
        if (!validation.valid()) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, validation.errors().get(0).code());
        }
        return validation;
    }

    public RecentTelemetryResponse recent(
            String accessToken,
            String tenantId,
            int limit
    ) {
        requireAuthenticationContext(accessToken);
        DeviceClaims claims = identityAuthorization.authorizeRecent(accessToken, tenantId);
        return telemetryReader.recent(claims, Math.max(1, Math.min(limit, 200)));
    }

    private void requireAuthenticationContext(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new DeviceRequestException(HttpStatus.UNAUTHORIZED, "USER_TOKEN_REQUIRED");
        }
    }
}
