package com.rehealth.genie.data.sync

import com.google.gson.Gson
import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.AuthenticatedApiClient
import com.rehealth.genie.network.PatientInterventionPayload
import com.rehealth.genie.network.PatientMvpPayload
import com.rehealth.genie.network.PatientProfilePayload
import com.rehealth.genie.network.PatientRiskPayload
import com.rehealth.genie.network.SessionStore
import com.rehealth.genie.network.dto.DeviceBindRequestDto
import com.rehealth.genie.network.dto.DeviceBindResponseDto
import com.rehealth.genie.network.dto.InterventionGenerateRequestDto
import com.rehealth.genie.network.dto.InterventionPlanDto
import com.rehealth.genie.network.dto.PatientProfileDto
import com.rehealth.genie.network.dto.RecentTelemetryResponseDto
import com.rehealth.genie.network.dto.RiskResultDto
import com.rehealth.genie.network.dto.TelemetryBatchRequestDto
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingDataBatch
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.preferredSleepSession
import com.rehealth.genie.ring.provider.ActiveWearableBinding
import com.rehealth.genie.ring.provider.WearableVendor
import com.rehealth.genie.ring.provider.WearableCloudIdentity
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal interface RingCloudClient {
    val isLoggedIn: Boolean

    suspend fun bindDevice(device: RingDevice): Result<DeviceBindResponseDto>

    suspend fun enqueueLatestTelemetry(
        device: RingDevice,
        collectedAt: Long,
        trigger: String,
        triggerUpload: Boolean = true,
    ): Result<String>

    suspend fun enqueueManualMeasurements(
        device: RingDevice,
        collectedAt: Long,
        measurements: List<RingMeasurementEntity>,
    ): Result<String>

    suspend fun fetchPatientMvp(): Result<PatientMvpPayload>

    suspend fun restoreRecentTelemetryOncePerSession(): Result<Int>

    suspend fun generateIntervention(): Result<List<PatientInterventionPayload>>
}

