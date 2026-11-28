package org.jeecg.modules.rehealth.viomi;

import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Orchestrates the Viomi active-report flow: authenticate, map to the canonical telemetry batch,
 * and persist through the verified device binding and current telemetry authority.
 */
@Service
public class ViomiReportService {

    private static final Logger log = LoggerFactory.getLogger(ViomiReportService.class);

    private final ViomiJwtVerifier jwtVerifier;
    private final ViomiTelemetryMapper mapper;
    private final ViomiTelemetryPersistence persistence;
    private final ViomiAdapterProperties properties;

    public ViomiReportService(ViomiJwtVerifier jwtVerifier, ViomiTelemetryMapper mapper,
                              ViomiTelemetryPersistence persistence, ViomiAdapterProperties properties) {
        this.jwtVerifier = jwtVerifier;
        this.mapper = mapper;
        this.persistence = persistence;
        this.properties = properties;
    }

    public ViomiAck handle(ViomiReportEnvelope envelope, String authorizationHeader) {
        if (!properties.isEnabled()) {
            log.warn("Viomi adapter is disabled; dropping report for dataType={}", envelope.DataType);
            return ViomiAck.fail("adapter disabled");
        }
        String token = resolveToken(envelope, authorizationHeader);
        ViomiAuthResult auth = jwtVerifier.verify(token);
        boolean signedDevice = auth.valid && auth.imei != null && !auth.imei.isBlank();
        if (properties.isRequireAuth() && !signedDevice) {
            log.warn("Viomi report auth failed for dataType={}", envelope.DataType);
            return ViomiAck.fail("auth failed");
        }

        String imei = firstNonBlank(auth.imei, envelope.Imei);
        if (imei == null || !imei.matches("[0-9]{8,32}")
                || (auth.imei != null && envelope.Imei != null && !imei.equals(envelope.Imei.trim()))) {
            return ViomiAck.fail("device binding rejected");
        }
        TelemetryBatchRequestDto batch = mapper.toBatch(envelope, imei);

        if (batch.measurements.isEmpty() && batch.sleepSessions.isEmpty() && batch.activitySessions.isEmpty()) {
            log.debug("Viomi report for dataType={} produced no persistable records; ack received", envelope.DataType);
            return ViomiAck.ok();
        }

        // Optional-auth fixture mode can acknowledge empty reports, but cannot establish connector provenance.
        if (!signedDevice) return ViomiAck.fail("verified source required");
        try {
            persistence.write(null, batch);
            return ViomiAck.ok();
        } catch (RuntimeException e) {
            log.warn("Viomi batch was not persisted");
            return ViomiAck.fail("persistence error");
        }
    }

    private String resolveToken(ViomiReportEnvelope envelope, String authorizationHeader) {
        if (authorizationHeader != null && authorizationHeader.toLowerCase().startsWith("bearer ")) {
            return authorizationHeader.substring(7).trim();
        }
        if (envelope.AccessToken != null && !envelope.AccessToken.isBlank()) {
            return envelope.AccessToken;
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}
