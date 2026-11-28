package org.jeecg.modules.rehealth.viomi;

import org.jeecg.modules.rehealth.mobile.dto.TelemetryBatchRequestDto;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ViomiReportTrustTest {
    @Test
    void onlySignedBoundDeviceReportsReachConnectorPersistence() {
        var verifier = mock(ViomiJwtVerifier.class);
        var mapper = mock(ViomiTelemetryMapper.class);
        var persistence = mock(ViomiTelemetryPersistence.class);
        var properties = mock(ViomiAdapterProperties.class);
        when(properties.isEnabled()).thenReturn(true);
        var service = new ViomiReportService(verifier, mapper, persistence, properties);
        var envelope = new ViomiReportEnvelope();
        envelope.Imei = "12345678";
        var batch = new TelemetryBatchRequestDto();
        batch.measurements.add(Map.of("id", "synthetic"));
        when(mapper.toBatch(envelope, envelope.Imei)).thenReturn(batch);
        when(verifier.verify(null)).thenReturn(ViomiAuthResult.failed());
        assertEquals(0, service.handle(envelope, null).code);
        verifyNoInteractions(persistence);
        when(verifier.verify("fixture")).thenReturn(ViomiAuthResult.success("local", envelope.Imei));
        assertEquals(1, service.handle(envelope, "Bearer fixture").code);
        verify(persistence).write(null, batch);
    }
}