class RingCloudRepository(
    private val dao: RingDataDao,
    private val syncRepository: SyncRepository,
    private val apiClient: AuthenticatedApiClient,
    private val sessionStore: SessionStore,
    private val triggerSync: () -> Unit,
    private val gson: Gson = Gson(),
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val wearableBindingProvider: () -> ActiveWearableBinding? = { null },
) : RingCloudClient {
    private var restoredSessionToken: String? = null
    private val enqueuedFingerprintsByScope = ConcurrentHashMap<String, MutableMap<String, String>>()

    override val isLoggedIn: Boolean
        get() = sessionStore.isLoggedIn

    override suspend fun bindDevice(device: RingDevice): Result<DeviceBindResponseDto> = runCatching {
        val addressHash = WearableCloudIdentity.addressHash(device.address)
        val binding = wearableBindingProvider()
        val vendor = binding?.vendor ?: WearableVendor.MRD
        val request = DeviceBindRequestDto(
            deviceId = WearableCloudIdentity.deviceId(device.address, vendor),
            deviceName = device.name,
            manufacturer = vendor.name,
            model = binding?.modelCode ?: binding?.productCode ?: DEFAULT_MRD_MODEL,
            hardwareAddressHash = addressHash,
        )
        when (val result = apiClient.bindDevice(request)) {
            is ApiResult.Success -> result.data.takeIf { it.persisted }
                ?: error("设备绑定未持久化，请稍后重试。")
            else -> error(safeMessage(result, "设备绑定失败，请稍后重试。"))
        }
    }

    override suspend fun enqueueLatestTelemetry(
        device: RingDevice,
        collectedAt: Long,
        trigger: String,
        triggerUpload: Boolean,
    ): Result<String> = runCatching {
        check(sessionStore.isLoggedIn) { "登录已失效，请重新登录后同步。" }
        val ownerUserId = sessionStore.userId?.takeIf(String::isNotBlank)
            ?: error("Authenticated user identity is unavailable.")
        val vendor = wearableBindingProvider()?.vendor ?: WearableVendor.MRD
        val effectiveDeviceId = WearableCloudIdentity.deviceId(device.address, vendor)
        val windowStart = (collectedAt - INCREMENTAL_LOOKBACK_MILLIS).coerceAtLeast(0L)
        val rawMeasurements = dao.getMeasurementsSinceForOwner(windowStart, ownerUserId)
        val rawSleep = dao.getSleepSessionsSinceForOwner(windowStart, ownerUserId)
        val rawActivities = dao.getActivitiesSinceForOwner(windowStart, ownerUserId)

        val scopeKey = "$ownerUserId|$effectiveDeviceId|${vendor.name}"
        val scopeFingerprints = enqueuedFingerprintsByScope.getOrPut(scopeKey) { ConcurrentHashMap() }
        val knownFingerprints = LinkedHashMap<String, String>(scopeFingerprints)
        collectPendingBatchFingerprints(effectiveDeviceId, knownFingerprints)

        val plan = buildIncrementalTelemetryBatches(
            device = device,
            collectedAt = collectedAt,
            trigger = trigger,
            vendor = vendor,
            ownerUserId = ownerUserId,
            rawMeasurements = rawMeasurements,
            rawSleepSessions = rawSleep,
            rawActivities = rawActivities,
            knownFingerprints = knownFingerprints,
        )

        var firstBatchId: String? = null
        plan.batches.forEach { request ->
            val batchId = enqueueBatch(request, ownerUserId, triggerUpload = false)
            if (firstBatchId == null) firstBatchId = batchId
        }
        scopeFingerprints.putAll(plan.enqueuedFingerprints)

        if (triggerUpload) triggerSync()
        firstBatchId ?: error("无法生成遥测批次编号。")
    }

    override suspend fun enqueueManualMeasurements(
        device: RingDevice,
        collectedAt: Long,
        measurements: List<RingMeasurementEntity>,
    ): Result<String> = runCatching {
        val owner = sessionStore.userId?.takeIf { sessionStore.isLoggedIn && it.isNotBlank() }
            ?: error("请重新登录后同步。")
        val binding = requireNotNull(wearableBindingProvider())
        require(device.address.equals(binding.address, ignoreCase = true))
        require(measurements.isNotEmpty() && measurements.all {
            it.ownerUserId == owner && it.deviceId.equals(device.address, ignoreCase = true) &&
                it.isLocallyCollectedFor(binding.vendor)
        })
        val request = telemetryBatchPayload(
            device, collectedAt, "manual_measure", measurements, null, null, binding.vendor, owner,
        )
        enqueueBatch(request, owner, triggerUpload = true)
    }

    private suspend fun enqueueBatch(
        request: TelemetryBatchRequestDto,
        owner: String,
        triggerUpload: Boolean,
    ): String {
        val batchId = requireNotNull(request.batchId) { "无法生成遥测批次编号。" }
        val now = nowProvider()
        syncRepository.enqueue(
            UploadQueueEntity(
                id = batchId,
                ownerUserId = owner,
                kind = "telemetry_batch",
                payloadJson = gson.toJson(request),
                status = "pending",
                createdAt = now,
                nextRetryAt = now,
            ),
        )
        if (triggerUpload) triggerSync()
        return batchId
    }

    private suspend fun collectPendingBatchFingerprints(
        effectiveDeviceId: String,
        out: MutableMap<String, String>,
    ) {
        val pendingItems = syncRepository.pendingByKind("telemetry_batch")
        for (item in pendingItems) {
            val dto = runCatching {
                gson.fromJson(item.payloadJson, TelemetryBatchRequestDto::class.java)
            }.getOrNull() ?: continue
            if (dto.deviceId != effectiveDeviceId) continue
            dto.measurements.orEmpty().forEach { row ->
                val id = row["id"] as? String ?: return@forEach
                out[id] = measurementMapFingerprint(id, row)
            }
            dto.sleepSessions.orEmpty().forEach { row ->
                val id = row["id"] as? String ?: return@forEach
                out[id] = sleepMapFingerprint(id, row)
            }
            dto.activitySessions.orEmpty().forEach { row ->
                val id = row["id"] as? String ?: return@forEach
                out[id] = activityMapFingerprint(id, row)
            }
        }
    }

    override suspend fun fetchPatientMvp(): Result<PatientMvpPayload> = runCatching {
        val profile = apiClient.getProfile().successOrThrow("健康档案读取失败。")
        val latestHealthInterview = apiClient.getLatestHealthInterview().successOrNull()
        val risk = apiClient.getRiskLatest().successOrNull()
        val intervention = apiClient.getInterventionsToday().successOrNull()
        PatientMvpPayload(
            profile = profile?.toPayload(),
            risk = risk?.toPayload(),
            interventionPlan = intervention?.toPatientInterventionPayloads().orEmpty(),
            recentCheckins = emptyList(),
            updatedAt = nowProvider(),
            latestHealthInterview = latestHealthInterview,
        )
    }

    /**
     * Restores the authenticated user's newest cloud telemetry into Room once per login token.
     * A failed attempt is deliberately not remembered so a later foreground refresh can retry.
     */
    override suspend fun restoreRecentTelemetryOncePerSession(): Result<Int> = runCatching {
        val token = sessionStore.token?.takeIf(String::isNotBlank)
            ?: error("Login is required before restoring cloud telemetry.")
        if (restoredSessionToken == token) return@runCatching 0
        val expectedUserId = sessionStore.userId?.takeIf(String::isNotBlank)
            ?: error("Authenticated user identity is unavailable.")
        val response = when (val result = apiClient.getRecentTelemetry(RECENT_TELEMETRY_LIMIT)) {
            is ApiResult.Success -> result.data
            else -> error(safeMessage(result, "Cloud telemetry restore failed."))
        }
        val responseUserId = response.userId?.takeIf(String::isNotBlank)
        check(responseUserId == null || responseUserId == expectedUserId) {
            "Cloud telemetry ownership did not match the authenticated user."
        }
        val rawBatch = telemetryRestoreBatch(response, expectedUserId)
        val existingSleep = dao.getSleepSessionsSinceForOwner(0L, expectedUserId)
        val batch = rawBatch.copy(
            sleepSessions = reconcileRestoredSleepSessions(rawBatch.sleepSessions, existingSleep),
        )
        dao.insertBatch(batch)
        restoredSessionToken = token
        batch.size
    }

    override suspend fun generateIntervention(): Result<List<PatientInterventionPayload>> = runCatching {
        check(sessionStore.isLoggedIn) { "登录已失效，请重新登录后生成计划。" }
        val response = apiClient.generateIntervention(
            InterventionGenerateRequestDto(requestId = UUID.randomUUID().toString()),
        ).successOrThrow("个性化干预计划生成失败，请稍后重试。")
        response.toPatientInterventionPayloads().also { plans ->
            check(plans.isNotEmpty()) { "服务端未返回可展示的个性化干预计划。" }
        }
    }

    companion object {
        internal fun telemetryRestoreBatch(
            response: RecentTelemetryResponseDto,
            ownerUserId: String,
        ): RingDataBatch {
            val measurements = response.measurements.mapNotNull { record ->
                val metricType = record.metricType?.trim()?.takeIf(String::isNotEmpty)
                    ?: return@mapNotNull null
                val measuredAt = record.measuredAt?.takeIf { it > 0L } ?: return@mapNotNull null
                val primaryValue = record.primaryValue?.takeIf(Double::isFinite)
                    ?: return@mapNotNull null
                val deviceId = record.deviceId?.trim()?.takeIf(String::isNotEmpty)
                val source = record.source.normalizedCloudSource()
                RingMeasurementEntity(
                    id = stableCloudRecordId(
                        "measurement",
                        record.id,
                        "$ownerUserId|$deviceId|$metricType|$measuredAt|$source",
                    ),
                    metricType = metricType,
                    measuredAt = measuredAt,
                    primaryValue = primaryValue,
                    secondaryValue = record.secondaryValue?.takeIf(Double::isFinite),
                    unit = record.unit?.trim().orEmpty(),
                    quality = record.qualityCode.toRoomQuality(),
                    source = source,
                    ownerUserId = ownerUserId,
                    deviceId = deviceId,
                )
            }.distinctBy { it.id }
            val sleepSessions = response.sleepSessions.mapNotNull { record ->
                val startedAt = record.startedAt?.takeIf { it > 0L } ?: return@mapNotNull null
                val endedAt = record.endedAt?.takeIf { it > startedAt } ?: return@mapNotNull null
                val source = record.source.normalizedCloudSource()
                RingSleepSessionEntity(
                    id = stableCloudRecordId(
                        "sleep",
                        record.id,
                        "$ownerUserId|${record.deviceId}|$startedAt|$endedAt|$source",
                    ),
                    startedAt = startedAt,
                    endedAt = endedAt,
                    deepMinutes = record.deepMinutes.nonNegative(),
                    lightMinutes = record.lightMinutes.nonNegative(),
                    awakeMinutes = record.awakeMinutes.nonNegative(),
                    remMinutes = record.remMinutes.nonNegative(),
                    interruptionMinutes = record.interruptionMinutes.nonNegative(),
                    source = source,
                    totalSleepMinutes = record.totalSleepMinutes?.takeIf { it > 0 },
                    ownerUserId = ownerUserId,
                    deviceId = record.deviceId?.trim()?.takeIf(String::isNotEmpty),
                )
            }.groupBy { it.id }.values.map { duplicateRecords ->
                duplicateRecords.maxWith(
                    compareBy<RingSleepSessionEntity> { it.endedAt }
                        .thenBy { if ((it.totalSleepMinutes ?: 0) > 0) 1 else 0 }
                        .thenBy { it.totalSleepMinutes ?: 0 }
                        .thenBy { it.deepMinutes + it.lightMinutes + it.remMinutes }
                        .thenBy { it.startedAt },
                )
            }
            val activities = response.activities.mapNotNull { record ->
                val startedAt = record.startedAt?.takeIf { it > 0L } ?: return@mapNotNull null
                val endedAt = record.endedAt?.takeIf { it >= startedAt }
                val activityType = record.activityType?.trim()?.takeIf(String::isNotEmpty)
                    ?: return@mapNotNull null
                val source = record.source.normalizedCloudSource()
                RingActivityEntity(
                    id = stableCloudRecordId(
                        "activity",
                        record.id,
                        "$ownerUserId|${record.deviceId}|$startedAt|$activityType|$source",
                    ),
                    startedAt = startedAt,
                    endedAt = endedAt,
                    activityType = activityType,
                    steps = record.steps.nonNegative(),
                    distanceMeters = record.distanceMeters.nonNegativeFinite(),
                    caloriesKcal = record.caloriesKcal.nonNegativeFinite(),
                    durationMinutes = record.durationMinutes.nonNegative(),
                    averageHeartRate = record.averageHeartRate?.takeIf { it.isFinite() && it > 0.0 },
                    source = source,
                    ownerUserId = ownerUserId,
                    deviceId = record.deviceId?.trim()?.takeIf(String::isNotEmpty),
                )
            }.groupBy { it.id }.values.map { duplicateRecords ->
                duplicateRecords.maxWith(
                    compareBy<RingActivityEntity> { it.steps }
                        .thenBy { it.endedAt ?: it.startedAt }
                        .thenBy { it.durationMinutes },
                )
            }
            return RingDataBatch(
                measurements = measurements,
                sleepSessions = sleepSessions,
                activities = activities,
            )
        }

        internal data class IncrementalTelemetryPlan(
            val batches: List<TelemetryBatchRequestDto>,
            val enqueuedFingerprints: Map<String, String>,
        )

        internal fun buildIncrementalTelemetryBatches(
            device: RingDevice,
            collectedAt: Long,
            trigger: String,
            vendor: WearableVendor,
            ownerUserId: String?,
            rawMeasurements: List<RingMeasurementEntity>,
            rawSleepSessions: List<RingSleepSessionEntity>,
            rawActivities: List<RingActivityEntity>,
            knownFingerprints: Map<String, String> = emptyMap(),
            maxRecordsPerBatch: Int = MAX_RECORDS_PER_BATCH,
        ): IncrementalTelemetryPlan {
            val effectiveDeviceId = WearableCloudIdentity.deviceId(device.address, vendor)
            val allMeasurements = rawMeasurements
                .filter { entity ->
                    entity.isLocallyCollectedFor(vendor) &&
                        entity.matchesBoundDevice(device.address, effectiveDeviceId)
                }
                .sortedBy { it.measuredAt }
            val allSleep = rawSleepSessions
                .filter { entity ->
                    entity.isLocallyCollectedFor(vendor) &&
                        entity.matchesBoundDevice(device.address, effectiveDeviceId)
                }
                .groupBy { localDateAt(it.endedAt) }
                .values
                .mapNotNull(::preferredSleepSession)
                .sortedBy { it.startedAt }
            val allActivities = rawActivities
                .filter { entity ->
                    entity.isLocallyCollectedFor(vendor) &&
                        entity.matchesBoundDevice(device.address, effectiveDeviceId)
                }
                .groupBy { localDateAt(it.startedAt) }
                .values
                .mapNotNull { dailyRecords ->
                    dailyRecords.maxWithOrNull(
                        compareBy<RingActivityEntity> { it.steps }
                            .thenBy { it.endedAt ?: it.startedAt }
                            .thenBy { it.durationMinutes },
                    )
                }
                .sortedBy { it.startedAt }

            require(allMeasurements.isNotEmpty() || allSleep.isNotEmpty() || allActivities.isNotEmpty()) {
                "没有可上传的本地健康记录。"
            }

            val deltaMeasurements = allMeasurements.filter { knownFingerprints[it.id] != it.fingerprint() }
            val deltaSleep = allSleep.filter { knownFingerprints[it.id] != it.fingerprint() }
            val deltaActivities = allActivities.filter { knownFingerprints[it.id] != it.fingerprint() }

            val hasDelta = deltaMeasurements.isNotEmpty() ||
                deltaSleep.isNotEmpty() ||
                deltaActivities.isNotEmpty()
            val targetMeasurements = if (hasDelta) {
                deltaMeasurements
            } else {
                allMeasurements.groupBy { it.metricType }.values.mapNotNull { it.lastOrNull() }
            }
            val targetSleep = if (hasDelta) {
                deltaSleep
            } else {
                listOfNotNull(preferredSleepSession(allSleep))
            }
            val targetActivities = if (hasDelta) {
                deltaActivities
            } else {
                listOfNotNull(allActivities.lastOrNull())
            }

            val chunks = chunkTelemetryRecords(
                measurements = targetMeasurements,
                sleepSessions = targetSleep,
                activities = targetActivities,
                maxRecordsPerBatch = maxRecordsPerBatch,
            )
            val batches = chunks.mapIndexed { chunkIndex, chunk ->
                telemetryBatchPayload(
                    device = device,
                    collectedAt = collectedAt,
                    trigger = trigger,
                    measurements = chunk.measurements,
                    sleepSessions = chunk.sleepSessions,
                    activities = chunk.activities,
                    vendor = vendor,
                    ownerUserId = ownerUserId,
                    batchIndex = chunkIndex,
                )
            }
            val newFingerprints = buildMap {
                targetMeasurements.forEach { put(it.id, it.fingerprint()) }
                targetSleep.forEach { put(it.id, it.fingerprint()) }
                targetActivities.forEach { put(it.id, it.fingerprint()) }
            }
            return IncrementalTelemetryPlan(batches = batches, enqueuedFingerprints = newFingerprints)
        }

        internal fun reconcileRestoredSleepSessions(
            restored: List<RingSleepSessionEntity>,
            existing: List<RingSleepSessionEntity>,
        ): List<RingSleepSessionEntity> {
            val localExact = existing.filter { !it.id.startsWith("cloud-") }
            val existingById = existing.associateBy { it.id }
            return restored.mapNotNull { cloud ->
                val hasLocalExact = localExact.any { local ->
                    (local.startedAt == cloud.startedAt && local.endedAt == cloud.endedAt) ||
                        (local.endedAt == cloud.endedAt &&
                            local.totalSleepMinutes != null &&
                            local.deepMinutes == cloud.deepMinutes &&
                            local.lightMinutes == cloud.lightMinutes)
                }
                if (hasLocalExact) {
                    null
                } else {
                    val preservedTotal = cloud.totalSleepMinutes
                        ?: existingById[cloud.id]?.totalSleepMinutes
                    if (preservedTotal != cloud.totalSleepMinutes) {
                        cloud.copy(totalSleepMinutes = preservedTotal)
                    } else {
                        cloud
                    }
                }
            }
        }

        internal fun telemetryBatchPayload(
        device: RingDevice,
        collectedAt: Long,
        trigger: String,
        measurements: List<RingMeasurementEntity>,
        sleep: RingSleepSessionEntity?,
        activity: RingActivityEntity?,
        vendor: WearableVendor = WearableVendor.MRD,
        ownerUserId: String? = null,
    ): TelemetryBatchRequestDto = telemetryBatchPayload(
        device = device,
        collectedAt = collectedAt,
        trigger = trigger,
        measurements = measurements,
        sleepSessions = listOfNotNull(sleep),
        activities = listOfNotNull(activity),
        vendor = vendor,
        ownerUserId = ownerUserId,
        batchIndex = 0,
    )

        internal fun telemetryBatchPayload(
            device: RingDevice,
            collectedAt: Long,
            trigger: String,
            measurements: List<RingMeasurementEntity>,
            sleepSessions: List<RingSleepSessionEntity>,
            activities: List<RingActivityEntity>,
            vendor: WearableVendor = WearableVendor.MRD,
            ownerUserId: String? = null,
            batchIndex: Int = 0,
        ): TelemetryBatchRequestDto {
        require(measurements.isNotEmpty() || sleepSessions.isNotEmpty() || activities.isNotEmpty()) {
            "没有可上传的本地健康记录。"
        }
        val effectiveDeviceId = WearableCloudIdentity.deviceId(device.address, vendor)
        val timestamps = buildList {
            addAll(measurements.map { it.measuredAt })
            sleepSessions.forEach { add(it.startedAt); add(it.endedAt) }
            activities.forEach { add(it.startedAt); it.endedAt?.let(::add) }
        }
        val containsNonProductionInput =
            vendor == WearableVendor.MOCK ||
            measurements.any { it.source.equals("ring_sim", true) } ||
            measurements.any { it.source.contains("mock", true) || it.source.contains("synthetic", true) } ||
            sleepSessions.any { it.source.equals("ring_sim", true) || it.source.contains("mock", true) || it.source.contains("synthetic", true) } ||
            activities.any { it.source.equals("ring_sim", true) || it.source.contains("mock", true) || it.source.contains("synthetic", true) }
        val provenance = runtimeTelemetryProvenance(vendor, containsNonProductionInput)
        // Deterministic batch identity: owner hash + device + source + schema +
        // collection time + trigger (+ chunk index when split). Rebuilding after
        // a crash yields the same id, and owner/source prevent cross-account collisions.
        val ownerKey = ownerUserId?.takeIf(String::isNotBlank)?.let { userId ->
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(userId.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(24)
        } ?: "unbound"
        val batchSeed = if (batchIndex == 0) {
            "$ownerKey|$effectiveDeviceId|$provenance|telemetry-v2|$collectedAt|$trigger"
        } else {
            "$ownerKey|$effectiveDeviceId|$provenance|telemetry-v2|$collectedAt|$trigger|$batchIndex"
        }
        val batchId = UUID.nameUUIDFromBytes(
            batchSeed.toByteArray(StandardCharsets.UTF_8),
        ).toString()
        return TelemetryBatchRequestDto(
            schemaVersion = "telemetry-v2",
            batchId = batchId,
            deviceId = effectiveDeviceId,
            collectedFrom = timestamps.minOrNull() ?: collectedAt,
            collectedTo = timestamps.maxOrNull() ?: collectedAt,
            source = provenance,
            measurements = measurements.map {
                mapOfNotNull(
                    "id" to it.id,
                    "metricType" to it.metricType,
                    "measuredAt" to it.measuredAt,
                    "primaryValue" to it.primaryValue,
                    "secondaryValue" to it.secondaryValue,
                    "unit" to it.unit,
                    "quality" to it.quality,
                    "source" to it.source,
                )
            },
            sleepSessions = sleepSessions.map {
                mapOfNotNull(
                    "id" to it.id,
                    "startedAt" to it.startedAt,
                    "endedAt" to it.endedAt,
                    "deepMinutes" to it.deepMinutes,
                    "lightMinutes" to it.lightMinutes,
                    "awakeMinutes" to it.awakeMinutes,
                    "remMinutes" to it.remMinutes,
                    "interruptionMinutes" to it.interruptionMinutes,
                    "totalSleepMinutes" to it.totalSleepMinutes?.takeIf { total -> total > 0 },
                    "source" to it.source,
                )
            },
            activitySessions = activities.map {
                mapOfNotNull(
                    "id" to it.id,
                    "startedAt" to it.startedAt,
                    "endedAt" to it.endedAt,
                    "activityType" to it.activityType,
                    "steps" to it.steps,
                    "distanceMeters" to it.distanceMeters,
                    "caloriesKcal" to it.caloriesKcal,
                    "durationMinutes" to it.durationMinutes,
                    "averageHeartRate" to it.averageHeartRate,
                    "source" to it.source,
                )
            },
            dietRecords = emptyList(),
            signalChunks = emptyList(),
            quality = mapOf(
                "provenance" to provenance,
                "rawSignalExcluded" to true,
            ),
        )
    }

        private const val DEFAULT_MRD_MODEL = "MR11"
        private const val RECENT_TELEMETRY_LIMIT = 200
        private const val INCREMENTAL_LOOKBACK_MILLIS = 30L * 86_400_000L
        internal const val MAX_RECORDS_PER_BATCH = 1_000
    }
}

private data class TelemetryBatchChunk(
    val measurements: List<RingMeasurementEntity>,
    val sleepSessions: List<RingSleepSessionEntity>,
    val activities: List<RingActivityEntity>,
)

private fun chunkTelemetryRecords(
    measurements: List<RingMeasurementEntity>,
    sleepSessions: List<RingSleepSessionEntity>,
    activities: List<RingActivityEntity>,
    maxRecordsPerBatch: Int,
): List<TelemetryBatchChunk> {
    val chunks = mutableListOf<TelemetryBatchChunk>()
    var mIdx = 0
    var sIdx = 0
    var aIdx = 0
    while (mIdx < measurements.size || sIdx < sleepSessions.size || aIdx < activities.size) {
        var remaining = maxRecordsPerBatch.coerceAtLeast(1)
        val mEnd = (mIdx + remaining).coerceAtMost(measurements.size)
        remaining -= (mEnd - mIdx)
        val sEnd = (sIdx + remaining).coerceAtMost(sleepSessions.size)
        remaining -= (sEnd - sIdx)
        val aEnd = (aIdx + remaining).coerceAtMost(activities.size)
        chunks += TelemetryBatchChunk(
            measurements = measurements.subList(mIdx, mEnd),
            sleepSessions = sleepSessions.subList(sIdx, sEnd),
            activities = activities.subList(aIdx, aEnd),
        )
        mIdx = mEnd
        sIdx = sEnd
        aIdx = aEnd
    }
    return chunks
}

private fun localDateAt(timestamp: Long): LocalDate =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()

private fun RingMeasurementEntity.matchesBoundDevice(
    rawAddress: String,
    effectiveDeviceId: String,
): Boolean = deviceId == null ||
    deviceId.equals(rawAddress, ignoreCase = true) ||
    deviceId == effectiveDeviceId

private fun RingSleepSessionEntity.matchesBoundDevice(
    rawAddress: String,
    effectiveDeviceId: String,
): Boolean = deviceId == null ||
    deviceId.equals(rawAddress, ignoreCase = true) ||
    deviceId == effectiveDeviceId

private fun RingActivityEntity.matchesBoundDevice(
    rawAddress: String,
    effectiveDeviceId: String,
): Boolean = deviceId == null ||
    deviceId.equals(rawAddress, ignoreCase = true) ||
    deviceId == effectiveDeviceId

private fun RingMeasurementEntity.fingerprint(): String =
    "M|$id|$measuredAt|$primaryValue|$secondaryValue|$quality"

private fun RingSleepSessionEntity.fingerprint(): String =
    "S|$id|$startedAt|$endedAt|$deepMinutes|$lightMinutes|$awakeMinutes|$remMinutes|${totalSleepMinutes ?: 0}"

private fun RingActivityEntity.fingerprint(): String =
    "A|$id|$startedAt|$endedAt|$steps|$distanceMeters|$caloriesKcal|$durationMinutes"

private fun measurementMapFingerprint(id: String, row: Map<String, Any>): String {
    val measuredAt = (row["measuredAt"] as? Number)?.toLong()
    val primary = (row["primaryValue"] as? Number)?.toDouble()
    val secondary = (row["secondaryValue"] as? Number)?.toDouble()
    val quality = (row["quality"] as? Number)?.toInt()
    return "M|$id|$measuredAt|$primary|$secondary|$quality"
}

private fun sleepMapFingerprint(id: String, row: Map<String, Any>): String {
    val startedAt = (row["startedAt"] as? Number)?.toLong()
    val endedAt = (row["endedAt"] as? Number)?.toLong()
    val deep = (row["deepMinutes"] as? Number)?.toInt() ?: 0
    val light = (row["lightMinutes"] as? Number)?.toInt() ?: 0
    val awake = (row["awakeMinutes"] as? Number)?.toInt() ?: 0
    val rem = (row["remMinutes"] as? Number)?.toInt() ?: 0
    val total = (row["totalSleepMinutes"] as? Number)?.toInt() ?: 0
    return "S|$id|$startedAt|$endedAt|$deep|$light|$awake|$rem|$total"
}

private fun activityMapFingerprint(id: String, row: Map<String, Any>): String {
    val startedAt = (row["startedAt"] as? Number)?.toLong()
    val endedAt = (row["endedAt"] as? Number)?.toLong()
    val steps = (row["steps"] as? Number)?.toInt() ?: 0
    val distance = (row["distanceMeters"] as? Number)?.toDouble() ?: 0.0
    val calories = (row["caloriesKcal"] as? Number)?.toDouble() ?: 0.0
    val duration = (row["durationMinutes"] as? Number)?.toInt() ?: 0
    return "A|$id|$startedAt|$endedAt|$steps|$distance|$calories|$duration"
}

private fun stableCloudRecordId(kind: String, serverId: String?, identity: String): String =
    "cloud-$kind-${UUID.nameUUIDFromBytes(
        "${serverId?.trim().orEmpty()}|$identity".toByteArray(StandardCharsets.UTF_8),
    )}"

