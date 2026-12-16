package com.rehealth.genie.ui

import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.canonicalSleepMinutes
import com.rehealth.genie.ring.dailyActivityStepTotals
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.preferredSleepSession
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val DEFAULT_DAILY_STEP_GOAL = 8_000L

private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
private val TIME_HH_MM_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
private val SHORT_MONTH_DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d", Locale.CHINA)
private val PADDED_MONTH_DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.CHINA)

internal fun resolveDetailMetricType(type: RingMetricType): RingMetricType? = when (type) {
    RingMetricType.HEART_RATE,
    RingMetricType.BLOOD_OXYGEN,
    RingMetricType.BLOOD_PRESSURE,
    RingMetricType.SLEEP,
    RingMetricType.STEPS,
    -> type
    RingMetricType.ACTIVITY -> RingMetricType.STEPS
    else -> null
}

internal fun metricDetailTitle(metric: RingMetricType): String = when (metric) {
    RingMetricType.HEART_RATE -> "心率详情"
    RingMetricType.BLOOD_OXYGEN -> "血氧详情"
    RingMetricType.BLOOD_PRESSURE -> "血压详情"
    RingMetricType.SLEEP -> "睡眠详情"
    RingMetricType.STEPS, RingMetricType.ACTIVITY -> "步数与活动详情"
    else -> "指标详情"
}

internal fun metricDetailSubtitle(metric: RingMetricType): String = when (metric) {
    RingMetricType.HEART_RATE -> "24 小时心率分布与日内波动"
    RingMetricType.BLOOD_OXYGEN -> "24 小时血氧饱和度记录"
    RingMetricType.BLOOD_PRESSURE -> "24 小时收缩压 / 舒张压记录"
    RingMetricType.SLEEP -> "睡眠结构分期与近 7 天趋势"
    RingMetricType.STEPS, RingMetricType.ACTIVITY -> "每日步数目标达成与近 7 天趋势"
    else -> "穿戴健康历史详情"
}

