package com.rehealth.device.adapter;

import com.rehealth.contracts.telemetry.v1.ActivitySessionRecord;
import com.rehealth.contracts.telemetry.v1.DietRecord;
import com.rehealth.contracts.telemetry.v1.MeasurementRecord;
import com.rehealth.contracts.telemetry.v1.SleepSessionRecord;
import com.rehealth.contracts.telemetry.v1.TelemetryBatchRequest;
import com.rehealth.device.domain.DeviceClaims;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class TimescaleRecordWriter {
    private final JdbcTemplate jdbc;
    private final TelemetryPayloadCodec payloads;

    TimescaleRecordWriter(JdbcTemplate jdbc, TelemetryPayloadCodec payloads) {
        this.jdbc = jdbc;
        this.payloads = payloads;
    }

    int write(
            UUID batchId,
            DeviceClaims claims,
            TelemetryBatchRequest request,
            Instant receivedAt,
            boolean viomi
    ) {
        writeMeasurements(batchId, claims, request, viomi);
        writeSleep(batchId, claims, request, viomi);
        writeActivities(batchId, claims, request);
        writeDiet(batchId, claims, request);
        return writeQualityEvents(batchId, claims, request, receivedAt);
    }

    private void writeMeasurements(
            UUID batchId,
            DeviceClaims claims,
            TelemetryBatchRequest request,
            boolean viomi
    ) {
        List<MeasurementRecord> measurements =
                request.measurements == null ? List.of() : request.measurements;
        List<Object[]> rows = new ArrayList<>();
        for (int index = 0; index < measurements.size(); index++) {
            MeasurementRecord record = measurements.get(index);
            Object[] row = new Object[]{
                    UUID.randomUUID(), batchId, claims.tenantId(), claims.userId(), claims.deviceId(),
                    payloads.sourceId(record.id, request.batchId, "measurement", index), record.metricType,
                    payloads.timestamp(record.measuredAt), record.primaryValue, record.secondaryValue,
                    record.unit, record.qualityCode, record.source};
            rows.add(viomi ? appendLegacyComparison(row) : row);
        }
        writeRows("""
                INSERT INTO hardware_measurement (
                  id, upload_batch_id, tenant_id, user_id, device_id,
                  source_record_id, metric_type, observed_at, primary_value,
                  secondary_value, unit, quality_code, source
                ) SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
                """ + (viomi ? """
                WHERE NOT EXISTS (SELECT 1 FROM (SELECT primary_value,secondary_value,unit,quality_code,source
                    FROM hardware_measurement
                    WHERE tenant_id='legacy' AND user_id=? AND device_id=? AND source_record_id=? AND metric_type=? AND observed_at=? LIMIT 1) legacy
                    WHERE NOT rehealth_skip_matching_source((primary_value,secondary_value,unit,quality_code,source)
                          IS NOT DISTINCT FROM (?,?,?,?,?)))
                """ : "") + """
                ON CONFLICT (tenant_id, user_id, device_id, observed_at, metric_type, source_record_id)
                DO UPDATE SET source = EXCLUDED.source
                WHERE rehealth_skip_matching_source((hardware_measurement.primary_value, hardware_measurement.secondary_value, hardware_measurement.unit, hardware_measurement.quality_code, hardware_measurement.source)
                  IS NOT DISTINCT FROM (EXCLUDED.primary_value, EXCLUDED.secondary_value, EXCLUDED.unit, EXCLUDED.quality_code, EXCLUDED.source))
                """, rows);
    }

    private void writeSleep(UUID batchId, DeviceClaims claims, TelemetryBatchRequest request, boolean viomi) {
        List<SleepSessionRecord> sleepSessions =
                request.sleepSessions == null ? List.of() : request.sleepSessions;
        List<Object[]> rows = new ArrayList<>();
        for (int index = 0; index < sleepSessions.size(); index++) {
            SleepSessionRecord record = sleepSessions.get(index);
            Object[] row = new Object[]{
                    UUID.randomUUID(), batchId, claims.tenantId(), claims.userId(), claims.deviceId(),
                    payloads.sourceId(record.id, request.batchId, "sleep", index),
                    payloads.timestamp(record.startedAt), payloads.timestamp(record.endedAt),
                    payloads.value(record.deepMinutes), payloads.value(record.lightMinutes),
                    payloads.value(record.awakeMinutes), payloads.value(record.remMinutes),
                    payloads.value(record.interruptionMinutes), record.totalSleepMinutes, record.source};
            rows.add(viomi ? appendLegacyComparison(row) : row);
        }
        writeRows("""
                INSERT INTO hardware_sleep_session (
                  id, upload_batch_id, tenant_id, user_id, device_id,
                  source_record_id, started_at, ended_at, deep_minutes,
                  light_minutes, awake_minutes, rem_minutes,
                  interruption_minutes, total_sleep_minutes, source
                ) SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
                """ + (viomi ? """
                WHERE NOT EXISTS (SELECT 1 FROM (SELECT ended_at,deep_minutes,light_minutes,awake_minutes,rem_minutes,interruption_minutes,total_sleep_minutes,source
                    FROM hardware_sleep_session
                    WHERE tenant_id='legacy' AND user_id=? AND device_id=? AND source_record_id=? AND started_at=? LIMIT 1) legacy
                    WHERE NOT rehealth_skip_matching_source((ended_at,deep_minutes,light_minutes,awake_minutes,rem_minutes,interruption_minutes,total_sleep_minutes,source)
                          IS NOT DISTINCT FROM (?,?,?,?,?,?,?,?)))
                """ : "") + """
                ON CONFLICT (tenant_id, user_id, device_id, started_at, source_record_id)
                DO UPDATE SET source = EXCLUDED.source
                WHERE rehealth_skip_matching_source((hardware_sleep_session.ended_at, hardware_sleep_session.deep_minutes, hardware_sleep_session.light_minutes, hardware_sleep_session.awake_minutes, hardware_sleep_session.rem_minutes, hardware_sleep_session.interruption_minutes, hardware_sleep_session.total_sleep_minutes, hardware_sleep_session.source)
                  IS NOT DISTINCT FROM (EXCLUDED.ended_at, EXCLUDED.deep_minutes, EXCLUDED.light_minutes, EXCLUDED.awake_minutes, EXCLUDED.rem_minutes, EXCLUDED.interruption_minutes, EXCLUDED.total_sleep_minutes, EXCLUDED.source))
                """, rows);
    }

    private void writeActivities(UUID batchId, DeviceClaims claims, TelemetryBatchRequest request) {
        List<ActivitySessionRecord> activitySessions =
                request.activitySessions == null ? List.of() : request.activitySessions;
        List<Object[]> rows = new ArrayList<>();
        for (int index = 0; index < activitySessions.size(); index++) {
            ActivitySessionRecord record = activitySessions.get(index);
            rows.add(new Object[]{
                    UUID.randomUUID(), batchId, claims.tenantId(), claims.userId(), claims.deviceId(),
                    payloads.sourceId(record.id, request.batchId, "activity", index),
                    payloads.timestamp(record.startedAt), payloads.timestamp(record.endedAt), record.activityType,
                    payloads.value(record.steps), payloads.value(record.distanceMeters),
                    payloads.value(record.caloriesKcal), payloads.value(record.durationMinutes),
                    record.averageHeartRate, record.source});
        }
        writeRows("""
                INSERT INTO hardware_activity AS current (
                  id, upload_batch_id, tenant_id, user_id, device_id,
                  source_record_id, started_at, ended_at, activity_type,
                  steps, distance_meters, calories_kcal, duration_minutes,
                  average_heart_rate, source
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, user_id, device_id, started_at, activity_type, source_record_id)
                DO UPDATE SET ended_at = EXCLUDED.ended_at, steps = EXCLUDED.steps,
                              distance_meters = EXCLUDED.distance_meters, calories_kcal = EXCLUDED.calories_kcal,
                              upload_batch_id = EXCLUDED.upload_batch_id
                WHERE CASE
                    WHEN current.activity_type = 'daily_steps' AND current.source = 'hband_wearable'
                         AND EXCLUDED.source = current.source AND current.ended_at <> EXCLUDED.ended_at
                         AND (current.duration_minutes, current.average_heart_rate) IS NOT DISTINCT FROM
                             (EXCLUDED.duration_minutes, EXCLUDED.average_heart_rate)
                    THEN CASE WHEN EXCLUDED.ended_at > current.ended_at
                              THEN CASE WHEN EXCLUDED.steps >= current.steps
                                             AND EXCLUDED.distance_meters >= current.distance_meters
                                             AND EXCLUDED.calories_kcal >= current.calories_kcal
                                        THEN true ELSE rehealth_skip_matching_source(false) END
                              ELSE rehealth_skip_matching_source(EXCLUDED.steps <= current.steps
                                     AND EXCLUDED.distance_meters <= current.distance_meters
                                     AND EXCLUDED.calories_kcal <= current.calories_kcal) END
                    ELSE rehealth_skip_matching_source(
                        (current.ended_at, current.steps, current.distance_meters, current.calories_kcal,
                         current.duration_minutes, current.average_heart_rate, current.source)
                        IS NOT DISTINCT FROM
                        (EXCLUDED.ended_at, EXCLUDED.steps, EXCLUDED.distance_meters, EXCLUDED.calories_kcal,
                         EXCLUDED.duration_minutes, EXCLUDED.average_heart_rate, EXCLUDED.source))
                END
                """, rows);
    }

    private void writeDiet(UUID batchId, DeviceClaims claims, TelemetryBatchRequest request) {
        List<DietRecord> records = request.dietRecords == null ? List.of() : request.dietRecords;
        List<Object[]> rows = new ArrayList<>();
        for (int index = 0; index < records.size(); index++) {
            DietRecord record = records.get(index);
            rows.add(new Object[]{
                    UUID.randomUUID(),
                    batchId,
                    claims.tenantId(),
                    claims.userId(),
                    claims.deviceId(),
                    payloads.sourceId(record.id, request.batchId, "diet", index),
                    payloads.timestamp(record.consumedAt),
                    record.mealType.toLowerCase(java.util.Locale.ROOT),
                    record.description,
                    record.caloriesKcal,
                    record.proteinGrams,
                    record.carbohydrateGrams,
                    record.fatGrams,
                    record.fiberGrams,
                    record.sodiumMilligrams,
                    record.source});
        }
        writeRows("""
                INSERT INTO hardware_diet_record (
                  id, upload_batch_id, tenant_id, user_id, device_id,
                  source_record_id, consumed_at, meal_type, description,
                  calories_kcal, protein_grams, carbohydrate_grams,
                  fat_grams, fiber_grams, sodium_milligrams, source
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, user_id, device_id, consumed_at, source_record_id)
                DO UPDATE SET source = EXCLUDED.source
                WHERE rehealth_skip_matching_source((hardware_diet_record.meal_type, hardware_diet_record.description, hardware_diet_record.calories_kcal, hardware_diet_record.protein_grams, hardware_diet_record.carbohydrate_grams, hardware_diet_record.fat_grams, hardware_diet_record.fiber_grams, hardware_diet_record.sodium_milligrams, hardware_diet_record.source)
                  IS NOT DISTINCT FROM (EXCLUDED.meal_type, EXCLUDED.description, EXCLUDED.calories_kcal, EXCLUDED.protein_grams, EXCLUDED.carbohydrate_grams, EXCLUDED.fat_grams, EXCLUDED.fiber_grams, EXCLUDED.sodium_milligrams, EXCLUDED.source))
                """, rows);
    }

    private static Object[] appendLegacyComparison(Object[] row) {
        // The legacy lookup repeats the binding, source key and content after the three insert-only columns.
        int comparisonColumns = row.length - 3;
        Object[] params = java.util.Arrays.copyOf(row, row.length + comparisonColumns);
        System.arraycopy(row, 3, params, row.length, comparisonColumns);
        return params;
    }

    private void writeRows(String sql, List<Object[]> rows) {
        for (int offset = 0; offset < rows.size(); offset += 256) {
            int end = Math.min(offset + 256, rows.size());
            jdbc.batchUpdate(sql, rows.subList(offset, end));
        }
    }

    private int writeQualityEvents(
            UUID batchId,
            DeviceClaims claims,
            TelemetryBatchRequest request,
            Instant receivedAt
    ) {
        List<Object[]> rows = new ArrayList<>();
        List<MeasurementRecord> measurements =
                request.measurements == null ? List.of() : request.measurements;
        for (int index = 0; index < measurements.size(); index++) {
            MeasurementRecord record = measurements.get(index);

            if (record.qualityCode == null || record.qualityCode.isBlank()) {
                continue;
            }
            rows.add(qualityRow(batchId, claims,
                    payloads.sourceId(record.id, request.batchId, "measurement", index),
                    "NORMALIZED_RECORD_QUALITY", "WARN", record.qualityCode,
                    Instant.ofEpochMilli(record.measuredAt)));
        }
        int rejectedCount = payloads.rejectedCount(request.quality);
        if (rejectedCount > 0) {
            Object code = request.quality == null ? null : request.quality.get("rejectionCode");
            rows.add(qualityRow(batchId, claims, payloads.digest(request.batchId + ":rejection"),
                    "RECORD_REJECTED", "WARN",
                    code == null ? "CLIENT_REPORTED_REJECTION" : String.valueOf(code),
                    payloads.instant(request.collectedTo, receivedAt)));
        }
        writeRows("""
                        INSERT INTO hardware_data_quality_event (
                          id, upload_batch_id, tenant_id, user_id, device_id,
                          source_record_id, event_type, severity, detail_code, event_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (tenant_id, user_id, device_id, event_at, event_type, source_record_id)
                        DO UPDATE SET severity = EXCLUDED.severity
                        WHERE rehealth_skip_matching_source((hardware_data_quality_event.severity, hardware_data_quality_event.detail_code)
                          IS NOT DISTINCT FROM (EXCLUDED.severity, EXCLUDED.detail_code))
                        """,
                rows);
        return rows.size();
    }

    private Object[] qualityRow(
            UUID batchId,
            DeviceClaims claims,
            String sourceRecordId,
            String eventType,
            String severity,
            String detailCode,
            Instant eventAt
    ) {
        return new Object[]{
                UUID.randomUUID(), batchId, claims.tenantId(), claims.userId(), claims.deviceId(),
                sourceRecordId, eventType, severity, detailCode, Timestamp.from(eventAt)};
    }
}