/** recent uses the original source record ID plus the server-side device ID. */
internal fun List<RingMeasurementEntity>.withoutRestoreMirrors(): List<RingMeasurementEntity> {
    val originals = filterNot { it.id.startsWith("cloud-") }.groupBy { it.measuredAt }
    return filterNot { restored ->
        restored.id.startsWith("cloud-") && originals[restored.measuredAt].orEmpty().any { local ->
            val identity = "${restored.ownerUserId}|${restored.deviceId}|${restored.metricType}|${restored.measuredAt}|${restored.source}"
            local.ownerUserId == restored.ownerUserId && local.metricType == restored.metricType &&
                local.source == restored.source && stableCloudRecordId("measurement", local.id, identity) == restored.id
        }
    }
}

private fun String?.normalizedCloudSource(): String =
    this?.trim()?.takeIf(String::isNotEmpty) ?: "cloud_restore"

private fun String?.toRoomQuality(): Int? = when (this?.trim()?.uppercase()) {
    null, "" -> null
    "VALID", "GOOD", "HIGH" -> 100
    "FAIR", "MEDIUM" -> 70
    "LOW", "POOR" -> 30
    else -> toIntOrNull()?.coerceIn(0, 100)
}

private fun Int?.nonNegative(): Int = this?.coerceAtLeast(0) ?: 0