internal fun formatMetricDetailDateLabel(selectedDate: LocalDate, today: LocalDate): String {
    val dateText = selectedDate.format(ISO_DATE_FORMATTER)
    val suffix = when {
        selectedDate == today -> "今天"
        selectedDate == today.minusDays(1) -> "昨天"
        else -> when (selectedDate.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
    }
    return "$dateText（$suffix）"
}

internal fun canNavigateNextDay(selectedDate: LocalDate, today: LocalDate): Boolean =
    selectedDate.isBefore(today)

internal fun sevenDayTrendEndDate(selectedDate: LocalDate, today: LocalDate): LocalDate =
    if (!selectedDate.isBefore(today.minusDays(6))) today else selectedDate

internal fun formatTrendBarDayLabel(date: LocalDate, today: LocalDate): String =
    if (date == today) "今天" else date.format(SHORT_MONTH_DAY_FORMATTER)

internal data class MetricTimelinePoint(
    val id: String,
    val measuredAt: Long,
    val timeLabel: String,
    val xFraction: Float,
    val primaryValue: Double,
    val secondaryValue: Double? = null,
    val sourceLabel: String,
)

internal data class MetricYAxisBounds(
    val minValue: Float,
    val maxValue: Float,
)

internal data class ContinuousMetricDaySummary(
    val metric: RingMetricType,
    val date: LocalDate,
    val points: List<MetricTimelinePoint>,
    val yBounds: MetricYAxisBounds,
    val latestPoint: MetricTimelinePoint?,
    val avgPrimary: Double?,
    val minPrimary: Double?,
    val maxPrimary: Double?,
    val avgSecondary: Double? = null,
    val avgPulsePressure: Double? = null,
    val count: Int = 0,
    val latestAvailableDate: LocalDate? = null,
)

internal fun buildContinuousMetricDaySummary(
    metric: RingMetricType,
    selectedDate: LocalDate,
    measurements: List<RingMeasurementEntity>,
    zoneId: ZoneId = ZoneId.systemDefault(),
): ContinuousMetricDaySummary {
    val validMeasurements = measurements.filter { record ->
        record.metricType == metric.name && isValidMeasurementForDetail(metric, record)
    }
    val latestAvailableDate = validMeasurements
        .maxByOrNull { it.measuredAt }
        ?.let { Instant.ofEpochMilli(it.measuredAt).atZone(zoneId).toLocalDate() }

    val dayStart = selectedDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
    val dayEnd = selectedDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
    val daySpanMillis = (dayEnd - dayStart).coerceAtLeast(1L)

    val dayRecords = validMeasurements
        .filter { it.measuredAt in dayStart until dayEnd }
        .sortedWith(compareBy<RingMeasurementEntity> { it.measuredAt }.thenBy { it.id })

    val points = dayRecords.map { record ->
        val zonedTime = Instant.ofEpochMilli(record.measuredAt).atZone(zoneId)
        val xFraction = ((record.measuredAt - dayStart).toDouble() / daySpanMillis.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
        MetricTimelinePoint(
            id = record.id,
            measuredAt = record.measuredAt,
            timeLabel = TIME_HH_MM_FORMATTER.format(zonedTime),
            xFraction = xFraction,
            primaryValue = record.primaryValue,
            secondaryValue = record.secondaryValue,
            sourceLabel = formatSourceLabel(record.source),
        )
    }

    val yBounds = computeMetricYAxisBounds(metric, points)
    val primaryValues = points.map { it.primaryValue }
    val avgPrimary = primaryValues.takeIf { it.isNotEmpty() }?.average()
    val minPrimary = primaryValues.minOrNull()
    val maxPrimary = primaryValues.maxOrNull()
    val avgSecondary = if (metric == RingMetricType.BLOOD_PRESSURE) {
        points.mapNotNull { it.secondaryValue }.takeIf { it.isNotEmpty() }?.average()
    } else {
        null
    }
    val avgPulsePressure = if (avgPrimary != null && avgSecondary != null) {
        avgPrimary - avgSecondary
    } else {
        null
    }

    return ContinuousMetricDaySummary(
        metric = metric,
        date = selectedDate,
        points = points,
        yBounds = yBounds,
        latestPoint = points.lastOrNull(),
        avgPrimary = avgPrimary,
        minPrimary = minPrimary,
        maxPrimary = maxPrimary,
        avgSecondary = avgSecondary,
        avgPulsePressure = avgPulsePressure,
        count = points.size,
        latestAvailableDate = latestAvailableDate,
    )
}

private fun isValidMeasurementForDetail(metric: RingMetricType, record: RingMeasurementEntity): Boolean {
    if (record.measuredAt <= 0L || !record.primaryValue.isFinite() || record.primaryValue <= 0.0) return false
    return when (metric) {
        RingMetricType.BLOOD_PRESSURE -> {
            val secondary = record.secondaryValue
            secondary != null && secondary.isFinite() && secondary > 0.0 && record.primaryValue >= secondary
        }
        RingMetricType.BLOOD_OXYGEN -> record.primaryValue in 50.0..100.0
        RingMetricType.HEART_RATE -> record.primaryValue in 20.0..260.0
        else -> true
    }
}

internal fun computeMetricYAxisBounds(
    metric: RingMetricType,
    points: List<MetricTimelinePoint>,
): MetricYAxisBounds {
    if (points.isEmpty()) {
        return when (metric) {
            RingMetricType.HEART_RATE -> MetricYAxisBounds(50f, 120f)
            RingMetricType.BLOOD_OXYGEN -> MetricYAxisBounds(90f, 100f)
            RingMetricType.BLOOD_PRESSURE -> MetricYAxisBounds(60f, 150f)
            else -> MetricYAxisBounds(0f, 100f)
        }
    }
    return when (metric) {
        RingMetricType.HEART_RATE -> {
            val minVal = points.minOf { it.primaryValue }
            val maxVal = points.maxOf { it.primaryValue }
            val low = floor((minVal - 8.0).coerceAtLeast(30.0)).toFloat()
            val high = maxOf(low + 20f, ceil(maxVal + 8.0).toFloat())
            MetricYAxisBounds(low, high)
        }
        RingMetricType.BLOOD_OXYGEN -> {
            val minVal = points.minOf { it.primaryValue }
            val maxVal = points.maxOf { it.primaryValue }
            val low = floor((minVal - 2.0).coerceAtLeast(50.0)).toFloat().coerceAtMost(94f)
            val high = maxOf(100f, ceil(maxVal + 1.0).toFloat())
            MetricYAxisBounds(low, maxOf(low + 6f, high))
        }
        RingMetricType.BLOOD_PRESSURE -> {
            val minVal = points.minOf { it.secondaryValue ?: it.primaryValue }
            val maxVal = points.maxOf { it.primaryValue }
            val low = floor((minVal - 10.0).coerceAtLeast(30.0)).toFloat()
            val high = maxOf(low + 30f, ceil(maxVal + 10.0).toFloat())
            MetricYAxisBounds(low, high)
        }
        else -> {
            val minVal = points.minOf { it.primaryValue }.toFloat()
            val maxVal = maxOf(minVal + 10f, points.maxOf { it.primaryValue }.toFloat())
            MetricYAxisBounds(minVal, maxVal)
        }
    }
}

internal fun findNearestTimelinePointIndex(
    points: List<MetricTimelinePoint>,
    targetXFraction: Float,
): Int? {
    if (points.isEmpty()) return null
    val clampedTarget = targetXFraction.coerceIn(0f, 1f)
    var bestIndex = 0
    var bestDistance = abs(points[0].xFraction - clampedTarget)
    for (i in 1 until points.size) {
        val distance = abs(points[i].xFraction - clampedTarget)
        if (distance < bestDistance) {
            bestDistance = distance
            bestIndex = i
        }
    }
    return bestIndex
}

internal fun formatTimelinePointBubble(metric: RingMetricType, point: MetricTimelinePoint): String =
    when (metric) {
        RingMetricType.HEART_RATE -> "${point.timeLabel} · ${point.primaryValue.roundToInt()} bpm"
        RingMetricType.BLOOD_OXYGEN -> "${point.timeLabel} · ${point.primaryValue.roundToInt()}%"
        RingMetricType.BLOOD_PRESSURE ->
            "${point.timeLabel} · ${point.primaryValue.roundToInt()}/${point.secondaryValue?.roundToInt() ?: "--"} mmHg"
        else -> "${point.timeLabel} · ${point.primaryValue.roundToInt()}"
    }

internal fun formatSourceLabel(source: String): String {
    val normalized = source.trim().lowercase(Locale.ROOT)
    return when {
        normalized.contains("manual") -> "手动测量"
        normalized == "viomi_cloud" -> "云米云端"
        normalized.contains("cloud_restore") -> "云端同步"
        normalized == "hband_wearable" -> "手表记录"
        normalized.startsWith("mrd") || normalized.startsWith("rwfit") -> "穿戴设备"
        else -> "本机记录"
    }
}

internal enum class SleepStageKind(val label: String) {
    DEEP("深睡"),
    LIGHT("浅睡"),
    REM("REM"),
    AWAKE("清醒"),
}

internal data class SleepStageSlice(
    val kind: SleepStageKind,
    val minutes: Int,
    val ratio: Float,
    val percentText: String,
)

internal data class SleepDailyTrendBar(
    val date: LocalDate,
    val dayLabel: String,
    val totalMinutes: Int,
    val isSelected: Boolean,
)

internal data class SleepDetailSummary(
    val date: LocalDate,
    val totalMinutes: Int?,
    val bedtimeText: String?,
    val wakeTimeText: String?,
    val hasStageBreakdown: Boolean,
    val stages: List<SleepStageSlice>,
    val sevenDayBars: List<SleepDailyTrendBar>,
    val sevenDayAverageMinutes: Double?,
    val latestAvailableDate: LocalDate? = null,
)

internal fun buildSleepDetailSummary(
    selectedDate: LocalDate,
    today: LocalDate,
    sessions: List<RingSleepSessionEntity>,
    zoneId: ZoneId = ZoneId.systemDefault(),
): SleepDetailSummary {
    val validSessions = sessions.filter { it.startedAt > 0L && it.endedAt > it.startedAt }
    val preferredByWakeDate = validSessions
        .groupBy { Instant.ofEpochMilli(it.endedAt).atZone(zoneId).toLocalDate() }
        .mapValues { (_, daily) -> preferredSleepSession(daily) }

    val latestAvailableDate = preferredByWakeDate.entries
        .filter { (_, session) -> session != null && (canonicalSleepMinutes(session) ?: 0) > 0 }
        .maxByOrNull { it.key }
        ?.key

    val selectedSession = preferredByWakeDate[selectedDate]
    val totalMinutes = selectedSession?.let(::canonicalSleepMinutes)

    val bedtimeText = selectedSession?.let { session ->
        val startZoned = Instant.ofEpochMilli(session.startedAt).atZone(zoneId)
        val startDate = startZoned.toLocalDate()
        val hhmm = TIME_HH_MM_FORMATTER.format(startZoned)
        when {
            startDate == selectedDate -> hhmm
            startDate == selectedDate.minusDays(1) -> "昨晚 $hhmm"
            else -> "${PADDED_MONTH_DAY_FORMATTER.format(startDate)} $hhmm"
        }
    }
    val wakeTimeText = selectedSession?.let { session ->
        val endZoned = Instant.ofEpochMilli(session.endedAt).atZone(zoneId)
        TIME_HH_MM_FORMATTER.format(endZoned)
    }

    val deep = selectedSession?.deepMinutes?.coerceAtLeast(0) ?: 0
    val light = selectedSession?.lightMinutes?.coerceAtLeast(0) ?: 0
    val rem = selectedSession?.remMinutes?.coerceAtLeast(0) ?: 0
    val awake = selectedSession?.awakeMinutes?.coerceAtLeast(0) ?: 0
    val stageSum = deep + light + rem + awake
    val hasStageBreakdown = stageSum > 0

    val stages = if (hasStageBreakdown) {
        listOf(
            SleepStageKind.DEEP to deep,
            SleepStageKind.LIGHT to light,
            SleepStageKind.REM to rem,
            SleepStageKind.AWAKE to awake,
        ).map { (kind, mins) ->
            val pct = ((mins * 100.0) / stageSum).roundToInt().coerceIn(0, 100)
            SleepStageSlice(
                kind = kind,
                minutes = mins,
                ratio = (mins.toFloat() / stageSum.toFloat()).coerceIn(0f, 1f),
                percentText = "$pct%",
            )
        }
    } else {
        emptyList()
    }

    val trendEndDate = sevenDayTrendEndDate(selectedDate, today)
    val sevenDayBars = (6 downTo 0).map { offset ->
        val day = trendEndDate.minusDays(offset.toLong())
        val dayMinutes = preferredByWakeDate[day]?.let(::canonicalSleepMinutes) ?: 0
        SleepDailyTrendBar(
            date = day,
            dayLabel = formatTrendBarDayLabel(day, today),
            totalMinutes = dayMinutes.coerceAtLeast(0),
            isSelected = day == selectedDate,
        )
    }
    val nonZeroDays = sevenDayBars.filter { it.totalMinutes > 0 }
    val sevenDayAverageMinutes = if (nonZeroDays.isNotEmpty()) {
        nonZeroDays.map { it.totalMinutes }.average()
    } else {
        null
    }

    return SleepDetailSummary(
        date = selectedDate,
        totalMinutes = totalMinutes,
        bedtimeText = bedtimeText,
        wakeTimeText = wakeTimeText,
        hasStageBreakdown = hasStageBreakdown,
        stages = stages,
        sevenDayBars = sevenDayBars,
        sevenDayAverageMinutes = sevenDayAverageMinutes,
        latestAvailableDate = latestAvailableDate,
    )
}

internal fun formatMinutesAsHoursAndMinutes(totalMinutes: Int?): String {
    if (totalMinutes == null || totalMinutes <= 0) return "--"
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}小时${minutes}分" else "${minutes}分钟"
}

internal fun formatCompactHoursAndMinutes(totalMinutes: Int?): String {
    if (totalMinutes == null || totalMinutes <= 0) return "--"
    return "${totalMinutes / 60}h${totalMinutes % 60}m"
}

internal data class StepsDailyTrendBar(
    val date: LocalDate,
    val dayLabel: String,
    val steps: Long,
    val isSelected: Boolean,
)

internal data class StepsDetailSummary(
    val date: LocalDate,
    val steps: Long,
    val goalSteps: Long = DEFAULT_DAILY_STEP_GOAL,
    val completionPercent: Int,
    val progressFraction: Float,
    val distanceKm: Double?,
    val caloriesKcal: Double?,
    val sevenDayBars: List<StepsDailyTrendBar>,
    val sevenDayAverageSteps: Double?,
    val latestAvailableDate: LocalDate? = null,
)

internal fun buildStepsDetailSummary(
    selectedDate: LocalDate,
    today: LocalDate,
    activities: List<RingActivityEntity>,
    stepMeasurements: List<RingMeasurementEntity> = emptyList(),
    goalSteps: Long = DEFAULT_DAILY_STEP_GOAL,
    zoneId: ZoneId = ZoneId.systemDefault(),
): StepsDetailSummary {
    val safeGoal = goalSteps.coerceAtLeast(1L)
    val activityDailyTotals = dailyActivityStepTotals(activities, zoneId)
    val measurementDailyTotals = stepMeasurements
        .filter { it.metricType == RingMetricType.STEPS.name && it.measuredAt > 0L && it.primaryValue.isFinite() && it.primaryValue >= 0.0 }
        .groupBy { Instant.ofEpochMilli(it.measuredAt).atZone(zoneId).toLocalDate() }
        .mapValues { (_, rows) -> rows.maxOf { it.primaryValue.roundToInt().toLong() } }

    val combinedDailySteps = buildMap {
        putAll(measurementDailyTotals)
        // Prefer cumulative daily activity totals over isolated step measurement samples.
        putAll(activityDailyTotals)
    }
    val latestAvailableDate = combinedDailySteps
        .filterValues { it > 0L }
        .keys
        .maxOrNull()

    val selectedDayActivities = activities.filter {
        it.startedAt > 0L && Instant.ofEpochMilli(it.startedAt).atZone(zoneId).toLocalDate() == selectedDate
    }
    val steps = (combinedDailySteps[selectedDate] ?: 0L).coerceAtLeast(0L)
    val distanceKm = selectedDayActivities
        .map { it.distanceMeters }
        .filter { it.isFinite() && it > 0.0 }
        .maxOrNull()
        ?.div(1000.0)
    val caloriesKcal = selectedDayActivities
        .map { it.caloriesKcal }
        .filter { it.isFinite() && it > 0.0 }
        .maxOrNull()

    val completionPercent = ((steps.toDouble() / safeGoal.toDouble()) * 100.0)
        .roundToInt()
        .coerceAtLeast(0)
    val progressFraction = (steps.toDouble() / safeGoal.toDouble())
        .toFloat()
        .coerceIn(0f, 1f)

    val trendEndDate = sevenDayTrendEndDate(selectedDate, today)
    val sevenDayBars = (6 downTo 0).map { offset ->
        val day = trendEndDate.minusDays(offset.toLong())
        StepsDailyTrendBar(
            date = day,
            dayLabel = formatTrendBarDayLabel(day, today),
            steps = (combinedDailySteps[day] ?: 0L).coerceAtLeast(0L),
            isSelected = day == selectedDate,
        )
    }
    val nonZeroDays = sevenDayBars.filter { it.steps > 0L }
    val sevenDayAverageSteps = if (nonZeroDays.isNotEmpty()) {
        nonZeroDays.map { it.steps.toDouble() }.average()
    } else {
        null
    }

    return StepsDetailSummary(
        date = selectedDate,
        steps = steps,
        goalSteps = safeGoal,
        completionPercent = completionPercent,
        progressFraction = progressFraction,
        distanceKm = distanceKm,
        caloriesKcal = caloriesKcal,
        sevenDayBars = sevenDayBars,
        sevenDayAverageSteps = sevenDayAverageSteps,
        latestAvailableDate = latestAvailableDate,
    )
}

internal fun findTappedBarIndex(
    tapX: Float,
    canvasWidth: Float,
    barCount: Int,
): Int? {
    if (barCount <= 0 || !tapX.isFinite() || !canvasWidth.isFinite() || canvasWidth <= 0f) return null
    return ((tapX / canvasWidth) * barCount).toInt().coerceIn(0, barCount - 1)
}
