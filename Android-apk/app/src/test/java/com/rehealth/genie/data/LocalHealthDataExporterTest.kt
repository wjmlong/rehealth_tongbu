package com.rehealth.genie.data

import com.rehealth.genie.diet.DietRecordDao
import com.rehealth.genie.diet.DietRecordEntity
import com.rehealth.genie.diet.DietRecordWithUploadState
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSignalChunkEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.data.guestWatchOwner
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class LocalHealthDataExporterTest {
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    @Test
    fun `resolveHealthExportOwnerId isolates signed-in accounts and connected guest watch`() {
        assertEquals(
            "user-101",
            resolveHealthExportOwnerId(
                isLoggedIn = true,
                userId = " user-101 ",
                connectedDeviceAddress = "AA:BB:CC:DD:EE:FF",
            ),
        )
        assertEquals(
            guestWatchOwner("AA:BB:CC:DD:EE:FF"),
            resolveHealthExportOwnerId(
                isLoggedIn = false,
                userId = "user-101",
                connectedDeviceAddress = "AA:BB:CC:DD:EE:FF",
            ),
        )
        assertNull(
            resolveHealthExportOwnerId(
                isLoggedIn = false,
                userId = null,
                connectedDeviceAddress = null,
            ),
        )
        assertNull(
            resolveHealthExportOwnerId(
                isLoggedIn = true,
                userId = "  ",
                connectedDeviceAddress = "AA:BB:CC:DD:EE:FF",
            ),
        )
    }

    @Test
    fun `export prepares account-scoped json excluding other accounts mock rows and raw mac`() = runBlocking {
        val ringDao = InMemoryLocalHealthRingDao()
        val dietDao = InMemoryLocalDietDao()

        val aliceOwner = "user-alice"
        val bobOwner = "user-bob"
        val guestOwner = guestWatchOwner("11:22:33:44:55:66")

        ringDao.measurements += listOf(
            measurement("m-alice-hr", aliceOwner, "HEART_RATE", 72.0, "hband_wearable", 1_780_000_000_000L, deviceId = "AA:BB:CC:DD:EE:01"),
            measurement("m-alice-mock", aliceOwner, "HEART_RATE", 99.0, "ring_sim", 1_780_000_050_000L),
            measurement("m-bob-hr", bobOwner, "HEART_RATE", 88.0, "hband_wearable", 1_780_000_000_000L),
            measurement("m-guest-hr", guestOwner, "HEART_RATE", 65.0, "hband_wearable", 1_780_000_000_000L),
        )
        ringDao.sleep += listOf(
            sleep("s-alice", aliceOwner, 430, 1_780_000_000_000L),
            sleep("s-bob", bobOwner, 360, 1_780_000_000_000L),
        )
        ringDao.activities += listOf(
            activity("a-alice", aliceOwner, 7_200, 1_780_000_000_000L),
            activity("a-bob", bobOwner, 2_100, 1_780_000_000_000L),
        )
        dietDao.records += listOf(
            diet("d-alice", aliceOwner, "燕麦牛奶早餐", 420.0, 1_780_000_000_000L),
            diet("d-bob", bobOwner, "炸鸡晚餐", 950.0, 1_780_000_000_000L),
        )

        val prepared = prepareLocalHealthExport(
            ringDataDao = ringDao,
            dietRecordDao = dietDao,
            isLoggedIn = true,
            userId = aliceOwner,
            connectedDeviceAddress = null,
            allowPreview = false,
            exportedAtMillis = 1_780_001_000_000L,
            zoneId = zone,
        )

        assertTrue(prepared is HealthExportPrepareResult.Ready)
        assertEquals(1, prepared.document.summary.measurementCount)
        assertEquals(1, prepared.document.summary.sleepSessionCount)
        assertEquals(1, prepared.document.summary.activityCount)
        assertEquals(1, prepared.document.summary.dietRecordCount)
        assertEquals(4, prepared.document.summary.totalRecordCount)
        assertEquals("account", prepared.document.ownerScope)

        val root = JSONObject(prepared.json)
        assertEquals(HEALTH_EXPORT_SCHEMA_VERSION, root.getString("schemaVersion"))
        assertEquals(4, root.getJSONObject("summary").getInt("totalRecordCount"))
        assertEquals("m-alice-hr", root.getJSONArray("measurements").getJSONObject(0).getString("id"))
        assertEquals("燕麦牛奶早餐", root.getJSONArray("dietRecords").getJSONObject(0).getString("description"))
        assertFalse(prepared.json.contains("m-bob-hr"))
        assertFalse(prepared.json.contains("m-guest-hr"))
        assertFalse(prepared.json.contains("m-alice-mock"))
        assertFalse(prepared.json.contains("AA:BB:CC:DD:EE:01"))
    }

    @Test
    fun `export returns empty when current owner or guest has no records`() = runBlocking {
        val ringDao = InMemoryLocalHealthRingDao()
        val dietDao = InMemoryLocalDietDao()
        ringDao.measurements += measurement("m-other", "user-other", "HEART_RATE", 72.0, "hband_wearable", 1_780_000_000_000L)

        val guestNoWatch = prepareLocalHealthExport(
            ringDataDao = ringDao,
            dietRecordDao = dietDao,
            isLoggedIn = false,
            userId = null,
            connectedDeviceAddress = null,
        )
        assertTrue(guestNoWatch is HealthExportPrepareResult.Empty)

        val signedInEmpty = prepareLocalHealthExport(
            ringDataDao = ringDao,
            dietRecordDao = dietDao,
            isLoggedIn = true,
            userId = "user-empty",
            connectedDeviceAddress = null,
        )
        assertTrue(signedInEmpty is HealthExportPrepareResult.Empty)
    }

    @Test
    fun `guest export reads only connected guest watch owner data`() = runBlocking {
        val ringDao = InMemoryLocalHealthRingDao()
        val dietDao = InMemoryLocalDietDao()
        val watchA = "AA:BB:CC:00:00:01"
        val watchB = "AA:BB:CC:00:00:02"

        ringDao.measurements += listOf(
            measurement("m-watch-a", guestWatchOwner(watchA), "BLOOD_OXYGEN", 98.0, "hband_wearable", 1_780_000_000_000L),
            measurement("m-watch-b", guestWatchOwner(watchB), "BLOOD_OXYGEN", 94.0, "hband_wearable", 1_780_000_000_000L),
        )

        val prepared = prepareLocalHealthExport(
            ringDataDao = ringDao,
            dietRecordDao = dietDao,
            isLoggedIn = false,
            userId = null,
            connectedDeviceAddress = watchA,
            exportedAtMillis = 1_780_001_000_000L,
            zoneId = zone,
        )

        assertTrue(prepared is HealthExportPrepareResult.Ready)
        assertEquals("guest_device", prepared.document.ownerScope)
        assertEquals(listOf("m-watch-a"), prepared.document.measurements.map { it.id })
    }

    @Test
    fun `clearLocalOwnerHealthData deletes only target owner or guest prefix and preserves other accounts`() = runBlocking {
        val ringDao = InMemoryLocalHealthRingDao()
        val chatDao = InMemoryLocalChatDao()

        val alice = "user-alice"
        val bob = "user-bob"
        val guestOwner = guestWatchOwner("11:22:33:44:55:66")

        ringDao.measurements += listOf(
            measurement("m-alice", alice, "HEART_RATE", 72.0, "hband_wearable", 1_780_000_000_000L),
            measurement("m-bob", bob, "HEART_RATE", 80.0, "hband_wearable", 1_780_000_000_000L),
            measurement("m-guest", guestOwner, "HEART_RATE", 70.0, "hband_wearable", 1_780_000_000_000L),
        )
        ringDao.sleep += listOf(
            sleep("s-alice", alice, 420, 1_780_000_000_000L),
            sleep("s-bob", bob, 400, 1_780_000_000_000L),
            sleep("s-guest", guestOwner, 390, 1_780_000_000_000L),
        )
        ringDao.activities += listOf(
            activity("a-alice", alice, 5_000, 1_780_000_000_000L),
            activity("a-bob", bob, 6_000, 1_780_000_000_000L),
            activity("a-guest", guestOwner, 4_000, 1_780_000_000_000L),
        )
        ringDao.signals += listOf(
            signal("sig-alice", alice, 1_780_000_000_000L),
            signal("sig-bob", bob, 1_780_000_000_000L),
            signal("sig-guest", guestOwner, 1_780_000_000_000L),
        )

        clearLocalOwnerHealthData(
            ringDataDao = ringDao,
            healthChatDao = chatDao,
            isLoggedIn = true,
            userId = alice,
        )

        assertEquals(listOf("m-bob", "m-guest"), ringDao.measurements.map { it.id })
        assertEquals(listOf("s-bob", "s-guest"), ringDao.sleep.map { it.id })
        assertEquals(listOf("a-bob", "a-guest"), ringDao.activities.map { it.id })
        assertEquals(listOf("sig-bob", "sig-guest"), ringDao.signals.map { it.id })
        assertEquals(listOf(alice), chatDao.clearedUsers)

        clearLocalOwnerHealthData(
            ringDataDao = ringDao,
            healthChatDao = chatDao,
            isLoggedIn = false,
            userId = null,
        )

        assertEquals(listOf("m-bob"), ringDao.measurements.map { it.id })
        assertEquals(listOf("s-bob"), ringDao.sleep.map { it.id })
        assertEquals(listOf("a-bob"), ringDao.activities.map { it.id })
        assertEquals(listOf("sig-bob"), ringDao.signals.map { it.id })
        assertEquals(listOf(alice), chatDao.clearedUsers)
    }

    private fun measurement(
        id: String,
        owner: String,
        type: String,
        value: Double,
        source: String,
        measuredAt: Long,
        deviceId: String = "dev-hash",
    ) = RingMeasurementEntity(
        id = id,
        metricType = type,
        measuredAt = measuredAt,
        primaryValue = value,
        unit = "bpm",
        source = source,
        ownerUserId = owner,
        deviceId = deviceId,
    )

    private fun sleep(id: String, owner: String, totalMinutes: Int, endedAt: Long) = RingSleepSessionEntity(
        id = id,
        startedAt = endedAt - totalMinutes * 60_000L,
        endedAt = endedAt,
        deepMinutes = 90,
        lightMinutes = totalMinutes - 90,
        awakeMinutes = 10,
        remMinutes = 0,
        interruptionMinutes = 0,
        source = "hband_wearable",
        totalSleepMinutes = totalMinutes,
        ownerUserId = owner,
        deviceId = "dev-hash",
    )

    private fun activity(id: String, owner: String, steps: Int, startedAt: Long) = RingActivityEntity(
        id = id,
        startedAt = startedAt,
        endedAt = startedAt + 3_600_000L,
        activityType = "DAILY",
        steps = steps,
        distanceMeters = 3_200.0,
        caloriesKcal = 180.0,
        durationMinutes = 40,
        averageHeartRate = 92.0,
        source = "hband_wearable",
        ownerUserId = owner,
        deviceId = "dev-hash",
    )

    private fun signal(id: String, owner: String, startedAt: Long) = RingSignalChunkEntity(
        id = id,
        signalType = "ECG",
        startedAt = startedAt,
        sampleRateHz = 250,
        sampleCount = 4,
        payload = byteArrayOf(1, 2, 3, 4),
        source = "hband_wearable",
        ownerUserId = owner,
        deviceId = "dev-hash",
    )

    private fun diet(id: String, userId: String, description: String, kcal: Double, consumedAt: Long) = DietRecordEntity(
        id = id,
        userId = userId,
        consumedAt = consumedAt,
        mealType = "breakfast",
        description = description,
        caloriesKcal = kcal,
        proteinGrams = 15.0,
        carbohydrateGrams = 55.0,
        fatGrams = 10.0,
        fiberGrams = 6.0,
        sodiumMilligrams = 240.0,
        source = "manual_diet_room",
        createdAt = consumedAt,
        uploadBatchId = null,
    )
}

