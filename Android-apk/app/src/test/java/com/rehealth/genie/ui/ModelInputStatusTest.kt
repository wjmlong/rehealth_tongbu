package com.rehealth.genie.ui

import com.rehealth.genie.phm.ModelInputStage
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelInputStatusTest {
    @Test
    fun `user model inputs exclude temperature`() {
        val types = modelInputsFromRingState(RingUiState()).map { it.type }

        assertFalse(RingMetricType.TEMPERATURE in types)
        assertTrue(RingMetricType.HEART_RATE in types)
        assertTrue(RingMetricType.STEPS in types)
    }

    @Test
    fun `empty ring state marks all inputs as awaiting data`() {
        val inputs = modelInputsFromRingState(RingUiState())

        assertEquals(5, inputs.size)
        assertTrue(inputs.all { it.stage == ModelInputStage.AWAITING_DATA })
    }

    @Test
    fun `populated metrics sleep and activity map to feature extracted while missing stay awaiting`() {
        val state = RingUiState(
            measurements = mapOf(
                RingMetricType.HEART_RATE to RingMeasurementEntity(
                    id = "hr-1",
                    metricType = RingMetricType.HEART_RATE.name,
                    measuredAt = 1_720_000_000_000L,
                    primaryValue = 72.0,
                    unit = "bpm",
                    source = "hband",
                ),
            ),
            sleep = RingSleepSessionEntity(
                id = "sleep-1",
                startedAt = 1_719_970_000_000L,
                endedAt = 1_720_000_000_000L,
                deepMinutes = 90,
                lightMinutes = 240,
                awakeMinutes = 15,
                remMinutes = 90,
                interruptionMinutes = 5,
                source = "hband",
            ),
            activity = RingActivityEntity(
                id = "act-1",
                startedAt = 1_720_000_000_000L,
                endedAt = 1_720_003_600_000L,
                activityType = "DAILY",
                steps = 6500,
                distanceMeters = 4500.0,
                caloriesKcal = 280.0,
                durationMinutes = 45,
                averageHeartRate = 98.0,
                source = "hband",
            ),
        )

        val byType = modelInputsFromRingState(state).associateBy { it.type }
        assertEquals(ModelInputStage.FEATURE_EXTRACTED, byType[RingMetricType.HEART_RATE]?.stage)
        assertEquals(ModelInputStage.FEATURE_EXTRACTED, byType[RingMetricType.SLEEP]?.stage)
        assertEquals(ModelInputStage.FEATURE_EXTRACTED, byType[RingMetricType.STEPS]?.stage)
        assertEquals(ModelInputStage.AWAITING_DATA, byType[RingMetricType.BLOOD_OXYGEN]?.stage)
        assertEquals(ModelInputStage.AWAITING_DATA, byType[RingMetricType.BLOOD_PRESSURE]?.stage)
    }

    @Test
    fun `privacy status rows reflect signed-in queue sync and guest 7-day retention accurately`() {
        val loggedInRows = modelPrivacyStatusRows(isLoggedIn = true).toMap()
        assertEquals("已开启（HTTPS 队列同步）", loggedInRows["云端健康数据同步"])
        assertEquals("应用私有沙盒隔离（登录凭证 AES-256 加密）", loggedInRows["本地存储保护"])
        assertEquals("否（仅提取结构化健康记录）", loggedInRows["照片原图云端留存"])
        assertEquals("未开启", loggedInRows["匿名模型训练共享"])

        val guestRows = modelPrivacyStatusRows(isLoggedIn = false).toMap()
        assertEquals("未开启（仅保存在本机 7 天）", guestRows["云端健康数据同步"])
        assertEquals("应用私有沙盒隔离（登录凭证 AES-256 加密）", guestRows["本地存储保护"])
        assertEquals("否（仅提取结构化健康记录）", guestRows["照片原图云端留存"])
        assertEquals("未开启", guestRows["匿名模型训练共享"])
    }
}
