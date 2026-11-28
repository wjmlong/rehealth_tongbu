package com.rehealth.device.port;

import com.rehealth.device.domain.DeviceClaims;

public interface IdentityAuthorizationPort {
    DeviceClaims authorize(String accessToken, String tenantId, String deviceId);

    default DeviceClaims authorizeRecent(String accessToken, String tenantId) {
        return authorize(accessToken, tenantId, null);
    }

    default boolean ready() {
        return true;
    }
}
