package com.rehealth.genie.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.google.gson.GsonBuilder
import com.rehealth.genie.data.sync.withoutRestoreMirrors
import com.rehealth.genie.diet.DietRecordDao
import com.rehealth.genie.diet.DietRecordEntity
import com.rehealth.genie.ring.canonicalSleepMinutes
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.data.guestWatchOwner
import com.rehealth.genie.ring.isDisplayableSource
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val HEALTH_EXPORT_SCHEMA_VERSION = "rehealth-local-export-v1"
internal const val GUEST_OWNER_SQL_PREFIX = "local:hband:%"
private const val EXPORT_CACHE_SUBDIR = "exports"

internal fun resolveHealthExportOwnerId(
    isLoggedIn: Boolean,
    userId: String?,
    connectedDeviceAddress: String?,
): String? = when {
    isLoggedIn && !userId.isNullOrBlank() -> userId.trim()
    !isLoggedIn && !connectedDeviceAddress.isNullOrBlank() -> guestWatchOwner(connectedDeviceAddress)
    else -> null
}

internal data class HealthExportSummary(
    val measurementCount: Int,
    val sleepSessionCount: Int,
    val activityCount: Int,
    val dietRecordCount: Int,
    val totalRecordCount: Int,
)

internal data class ExportedMeasurementRecord(
    val id: String,
    val metricType: String,
    val measuredAt: Long,
    val measuredAtIso: String,
    val primaryValue: Double,
    val secondaryValue: Double? = null,
    val unit: String,
    val quality: Int? = null,
    val source: String,
)

internal data class ExportedSleepRecord(
    val id: String,
    val startedAt: Long,
    val startedAtIso: String,
    val endedAt: Long,
    val endedAtIso: String,
    val totalSleepMinutes: Int?,
    val deepMinutes: Int,
    val lightMinutes: Int,
    val remMinutes: Int,
    val awakeMinutes: Int,
    val interruptionMinutes: Int,
    val source: String,
)

internal data class ExportedActivityRecord(
    val id: String,
    val startedAt: Long,
    val startedAtIso: String,
    val endedAt: Long? = null,
    val endedAtIso: String? = null,
    val activityType: String,
    val steps: Int,
    val distanceMeters: Double,
    val caloriesKcal: Double,
    val durationMinutes: Int,
    val averageHeartRate: Double? = null,
    val source: String,
)

internal data class ExportedDietRecord(
    val id: String,
    val consumedAt: Long,
    val consumedAtIso: String,
    val mealType: String,
    val description: String,
    val caloriesKcal: Double,
    val proteinGrams: Double? = null,
    val carbohydrateGrams: Double? = null,
    val fatGrams: Double? = null,
    val fiberGrams: Double? = null,
    val sodiumMilligrams: Double? = null,
    val source: String,
)

internal data class HealthExportDocument(
    val schemaVersion: String = HEALTH_EXPORT_SCHEMA_VERSION,
    val exportedAt: String,
    val exportedAtMillis: Long,
    val ownerScope: String,
    val summary: HealthExportSummary,
    val measurements: List<ExportedMeasurementRecord>,
    val sleepSessions: List<ExportedSleepRecord>,
    val activities: List<ExportedActivityRecord>,
    val dietRecords: List<ExportedDietRecord>,
)

internal sealed interface HealthExportPrepareResult {
    data class Ready(
        val document: HealthExportDocument,
        val json: String,
    ) : HealthExportPrepareResult

    data class Empty(val message: String) : HealthExportPrepareResult
}