private fun Double?.nonNegativeFinite(): Double =
    this?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0

private fun String.matchesVendor(vendor: WearableVendor): Boolean = when (vendor) {
    WearableVendor.RWFIT -> startsWith("rwfit", ignoreCase = true)
    WearableVendor.MRD -> startsWith("mrd", ignoreCase = true)
    WearableVendor.MOCK ->
        equals("ring_sim", ignoreCase = true) ||
            contains("mock", ignoreCase = true) ||
            contains("synthetic", ignoreCase = true)
    WearableVendor.HBAND -> startsWith("hband", ignoreCase = true)
    WearableVendor.VIOMI_CLOUD -> startsWith("viomi_cloud", ignoreCase = true)
}

private fun RingMeasurementEntity.isLocallyCollectedFor(vendor: WearableVendor): Boolean =
    !id.startsWith("cloud-") && source.matchesVendor(vendor)

private fun RingSleepSessionEntity.isLocallyCollectedFor(
    vendor: WearableVendor,
): Boolean = !id.startsWith("cloud-") && source.matchesVendor(vendor)

private fun RingActivityEntity.isLocallyCollectedFor(
    vendor: WearableVendor,
): Boolean = !id.startsWith("cloud-") && source.matchesVendor(vendor)

private fun <T> ApiResult<T>.successOrThrow(fallback: String): T = when (this) {
    is ApiResult.Success -> data
    else -> error(safeMessage(this, fallback))
}

