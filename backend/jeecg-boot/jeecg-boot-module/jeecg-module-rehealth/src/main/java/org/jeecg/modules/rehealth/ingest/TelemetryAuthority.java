package org.jeecg.modules.rehealth.ingest;

import org.jeecg.rehealth.cutover.TelemetryCutoverAudit;
import org.jeecg.modules.rehealth.ingest.writer.HardwarePersistenceUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;

@Component
public class TelemetryAuthority {
    private final Path auditFile;

    public TelemetryAuthority(@Value("${REHEALTH_TELEMETRY_CUTOVER_AUDIT_FILE:}") String auditFile) {
        this.auditFile = auditFile.isBlank() ? null : Path.of(auditFile);
    }

    public boolean timescale() {
        if (auditFile == null) return false;
        try {
            return TelemetryCutoverAudit.timescale(auditFile);
        } catch (IOException | SecurityException exception) {
            throw unavailable();
        }
    }

    private HardwarePersistenceUnavailableException unavailable() {
        return new HardwarePersistenceUnavailableException("telemetry authority audit is unavailable or invalid");
    }
}
