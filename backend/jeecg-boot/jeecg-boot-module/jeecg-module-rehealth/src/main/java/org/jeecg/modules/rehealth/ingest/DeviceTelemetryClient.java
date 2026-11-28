package org.jeecg.modules.rehealth.ingest;

import org.jeecg.modules.rehealth.config.MountedSecret;
import org.jeecg.modules.rehealth.ingest.writer.HardwarePersistenceUnavailableException;
import org.jeecg.modules.rehealth.mobile.dto.RecentTelemetryResponseDto;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchResponseDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;

@Component
public class DeviceTelemetryClient {
    private final RestClient client;
    private final String credential;

    public DeviceTelemetryClient(
            @Value("${rehealth.device-service.base-url:${REHEALTH_DEVICE_SERVICE_BASE_URL:http://127.0.0.1:8091}}") String baseUrl,
            @Value("${rehealth.device-service.internal-token-file:${REHEALTH_DEVICE_SERVICE_INTERNAL_TOKEN_FILE:}}") String credentialFile
    ) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.credential = MountedSecret.resolve(credentialFile, "");
    }

    public TelemetryBatchResponseDto writeViomi(String owner, TelemetryBatchRequestDto batch) {
        requireCredential();
        try {
            return result(client.post().uri("/rehealth/internal/v1/operations/viomi/users/{userId}/batch", owner)
                    .header("X-ReHealth-Service-Credential", credential)
                    .body(batch).retrieve()
                    .body(new ParameterizedTypeReference<Envelope<TelemetryBatchResponseDto>>() {}));
        } catch (RestClientException exception) {
            throw unavailable();
        }
    }

    public RecentTelemetryResponseDto insuranceRecent(int tenant, String owner, int limit) {
        requireCredential();
        try {
            return result(client.get().uri(builder -> builder
                    .path("/rehealth/internal/v1/operations/users/{userId}/insurance-recent")
                    .queryParam("tenantId", tenant).queryParam("limit", limit).build(owner))
                    .header("X-ReHealth-Service-Credential", credential).retrieve()
                    .body(new ParameterizedTypeReference<Envelope<RecentTelemetryResponseDto>>() {}));
        } catch (RestClientException exception) {
            throw unavailable();
        }
    }

    private void requireCredential() {
        if (credential.isEmpty()) throw unavailable();
    }

    private static <T> T result(Envelope<T> response) {
        if (response == null || !response.success() || response.result() == null) throw unavailable();
        return response.result();
    }

    private static HardwarePersistenceUnavailableException unavailable() {
        return new HardwarePersistenceUnavailableException("Device Service telemetry is unavailable");
    }

    private record Envelope<T>(boolean success, T result) {}
}
