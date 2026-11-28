package org.jeecg.modules.rehealth.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReHealthRuntimeSafetyValidatorTest {
    @Test
    void acceptsSafeProductionAndStagingConfigurations() {
        assertDoesNotThrow(() -> validate(safeConfiguration("production")));
        assertDoesNotThrow(() -> validate(safeConfiguration("staging")));
    }

    @Test
    void rejectsFixedSmsCodesAndUnauthenticatedViomiInProtectedRuntime() {
        Map<String, Object> staging = safeConfiguration("staging");
        staging.put("JEECG_SMS_DEV_MODE", "true");
        assertRejected(staging, "SMS_DEV_MODE_FORBIDDEN");
        staging.remove("JEECG_SMS_DEV_MODE");
        staging.put("rehealth.viomi.require-auth", "false");
        assertRejected(staging, "VIOMI_AUTH_REQUIRED");
    }

    @Test
    void acceptsExplicitDevelopmentAndDemoConfigurations() {
        assertDoesNotThrow(() -> validate(Map.of(
                "rehealth.runtime.mode", "development",
                "rehealth.attribution.mode", "pias"
        )));
        assertDoesNotThrow(() -> validate(Map.of(
                "rehealth.runtime.mode", "demo",
                "rehealth.demo.enabled", "true",
                "rehealth.attribution.mode", "demo_mock",
                "rehealth.attribution.provenance", "demo_mock"
        )));
    }

    @Test
    void rejectsDemoAttributionInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.attribution.mode", "demo_mock");

        assertRejected(properties, "ATTRIBUTION_MODE_UNSAFE");
    }

    @Test
    void rejectsDisabledSoftwarePersistenceInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.software-db.enabled", "false");

        assertRejected(properties, "SOFTWARE_DB_REQUIRED");
    }

    @Test
    void tenantMembershipInsuranceScopeIsDevelopmentOnly() {
        Map<String, Object> staging = safeConfiguration("staging");
        staging.put("rehealth.insurance.tenant-membership-dev-scope-enabled", "true");
        assertRejected(staging, "INSURANCE_DEV_SCOPE_FORBIDDEN");

        assertDoesNotThrow(() -> validate(Map.of(
                "rehealth.runtime.mode", "development",
                "rehealth.attribution.mode", "pias",
                "rehealth.insurance.tenant-membership-dev-scope-enabled", "true"
        )));
    }

    @Test
    void rejectsExternalHttpServiceUrlInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.model-service.base-url", "http://models.example.com");

        assertRejected(properties, "SECURE_URL_REQUIRED");
    }

    @Test
    void rejectsEmbeddedProviderSecretInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.provider-credentials.embedded-secret", "do-not-ship");

        assertRejected(properties, "EMBEDDED_SECRET_FORBIDDEN");
    }

    @Test
    void rejectsMissingMountedHealthAgentCredentialInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.remove("rehealth.health-agent.internal-token-file");

        assertRejected(properties, "AGENT_INTERNAL_TOKEN_REQUIRED");
    }

    @Test
    void rejectsMissingMountedDeviceCredentialInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.remove("rehealth.device-service.internal-token-file");

        assertRejected(properties, "DEVICE_INTERNAL_TOKEN_REQUIRED");
    }

    @Test
    void acceptsProtectedLangChain4jWithHttpsAndSecretFile() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.health-agent.engine", "langchain4j");
        properties.put("rehealth.health-agent.langchain4j.base-url", "https://api.example.com");
        properties.put("rehealth.health-agent.langchain4j.api-key-file", "/run/secrets/provider");
        properties.put("rehealth.health-agent.langchain4j.model", "health-chat-model");

        assertDoesNotThrow(() -> validate(properties));
    }

    @Test
    void rejectsEmbeddedLangChain4jSecretInProduction() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.health-agent.engine", "langchain4j");
        properties.put("rehealth.health-agent.langchain4j.base-url", "https://api.example.com");
        properties.put("rehealth.health-agent.langchain4j.api-key", "do-not-ship");
        properties.put("rehealth.health-agent.langchain4j.api-key-file", "/run/secrets/provider");
        properties.put("rehealth.health-agent.langchain4j.model", "health-chat-model");

        assertRejected(properties, "EMBEDDED_LLM_SECRET_FORBIDDEN");
    }

    @Test
    void acceptsProtectedVisionProviderOnlyWithHttpsAndSecretFile() {
        Map<String, Object> properties = safeConfiguration("production");
        properties.put("rehealth.vision.enabled", "true");
        properties.put("rehealth.vision.base-url", "https://vision.example.com/v1");
        properties.put("rehealth.vision.api-key-file", "/run/secrets/vision-provider");
        properties.put("rehealth.vision.model", "gpt-5.6-luna");

        assertDoesNotThrow(() -> validate(properties));

        properties.put("rehealth.vision.api-key", "do-not-ship");
        assertRejected(properties, "EMBEDDED_VISION_SECRET_FORBIDDEN");
    }

    private static Map<String, Object> safeConfiguration(String mode) {
        Map<String, Object> properties = new HashMap<>();
        properties.put("rehealth.runtime.mode", mode);
        properties.put("rehealth.software-db.enabled", "true");
        properties.put("rehealth.device-service.enabled", "true");
        properties.put("rehealth.timescale.enabled", "true");
        properties.put("rehealth.model-service.require-real-model", "true");
        properties.put("rehealth.model-service.base-url", "https://model.internal.example");
        properties.put("rehealth.device-service.base-url", "https://device.internal.example");
        properties.put("rehealth.device-service.internal-token-file", "/run/secrets/device-internal");
        properties.put("rehealth.attribution-service.base-url", "https://pias.internal.example");
        properties.put("rehealth.attribution-service.internal-token", "synthetic-test-token");
        properties.put("rehealth.health-agent.internal-token-file", "/run/secrets/agent-internal");
        properties.put("rehealth.attribution.mode", "pias");
        return properties;
    }

    private static void validate(Map<String, Object> properties) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", properties));
        ReHealthRuntimeSafetyValidator.validate(environment);
    }

    private static void assertRejected(Map<String, Object> properties, String code) {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> validate(properties));
        assertTrue(error.getMessage().contains(code));
    }
}
