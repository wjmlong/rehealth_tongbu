package org.jeecg.modules.rehealth.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;

@Component
public final class ReHealthRuntimeSafetyValidator implements InitializingBean {
    private final Environment environment;

    public ReHealthRuntimeSafetyValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        validate(environment);
    }

    static void validate(Environment environment) {
        RuntimeMode runtimeMode = RuntimeMode.parse(property(environment, "rehealth.runtime.mode", "development"));
        AttributionMode attributionMode = AttributionMode.parse(property(
                environment,
                "rehealth.attribution.mode",
                "pias"
        ));
        String healthAgentEngine = property(
                environment,
                "rehealth.health-agent.engine",
                "model-service"
        ).toLowerCase(Locale.ROOT);
        if (!List.of("model-service", "legacy", "langchain4j").contains(healthAgentEngine)) {
            reject("INVALID_HEALTH_AGENT_ENGINE", "expected model-service or langchain4j");
        }
        if (runtimeMode != RuntimeMode.DEVELOPMENT
                && enabled(environment, "rehealth.insurance.tenant-membership-dev-scope-enabled")) {
            reject(
                    "INSURANCE_DEV_SCOPE_FORBIDDEN",
                    "tenant-membership insurer scope is allowed only in development"
            );
        }

        if (runtimeMode.isProtected()) {
            if (environment.getProperty("JEECG_SMS_DEV_MODE", Boolean.class, false)) {
                reject("SMS_DEV_MODE_FORBIDDEN", "fixed SMS codes are allowed only in development");
            }
            if (!environment.getProperty("rehealth.viomi.require-auth", Boolean.class, true)) {
                reject("VIOMI_AUTH_REQUIRED", "Viomi callback authentication is required in production and staging");
            }
            requireEnabled(environment, "rehealth.software-db.enabled", "SOFTWARE_DB_REQUIRED");
            requireEnabled(environment, "rehealth.device-service.enabled", "DEVICE_SERVICE_REQUIRED");
            requireEnabled(environment, "rehealth.timescale.enabled", "TIMESCALE_REQUIRED");
            requireEnabled(environment, "rehealth.model-service.require-real-model", "REAL_MODEL_REQUIRED");
            if (attributionMode != AttributionMode.PIAS) {
                reject("ATTRIBUTION_MODE_UNSAFE", "demo_mock attribution is forbidden in production and staging");
            }
            for (String propertyName : List.of(
                    "rehealth.model-service.base-url",
                    "rehealth.device-service.base-url",
                    "rehealth.attribution-service.base-url"
            )) {
                requireSecureUrl(environment, propertyName);
            }
            if (property(environment, "rehealth.attribution-service.internal-token", "").isBlank()
                    && property(environment, "rehealth.attribution-service.internal-token-file", "").isBlank()) {
                reject(
                        "PIAS_INTERNAL_TOKEN_REQUIRED",
                        "rehealth.attribution-service.internal-token is required in production and staging"
                );
            }
            if (!property(environment, "rehealth.health-agent.internal-token", "").isBlank()) {
                reject(
                        "EMBEDDED_AGENT_TOKEN_FORBIDDEN",
                        "health-agent internal credential must come from an external secret file"
                );
            }
            if (property(environment, "rehealth.health-agent.internal-token-file", "").isBlank()) {
                reject(
                        "AGENT_INTERNAL_TOKEN_REQUIRED",
                        "rehealth.health-agent.internal-token-file is required in production and staging"
                );
            }
            if (property(environment, "rehealth.device-service.internal-token-file", "").isBlank()) {
                reject(
                        "DEVICE_INTERNAL_TOKEN_REQUIRED",
                        "rehealth.device-service.internal-token-file is required in production and staging"
                );
            }
            if (!property(environment, "rehealth.provider-credentials.embedded-secret", "").isBlank()) {
                reject("EMBEDDED_SECRET_FORBIDDEN", "provider credentials must come from an external secret store");
            }
            if ("langchain4j".equals(healthAgentEngine)) {
                requireSecureUrl(environment, "rehealth.health-agent.langchain4j.base-url");
                if (!property(environment, "rehealth.health-agent.langchain4j.api-key", "").isBlank()) {
                    reject(
                            "EMBEDDED_LLM_SECRET_FORBIDDEN",
                            "LangChain4j provider credentials must come from an external secret file"
                    );
                }
                if (property(environment, "rehealth.health-agent.langchain4j.api-key-file", "").isBlank()) {
                    reject(
                            "LLM_SECRET_FILE_REQUIRED",
                            "rehealth.health-agent.langchain4j.api-key-file is required"
                    );
                }
                if (property(environment, "rehealth.health-agent.langchain4j.model", "").isBlank()) {
                    reject("LLM_MODEL_REQUIRED", "rehealth.health-agent.langchain4j.model is required");
                }
            }
            if (enabled(environment, "rehealth.vision.enabled")) {
                requireSecureUrl(environment, "rehealth.vision.base-url");
                if (!property(environment, "rehealth.vision.api-key", "").isBlank()) {
                    reject(
                            "EMBEDDED_VISION_SECRET_FORBIDDEN",
                            "vision provider credentials must come from an external secret file"
                    );
                }
                if (property(environment, "rehealth.vision.api-key-file", "").isBlank()) {
                    reject("VISION_SECRET_FILE_REQUIRED", "rehealth.vision.api-key-file is required");
                }
                if (property(environment, "rehealth.vision.model", "").isBlank()) {
                    reject("VISION_MODEL_REQUIRED", "rehealth.vision.model is required");
                }
            }
        }

        if (runtimeMode == RuntimeMode.DEMO && !enabled(environment, "rehealth.demo.enabled")) {
            reject("DEMO_FLAG_REQUIRED", "demo runtime requires rehealth.demo.enabled=true");
        }
        if (attributionMode == AttributionMode.DEMO_MOCK) {
            if (!enabled(environment, "rehealth.demo.enabled")) {
                reject("DEMO_FLAG_REQUIRED", "demo_mock attribution requires rehealth.demo.enabled=true");
            }
            if (!"demo_mock".equals(property(environment, "rehealth.attribution.provenance", ""))) {
                reject("DEMO_PROVENANCE_REQUIRED", "demo_mock attribution must expose demo_mock provenance");
            }
        }
    }

    private static void requireEnabled(Environment environment, String propertyName, String code) {
        if (!enabled(environment, propertyName)) {
            reject(code, propertyName + " must be true in production and staging");
        }
    }

    private static void requireSecureUrl(Environment environment, String propertyName) {
        String value = property(environment, propertyName, "");
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                reject("SECURE_URL_REQUIRED", propertyName + " must be an HTTPS URL without embedded credentials");
            }
        } catch (IllegalArgumentException error) {
            reject("SECURE_URL_REQUIRED", propertyName + " must be a valid HTTPS URL");
        }
    }

    private static boolean enabled(Environment environment, String propertyName) {
        return Boolean.parseBoolean(property(environment, propertyName, "false"));
    }

    private static String property(Environment environment, String name, String fallback) {
        return environment.getProperty(name, fallback).trim();
    }

    private static void reject(String code, String detail) {
        throw new IllegalStateException("REHEALTH_CONFIG_" + code + ": " + detail);
    }

    private enum RuntimeMode {
        PRODUCTION,
        STAGING,
        DEVELOPMENT,
        DEMO;

        private static RuntimeMode parse(String value) {
            try {
                return valueOf(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException error) {
                throw new IllegalStateException(
                        "REHEALTH_CONFIG_INVALID_RUNTIME_MODE: expected production, staging, development, or demo",
                        error
                );
            }
        }

        private boolean isProtected() {
            return this == PRODUCTION || this == STAGING;
        }
    }

}
