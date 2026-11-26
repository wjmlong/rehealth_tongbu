package com.rehealth.genie.ring

object RingBackgroundCollectionPolicy {
    const val RECOVERY_INTERVAL_MINUTES: Long = 15L
    const val BLOOD_PRESSURE_COOLDOWN_MS: Long = 30 * 60 * 1000L
    const val BLOOD_OXYGEN_COOLDOWN_MS: Long = 5 * 60 * 1000L
    const val MIN_MEASUREMENT_INTERVAL_MS: Long =
        RingBackgroundCollectionSettings.MIN_MEASUREMENT_INTERVAL_MINUTES * 60_000L
    const val DEFAULT_MEASUREMENT_INTERVAL_MS: Long =
        RingBackgroundCollectionSettings.DEFAULT_MEASUREMENT_INTERVAL_MINUTES * 60_000L
    const val MIN_CYCLE_GAP_MS: Long = 1_000L

    fun safeIntervalMillis(intervalMillis: Long): Long = when {
        intervalMillis <= 0L -> DEFAULT_MEASUREMENT_INTERVAL_MS
        else -> intervalMillis.coerceAtLeast(MIN_MEASUREMENT_INTERVAL_MS)
    }

    fun isClockRolledBack(nowMillis: Long, lastTimestampMillis: Long?): Boolean =
        nowMillis <= 0L || (lastTimestampMillis != null && nowMillis < lastTimestampMillis)

    fun nextDelayMillis(
        nowMillis: Long,
        lastAttemptAtMillis: Long?,
        intervalMillis: Long,
    ): Long {
        require(intervalMillis > 0L)
        val lastAttempt = lastAttemptAtMillis ?: return 0L
        val elapsed = (nowMillis - lastAttempt).coerceAtLeast(0L)
        return (intervalMillis - elapsed).coerceAtLeast(0L)
    }

    /**
     * Computes the next loop action while guarding against `intervalMillis <= 0`,
     * broken/zero wall-clock values, wall-clock rollback, and back-to-back tight loops.
     */
    fun evaluateLoopDelay(
        nowMillis: Long,
        lastAttemptAtMillis: Long?,
        intervalMillis: Long,
        lastCycleElapsedRealtimeMillis: Long?,
        nowElapsedRealtimeMillis: Long,
    ): LoopDelayDecision {
        val safeInterval = safeIntervalMillis(intervalMillis)
        val monotonicRemaining = if (lastCycleElapsedRealtimeMillis != null &&
            nowElapsedRealtimeMillis >= lastCycleElapsedRealtimeMillis
        ) {
            (safeInterval - (nowElapsedRealtimeMillis - lastCycleElapsedRealtimeMillis)).coerceAtLeast(0L)
        } else if (lastCycleElapsedRealtimeMillis != null) {
            safeInterval
        } else {
            0L
        }

        if (nowMillis <= 0L) {
            val delayMs = if (lastCycleElapsedRealtimeMillis != null) {
                monotonicRemaining.coerceAtLeast(MIN_CYCLE_GAP_MS)
            } else {
                0L
            }
            return LoopDelayDecision(delayMillis = delayMs, resetAttemptToMillis = null)
        }

        if (lastAttemptAtMillis != null && nowMillis < lastAttemptAtMillis) {
            val delayMs = if (lastCycleElapsedRealtimeMillis != null) {
                monotonicRemaining.coerceAtLeast(MIN_CYCLE_GAP_MS)
            } else {
                safeInterval
            }
            return LoopDelayDecision(delayMillis = delayMs, resetAttemptToMillis = nowMillis)
        }

        val wallDelay = nextDelayMillis(nowMillis, lastAttemptAtMillis, safeInterval)
        val effectiveDelay = if (lastCycleElapsedRealtimeMillis != null) {
            maxOf(wallDelay, monotonicRemaining)
        } else {
            wallDelay
        }
        return LoopDelayDecision(delayMillis = effectiveDelay, resetAttemptToMillis = null)
    }

    fun shouldCollect(nowMillis: Long, lastAttemptAtMillis: Long?, intervalMillis: Long): Boolean =
        nextDelayMillis(nowMillis, lastAttemptAtMillis, intervalMillis) == 0L

    fun shouldMeasureBloodPressure(nowMillis: Long, lastSuccessAtMillis: Long?): Boolean =
        lastSuccessAtMillis == null ||
            nowMillis < lastSuccessAtMillis ||
            nowMillis - lastSuccessAtMillis >= BLOOD_PRESSURE_COOLDOWN_MS

    fun shouldMeasureBloodOxygen(nowMillis: Long, lastSuccessAtMillis: Long?): Boolean =
        lastSuccessAtMillis == null ||
            nowMillis < lastSuccessAtMillis ||
            nowMillis - lastSuccessAtMillis >= BLOOD_OXYGEN_COOLDOWN_MS
}

data class LoopDelayDecision(
    val delayMillis: Long,
    val resetAttemptToMillis: Long?,
)
