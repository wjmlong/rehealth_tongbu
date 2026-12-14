package com.rehealth.genie.ring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RingBackgroundCollectionPolicyTest {
    private val interval = 5 * 60 * 1000L

    @Test
    fun firstCollectionCanRunImmediately() {
        assertEquals(0L, RingBackgroundCollectionPolicy.nextDelayMillis(1_000L, null, interval))
        assertTrue(RingBackgroundCollectionPolicy.shouldCollect(1_000L, null, interval))
    }

    @Test
    fun recentAttemptWaitsForConservativeInterval() {
        val lastAttempt = 10_000L
        val now = lastAttempt + 60_000L

        assertEquals(
            interval - 60_000L,
            RingBackgroundCollectionPolicy.nextDelayMillis(now, lastAttempt, interval),
        )
        assertFalse(RingBackgroundCollectionPolicy.shouldCollect(now, lastAttempt, interval))
    }

    @Test
    fun staleAttemptCanCollectAgain() {
        val lastAttempt = 10_000L
        val now = lastAttempt + interval

        assertEquals(0L, RingBackgroundCollectionPolicy.nextDelayMillis(now, lastAttempt, interval))
        assertTrue(RingBackgroundCollectionPolicy.shouldCollect(now, lastAttempt, interval))
    }

    @Test
    fun bloodPressureUsesThirtyMinuteCooldown() {
        assertTrue(RingBackgroundCollectionPolicy.shouldMeasureBloodPressure(1_000L, null))
        assertFalse(RingBackgroundCollectionPolicy.shouldMeasureBloodPressure(31 * 60_000L, 2 * 60_000L))
        assertTrue(RingBackgroundCollectionPolicy.shouldMeasureBloodPressure(32 * 60_000L, 2 * 60_000L))
    }


    @Test
    fun bloodOxygenUsesFiveMinuteCooldown() {
        assertTrue(RingBackgroundCollectionPolicy.shouldMeasureBloodOxygen(1_000L, null))
        assertFalse(RingBackgroundCollectionPolicy.shouldMeasureBloodOxygen(5 * 60_000L, 60_000L))
        assertTrue(RingBackgroundCollectionPolicy.shouldMeasureBloodOxygen(6 * 60_000L, 60_000L))
    }

    @Test
    fun nonPositiveIntervalFallsBackToSafeDefault() {
        assertEquals(
            RingBackgroundCollectionPolicy.DEFAULT_MEASUREMENT_INTERVAL_MS,
            RingBackgroundCollectionPolicy.safeIntervalMillis(0L),
        )
        assertEquals(
            RingBackgroundCollectionPolicy.DEFAULT_MEASUREMENT_INTERVAL_MS,
            RingBackgroundCollectionPolicy.safeIntervalMillis(-60_000L),
        )
        assertEquals(
            RingBackgroundCollectionPolicy.MIN_MEASUREMENT_INTERVAL_MS,
            RingBackgroundCollectionPolicy.safeIntervalMillis(1_000L),
        )
    }

    @Test
    fun clockRollbackResetsAttemptAndNeverTightLoops() {
        val lastAttempt = 2_000_000L
        val rolledBackNow = 1_000_000L

        assertTrue(RingBackgroundCollectionPolicy.isClockRolledBack(rolledBackNow, lastAttempt))
        val initialDecision = RingBackgroundCollectionPolicy.evaluateLoopDelay(
            nowMillis = rolledBackNow,
            lastAttemptAtMillis = lastAttempt,
            intervalMillis = interval,
            lastCycleElapsedRealtimeMillis = null,
            nowElapsedRealtimeMillis = 50_000L,
        )
        assertEquals(interval, initialDecision.delayMillis)
        assertEquals(rolledBackNow, initialDecision.resetAttemptToMillis)

        val zeroClockDecision = RingBackgroundCollectionPolicy.evaluateLoopDelay(
            nowMillis = 0L,
            lastAttemptAtMillis = null,
            intervalMillis = 0L,
            lastCycleElapsedRealtimeMillis = 50_000L,
            nowElapsedRealtimeMillis = 50_050L,
        )
        assertTrue(zeroClockDecision.delayMillis >= RingBackgroundCollectionPolicy.MIN_CYCLE_GAP_MS)
        assertTrue(RingBackgroundCollectionPolicy.shouldMeasureBloodPressure(rolledBackNow, lastAttempt))
        assertTrue(RingBackgroundCollectionPolicy.shouldMeasureBloodOxygen(rolledBackNow, lastAttempt))
    }
}
