package com.rehealth.genie.ring.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import java.util.UUID
import kotlinx.coroutines.sync.Mutex

// Serialize a late BLE result with the purge performed when an account signs in.
internal val guestWriteMutex = Mutex()

internal const val GUEST_WINDOW_MS = 7L * 86_400_000L
private const val GUEST_PREFIX = "local:hband:"
private const val GUEST_ROWS = "owner_user_id GLOB '" + GUEST_PREFIX + "*' AND source = 'hband_wearable'"

internal fun guestWatchOwner(address: String): String =
    GUEST_PREFIX + UUID.nameUUIDFromBytes(address.uppercase().toByteArray(Charsets.UTF_8))

internal fun RingDataBatch.recentGuestRows(now: Long): RingDataBatch {
    val window = (now - GUEST_WINDOW_MS)..now
    return copy(
        measurements = measurements.filter { it.measuredAt in window },
        sleepSessions = sleepSessions.filter { it.endedAt in window },
        activities = activities.filter { it.startedAt in window },
        signalChunks = signalChunks.filter { it.startedAt in window },
    )
}

@Dao
interface GuestTelemetryDao {
    @Query("DELETE FROM ring_measurements WHERE " + GUEST_ROWS + " AND (:cutoff IS NULL OR measured_at < :cutoff)")
    suspend fun deleteMeasurements(cutoff: Long?)

    @Query("DELETE FROM ring_sleep_sessions WHERE " + GUEST_ROWS + " AND (:cutoff IS NULL OR ended_at < :cutoff)")
    suspend fun deleteSleep(cutoff: Long?)

    @Query("DELETE FROM ring_activities WHERE " + GUEST_ROWS + " AND (:cutoff IS NULL OR started_at < :cutoff)")
    suspend fun deleteActivities(cutoff: Long?)

    @Query("DELETE FROM ring_signal_chunks WHERE " + GUEST_ROWS + " AND (:cutoff IS NULL OR started_at < :cutoff)")
    suspend fun deleteSignals(cutoff: Long?)

    @Transaction
    suspend fun prune(cutoff: Long?) {
        deleteMeasurements(cutoff)
        deleteSleep(cutoff)
        deleteActivities(cutoff)
        deleteSignals(cutoff)
    }
}
