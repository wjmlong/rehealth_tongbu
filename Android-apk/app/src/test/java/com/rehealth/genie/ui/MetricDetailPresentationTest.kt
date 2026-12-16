package com.rehealth.genie.ui

import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingRepository
import com.rehealth.genie.ring.RingSyncResult
import com.rehealth.genie.ring.RingViewModel
import com.rehealth.genie.ring.data.GUEST_WINDOW_MS
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSignalChunkEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.data.guestWatchOwner
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class MetricDetailPresentationTest {
    private val zoneId: ZoneId = ZoneId.of("Asia/Shanghai")
    private val today: LocalDate = LocalDate.of(2026, 12, 16)
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `date navigator formats today yesterday weekdays and disables future navigation`() {
        assertEquals("2026-12-16（今天）", formatMetricDetailDateLabel(today, today))
        assertEquals("2026-12-15（昨天）", formatMetricDetailDateLabel(today.minusDays(1), today))
        assertEquals("2026-12-14（周一）", formatMetricDetailDateLabel(LocalDate.of(2026, 12, 14), today))
        assertEquals("2026-12-13（周日）", formatMetricDetailDateLabel(LocalDate.of(2026, 12, 13), today))

        assertFalse(canNavigateNextDay(today, today))
        assertFalse(canNavigateNextDay(today.plusDays(1), today))
        assertTrue(canNavigateNextDay(today.minusDays(1), today))

        assertEquals(today, sevenDayTrendEndDate(today, today))
        assertEquals(today, sevenDayTrendEndDate(today.minusDays(6), today))
        assertEquals(today.minusDays(7), sevenDayTrendEndDate(today.minusDays(7), today))
    }

    @Test
    fun `resolveDetailMetricType routes five core metrics and activity to steps`() {
        assertEquals(RingMetricType.HEART_RATE, resolveDetailMetricType(RingMetricType.HEART_RATE))
        assertEquals(RingMetricType.BLOOD_OXYGEN, resolveDetailMetricType(RingMetricType.BLOOD_OXYGEN))
        assertEquals(RingMetricType.BLOOD_PRESSURE, resolveDetailMetricType(RingMetricType.BLOOD_PRESSURE))
        assertEquals(RingMetricType.SLEEP, resolveDetailMetricType(RingMetricType.SLEEP))
        assertEquals(RingMetricType.STEPS, resolveDetailMetricType(RingMetricType.STEPS))
        assertEquals(RingMetricType.STEPS, resolveDetailMetricType(RingMetricType.ACTIVITY))
        assertNull(resolveDetailMetricType(RingMetricType.BLOOD_GLUCOSE))
        assertNull(resolveDetailMetricType(RingMetricType.BMI))
        assertNull(resolveDetailMetricType(RingMetricType.ECG))
    }

    @Test
    fun `heart rate day summary slices single day computes stats and finds nearest touch point`() {
        val records = listOf(
            measurement("hr-prev", RingMetricType.HEART_RATE, ts(2026, 12, 15, 23, 50), 62.0),
            measurement("hr-zero", RingMetricType.HEART_RATE, ts(2026, 12, 16, 8, 0), 0.0),
            measurement("hr-morning", RingMetricType.HEART_RATE, ts(2026, 12, 16, 6, 0), 64.0),
            measurement("hr-noon", RingMetricType.HEART_RATE, ts(2026, 12, 16, 12, 0), 82.0),
            measurement("hr-afternoon", RingMetricType.HEART_RATE, ts(2026, 12, 16, 14, 25), 74.0),
        )

        val summary = buildContinuousMetricDaySummary(
            metric = RingMetricType.HEART_RATE,
            selectedDate = today,
            measurements = records,
            zoneId = zoneId,
        )

        assertEquals(3, summary.count)
        assertEquals(listOf("06:00", "12:00", "14:25"), summary.points.map { it.timeLabel })
        assertEquals(0.25f, summary.points[0].xFraction, 0.002f)
        assertEquals(0.50f, summary.points[1].xFraction, 0.002f)
        assertEquals(64.0, summary.minPrimary)
        assertEquals(82.0, summary.maxPrimary)
        assertEquals((64.0 + 82.0 + 74.0) / 3.0, summary.avgPrimary!!, 0.01)
        assertEquals("14:25 · 74 bpm", formatTimelinePointBubble(RingMetricType.HEART_RATE, summary.latestPoint!!))

        assertEquals(0, findNearestTimelinePointIndex(summary.points, 0.20f))
        assertEquals(1, findNearestTimelinePointIndex(summary.points, 0.48f))
        assertEquals(2, findNearestTimelinePointIndex(summary.points, 0.90f))
        assertNull(findNearestTimelinePointIndex(emptyList(), 0.5f))
    }

    @Test
    fun `blood pressure day summary calculates average sbp dbp pulse pressure and filters invalid pairs`() {
        val records = listOf(
            measurement("bp-invalid", RingMetricType.BLOOD_PRESSURE, ts(2026, 12, 16, 7, 0), 75.0, 95.0),
            measurement("bp-1", RingMetricType.BLOOD_PRESSURE, ts(2026, 12, 16, 9, 10), 122.0, 78.0),
            measurement("bp-2", RingMetricType.BLOOD_PRESSURE, ts(2026, 12, 16, 20, 30), 130.0, 82.0),
        )

        val summary = buildContinuousMetricDaySummary(
            metric = RingMetricType.BLOOD_PRESSURE,
            selectedDate = today,
            measurements = records,
            zoneId = zoneId,
        )

        assertEquals(2, summary.count)
        assertEquals(126.0, summary.avgPrimary!!, 0.01)
        assertEquals(80.0, summary.avgSecondary!!, 0.01)
        assertEquals(46.0, summary.avgPulsePressure!!, 0.01)
        assertEquals("09:10 · 122/78 mmHg", formatTimelinePointBubble(RingMetricType.BLOOD_PRESSURE, summary.points.first()))
    }

    @Test
    fun `spo2 single flat point produces padded non-zero y axis bounds and latest date fallback`() {
        val yesterdayRecord = measurement("spo2-y", RingMetricType.BLOOD_OXYGEN, ts(2026, 12, 15, 21, 5), 98.0)

        val emptyToday = buildContinuousMetricDaySummary(
            metric = RingMetricType.BLOOD_OXYGEN,
            selectedDate = today,
            measurements = listOf(yesterdayRecord),
            zoneId = zoneId,
        )
        assertEquals(0, emptyToday.count)
        assertEquals(today.minusDays(1), emptyToday.latestAvailableDate)

        val yesterdaySummary = buildContinuousMetricDaySummary(
            metric = RingMetricType.BLOOD_OXYGEN,
            selectedDate = today.minusDays(1),
            measurements = listOf(yesterdayRecord),
            zoneId = zoneId,
        )
        assertEquals(1, yesterdaySummary.count)
        assertTrue(yesterdaySummary.yBounds.maxValue - yesterdaySummary.yBounds.minValue >= 6f)
        assertEquals("21:05 · 98%", formatTimelinePointBubble(RingMetricType.BLOOD_OXYGEN, yesterdaySummary.latestPoint!!))
    }

    @Test
    fun `sleep summary picks preferred final session computes stage percentages and 7 day bars`() {
        val sessions = listOf(
            // Partial cumulative snapshot on same wake day (should be ignored in favor of final)
            RingSleepSessionEntity(
                id = "sleep-partial",
                startedAt = ts(2026, 12, 15, 23, 15),
                endedAt = ts(2026, 12, 16, 4, 0),
                deepMinutes = 60,
                lightMinutes = 180,
                awakeMinutes = 10,
                remMinutes = 30,
                interruptionMinutes = 10,
                source = "hband_wearable",
                totalSleepMinutes = 270,
            ),
            // Final session waking up today
            RingSleepSessionEntity(
                id = "sleep-final",
                startedAt = ts(2026, 12, 15, 23, 15),
                endedAt = ts(2026, 12, 16, 7, 15),
                deepMinutes = 100,
                lightMinutes = 250,
                awakeMinutes = 25,
                remMinutes = 75,
                interruptionMinutes = 25,
                source = "hband_wearable",
                totalSleepMinutes = 425,
            ),
            // Three days ago sleep without stage breakdown
            RingSleepSessionEntity(
                id = "sleep-3d",
                startedAt = ts(2026, 12, 13, 0, 10),
                endedAt = ts(2026, 12, 13, 6, 40),
                deepMinutes = 0,
                lightMinutes = 0,
                awakeMinutes = 0,
                remMinutes = 0,
                interruptionMinutes = 0,
                source = "hband_wearable",
                totalSleepMinutes = 390,
            ),
        )

        val todaySummary = buildSleepDetailSummary(today, today, sessions, zoneId)
        assertEquals(425, todaySummary.totalMinutes)
        assertEquals("7小时5分", formatMinutesAsHoursAndMinutes(todaySummary.totalMinutes))
        assertEquals("昨晚 23:15", todaySummary.bedtimeText)
        assertEquals("07:15", todaySummary.wakeTimeText)
        assertTrue(todaySummary.hasStageBreakdown)
        assertEquals(4, todaySummary.stages.size)
        val stageMap = todaySummary.stages.associateBy { it.kind }
        assertEquals(100, stageMap[SleepStageKind.DEEP]?.minutes)
        assertEquals("22%", stageMap[SleepStageKind.DEEP]?.percentText)
        assertEquals("56%", stageMap[SleepStageKind.LIGHT]?.percentText)
        assertEquals("17%", stageMap[SleepStageKind.REM]?.percentText)
        assertEquals("6%", stageMap[SleepStageKind.AWAKE]?.percentText)

        assertEquals(7, todaySummary.sevenDayBars.size)
        assertEquals(390, todaySummary.sevenDayBars.first { it.date == LocalDate.of(2026, 12, 13) }.totalMinutes)
        assertEquals(425, todaySummary.sevenDayBars.last().totalMinutes)
        assertTrue(todaySummary.sevenDayBars.last().isSelected)
        assertEquals((425.0 + 390.0) / 2.0, todaySummary.sevenDayAverageMinutes!!, 0.01)

        val unstagedSummary = buildSleepDetailSummary(LocalDate.of(2026, 12, 13), today, sessions, zoneId)
        assertEquals(390, unstagedSummary.totalMinutes)
        assertEquals("00:10", unstagedSummary.bedtimeText)
        assertFalse(unstagedSummary.hasStageBreakdown)
    }

    @Test
    fun `steps summary uses max cumulative daily value never summing duplicate rows`() {
        val activities = listOf(
            activity("act-morning", ts(2026, 12, 16, 9, 0), steps = 1_200, dist = 850.0, kcal = 42.0),
            activity("act-noon", ts(2026, 12, 16, 13, 0), steps = 5_300, dist = 3_710.0, kcal = 190.0),
            activity("act-evening", ts(2026, 12, 16, 19, 0), steps = 8_420, dist = 5_850.0, kcal = 312.0),
            activity("act-yest", ts(2026, 12, 15, 20, 0), steps = 6_000, dist = 4_100.0, kcal = 220.0),
        )
        val stepFallbackMeasurement = measurement(
            "steps-fallback",
            RingMetricType.STEPS,
            ts(2026, 12, 12, 18, 0),
            4_500.0,
        )

        val summary = buildStepsDetailSummary(
            selectedDate = today,
            today = today,
            activities = activities,
            stepMeasurements = listOf(stepFallbackMeasurement),
            goalSteps = 8_000L,
            zoneId = zoneId,
        )

        assertEquals(8_420L, summary.steps)
        assertEquals(105, summary.completionPercent)
        assertEquals(1.0f, summary.progressFraction, 0.0001f)
        assertEquals(5.85, summary.distanceKm!!, 0.001)
        assertEquals(312.0, summary.caloriesKcal!!, 0.001)
        assertEquals(7, summary.sevenDayBars.size)
        assertEquals(8_420L, summary.sevenDayBars.last().steps)
        assertEquals(6_000L, summary.sevenDayBars[5].steps)
        assertEquals(4_500L, summary.sevenDayBars.first { it.date == LocalDate.of(2026, 12, 12) }.steps)
        assertEquals((8_420.0 + 6_000.0 + 4_500.0) / 3.0, summary.sevenDayAverageSteps!!, 0.01)

        assertEquals(0, findTappedBarIndex(10f, 700f, 7))
        assertEquals(6, findTappedBarIndex(680f, 700f, 7))
        assertNull(findTappedBarIndex(10f, 0f, 7))
    }

    @Test
    fun `loadMetricDetail enforces owner isolation source filtering mirror dedup and guest 7 day window`() =
        runTest(dispatcher) {
            val now = ts(2026, 12, 16, 15, 0)
            val guestAddress = "AA:BB:CC:DD:EE:FF"
            val guestOwner = guestWatchOwner(guestAddress)
            val localHr = RingMeasurementEntity(
                id = "local-hr-1",
                metricType = RingMetricType.HEART_RATE.name,
                measuredAt = ts(2026, 12, 16, 10, 0),
                primaryValue = 72.0,
                unit = "bpm",
                source = "hband_wearable",
                ownerUserId = "user-a",
                deviceId = "dev-1",
            )
            val identity = "${localHr.ownerUserId}|${localHr.deviceId}|${localHr.metricType}|${localHr.measuredAt}|${localHr.source}"
            val cloudMirror = localHr.copy(
                id = "cloud-measurement-${UUID.nameUUIDFromBytes(
                    "${localHr.id}|$identity".toByteArray(StandardCharsets.UTF_8),
                )}",
            )
            val mockHr = localHr.copy(id = "mock-hr", source = "mock_hband", primaryValue = 99.0)
            val otherUserHr = localHr.copy(id = "user-b-hr", ownerUserId = "user-b", primaryValue = 110.0)
            val recentGuestHr = localHr.copy(
                id = "guest-recent",
                ownerUserId = guestOwner,
                measuredAt = now - 2 * 86_400_000L,
                primaryValue = 68.0,
            )
            val expiredGuestHr = localHr.copy(
                id = "guest-expired",
                ownerUserId = guestOwner,
                measuredAt = now - GUEST_WINDOW_MS - 60_000L,
                primaryValue = 88.0,
            )

            val fakeDao = InMemoryDetailRingDao(
                measurements = listOf(localHr, cloudMirror, mockHr, otherUserHr, recentGuestHr, expiredGuestHr),
            )
            val fakeRepo = SimpleDetailRingRepository()
            var activeUser: String? = "user-a"
            val vm = RingViewModel(
                repository = fakeRepo,
                dao = fakeDao,
                currentUserIdProvider = { activeUser },
                reconnectDelaysMillis = emptyList(),
            )

            val userAData = vm.loadMetricDetail(
                metric = RingMetricType.HEART_RATE,
                selectedDate = today,
                today = today,
                zoneId = zoneId,
                now = now,
            )
            assertFalse(userAData.isGuestMode)
            assertEquals(listOf("local-hr-1"), userAData.measurements.map { it.id })

            // Signed-out guest without connected device sees empty data (no leak from user-a)
            activeUser = null
            vm.clearPatientSession()
            advanceUntilIdle()
            val guestDisconnected = vm.loadMetricDetail(
                metric = RingMetricType.HEART_RATE,
                selectedDate = today,
                today = today,
                zoneId = zoneId,
                now = now,
            )
            assertTrue(guestDisconnected.isGuestMode)
            assertTrue(guestDisconnected.measurements.isEmpty())

            // Guest connects watch: sees guest rows within 7-day window only
            vm.connect(RingDevice(guestAddress, "MT116", -45))
            advanceUntilIdle()
            val guestConnected = vm.loadMetricDetail(
                metric = RingMetricType.HEART_RATE,
                selectedDate = today.minusDays(2),
                today = today,
                zoneId = zoneId,
                now = now,
            )
            assertEquals(listOf("guest-recent"), guestConnected.measurements.map { it.id })

            // Guest looking back beyond 7 days excludes expired guest data and produces an empty day summary
            val guestOldDay = vm.loadMetricDetail(
                metric = RingMetricType.HEART_RATE,
                selectedDate = today.minusDays(8),
                today = today,
                zoneId = zoneId,
                now = now,
            )
            assertFalse(guestOldDay.measurements.any { it.id == "guest-expired" })
            val oldDaySummary = buildContinuousMetricDaySummary(
                metric = RingMetricType.HEART_RATE,
                selectedDate = today.minusDays(8),
                measurements = guestOldDay.measurements,
                zoneId = zoneId,
            )
            assertTrue(oldDaySummary.points.isEmpty())
            assertEquals(today.minusDays(2), oldDaySummary.latestAvailableDate)
            assertNotNull(guestOldDay)
        }

    private fun ts(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()

    private fun measurement(
        id: String,
        type: RingMetricType,
        measuredAt: Long,
        primary: Double,
        secondary: Double? = null,
        source: String = "hband_wearable",
    ) = RingMeasurementEntity(
        id = id,
        metricType = type.name,
        measuredAt = measuredAt,
        primaryValue = primary,
        secondaryValue = secondary,
        unit = when (type) {
            RingMetricType.HEART_RATE -> "bpm"
            RingMetricType.BLOOD_OXYGEN -> "%"
            RingMetricType.BLOOD_PRESSURE -> "mmHg"
            else -> "steps"
        },
        source = source,
    )

    private fun activity(
        id: String,
        startedAt: Long,
        steps: Int,
        dist: Double,
        kcal: Double,
    ) = RingActivityEntity(
        id = id,
        startedAt = startedAt,
        endedAt = startedAt + 60_000L,
        activityType = "daily_steps",
        steps = steps,
        distanceMeters = dist,
        caloriesKcal = kcal,
        durationMinutes = 0,
        averageHeartRate = null,
        source = "hband_wearable",
    )
}

