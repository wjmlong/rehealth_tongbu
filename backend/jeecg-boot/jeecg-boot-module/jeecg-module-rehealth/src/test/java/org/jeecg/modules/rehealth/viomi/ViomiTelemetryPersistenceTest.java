package org.jeecg.modules.rehealth.viomi;

import org.jeecg.modules.rehealth.ingest.DeviceTelemetryClient;
import org.jeecg.modules.rehealth.ingest.HardwareIngestionPort;
import org.jeecg.modules.rehealth.ingest.TelemetryAuthority;
import org.jeecg.modules.rehealth.ingest.writer.HardwarePersistenceUnavailableException;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;
import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchResponseDto;
import org.jeecg.modules.rehealth.repository.ReHealthBusinessRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ViomiTelemetryPersistenceTest {
    private final ReHealthBusinessRepository bindings = mock(ReHealthBusinessRepository.class);
    private final HardwareIngestionPort legacy = mock(HardwareIngestionPort.class);
    private final DeviceTelemetryClient device = mock(DeviceTelemetryClient.class);
    private final TelemetryAuthority authority = mock(TelemetryAuthority.class);
    private final ViomiTelemetryPersistence persistence = new ViomiTelemetryPersistence(bindings, legacy, device, authority);

    @Test
    void signedAuthorityUsesDeviceReceiptsForPushAndPullWithoutLegacyFallback() {
        var batch = batch();
        var receipt = new TelemetryBatchResponseDto();
        receipt.accepted = receipt.persisted = true;
        receipt.receiptId = "fixture-receipt";
        when(bindings.activeViomiOwners(batch.deviceId)).thenReturn(List.of("bound-user"));
        when(authority.timescale()).thenReturn(true);
        when(device.writeViomi("bound-user", batch)).thenReturn(receipt, receipt, null);
        assertSame(receipt, persistence.write(null, batch));
        assertSame(receipt, persistence.write("bound-user", batch));
        assertNull(batch.userId);
        assertThrows(HardwarePersistenceUnavailableException.class, () -> persistence.write(null, batch));
        verifyNoInteractions(legacy);
    }

    @Test
    void legacyAuthorityRequiresACommittedReceiptAndUsesTheBoundOwner() {
        var batch = batch();
        when(bindings.activeViomiOwners(batch.deviceId)).thenReturn(List.of("bound-user"));
        var receipt = new TelemetryBatchResponseDto();
        receipt.accepted = receipt.persisted = true;
        when(legacy.acceptViomi(batch)).thenReturn(receipt);
        assertThrows(HardwarePersistenceUnavailableException.class, () -> persistence.write(null, batch));
        receipt.receiptId = "fixture-receipt";
        assertSame(receipt, persistence.write("bound-user", batch));
        org.junit.jupiter.api.Assertions.assertEquals("bound-user", batch.userId);
        verifyNoInteractions(device);
    }

    @Test
    void rejectsMissingAmbiguousOrForeignBindingsBeforeChoosingAnAuthority() {
        var batch = batch();
        when(bindings.activeViomiOwners(batch.deviceId)).thenReturn(
                List.of(), List.of("bound-user", "other-user"), List.of("bound-user"));
        assertThrows(SecurityException.class, () -> persistence.write(null, batch));
        assertThrows(SecurityException.class, () -> persistence.write(null, batch));
        assertThrows(SecurityException.class, () -> persistence.write("other-user", batch));
        verifyNoInteractions(authority, device, legacy);
    }

    private TelemetryBatchRequestDto batch() {
        var batch = new TelemetryBatchRequestDto();
        batch.deviceId = ViomiPullService.deviceId("7809101598");
        return batch;
    }
}