internal fun buildHealthExportDocument(
    ownerId: String,
    isLoggedIn: Boolean,
    measurements: List<RingMeasurementEntity>,
    sleepSessions: List<RingSleepSessionEntity>,
    activities: List<RingActivityEntity>,
    dietRecords: List<DietRecordEntity>,
    allowPreview: Boolean = false,
    exportedAtMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): HealthExportDocument {
    val safeMeasurements = measurements
        .asSequence()
        .filter { it.ownerUserId == ownerId && isDisplayableSource(it.source, allowPreview) }
        .toList()
        .withoutRestoreMirrors()
        .sortedByDescending { it.measuredAt }
        .map { item ->
            ExportedMeasurementRecord(
                id = item.id,
                metricType = item.metricType,
                measuredAt = item.measuredAt,
                measuredAtIso = formatIsoTimestamp(item.measuredAt, zoneId),
                primaryValue = item.primaryValue.finiteOrZero(),
                secondaryValue = item.secondaryValue.finiteOrNull(),
                unit = item.unit,
                quality = item.quality,
                source = item.source,
            )
        }

    val safeSleep = sleepSessions
        .asSequence()
        .filter { it.ownerUserId == ownerId && isDisplayableSource(it.source, allowPreview) }
        .sortedByDescending { it.endedAt }
        .map { item ->
            ExportedSleepRecord(
                id = item.id,
                startedAt = item.startedAt,
                startedAtIso = formatIsoTimestamp(item.startedAt, zoneId),
                endedAt = item.endedAt,
                endedAtIso = formatIsoTimestamp(item.endedAt, zoneId),
                totalSleepMinutes = canonicalSleepMinutes(item) ?: item.totalSleepMinutes,
                deepMinutes = item.deepMinutes,
                lightMinutes = item.lightMinutes,
                remMinutes = item.remMinutes,
                awakeMinutes = item.awakeMinutes,
                interruptionMinutes = item.interruptionMinutes,
                source = item.source,
            )
        }
        .toList()

    val safeActivities = activities
        .asSequence()
        .filter { it.ownerUserId == ownerId && isDisplayableSource(it.source, allowPreview) }
        .sortedByDescending { it.startedAt }
        .map { item ->
            ExportedActivityRecord(
                id = item.id,
                startedAt = item.startedAt,
                startedAtIso = formatIsoTimestamp(item.startedAt, zoneId),
                endedAt = item.endedAt,
                endedAtIso = item.endedAt?.let { formatIsoTimestamp(it, zoneId) },
                activityType = item.activityType,
                steps = item.steps,
                distanceMeters = item.distanceMeters.finiteOrZero(),
                caloriesKcal = item.caloriesKcal.finiteOrZero(),
                durationMinutes = item.durationMinutes,
                averageHeartRate = item.averageHeartRate.finiteOrNull(),
                source = item.source,
            )
        }
        .toList()

    val safeDiet = dietRecords
        .asSequence()
        .filter { it.userId == ownerId && isDisplayableSource(it.source, allowPreview) }
        .sortedByDescending { it.consumedAt }
        .map { item ->
            ExportedDietRecord(
                id = item.id,
                consumedAt = item.consumedAt,
                consumedAtIso = formatIsoTimestamp(item.consumedAt, zoneId),
                mealType = item.mealType,
                description = item.description,
                caloriesKcal = item.caloriesKcal.finiteOrZero(),
                proteinGrams = item.proteinGrams.finiteOrNull(),
                carbohydrateGrams = item.carbohydrateGrams.finiteOrNull(),
                fatGrams = item.fatGrams.finiteOrNull(),
                fiberGrams = item.fiberGrams.finiteOrNull(),
                sodiumMilligrams = item.sodiumMilligrams.finiteOrNull(),
                source = item.source,
            )
        }
        .toList()

    val total = safeMeasurements.size + safeSleep.size + safeActivities.size + safeDiet.size
    return HealthExportDocument(
        exportedAt = formatIsoTimestamp(exportedAtMillis, zoneId),
        exportedAtMillis = exportedAtMillis,
        ownerScope = if (isLoggedIn) "account" else "guest_device",
        summary = HealthExportSummary(
            measurementCount = safeMeasurements.size,
            sleepSessionCount = safeSleep.size,
            activityCount = safeActivities.size,
            dietRecordCount = safeDiet.size,
            totalRecordCount = total,
        ),
        measurements = safeMeasurements,
        sleepSessions = safeSleep,
        activities = safeActivities,
        dietRecords = safeDiet,
    )
}

internal fun serializeHealthExportJson(document: HealthExportDocument): String =
    GsonBuilder()
        .setPrettyPrinting()
        .create()
        .toJson(document)

