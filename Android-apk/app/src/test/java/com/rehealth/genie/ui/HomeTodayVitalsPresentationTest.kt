package com.rehealth.genie.ui

import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeTodayVitalsPresentationTest {
    @Test
    fun `empty ring state renders placeholder dashes and hides sync button`() {
        val presentation = homeTodayVitalsPresentation(RingUiState())

        assertEquals(4, presentation.tiles.size)
        val byKind = presentation.tiles.associateBy { it.kind }
        assertEquals("--", byKind[HomeVitalKind.HEART_RATE]?.value)
        assertFalse(byKind[HomeVitalKind.HEART_RATE]!!.hasValue)
        assertEquals("--", byKind[HomeVitalKind.BLOOD_OXYGEN]?.value)
        assertFalse(byKind[HomeVitalKind.BLOOD_OXYGEN]!!.hasValue)
        assertEquals("--", byKind[HomeVitalKind.STEPS]?.value)
        assertFalse(byKind[HomeVitalKind.STEPS]!!.hasValue)
        assertEquals("--", byKind[HomeVitalKind.SLEEP]?.value)
        assertFalse(byKind[HomeVitalKind.SLEEP]!!.hasValue)
        assertFalse(presentation.showSyncAction)
        assertFalse(presentation.syncEnabled)
        assertNull(presentation.lastSyncLabel)
    }

    @Test
    fun `populated metrics today steps and sleep format cleanly`() {
        val startedAt = 1_720_000_000_000L
        val state = RingUiState(
            connectedDevice = RingDevice("AA:BB:CC:DD", "MT116", -45),
            lastSyncAt = 1_720_010_000_000L,
            measurements = mapOf(
                RingMetricType.HEART_RATE to measurement(RingMetricType.HEART_RATE, 74.0, "bpm"),
                RingMetricType.BLOOD_OXYGEN to measurement(RingMetricType.BLOOD_OXYGEN, 98.0, "%"),
                RingMetricType.STEPS to measurement(RingMetricType.STEPS, 2100.0, "steps"),
            ),
            todayActivitySteps = 8420L,
            activity = activityWithSteps(5000),
            sleep = RingSleepSessionEntity(
                id = "sleep-1",
                startedAt = startedAt,
                endedAt = startedAt + 455 * 60_000L,
                deepMinutes = 110,
                lightMinutes = 260,
                awakeMinutes = 15,
                remMinutes = 85,
                interruptionMinutes = 0,
                source = "hband_wearable",
            ),
        )

        val presentation = homeTodayVitalsPresentation(state)
        val byKind = presentation.tiles.associateBy { it.kind }

        assertEquals("74", byKind[HomeVitalKind.HEART_RATE]?.value)
        assertEquals("bpm", byKind[HomeVitalKind.HEART_RATE]?.unit)
        assertTrue(byKind[HomeVitalKind.HEART_RATE]!!.hasValue)

        assertEquals("98", byKind[HomeVitalKind.BLOOD_OXYGEN]?.value)
        assertEquals("%", byKind[HomeVitalKind.BLOOD_OXYGEN]?.unit)
        assertTrue(byKind[HomeVitalKind.BLOOD_OXYGEN]!!.hasValue)

        assertEquals("8,420", byKind[HomeVitalKind.STEPS]?.value)
        assertEquals("步", byKind[HomeVitalKind.STEPS]?.unit)
        assertTrue(byKind[HomeVitalKind.STEPS]!!.hasValue)

        assertEquals("7h35m", byKind[HomeVitalKind.SLEEP]?.value)
        assertTrue(byKind[HomeVitalKind.SLEEP]!!.hasValue)

        assertTrue(presentation.showSyncAction)
        assertTrue(presentation.syncEnabled)
        assertEquals("同步", presentation.syncLabel)
    }

    @Test
    fun `steps fall back from todayActivitySteps to activity steps and then STEPS measurement`() {
        val activityFallback = homeTodayVitalsPresentation(
            RingUiState(
                todayActivitySteps = null,
                activity = activityWithSteps(6150),
                measurements = mapOf(
                    RingMetricType.STEPS to measurement(RingMetricType.STEPS, 3200.0, "steps"),
                ),
            ),
        ).tiles.first { it.kind == HomeVitalKind.STEPS }
        assertEquals("6,150", activityFallback.value)

        val measurementFallback = homeTodayVitalsPresentation(
            RingUiState(
                todayActivitySteps = null,
                activity = activityWithSteps(0),
                measurements = mapOf(
                    RingMetricType.STEPS to measurement(RingMetricType.STEPS, 3200.0, "steps"),
                ),
            ),
        ).tiles.first { it.kind == HomeVitalKind.STEPS }
        assertEquals("3,200", measurementFallback.value)
    }

    @Test
    fun `syncing shows progress label and disables duplicate trigger`() {
        val presentation = homeTodayVitalsPresentation(
            RingUiState(
                connectedDevice = RingDevice("AA:BB:CC:DD", "MT116", -45),
                isSyncing = true,
                syncProgress = 45,
            ),
        )

        assertTrue(presentation.showSyncAction)
        assertFalse(presentation.syncEnabled)
        assertEquals("同步中 45%", presentation.syncLabel)
    }

    @Test
    fun `wearable analysis quick action uses updated label and prompt`() {
        assertEquals("穿戴数据解读", HOME_WEARABLE_ANALYSIS_ACTION_LABEL)
        assertEquals("请分析我最近同步的穿戴设备健康数据", HOME_WEARABLE_ANALYSIS_PROMPT)
    }

    @Test
    fun `home vital tiles map cleanly to detail metric types`() {
        assertEquals(RingMetricType.HEART_RATE, HomeVitalKind.HEART_RATE.toMetricType())
        assertEquals(RingMetricType.BLOOD_OXYGEN, HomeVitalKind.BLOOD_OXYGEN.toMetricType())
        assertEquals(RingMetricType.STEPS, HomeVitalKind.STEPS.toMetricType())
        assertEquals(RingMetricType.SLEEP, HomeVitalKind.SLEEP.toMetricType())
    }

    private fun measurement(
        type: RingMetricType,
        value: Double,
        unit: String,
    ) = RingMeasurementEntity(
        id = "m-${type.name}",
        metricType = type.name,
        measuredAt = 1_720_000_000_000L,
        primaryValue = value,
        unit = unit,
        source = "hband_wearable",
    )

    private fun activityWithSteps(steps: Int) = RingActivityEntity(
        id = "act-1",
        startedAt = 1_720_000_000_000L,
        endedAt = 1_720_003_600_000L,
        activityType = "DAILY",
        steps = steps,
        distanceMeters = 1000.0,
        caloriesKcal = 120.0,
        durationMinutes = 30,
        averageHeartRate = 95.0,
        source = "hband_wearable",
    )
}
