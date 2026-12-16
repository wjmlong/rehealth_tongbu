package org.jeecg.modules.rehealth.insurance;

import java.time.LocalDateTime;

public record InsuranceMobilePlanRevokeResponse(
        Integer tenantId,
        String bindingId,
        String planId,
        String status,
        LocalDateTime consentRevokedAt,
        LocalDateTime unboundAt,
        boolean idempotentReplay
) {
}
