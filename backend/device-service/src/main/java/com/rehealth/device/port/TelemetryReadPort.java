package com.rehealth.device.port;

import com.rehealth.contracts.telemetry.v1.RecentTelemetryResponse;
import com.rehealth.device.application.InterventionTelemetryContext;
import com.rehealth.device.application.UserHealthSummary;
import com.rehealth.device.domain.DeviceClaims;

import java.time.ZoneId;

public interface TelemetryReadPort {
    RecentTelemetryResponse recent(DeviceClaims claims, int limit);

    default RecentTelemetryResponse recentWithPersonalHistory(DeviceClaims claims, int limit) {
        return recent(claims, limit);
    }

    /**
     * Aggregated health summary for one user inside one validated tenant.
     * Intended for trusted administrative callers only.
     */
    default UserHealthSummary healthSummaryForUser(String tenantId, String userId) {
        throw new UnsupportedOperationException("user health summary is not supported");
    }

    default InterventionTelemetryContext interventionContext(
            String tenantId,
            String userId,
            ZoneId timeZone
    ) {
        throw new UnsupportedOperationException("intervention context is not supported");
    }

    default boolean ready() {
        return true;
    }
}