private class InMemoryLocalHealthRingDao : RingDataDao {
    val measurements = mutableListOf<RingMeasurementEntity>()
    val sleep = mutableListOf<RingSleepSessionEntity>()
    val activities = mutableListOf<RingActivityEntity>()
    val signals = mutableListOf<RingSignalChunkEntity>()

    override suspend fun insertMeasurements(records: List<RingMeasurementEntity>) { measurements += records }
    override suspend fun insertSleepSessions(records: List<RingSleepSessionEntity>) { sleep += records }
    override suspend fun insertActivities(records: List<RingActivityEntity>) { activities += records }
    override suspend fun insertSignalChunks(records: List<RingSignalChunkEntity>) { signals += records }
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
        measurements.filter { it.ownerUserId == ownerUserId && it.measuredAt >= since }
    override suspend fun getMeasurementsSinceForBinding(since: Long, ownerUserId: String, deviceId: String, source: String) = emptyList<RingMeasurementEntity>()
    override suspend fun getLatestMeasuredAtForBinding(ownerUserId: String, deviceId: String, source: String): Long? = null
    override suspend fun getLatestMeasurement(metricType: String): RingMeasurementEntity? = null
    override suspend fun getActivitiesSince(since: Long) = activities.filter { it.startedAt >= since }
    override suspend fun getActivitiesSinceForOwner(since: Long, ownerUserId: String) =
        activities.filter { it.ownerUserId == ownerUserId && it.startedAt >= since }
    override suspend fun getSleepSessionsSince(since: Long) = sleep.filter { it.endedAt >= since }
    override suspend fun getSleepSessionsSinceForOwner(since: Long, ownerUserId: String) =
        sleep.filter { it.ownerUserId == ownerUserId && it.endedAt >= since }
    override suspend fun deleteMeasurementsBySource(source: String, owner: String) { measurements.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteSleepSessionsBySource(source: String, owner: String) { sleep.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteActivitiesBySource(source: String, owner: String) { activities.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteSignalChunksBySource(source: String, owner: String) { signals.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteMeasurementsByOwner(ownerUserId: String) { measurements.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteSleepSessionsByOwner(ownerUserId: String) { sleep.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteActivitiesByOwner(ownerUserId: String) { activities.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteSignalChunksByOwner(ownerUserId: String) { signals.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteMeasurementsByOwnerPrefix(ownerPrefix: String) {
        val prefix = ownerPrefix.removeSuffix("%")
        measurements.removeAll { it.ownerUserId?.startsWith(prefix) == true }
    }
    override suspend fun deleteSleepSessionsByOwnerPrefix(ownerPrefix: String) {
        val prefix = ownerPrefix.removeSuffix("%")
        sleep.removeAll { it.ownerUserId?.startsWith(prefix) == true }
    }
    override suspend fun deleteActivitiesByOwnerPrefix(ownerPrefix: String) {
        val prefix = ownerPrefix.removeSuffix("%")
        activities.removeAll { it.ownerUserId?.startsWith(prefix) == true }
    }
    override suspend fun deleteSignalChunksByOwnerPrefix(ownerPrefix: String) {
        val prefix = ownerPrefix.removeSuffix("%")
        signals.removeAll { it.ownerUserId?.startsWith(prefix) == true }
    }
}

private class InMemoryLocalDietDao : DietRecordDao {
    val records = mutableListOf<DietRecordEntity>()

    override suspend fun insert(record: DietRecordEntity) { records += record }
    override suspend fun insertIfAbsent(record: DietRecordEntity): Long = -1L
    override fun observeBetween(userId: String, fromInclusive: Long, toExclusive: Long): Flow<List<DietRecordWithUploadState>> = emptyFlow()
    override suspend fun findNotQueued(userId: String): List<DietRecordEntity> = emptyList()
    override suspend fun recordsBetween(userId: String, fromInclusive: Long, toExclusive: Long): List<DietRecordEntity> =
        records.filter { it.userId == userId && it.consumedAt >= fromInclusive && it.consumedAt < toExclusive }
    override suspend fun attachUploadBatch(recordId: String, userId: String, batchId: String): Int = 0
}

private class InMemoryLocalChatDao : HealthChatDao {
    val clearedUsers = mutableListOf<String>()

    override fun observeConversations(userId: String): Flow<List<HealthChatConversationEntity>> = emptyFlow()
    override fun observeActiveConversationId(userId: String): Flow<String?> = emptyFlow()
    override fun observeActiveConversation(userId: String): Flow<List<HealthChatMessageEntity>> = emptyFlow()
    override suspend fun activeConversationId(userId: String): String? = null
    override suspend fun conversation(userId: String, conversationId: String): HealthChatConversationEntity? = null
    override suspend fun upsert(conversation: HealthChatConversationEntity) = Unit
    override suspend fun upsert(message: HealthChatMessageEntity) = Unit
    override suspend fun upsert(messages: List<HealthChatMessageEntity>) = Unit
    override suspend fun updateDeliveryStatus(userId: String, messageId: String, status: String) = Unit
    override suspend fun deactivateAll(userId: String) = Unit
    override suspend fun activate(userId: String, conversationId: String) = Unit
    override suspend fun touch(userId: String, conversationId: String, title: String, defaultTitle: String, updatedAt: Long) = Unit
    override suspend fun markDeleted(userId: String, conversationId: String) = Unit
    override suspend fun markAllDeleted(userId: String) = Unit
    override suspend fun deleteMessages(userId: String, conversationId: String) = Unit
    override suspend fun deleteAllMessages(userId: String) = Unit
    override suspend fun activateLatest(userId: String) = Unit
    override suspend fun clearConversations(userId: String) {
        clearedUsers += userId
    }
}