private fun <T> ApiResult<T>.successOrNull(): T? = (this as? ApiResult.Success)?.data

private fun safeMessage(result: ApiResult<*>, fallback: String): String = when (result) {
    is ApiResult.Unauthorized -> "登录已失效，请重新登录。"
    is ApiResult.Forbidden -> "当前账号无权执行此操作。"
    is ApiResult.InvalidRequest -> result.message
    is ApiResult.InvalidResponse -> fallback
    is ApiResult.ServiceUnavailable -> "云端服务暂未连接，本地记录仍正常可用，请稍后重试。"
    is ApiResult.NetworkError -> "云端服务暂未连接，本地记录仍正常可用，请稍后重试。"
    is ApiResult.Success -> fallback
}

private fun PatientProfileDto.toPayload(): PatientProfilePayload = PatientProfilePayload(
    patientId = patientId,
    name = name,
    gender = gender,
    age = age,
    heightCm = heightCm,
    weightKg = weightKg,
    bmi = bmi,
    diagnoses = diagnoses,
    medications = medications,
    allergies = allergies,
    familyHistory = familyHistory,
    smoking = smoking,
    drinking = drinking,
    diabetesHistory = diabetesHistory,
    hypertensionHistory = hypertensionHistory,
    updatedAt = updatedAt,
)