internal suspend fun prepareLocalHealthExport(
    ringDataDao: RingDataDao,
    dietRecordDao: DietRecordDao,
    isLoggedIn: Boolean,
    userId: String?,
    connectedDeviceAddress: String?,
    allowPreview: Boolean = false,
    exportedAtMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): HealthExportPrepareResult {
    val ownerId = resolveHealthExportOwnerId(
        isLoggedIn = isLoggedIn,
        userId = userId,
        connectedDeviceAddress = connectedDeviceAddress,
    ) ?: return HealthExportPrepareResult.Empty(
        if (!isLoggedIn) {
            "游客模式下请先连接手表同步数据后再导出"
        } else {
            "当前账号暂无可导出的本机健康记录"
        },
    )

    val measurements = ringDataDao.getMeasurementsSinceForOwner(0L, ownerId)
    val sleepSessions = ringDataDao.getSleepSessionsSinceForOwner(0L, ownerId)
    val activities = ringDataDao.getActivitiesSinceForOwner(0L, ownerId)
    val dietRecords = dietRecordDao.recordsBetween(ownerId, 0L, Long.MAX_VALUE)

    val document = buildHealthExportDocument(
        ownerId = ownerId,
        isLoggedIn = isLoggedIn,
        measurements = measurements,
        sleepSessions = sleepSessions,
        activities = activities,
        dietRecords = dietRecords,
        allowPreview = allowPreview,
        exportedAtMillis = exportedAtMillis,
        zoneId = zoneId,
    )

    if (document.summary.totalRecordCount == 0) {
        return HealthExportPrepareResult.Empty("当前本机暂无可导出的健康记录，请先同步设备数据")
    }

    return HealthExportPrepareResult.Ready(
        document = document,
        json = serializeHealthExportJson(document),
    )
}

internal suspend fun exportAndShareLocalHealthData(
    context: Context,
    database: AppDatabase,
    isLoggedIn: Boolean,
    userId: String?,
    connectedDeviceAddress: String?,
    allowPreview: Boolean = false,
): HealthExportShareOutcome = withContext(Dispatchers.IO) {
    val prepared = prepareLocalHealthExport(
        ringDataDao = database.ringDataDao(),
        dietRecordDao = database.dietRecordDao(),
        isLoggedIn = isLoggedIn,
        userId = userId,
        connectedDeviceAddress = connectedDeviceAddress,
        allowPreview = allowPreview,
    )
    when (prepared) {
        is HealthExportPrepareResult.Empty -> HealthExportShareOutcome.Empty(prepared.message)
        is HealthExportPrepareResult.Ready -> {
            val exportDir = File(context.cacheDir, EXPORT_CACHE_SUBDIR).apply { mkdirs() }
            exportDir.listFiles()?.forEach { old -> if (old.isFile) runCatching { old.delete() } }
            val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)
                .format(Instant.ofEpochMilli(prepared.document.exportedAtMillis).atZone(ZoneId.systemDefault()))
            val file = File(exportDir, "rehealth_health_export_$timestamp.json")
            file.writeText(prepared.json, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "睿禾精灵本机健康数据导出")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "睿禾精灵健康数据导出（共 ${prepared.document.summary.totalRecordCount} 条记录）",
                )
                clipData = ClipData.newRawUri("rehealth_health_export", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "导出本机健康数据").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            HealthExportShareOutcome.Ready(chooser, prepared.document.summary.totalRecordCount)
        }
    }
}

internal sealed interface HealthExportShareOutcome {
    data class Empty(val message: String) : HealthExportShareOutcome
    data class Ready(val chooserIntent: Intent, val totalRecords: Int) : HealthExportShareOutcome
}

internal suspend fun clearLocalOwnerHealthData(
    ringDataDao: RingDataDao,
    healthChatDao: HealthChatDao,
    isLoggedIn: Boolean,
    userId: String?,
) {
    val normalizedUserId = userId?.trim()?.takeIf(String::isNotEmpty)
    if (isLoggedIn && normalizedUserId != null) {
        ringDataDao.deleteAllForOwner(normalizedUserId)
        healthChatDao.clearConversations(normalizedUserId)
    } else {
        ringDataDao.deleteAllByOwnerPrefix(GUEST_OWNER_SQL_PREFIX)
    }
}

private fun formatIsoTimestamp(epochMillis: Long, zoneId: ZoneId): String =
    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
        Instant.ofEpochMilli(epochMillis).atZone(zoneId),
    )

private fun Double.finiteOrZero(): Double = if (isFinite()) this else 0.0
private fun Double?.finiteOrNull(): Double? = this?.takeIf { it.isFinite() }
