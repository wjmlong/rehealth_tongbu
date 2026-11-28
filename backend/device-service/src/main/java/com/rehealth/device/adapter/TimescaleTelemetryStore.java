package com.rehealth.device.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchRequest;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchResponse;
import com.rehealth.contracts.telemetry.v1.TelemetryValidationResult;
import com.rehealth.device.application.DeviceRequestException;
import com.rehealth.device.domain.DeviceClaims;
import com.rehealth.device.port.TelemetryWritePort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

@Component
@Primary
@ConditionalOnProperty(name = "rehealth.hardware-db.enabled", havingValue = "true")
public class TimescaleTelemetryStore implements TelemetryWritePort {
    private static final String PERSISTED_EVENT = "rehealth.telemetry.persisted.v1";
    private static final String QUALITY_EVENT = "rehealth.telemetry.quality.v1";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final TimescaleBatchRepository batches;
    private final TimescaleRecordWriter records;
    private final TelemetryPayloadCodec payloads;

    public TimescaleTelemetryStore(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ObjectMapper objectMapper
    ) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.payloads = new TelemetryPayloadCodec(objectMapper);
        this.batches = new TimescaleBatchRepository(jdbc, payloads);
        this.records = new TimescaleRecordWriter(jdbc, payloads);
    }

    @Override
    public TelemetryBatchResponse write(
            DeviceClaims claims,
            TelemetryBatchRequest request,
            TelemetryValidationResult validation
    ) {
        return write(claims, request, validation, false);
    }

    @Override
    public TelemetryBatchResponse writeViomi(DeviceClaims claims, TelemetryBatchRequest request,
                                              TelemetryValidationResult validation) {
        return write(claims, request, validation, true);
    }

    private TelemetryBatchResponse write(DeviceClaims claims, TelemetryBatchRequest request,
                                         TelemetryValidationResult validation, boolean viomi) {
        try {
            TelemetryBatchResponse response =
                    transactions.execute(status -> writeTransaction(claims, request, validation, viomi));
            if (response == null) {
                throw unavailable();
            }
            return response;
        } catch (DeviceRequestException exception) {
            throw exception;
        } catch (DataAccessException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof java.sql.SQLException sql && "RH409".equals(sql.getSQLState())) {
                    throw new DeviceRequestException(HttpStatus.CONFLICT, "TELEMETRY_SOURCE_CONFLICT");
                }
            }
            throw unavailable(exception);
        } catch (TransactionException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public boolean ready() {
        try {
            Integer value = jdbc.queryForObject("SELECT 1", Integer.class);
            return value != null && value == 1;
        } catch (DataAccessException exception) {
            return false;
        }
    }

    public String replay(String tenantId, String receiptId, String actorId, String reason) {
        try {
            String result = transactions.execute(
                    status -> batches.replay(tenantId, receiptId, actorId, reason));
            if (result == null) {
                throw unavailable();
            }
            return result;
        } catch (DeviceRequestException exception) {
            throw exception;
        } catch (DataAccessException | TransactionException exception) {
            throw unavailable(exception);
        }
    }

    private TelemetryBatchResponse writeTransaction(
            DeviceClaims claims,
            TelemetryBatchRequest request,
            TelemetryValidationResult validation,
            boolean viomi
    ) {
        // Different batch IDs can overlap the same source keys in different orders.
        batches.lock(claims);
        StoredTelemetryBatch replay = batches.findReplay(claims, request.batchId);
        if (replay == null && viomi && "0".equals(claims.tenantId())) {
            // The migration preserves pre-cutover receipts under the reserved legacy tenant.
            var imported = batches.findReplay(new DeviceClaims(claims.userId(), "legacy", claims.deviceId()), request.batchId);
            if (imported != null) {
                verifyContent(imported, request);
                var result = response(request.batchId, imported.receiptId(), true, imported.counts(), imported.rejectedCount());
                result.queued = false;
                result.durableQueue = false;
                result.queueType = "none";
                result.ingestStage = "IMPORTED_PERSISTED";
                return result;
            }
        }
        if (replay != null) {
            verifyContent(replay, request);
            return response(request.batchId, replay.receiptId(), true,
                    replay.counts(), replay.rejectedCount());
        }

        UUID batchDatabaseId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        Instant receivedAt = Instant.now();
        int rejectedCount = payloads.rejectedCount(request.quality);
        boolean inserted = batches.insertReceived(
                batchDatabaseId, receiptId, claims, request, validation, receivedAt);
        if (!inserted) {
            StoredTelemetryBatch concurrentReplay = batches.findReplay(claims, request.batchId);
            if (concurrentReplay != null) {
                verifyContent(concurrentReplay, request);
                return response(request.batchId, concurrentReplay.receiptId(), true,
                        concurrentReplay.counts(), concurrentReplay.rejectedCount());
            }
            throw unavailable();
        }

        batches.createReconciliation(batchDatabaseId, claims.tenantId());
        int qualityEventCount = records.write(batchDatabaseId, claims, request, receivedAt, viomi);
        batches.markPersisted(batchDatabaseId);

        batches.writeOutbox(batchDatabaseId, receiptId, claims, request, validation,
                receivedAt, PERSISTED_EVENT, rejectedCount, qualityEventCount);
        if (qualityEventCount > 0 || rejectedCount > 0) {
            batches.writeOutbox(batchDatabaseId, receiptId, claims, request, validation,
                    receivedAt, QUALITY_EVENT, rejectedCount, qualityEventCount);
        }

        batches.markEventPending(batchDatabaseId);
        return response(request.batchId, receiptId.toString(), false, validation, rejectedCount);
    }

    private void verifyContent(StoredTelemetryBatch stored, TelemetryBatchRequest request) {
        // Pre-V5 receipts retain their original replay semantics.
        if (stored.contentDigest() != null && !stored.contentDigest().equals(payloads.contentDigest(request))) {
            throw new DeviceRequestException(HttpStatus.CONFLICT, "TELEMETRY_BATCH_CONFLICT");
        }
    }

    private TelemetryBatchResponse response(
            String batchId,
            String receiptId,
            boolean duplicate,
            TelemetryValidationResult counts,
            int rejectedCount
    ) {
        TelemetryBatchResponse response = new TelemetryBatchResponse();
        response.batchId = batchId;
        response.receiptId = receiptId;
        response.status = duplicate ? "ACCEPTED_DUPLICATE" : "ACCEPTED_PERSISTED";
        response.accepted = true;
        response.persisted = true;
        response.queued = true;
        response.durableQueue = true;
        response.hardwareDbEnabled = true;
        response.rawSignalUploadEnabled = false;
        response.ingestStage = "EVENT_PENDING";
        response.ingestMode = "durable-outbox";
        response.queueType = "timescale-outbox";
        response.recordCount = counts.recordCount();
        response.measurementCount = counts.measurementCount();
        response.sleepSessionCount = counts.sleepSessionCount();
        response.activitySessionCount = counts.activitySessionCount();
        response.dietRecordCount = counts.dietRecordCount();
        response.signalChunkCount = counts.signalChunkCount();
        response.rejectedCount = rejectedCount;
        if (duplicate) {
            response.warnings.add(
                    "batch already persisted; original receipt returned without duplicate rows or events");
        }
        return response;
    }

    private DeviceRequestException unavailable() {
        return new DeviceRequestException(
                HttpStatus.SERVICE_UNAVAILABLE, "HARDWARE_PERSISTENCE_UNAVAILABLE");
    }

    private DeviceRequestException unavailable(Throwable cause) {
        return new DeviceRequestException(
                HttpStatus.SERVICE_UNAVAILABLE, "HARDWARE_PERSISTENCE_UNAVAILABLE", cause);
    }
}
