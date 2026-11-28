package org.jeecg.modules.rehealth.viomi;

import org.jeecg.modules.rehealth.ingest.DeviceTelemetryClient;
import org.jeecg.modules.rehealth.ingest.HardwareIngestionPort;
import org.jeecg.modules.rehealth.ingest.TelemetryAuthority;
import org.jeecg.modules.rehealth.ingest.writer.HardwarePersistenceUnavailableException;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchResponseDto;
import org.jeecg.modules.rehealth.repository.ReHealthBusinessRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ViomiTelemetryPersistence {
    private final ReHealthBusinessRepository bindings;
    private final HardwareIngestionPort legacy;
    private final DeviceTelemetryClient device;
    private final TelemetryAuthority authority;

    public ViomiTelemetryPersistence(ReHealthBusinessRepository bindings, HardwareIngestionPort legacy,
                                    DeviceTelemetryClient device, TelemetryAuthority authority) {
        this.bindings = bindings;
        this.legacy = legacy;
        this.device = device;
        this.authority = authority;
    }

    TelemetryBatchResponseDto write(String sessionUser, TelemetryBatchRequestDto batch) {
        List<String> owners = bindings.activeViomiOwners(batch.deviceId);
        if (owners.size() != 1 || (sessionUser != null && !sessionUser.equals(owners.get(0)))) {
            throw new SecurityException("Viomi binding is missing, ambiguous, or owned by another user");
        }
        String owner = owners.get(0);
        TelemetryBatchResponseDto receipt;
        if (authority.timescale()) {
            receipt = device.writeViomi(owner, batch);
        } else {
            batch.userId = owner;
            receipt = legacy.acceptViomi(batch);
        }
        if (receipt == null || !receipt.accepted || !receipt.persisted
                || receipt.receiptId == null || receipt.receiptId.isBlank()) {
            throw new HardwarePersistenceUnavailableException("Viomi telemetry was not durably persisted");
        }
        return receipt;
    }
}
