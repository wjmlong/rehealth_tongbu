package com.rehealth.device.application;

import com.rehealth.device.config.ServiceCredentialProvider;
import com.rehealth.contracts.telemetry.v1.RecentTelemetryResponse;
import com.rehealth.device.domain.DeviceClaims;
import com.rehealth.device.port.TelemetryReadPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;

@Service
public class InternalOperationsService {
    private final ServiceCredentialProvider credentialProvider;
    private final TelemetryReadPort telemetryReader;

    public InternalOperationsService(
            ServiceCredentialProvider credentialProvider,
            TelemetryReadPort telemetryReader
    ) {
        this.credentialProvider = credentialProvider;
        this.telemetryReader = telemetryReader;
    }

    public Map<String, String> status(String suppliedCredential) {
        requireCredential(suppliedCredential);
        return Map.of("service", "device-service", "persistence", "PORT");
    }

    public UserHealthSummary userHealth(String suppliedCredential, String tenantId, String userId) {
        requireCredential(suppliedCredential);
        if (tenantId == null || tenantId.isBlank()) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "TENANT_ID_REQUIRED");
        }
        if (userId == null || userId.isBlank()) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "USER_ID_REQUIRED");
        }
        return telemetryReader.healthSummaryForUser(tenantId, userId);
    }

    public RecentTelemetryResponse insuranceRecent(String credential, String tenantId, String userId, int limit) {
        requireCredential(credential);
        if (tenantId == null || !tenantId.matches("[1-9][0-9]*") || userId == null || userId.isBlank()
                || limit < 1 || limit > 500) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "INVALID_RECENT_SCOPE");
        }
        return telemetryReader.recentWithPersonalHistory(new DeviceClaims(userId, tenantId, null), limit);
    }

    public InterventionTelemetryContext interventionContext(
            String suppliedCredential,
            String tenantId,
            String userId,
            String timeZone
    ) {
        requireCredential(suppliedCredential);
        if (tenantId == null || tenantId.isBlank()) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "TENANT_ID_REQUIRED");
        }
        if (userId == null || userId.isBlank()) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "USER_ID_REQUIRED");
        }
        try {
            ZoneId zoneId = ZoneId.of(timeZone == null || timeZone.isBlank()
                    ? "Asia/Shanghai"
                    : timeZone);
            return telemetryReader.interventionContext(tenantId, userId, zoneId);
        } catch (DateTimeException invalidTimeZone) {
            throw new DeviceRequestException(HttpStatus.BAD_REQUEST, "INVALID_TIME_ZONE");
        }
    }

    public void requireCredential(String suppliedCredential) {
        byte[] expected = credentialProvider.credential().getBytes(StandardCharsets.UTF_8);
        byte[] supplied = suppliedCredential == null
                ? new byte[0]
                : suppliedCredential.getBytes(StandardCharsets.UTF_8);
        if (expected.length == 0 || !MessageDigest.isEqual(expected, supplied)) {
            throw new DeviceRequestException(HttpStatus.FORBIDDEN, "SERVICE_CREDENTIAL_REJECTED");
        }
    }

}
