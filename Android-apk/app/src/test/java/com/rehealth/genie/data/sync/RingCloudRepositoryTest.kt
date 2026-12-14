package com.rehealth.genie.data.sync

import com.rehealth.genie.network.dto.RecentActivityDto
import com.rehealth.genie.network.dto.RecentMeasurementDto
import com.rehealth.genie.network.dto.RecentSleepSessionDto
import com.rehealth.genie.network.dto.RecentTelemetryResponseDto
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.provider.WearableVendor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RingCloudRepositoryTest {
    @Test
    fun `maps recent cloud telemetry into stable scoped room records`() {
        val response = RecentTelemetryResponseDto(
            userId = "admin-user",
            limit = 200,
            measurements = listOf(
                RecentMeasurementDto(
                    id = "measurement-1",
                    deviceId = "ring-1",
                    metricType = "HEART_RATE",
                    measuredAt = 1_720_000_000_000L,
                    primaryValue = 72.0,
                    unit = "bpm",
                    qualityCode = "VALID",
                    source = "MRD",
                ),
            ),
            sleepSessions = listOf(
                RecentSleepSessionDto(
                    id = "sleep-1",
                    deviceId = "ring-1",
                    startedAt = 1_719_970_000_000L,
                    endedAt = 1_720_000_000_000L,
                    deepMinutes = 90,
                    lightMinutes = 280,
                    awakeMinutes = 20,
                    remMinutes = 110,
                    interruptionMinutes = 5,
                    totalSleepMinutes = 495,
                    source = "MRD",
                ),
            ),
            activities = listOf(
                RecentActivityDto(
                    id = "activity-1",
                    deviceId = "ring-1",
                    startedAt = 1_720_000_000_000L,
                    endedAt = 1_720_003_600_000L,
                    activityType = "DAILY",
                    steps = 8_500,
                    distanceMeters = 6_100.0,
                    caloriesKcal = 430.0,
                    durationMinutes = 60,
                    averageHeartRate = 105.0,
                    source = "MRD",
                ),
            ),
        )

        val batch = RingCloudRepository.telemetryRestoreBatch(response, "admin-user")

        val mirror = batch.measurements.single()
        val local = mirror.copy(id = "measurement-1", deviceId = "local-device")
        val otherSource = local.copy(id = "independent", source = "another-source")
        assertEquals(listOf(local, otherSource), listOf(mirror, local, otherSource).withoutRestoreMirrors())
        assertEquals(listOf(mirror, otherSource), listOf(mirror, otherSource).withoutRestoreMirrors())

        assertEquals(3, batch.size)
        assertTrue(batch.measurements.single().id.startsWith("cloud-measurement-"))
        assertEquals("admin-user", batch.measurements.single().ownerUserId)
        assertEquals("ring-1", batch.measurements.single().deviceId)
        assertEquals(100, batch.measurements.single().quality)
        assertTrue(batch.sleepSessions.single().id.startsWith("cloud-sleep-"))
        assertEquals("admin-user", batch.sleepSessions.single().ownerUserId)
        assertEquals("ring-1", batch.sleepSessions.single().deviceId)
        assertEquals(495, batch.sleepSessions.single().totalSleepMinutes)
        assertTrue(batch.activities.single().id.startsWith("cloud-activity-"))
        assertEquals("admin-user", batch.activities.single().ownerUserId)
        assertEquals("ring-1", batch.activities.single().deviceId)

        val otherOwnerBatch = RingCloudRepository.telemetryRestoreBatch(response, "other-user")
        assertNotEquals(batch.measurements.single().id, otherOwnerBatch.measurements.single().id)
        assertNotEquals(batch.sleepSessions.single().id, otherOwnerBatch.sleepSessions.single().id)
        assertNotEquals(batch.activities.single().id, otherOwnerBatch.activities.single().id)
    }

    @Test
    fun `drops malformed recent telemetry and derives deterministic fallback ids`() {
        val valid = RecentMeasurementDto(
            deviceId = "ring-1",
            metricType = "BLOOD_OXYGEN",
            measuredAt = 1_720_000_000_000L,
            primaryValue = 98.0,
            unit = "%",
        )
        val response = RecentTelemetryResponseDto(
            measurements = listOf(
                valid,
                valid.copy(measuredAt = -1L),
                valid.copy(primaryValue = Double.NaN),
            ),
        )

        val first = RingCloudRepository.telemetryRestoreBatch(response, "admin-user")
        val second = RingCloudRepository.telemetryRestoreBatch(response, "admin-user")

        assertEquals(1, first.measurements.size)
        assertEquals(first.measurements.single().id, second.measurements.single().id)
        assertTrue(first.measurements.single().id.startsWith("cloud-measurement-"))
    }

    @Test
    fun `cloud restore keeps newest cumulative values for duplicate client records`() {
        val activity = RecentActivityDto(
            id = "same-client-activity",
            deviceId = "hband-1",
            startedAt = 1_720_000_000_000L,
            endedAt = 1_720_003_600_000L,
            activityType = "DAILY",
            steps = 8_500,
            source = "hband_wearable",
        )
        val sleep = RecentSleepSessionDto(
            id = "same-client-sleep",
            deviceId = "hband-1",
            startedAt = 1_719_970_000_000L,
            endedAt = 1_720_000_000_000L,
            deepMinutes = 80,
            lightMinutes = 220,
            remMinutes = 70,
            source = "hband_wearable",
        )
        val response = RecentTelemetryResponseDto(
            activities = listOf(activity, activity.copy(steps = 5_000)),
            sleepSessions = listOf(sleep.copy(lightMinutes = 100), sleep),
        )

        val batch = RingCloudRepository.telemetryRestoreBatch(response, "admin-user")

        assertEquals(1, batch.activities.size)
        assertEquals(8_500, batch.activities.single().steps)
        assertEquals(1, batch.sleepSessions.size)
        assertEquals(370, batch.sleepSessions.single().deepMinutes + batch.sleepSessions.single().lightMinutes + batch.sleepSessions.single().remMinutes)
    }

    @Test
    fun `preserves hband advanced metric types in telemetry payload`() {
        val metricTypes = listOf("BLOOD_GLUCOSE", "TEMPERATURE", "STRESS", "MET")
        val measurements = metricTypes.mapIndexed { index, metricType ->
            RingMeasurementEntity(
                id = "hband-advanced-$index",
                metricType = metricType,
                measuredAt = 1_720_000_000_000L + index,
                primaryValue = index + 1.0,
                unit = "vendor_unit",
                source = "hband_wearable",
            )
        }

        val payload = RingCloudRepository.telemetryBatchPayload(
            device = RingDevice("11:22:33:44:55:77", "HBand", -40),
            collectedAt = 1_720_000_000_100L,
            trigger = "manual_sync",
            measurements = measurements,
            sleep = null,
            activity = null,
            vendor = WearableVendor.HBAND,
        )

        assertTrue(payload.deviceId.orEmpty().startsWith("hband-"))
        assertEquals("hband_room", payload.source)
        assertEquals(metricTypes, payload.measurements.orEmpty().map { it["metricType"] })
    }

    @Test
    fun `uses rwfit identity and provenance for rwfit telemetry`() {
        val measurement = RingMeasurementEntity(
            id = "rwfit-heart-1",
            metricType = "HEART_RATE",
            measuredAt = 1_720_000_000_000L,
            primaryValue = 70.0,
            unit = "bpm",
            source = "rwfit",
        )

        val payload = RingCloudRepository.telemetryBatchPayload(
            device = RingDevice("11:22:33:44:55:66", "RW Ring", -40),
            collectedAt = 1_720_000_000_100L,
            trigger = "manual_sync",
            measurements = listOf(measurement),
            sleep = null,
            activity = null,
            vendor = WearableVendor.RWFIT,
        )

        assertTrue(payload.deviceId.orEmpty().startsWith("rwfit-"))
        assertEquals("rwfit_room", payload.source)
    }

    @Test
    fun `maps persisted room measurement into stable privacy safe telemetry batch`() {
        val device = RingDevice(
            address = "AA:BB:CC:DD:EE:FF",
            name = "MRD Ring",
            rssi = -55,
        )
        val measurement = RingMeasurementEntity(
            id = "measurement-1",
            metricType = "HEART_RATE",
            measuredAt = 1_720_000_000_000L,
            primaryValue = 72.0,
            unit = "bpm",
            quality = 95,
            source = "mrd_ring",
            rawPayload = "must-not-upload",
        )

        val first = RingCloudRepository.telemetryBatchPayload(
            device = device,
            collectedAt = 1_720_000_000_100L,
            trigger = "manual_sync",
            measurements = listOf(measurement),
            sleep = null,
            activity = null,
        )
        val second = RingCloudRepository.telemetryBatchPayload(
            device = device,
            collectedAt = 1_720_000_000_100L,
            trigger = "manual_sync",
            measurements = listOf(measurement),
            sleep = null,
            activity = null,
        )

        assertEquals(first.batchId, second.batchId)
        assertTrue(first.deviceId.orEmpty().startsWith("mrd-"))
        assertFalse(first.deviceId.orEmpty().contains(device.address))
        assertEquals("mrd_room", first.source)
        assertEquals(72.0, first.measurements?.single()?.get("primaryValue"))
        assertFalse(first.measurements?.single()?.containsKey("rawPayload") == true)
        assertTrue(first.signalChunks.isNullOrEmpty())
        assertEquals(true, first.quality?.get("rawSignalExcluded"))
    }

    @Test
    fun `labels synthetic source and changes batch identity for a new trigger`() {
        val device = RingDevice("AA:BB", "Synthetic Ring", -40)
        val measurement = RingMeasurementEntity(
            id = "measurement-qa",
            metricType = "BLOOD_OXYGEN",
            measuredAt = 1L,
            primaryValue = 98.0,
            unit = "%",
            source = "synthetic_qa",
        )

        val automatic = RingCloudRepository.telemetryBatchPayload(
            device,
            collectedAt = 2L,
            trigger = "auto_collection",
            measurements = listOf(measurement),
            sleep = null,
            activity = null,
        )
        val manual = RingCloudRepository.telemetryBatchPayload(
            device,
            collectedAt = 2L,
            trigger = "manual_sync",
            measurements = listOf(measurement),
            sleep = null,
            activity = null,
        )

        assertEquals("synthetic_qa", automatic.source)
        assertNotEquals(automatic.batchId, manual.batchId)
    }

    @Test
    fun `labels debug ring simulation as synthetic qa`() {
        val payload = RingCloudRepository.telemetryBatchPayload(
            device = RingDevice("QA:50:M:NORMAL", "QA ring", -42),
            collectedAt = 2L,
            trigger = "full_chain_qa_50m",
            measurements = listOf(
                RingMeasurementEntity(
                    id = "ring-sim-heart",
                    metricType = "HEART_RATE",
                    measuredAt = 1L,
                    primaryValue = 68.0,
                    unit = "bpm",
                    source = "ring_sim",
                ),
            ),
            sleep = null,
            activity = null,
            vendor = WearableVendor.MOCK,
        )

        assertEquals("synthetic_qa", payload.source)
        assertTrue(payload.deviceId.orEmpty().startsWith("mock-"))
    }

    @Test
    fun `incremental telemetry plan preserves multi-day increments and skips unchanged repeats`() {
        val device = RingDevice("11:22:33:44:55:77", "HBand", -40)
        val day1 = 1_720_000_000_000L
        val day2 = day1 + 86_400_000L
        val measurements = listOf(
            RingMeasurementEntity(
                id = "cloud-hr-newer",
                metricType = "HEART_RATE",
                measuredAt = day2 + 60_000L,
                primaryValue = 99.0,
                unit = "bpm",
                source = "hband_wearable",
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
            RingMeasurementEntity(
                id = "local-hr-day1",
                metricType = "HEART_RATE",
                measuredAt = day1,
                primaryValue = 68.0,
                unit = "bpm",
                source = "hband_wearable",
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
            RingMeasurementEntity(
                id = "local-hr-day2",
                metricType = "HEART_RATE",
                measuredAt = day2,
                primaryValue = 72.0,
                unit = "bpm",
                source = "hband_wearable",
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
        )
        val sleeps = listOf(
            RingSleepSessionEntity(
                id = "sleep-day1",
                startedAt = day1 - 8 * 3_600_000L,
                endedAt = day1,
                deepMinutes = 90,
                lightMinutes = 240,
                awakeMinutes = 0,
                remMinutes = 0,
                interruptionMinutes = 0,
                source = "hband_wearable",
                totalSleepMinutes = 360,
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
            RingSleepSessionEntity(
                id = "sleep-day2",
                startedAt = day2 - 8 * 3_600_000L,
                endedAt = day2,
                deepMinutes = 100,
                lightMinutes = 260,
                awakeMinutes = 0,
                remMinutes = 0,
                interruptionMinutes = 0,
                source = "hband_wearable",
                totalSleepMinutes = 400,
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
        )
        val activities = listOf(
            RingActivityEntity(
                id = "act-day1",
                startedAt = day1,
                endedAt = day1 + 3_600_000L,
                activityType = "daily_steps",
                steps = 5_000,
                distanceMeters = 3_500.0,
                caloriesKcal = 200.0,
                durationMinutes = 0,
                averageHeartRate = null,
                source = "hband_wearable",
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
            RingActivityEntity(
                id = "act-day2",
                startedAt = day2,
                endedAt = day2 + 3_600_000L,
                activityType = "daily_steps",
                steps = 8_200,
                distanceMeters = 5_800.0,
                caloriesKcal = 340.0,
                durationMinutes = 0,
                averageHeartRate = null,
                source = "hband_wearable",
                ownerUserId = "user-1",
                deviceId = device.address,
            ),
        )

        val firstPlan = RingCloudRepository.buildIncrementalTelemetryBatches(
            device = device,
            collectedAt = day2 + 120_000L,
            trigger = "manual_sync",
            vendor = WearableVendor.HBAND,
            ownerUserId = "user-1",
            rawMeasurements = measurements,
            rawSleepSessions = sleeps,
            rawActivities = activities,
        )

        val firstBatch = firstPlan.batches.single()
        assertEquals(listOf("local-hr-day1", "local-hr-day2"), firstBatch.measurements?.map { it["id"] })
        assertEquals(listOf("sleep-day1", "sleep-day2"), firstBatch.sleepSessions?.map { it["id"] })
        assertEquals(listOf(360, 400), firstBatch.sleepSessions?.map { it["totalSleepMinutes"] })
        assertEquals(listOf("act-day1", "act-day2"), firstBatch.activitySessions?.map { it["id"] })

        val nextHr = RingMeasurementEntity(
            id = "local-hr-active",
            metricType = "HEART_RATE",
            measuredAt = day2 + 300_000L,
            primaryValue = 75.0,
            unit = "bpm",
            source = "hband_wearable",
            ownerUserId = "user-1",
            deviceId = device.address,
        )
        val secondPlan = RingCloudRepository.buildIncrementalTelemetryBatches(
            device = device,
            collectedAt = day2 + 300_000L,
            trigger = "scheduled_active_measurement",
            vendor = WearableVendor.HBAND,
            ownerUserId = "user-1",
            rawMeasurements = measurements + nextHr,
            rawSleepSessions = sleeps,
            rawActivities = activities,
            knownFingerprints = firstPlan.enqueuedFingerprints,
        )

        val secondBatch = secondPlan.batches.single()
        assertEquals(listOf("local-hr-active"), secondBatch.measurements?.map { it["id"] })
        assertTrue(secondBatch.sleepSessions.isNullOrEmpty())
        assertTrue(secondBatch.activitySessions.isNullOrEmpty())
    }

    @Test
    fun `sleep restore preserves local totalSleepMinutes without inserting shadow duplicate`() {
        val startedAt = 1_720_000_000_000L
        val endedAt = startedAt + 8 * 3_600_000L
        val localExact = RingSleepSessionEntity(
            id = "wearable-local-1",
            startedAt = startedAt,
            endedAt = endedAt,
            deepMinutes = 110,
            lightMinutes = 250,
            awakeMinutes = 0,
            remMinutes = 0,
            interruptionMinutes = 0,
            source = "hband_wearable",
            totalSleepMinutes = 415,
            ownerUserId = "user-1",
            deviceId = "11:22:33:44:55:77",
        )
        val cloudMatchingNight = RingSleepSessionEntity(
            id = "cloud-sleep-1",
            startedAt = startedAt,
            endedAt = endedAt,
            deepMinutes = 110,
            lightMinutes = 250,
            awakeMinutes = 0,
            remMinutes = 0,
            interruptionMinutes = 0,
            source = "hband_wearable",
            totalSleepMinutes = null,
            ownerUserId = "user-1",
        )
        val cloudPreviousNight = RingSleepSessionEntity(
            id = "cloud-sleep-prev",
            startedAt = startedAt - 86_400_000L,
            endedAt = endedAt - 86_400_000L,
            deepMinutes = 90,
            lightMinutes = 240,
            awakeMinutes = 0,
            remMinutes = 30,
            interruptionMinutes = 0,
            source = "hband_wearable",
            totalSleepMinutes = null,
            ownerUserId = "user-1",
        )
        val existingCloudWithTotal = cloudPreviousNight.copy(totalSleepMinutes = 380)

        val reconciled = RingCloudRepository.reconcileRestoredSleepSessions(
            restored = listOf(cloudMatchingNight, cloudPreviousNight),
            existing = listOf(localExact, existingCloudWithTotal),
        )

        assertEquals(1, reconciled.size)
        assertEquals("cloud-sleep-prev", reconciled.single().id)
        assertEquals(380, reconciled.single().totalSleepMinutes)
        assertNull(reconciled.firstOrNull { it.id == "cloud-sleep-1" })
    }

    @Test
    fun `splits multi-day backlog exceeding max batch size into unique batches`() {
        val device = RingDevice("11:22:33:44:55:77", "HBand", -40)
        val base = 1_720_000_000_000L
        val measurements = (0 until 5).map { idx ->
            RingMeasurementEntity(
                id = "m-$idx",
                metricType = "HEART_RATE",
                measuredAt = base + idx * 60_000L,
                primaryValue = 70.0 + idx,
                unit = "bpm",
                source = "hband_wearable",
                ownerUserId = "user-1",
                deviceId = device.address,
            )
        }

        val plan = RingCloudRepository.buildIncrementalTelemetryBatches(
            device = device,
            collectedAt = base + 5 * 60_000L,
            trigger = "manual_sync",
            vendor = WearableVendor.HBAND,
            ownerUserId = "user-1",
            rawMeasurements = measurements,
            rawSleepSessions = emptyList(),
            rawActivities = emptyList(),
            maxRecordsPerBatch = 2,
        )

        assertEquals(3, plan.batches.size)
        assertEquals(3, plan.batches.map { it.batchId }.distinct().size)
        assertEquals(listOf(2, 2, 1), plan.batches.map { it.measurements.orEmpty().size })
    }
}
