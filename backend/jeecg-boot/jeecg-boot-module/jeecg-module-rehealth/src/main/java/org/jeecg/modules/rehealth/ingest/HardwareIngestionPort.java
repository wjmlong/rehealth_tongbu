package org.jeecg.modules.rehealth.ingest;

import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchResponseDto;

public interface HardwareIngestionPort {
    default TelemetryBatchResponseDto acceptViomi(TelemetryBatchRequestDto request) {
        throw new IllegalStateException("Verified Viomi ingestion is unavailable");
    }

    TelemetryBatchResponseDto acceptBatch(TelemetryBatchRequestDto request);
}
