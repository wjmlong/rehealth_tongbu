package org.jeecg.modules.rehealth.ingest.writer;

import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;

public interface HardwareTelemetryWriter {
    HardwareWriteResult write(TelemetryBatchRequestDto request);

    default HardwareWriteResult writeViomi(TelemetryBatchRequestDto request) {
        return write(request);
    }

    boolean isDurable();

    String writerType();
}