private fun RiskResultDto.toPayload(): PatientRiskPayload = PatientRiskPayload(
    mode = if (normalizedIsMock == true) "mock" else "remote_model",
    modelVersion = normalizedModelVersion,
    riskScore = normalizedRiskScore,
    riskLevel = normalizedRiskLevel,
    summary = summary,
    generatedAt = null,
)

internal fun InterventionPlanDto.toPatientInterventionPayloads(): List<PatientInterventionPayload> {
    val planId = normalizedPlanId?.takeIf(String::isNotBlank) ?: return emptyList()
    val structured = items.orEmpty()
        .sortedBy { it.priority ?: Int.MAX_VALUE }
        .mapNotNull { item ->
            val title = item.title?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val action = item.action?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            PatientInterventionPayload(
                id = planId,
                title = title,
                goal = item.target,
                action = action,
                duration = item.timing,
                reason = item.rationale,
                status = "active",
            )
    }
    if (structured.isNotEmpty()) return structured
    return listOf(
        PatientInterventionPayload(
            id = planId,
            title = normalizedPriorityIntervention,
            goal = normalizedExpectedImpact,
            action = rationale,
            duration = null,
            reason = normalizedMedicalDisclaimer,
            status = "active",
        ),
    )
}

private fun mapOfNotNull(vararg pairs: Pair<String, Any?>): Map<String, Any> =
    buildMap {
        pairs.forEach { (key, value) ->
            if (value != null) put(key, value)
        }
    }