private class InMemoryDetailRingDao(
    private val measurements: List<RingMeasurementEntity> = emptyList(),
    private val sleepSessions: List<RingSleepSessionEntity> = emptyList(),
    private val activities: List<RingActivityEntity> = emptyList(),
) : RingDataDao {
    override suspend fun insertMeasurements(records: List<RingMeasurementEntity>) = Unit
    override suspend fun insertSleepSessions(records: List<RingSleepSessionEntity>) = Unit
    override suspend fun insertActivities(records: List<RingActivityEntity>) = Unit
    override suspend fun insertSignalChunks(records: List<RingSignalChunkEntity>) = Unit
    override fun observeMeasurements(metricType: String, limit: Int): Flow<List<RingMeasurementEntity>> = emptyFlow()
    override fun observeMeasurementsForOwner(ownerUserId: String, metricType: String, limit: Int): Flow<List<RingMeasurementEntity>> = emptyFlow()
    override fun observeSleepSessions(limit: Int): Flow<List<RingSleepSessionEntity>> = emptyFlow()
    override fun observeActivities(limit: Int): Flow<List<RingActivityEntity>> = emptyFlow()
    override fun observeSignalChunks(signalType: String, limit: Int): Flow<List<RingSignalChunkEntity>> = emptyFlow()
    override fun observeLatestMeasurements(): Flow<List<RingMeasurementEntity>> = emptyFlow()
    override fun observeLatestMeasurementsForOwner(ownerUserId: String): Flow<List<RingMeasurementEntity>> = emptyFlow()
    override fun observeLatestMeasurementsForBinding(ownerUserId: String, deviceId: String, source: String): Flow<List<RingMeasurementEntity>> = emptyFlow()
    override fun observeLatestSleepSession(): Flow<RingSleepSessionEntity?> = emptyFlow()
    override fun observeLatestSleepSessionForOwner(ownerUserId: String): Flow<RingSleepSessionEntity?> = emptyFlow()
    override fun observeLatestActivity(): Flow<RingActivityEntity?> = emptyFlow()
    override fun observeActivitiesForOwner(ownerUserId: String, limit: Int): Flow<List<RingActivityEntity>> = emptyFlow()
    override fun observeLatestSignalChunks(): Flow<List<RingSignalChunkEntity>> = emptyFlow()
    override fun observeLatestSignalChunksForOwner(ownerUserId: String): Flow<List<RingSignalChunkEntity>> = emptyFlow()
    override fun observeSignalChunksForOwner(ownerUserId: String, signalType: String, limit: Int): Flow<List<RingSignalChunkEntity>> = emptyFlow()
    override suspend fun getMeasurementsSince(since: Long) = measurements.filter { it.measuredAt >= since }
    override suspend fun getMeasurementsSinceForOwner(since: Long, ownerUserId: String) =
        measurements.filter { it.ownerUserId == ownerUserId && it.measuredAt >= since }.sortedByDescending { it.measuredAt }
    override suspend fun getMeasurementsSinceForBinding(since: Long, ownerUserId: String, deviceId: String, source: String) = emptyList<RingMeasurementEntity>()
    override suspend fun getLatestMeasuredAtForBinding(ownerUserId: String, deviceId: String, source: String): Long? = null
    override suspend fun getLatestMeasurement(metricType: String): RingMeasurementEntity? = null
    override suspend fun getActivitiesSince(since: Long) = activities.filter { it.startedAt >= since }
    override suspend fun getActivitiesSinceForOwner(since: Long, ownerUserId: String) =
        activities.filter { it.ownerUserId == ownerUserId && it.startedAt >= since }
    override suspend fun getSleepSessionsSince(since: Long) = sleepSessions.filter { it.endedAt >= since }
    override suspend fun getSleepSessionsSinceForOwner(since: Long, ownerUserId: String) =
        sleepSessions.filter { it.ownerUserId == ownerUserId && it.endedAt >= since }
    override suspend fun deleteMeasurementsBySource(source: String, owner: String) = Unit
    override suspend fun deleteSleepSessionsBySource(source: String, owner: String) = Unit
    override suspend fun deleteActivitiesBySource(source: String, owner: String) = Unit
    override suspend fun deleteSignalChunksBySource(source: String, owner: String) = Unit
    override suspend fun deleteMeasurementsByOwner(ownerUserId: String) = Unit
    override suspend fun deleteSleepSessionsByOwner(ownerUserId: String) = Unit
    override suspend fun deleteActivitiesByOwner(ownerUserId: String) = Unit
    override suspend fun deleteSignalChunksByOwner(ownerUserId: String) = Unit
    override suspend fun deleteMeasurementsByOwnerPrefix(ownerPrefix: String) = Unit
    override suspend fun deleteSleepSessionsByOwnerPrefix(ownerPrefix: String) = Unit
    override suspend fun deleteActivitiesByOwnerPrefix(ownerPrefix: String) = Unit
    override suspend fun deleteSignalChunksByOwnerPrefix(ownerPrefix: String) = Unit
}

private class SimpleDetailRingRepository : RingRepository {
    private val state = MutableStateFlow(RingConnectionState.DISCONNECTED)
    private val deviceFlow = MutableStateFlow<RingDevice?>(null)
    override val connectionState: StateFlow<RingConnectionState> = state
    override val connectedDevice: StateFlow<RingDevice?> = deviceFlow
    override val supportedMetrics: Set<RingMetricType> = setOf(RingMetricType.HEART_RATE)
    override suspend fun scan(): List<RingDevice> = emptyList()
    override suspend fun connect(device: RingDevice) {
        deviceFlow.value = device
        state.value = RingConnectionState.CONNECTED
    }
    override suspend fun autoConnect(): Boolean = false
    override suspend fun disconnect() {
        deviceFlow.value = null
        state.value = RingConnectionState.DISCONNECTED
    }
    override suspend fun syncAll(): RingSyncResult = RingSyncResult(emptySet(), 0, 0L)
    override suspend fun measure(type: RingMetricType): RingSyncResult = RingSyncResult(emptySet(), 0, 0L)
    override suspend fun sendCommand(data: ByteArray): Boolean = false
}
