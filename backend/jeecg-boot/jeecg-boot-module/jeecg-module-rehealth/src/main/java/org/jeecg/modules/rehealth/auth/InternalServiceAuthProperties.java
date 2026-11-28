package org.jeecg.modules.rehealth.auth;

import org.jeecg.modules.rehealth.config.MountedSecret;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InternalServiceAuthProperties {
    private final String serviceCredential;

    @Autowired
    public InternalServiceAuthProperties(
            @Value("${rehealth.internal-auth.service-credential:${REHEALTH_INTERNAL_SERVICE_CREDENTIAL:}}") String serviceCredential,
            @Value("${rehealth.internal-auth.service-credential-file:${REHEALTH_INTERNAL_SERVICE_CREDENTIAL_FILE:}}") String credentialFile,
            @Value("${rehealth.runtime.mode:${REHEALTH_RUNTIME_MODE:development}}") String runtimeMode
    ) {
        this.serviceCredential = MountedSecret.resolve(credentialFile,
                "development".equalsIgnoreCase(runtimeMode) || "demo".equalsIgnoreCase(runtimeMode)
                        ? serviceCredential : "");
    }

    InternalServiceAuthProperties(String serviceCredential) {
        this(serviceCredential, "", "development");
    }

    String serviceCredential() {
        return serviceCredential;
    }
}
