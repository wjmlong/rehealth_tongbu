package com.rehealth.genie.ui

import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HomeDailyBriefingTest {
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val today: LocalDate = LocalDate.of(2026, 12, 16)
    private val todayNoonMillis: Long = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val yesterdayNoonMillis: Long = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `unsynced state generates gentle onboarding prompt and three micro goals`() {
        val briefing = buildHomeDailyBriefing(
            state = RingUiState(),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )

        assertFalse(briefing.hasData)
        assertEquals("待同步", briefing.statusLabel)
        assertEquals(BriefingTone.NEUTRAL, briefing.tone)
        assertTrue(briefing.headline.contains("连接手表同步一次，自动生成今日身体状态简报与微行动建议"))
        assertEquals(3, briefing.microGoals.size)
        assertEquals(
            listOf(MICRO_GOAL_WALK_6000, MICRO_GOAL_SYNC_VITALS, MICRO_GOAL_HYDRATE_REST),
            briefing.microGoals.map { it.id },
        )
        assertEquals(0, briefing.completedGoalCount)
        assertTrue(briefing.microGoals.none { it.isAutoCompleted })
    }

    @Test
    fun `short sleep under six hours triggers energy pacing guidance and bedtime goal`() {
        val briefing = buildHomeDailyBriefing(
            state = RingUiState(
                sleep = sleepSession(
                    totalMinutes = 320,
                    deepMinutes = 65,
                    lightMinutes = 205,
                    remMinutes = 50,
                ),
                measurements = mapOf(
                    RingMetricType.HEART_RATE to measurement(RingMetricType.HEART_RATE, 72.0, "bpm", todayNoonMillis),
                ),
                todayActivitySteps = 2_400L,
            ),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )

        assertTrue(briefing.hasData)
        assertEquals(BriefingTone.GENTLE_ATTENTION, briefing.tone)
        assertEquals("注意精力分配", briefing.statusLabel)
        assertTrue(briefing.headline.contains("不足 6 小时"))
        assertTrue(briefing.headline.contains("午间建议小憩"))
        assertTrue(briefing.microGoals.any { it.id == MICRO_GOAL_SLEEP_ON_TIME })
    }

    @Test
    fun `adequate sleep with steady vitals gives positive recovery briefing and metric chips`() {
        val briefing = buildHomeDailyBriefing(
            state = RingUiState(
                sleep = sleepSession(
                    totalMinutes = 460,
                    deepMinutes = 120,
                    lightMinutes = 250,
                    remMinutes = 90,
                ),
                measurements = mapOf(
                    RingMetricType.HEART_RATE to measurement(RingMetricType.HEART_RATE, 68.0, "bpm", todayNoonMillis),
                    RingMetricType.BLOOD_OXYGEN to measurement(RingMetricType.BLOOD_OXYGEN, 98.0, "%", todayNoonMillis),
                ),
                todayActivitySteps = 3_500L,
            ),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )

        assertTrue(briefing.hasData)
        assertEquals(BriefingTone.POSITIVE, briefing.tone)
        assertEquals("恢复良好", briefing.statusLabel)
        assertTrue(briefing.headline.contains("睡眠充足"))
        assertTrue(briefing.headline.contains("恢复状态良好"))
        assertTrue(briefing.metricChips.any { it.contains("深睡 26%") })
        assertTrue(briefing.metricChips.any { it.contains("心率 68 bpm") })
        assertTrue(briefing.metricChips.any { it.contains("血氧 98%") })
        assertTrue(briefing.chatPrompt.contains("心率 68 bpm"))
    }

    @Test
    fun `step goal and today vitals auto complete when thresholds and date match`() {
        val achieved = buildHomeDailyBriefing(
            state = RingUiState(
                todayActivitySteps = 6_420L,
                measurements = mapOf(
                    RingMetricType.HEART_RATE to measurement(RingMetricType.HEART_RATE, 74.0, "bpm", todayNoonMillis),
                    RingMetricType.BLOOD_OXYGEN to measurement(RingMetricType.BLOOD_OXYGEN, 98.0, "%", todayNoonMillis),
                ),
            ),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )

        val walkAchieved = achieved.microGoals.first { it.id == MICRO_GOAL_WALK_6000 }
        val vitalsAchieved = achieved.microGoals.first { it.id == MICRO_GOAL_SYNC_VITALS }
        assertTrue(walkAchieved.isAutoCompleted)
        assertTrue(walkAchieved.isCompleted)
        assertTrue(vitalsAchieved.isAutoCompleted)
        assertTrue(vitalsAchieved.isCompleted)
        assertEquals(2, achieved.completedGoalCount)

        val staleVitalsAndBelowSteps = buildHomeDailyBriefing(
            state = RingUiState(
                todayActivitySteps = 5_999L,
                measurements = mapOf(
                    RingMetricType.HEART_RATE to measurement(RingMetricType.HEART_RATE, 74.0, "bpm", yesterdayNoonMillis),
                ),
            ),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )
        assertFalse(staleVitalsAndBelowSteps.microGoals.first { it.id == MICRO_GOAL_WALK_6000 }.isAutoCompleted)
        assertFalse(staleVitalsAndBelowSteps.microGoals.first { it.id == MICRO_GOAL_SYNC_VITALS }.isAutoCompleted)
    }

    @Test
    fun `low spo2 and elevated heart rate surface gentle non-diagnostic guidance`() {
        val lowSpo2Briefing = buildHomeDailyBriefing(
            state = RingUiState(
                measurements = mapOf(
                    RingMetricType.BLOOD_OXYGEN to measurement(RingMetricType.BLOOD_OXYGEN, 92.0, "%", todayNoonMillis),
                ),
            ),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )
        assertEquals(BriefingTone.GENTLE_ATTENTION, lowSpo2Briefing.tone)
        assertTrue(lowSpo2Briefing.headline.contains("92%"))
        assertTrue(lowSpo2Briefing.headline.contains("静坐深呼吸后复测"))
        assertFalse(lowSpo2Briefing.headline.contains("确诊"))

        val highHrBriefing = buildHomeDailyBriefing(
            state = RingUiState(
                measurements = mapOf(
                    RingMetricType.HEART_RATE to measurement(RingMetricType.HEART_RATE, 108.0, "bpm", todayNoonMillis),
                ),
            ),
            today = today,
            checkedGoalIds = emptySet(),
            zoneId = zone,
        )
        assertEquals(BriefingTone.GENTLE_ATTENTION, highHrBriefing.tone)
        assertTrue(highHrBriefing.headline.contains("108 bpm"))
        assertTrue(highHrBriefing.headline.contains("静坐放松 5 分钟后复测"))
    }

    @Test
    fun `manual check ins toggle cleanly and prefs keys isolate accounts and dates`() {
        val checkedOnce = toggleCheckedGoalIds(emptySet(), MICRO_GOAL_HYDRATE_REST)
        assertEquals(setOf(MICRO_GOAL_HYDRATE_REST), checkedOnce)
        assertEquals(emptySet(), toggleCheckedGoalIds(checkedOnce, MICRO_GOAL_HYDRATE_REST))

        val briefing = buildHomeDailyBriefing(
            state = RingUiState(activity = activity(steps = 1_500, startedAt = todayNoonMillis)),
            today = today,
            checkedGoalIds = checkedOnce,
            zoneId = zone,
        )
        val hydrateGoal = briefing.microGoals.first { it.id == MICRO_GOAL_HYDRATE_REST }
        assertTrue(hydrateGoal.isManuallyChecked)
        assertTrue(hydrateGoal.isCompleted)
        assertEquals(1, briefing.completedGoalCount)

        val ownerAlice = accountOwnerKey("user-alice", "alice")
        val ownerBob = accountOwnerKey("user-bob", "bob")
        val ownerGuest = accountOwnerKey(null, null)
        assertNotEquals(
            dailyBriefingPrefsKey(ownerAlice, today),
            dailyBriefingPrefsKey(ownerBob, today),
        )
        assertNotEquals(
            dailyBriefingPrefsKey(ownerAlice, today),
            dailyBriefingPrefsKey(ownerGuest, today),
        )
        assertNotEquals(
            dailyBriefingPrefsKey(ownerAlice, today),
            dailyBriefingPrefsKey(ownerAlice, today.minusDays(1)),
        )
    }

    private fun measurement(
        type: RingMetricType,
        value: Double,
        unit: String,
        measuredAt: Long,
    ) = RingMeasurementEntity(
        id = "m-${type.name}-$measuredAt",
        metricType = type.name,
        measuredAt = measuredAt,
        primaryValue = value,
        unit = unit,
        source = "hband_wearable",
    )

    private fun sleepSession(
        totalMinutes: Int,
        deepMinutes: Int,
        lightMinutes: Int,
        remMinutes: Int,
    ) = RingSleepSessionEntity(
        id = "sleep-1",
        startedAt = todayNoonMillis - (totalMinutes + 400L) * 60_000L,
        endedAt = todayNoonMillis - 400L * 60_000L,
        deepMinutes = deepMinutes,
        lightMinutes = lightMinutes,
        awakeMinutes = 10,
        remMinutes = remMinutes,
        interruptionMinutes = 0,
        source = "hband_wearable",
        totalSleepMinutes = totalMinutes,
    )

    private fun activity(steps: Int, startedAt: Long) = RingActivityEntity(
        id = "act-1",
        startedAt = startedAt,
        endedAt = startedAt + 3_600_000L,
        activityType = "DAILY",
        steps = steps,
        distanceMeters = 900.0,
        caloriesKcal = 60.0,
        durationMinutes = 20,
        averageHeartRate = 85.0,
        source = "hband_wearable",
    )
}
