package org.jeecg.rehealth.cutover;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Reads the audit produced by the signed cutover gate from operator-owned, read-only deployment files. */
public final class TelemetryCutoverAudit {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TelemetryCutoverAudit() {
    }

    public static boolean timescale(Path auditFile) throws IOException {
        try (var input = Files.newInputStream(auditFile)) {
            JsonNode audit = MAPPER.readTree(input);
            if (audit != null && "rehealth.gateway-cutover-audit.v1".equals(audit.path("schemaVersion").asText())
                    && "telemetry-authority-cutover".equals(audit.path("action").asText())
                    && "applied".equals(audit.path("status").asText())
                    && "timescale".equals(audit.path("authority").asText())
                    && "rehealth-device-service".equals(audit.path("routeOwner").asText())
                    && isDigest(audit, "reconciliationSha256") && isDigest(audit, "signatureSha256")
                    && isDigest(audit, "publicKeySha256") && audit.path("gitSha").asText().matches("[0-9a-f]{40}")
                    && !audit.path("ciSigner").asText().isBlank() && !audit.path("recordedAt").asText().isBlank()) {
                return true;
            }
            throw new IOException("Invalid telemetry cutover audit");
        } catch (NoSuchFileException exception) {
            return false;
        }
    }

    private static boolean isDigest(JsonNode audit, String name) {
        return audit.path(name).asText().matches("[0-9a-f]{64}");
    }
}
