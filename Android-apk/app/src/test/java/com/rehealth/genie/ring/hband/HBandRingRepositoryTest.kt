package com.rehealth.genie.ring.hband

import com.rehealth.genie.features.BaselineHealthProfile
import com.rehealth.genie.ring.data.guestWatchOwner
import com.rehealth.genie.ring.RingBatteryInfo
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.BloodGlucoseCalibration
import com.rehealth.genie.ring.MenstrualCycleConfig
import com.rehealth.genie.ring.RingFeatureType
import com.rehealth.genie.ring.RingEcgLiveState
import com.rehealth.genie.ring.WearableDailySettingToggle
import com.rehealth.genie.ring.WearableDailySettings
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSignalChunkEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.provider.ActiveWearableBinding
import com.rehealth.genie.ring.provider.ActiveWearableBindingStore
import com.rehealth.genie.ring.provider.HBAND_PRODUCT_CODE
import com.rehealth.genie.ring.provider.WearableProductProfile
import com.rehealth.genie.ring.provider.WearableVendor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest

class HBandRingRepositoryTest {
    @Test
    fun guestConnectsWithoutSendingCachedProfileOrSavingBinding() = runTest {
        val gateway = FakeHBandGateway(HBandCapabilities(ecg = true))
        val store = HBandBindingStore()
        val repository = repository(FakeHBandDao(), store, gateway) { null }
        repository.wearableUserProfile = BaselineHealthProfile(35, "female", 165.0, 55.0)
        repository.connect(DEVICE)
        assertEquals(DEVICE, repository.connectedDevice.value)
        assertEquals(null, gateway.lastProfile)
        assertEquals(null, store.activeBinding.value.address)
        repository.disconnect()
        assertTrue(!repository.autoConnect())
    }

    @Test
    fun guestSyncAndMeasurementKeepOnlyRecentRowsOutsideUploadQueue() = runTest {
        val dao = FakeHBandDao()
        val now = System.currentTimeMillis()
        val gateway = FakeHBandGateway(
            HBandCapabilities(ecg = true, heartRate = true),
            HBandPayload(measurements = listOf(
                HBandMetricSample(RingMetricType.HEART_RATE, now - 8L * 86_400_000, 68.0, "bpm"),
                HBandMetricSample(RingMetricType.HEART_RATE, now, 70.0, "bpm"),
            )),
        )
        val repository = repository(dao, HBandBindingStore(), gateway) { null }
        repository.connect(DEVICE)
        for (result in listOf(repository.syncAll(), repository.measure(RingMetricType.HEART_RATE))) {
            assertEquals(1, result.recordsWritten)
            assertTrue(!result.requiresUpload)
            assertTrue(result.persistedMeasurements.isEmpty())
        }
        assertEquals(2, dao.measurements.size)
        assertTrue(dao.measurements.all { it.measuredAt == now && it.ownerUserId == guestWatchOwner(DEVICE.address) })
        assertTrue(guestWatchOwner(DEVICE.address) != guestWatchOwner("other"))
    }

    @Test
    fun signedInUserRequiresRealProfileBeforeSdkConnection() = runTest {
        val gateway = FakeHBandGateway()
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway)
        assertFailsWith<IllegalStateException> { repository.connect(DEVICE) }
        assertEquals(0, gateway.connectCalls)
    }

    @Test
    fun intersectsProductAndDeviceCapabilitiesThenPersistsExistingRoomEntities() = runTest {
        val dao = FakeHBandDao()
        val store = HBandBindingStore()
        val gateway = FakeHBandGateway(
            capabilitiesValue = HBandCapabilities(
                heartRate = true,
                bloodOxygen = true,
                hrv = true,
                bloodPressure = true,
                bloodGlucose = true,
                temperature = true,
                stress = true,
                met = true,
                ecg = true,
                bloodComponent = true,
                bodyComposition = true,
            ),
            payload = HBandPayload(
                measurements = listOf(HBandMetricSample(RingMetricType.HEART_RATE, 1_700_000_000_000L, 68.0, "bpm")),
            ),
        )
        val repository = repository(dao, store, gateway).apply {
            wearableUserProfile = BaselineHealthProfile(age = 35, gender = "female", heightCm = 165.0, weightKg = 55.0)
        }

        repository.connect(DEVICE)
        val result = repository.syncAll()

        assertEquals(
            setOf(
                RingMetricType.HEART_RATE,
                RingMetricType.STEPS,
                RingMetricType.ACTIVITY,
                RingMetricType.SLEEP,
                RingMetricType.BLOOD_OXYGEN,
                RingMetricType.HRV,
                RingMetricType.BLOOD_PRESSURE,
                RingMetricType.BLOOD_GLUCOSE,
                RingMetricType.STRESS,
                RingMetricType.MET,
                RingMetricType.ECG,
                RingMetricType.BLOOD_COMPONENT,
                RingMetricType.BODY_COMPOSITION,
            ),
            repository.supportedMetrics,
        )
        assertEquals(WearableVendor.HBAND, store.activeBinding.value.vendor)
        assertEquals("hband_wearable", dao.measurements.single().source)
        assertEquals("local-device", dao.measurements.single().ownerUserId)
        assertEquals(DEVICE.address, dao.measurements.single().deviceId)
        assertEquals(1, result.recordsWritten)
    }

    @Test
    fun fullSyncPersistsSleepBeforeItCanBeDisplayed() = runTest {
        val dao = FakeHBandDao()
        val gateway = FakeHBandGateway(
            capabilitiesValue = HBandCapabilities(ecg = true),
            payload = HBandPayload(
                sleep = listOf(
                    HBandSleepRecord(
                        startedAt = 1_700_000_000_000L,
                        endedAt = 1_700_025_200_000L,
                        deepMinutes = 120,
                        lightMinutes = 270,
                        awakeMinutes = 30,
                    ),
                ),
            ),
        )
        val repository = repository(dao, HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(
                age = 35,
                gender = "female",
                heightCm = 165.0,
                weightKg = 55.0,
            )
        }

        repository.connect(DEVICE)
        val result = repository.syncAll()

        assertEquals(1, result.recordsWritten)
        assertEquals(1, dao.sleep.size)
        assertEquals(120, dao.sleep.single().deepMinutes)
        assertEquals("local-device", dao.sleep.single().ownerUserId)
        assertTrue(RingMetricType.SLEEP in result.collectedTypes)
    }

    @Test
    fun unsupportedMetricNeverReachesSdk() = runTest {
        val gateway = FakeHBandGateway(capabilitiesValue = HBandCapabilities(temperature = true))
        val result = repository(FakeHBandDao(), HBandBindingStore(), gateway).measure(RingMetricType.TEMPERATURE)
        assertEquals(0, gateway.measureCalls)
        assertEquals(0, result.recordsWritten)
    }

    @Test
    fun rejectsHBandDeviceThatDoesNotReportRequiredEcgCapability() = runTest {
        val repository = repository(
            FakeHBandDao(),
            HBandBindingStore(),
            FakeHBandGateway(capabilitiesValue = HBandCapabilities(heartRate = true)),
        ).apply {
            wearableUserProfile = BaselineHealthProfile(
                age = 35,
                gender = "female",
                heightCm = 165.0,
                weightKg = 55.0,
            )
        }

        val error = assertFailsWith<IllegalStateException> { repository.connect(DEVICE) }

        assertTrue(error.message.orEmpty().contains("ECG"))
    }

    @Test
    fun allSupportedManualMetricsReachSdkMeasurement() = runTest {
        val gateway = FakeHBandGateway(
            capabilitiesValue = HBandCapabilities(
                heartRate = true,
                bloodOxygen = true,
                hrv = true,
                bloodPressure = true,
                bloodGlucose = true,
                temperature = true,
                stress = true,
                met = true,
                miniCheckup = true,
                ecg = true,
                bloodComponent = true,
                bodyComposition = true,
            ),
        )
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway)

        repository.measure(RingMetricType.HEART_RATE)
        repository.measure(RingMetricType.BLOOD_OXYGEN)
        repository.measure(RingMetricType.HRV)
        repository.measure(RingMetricType.BLOOD_PRESSURE)
        repository.measure(RingMetricType.BLOOD_GLUCOSE)
        repository.measure(RingMetricType.STRESS)
        repository.measure(RingMetricType.MET)
        repository.measure(RingMetricType.ECG)
        repository.measure(RingMetricType.BLOOD_COMPONENT)
        repository.measure(RingMetricType.BODY_COMPOSITION)

        assertEquals(
            listOf(
                RingMetricType.HEART_RATE,
                RingMetricType.BLOOD_OXYGEN,
                RingMetricType.HRV,
                RingMetricType.BLOOD_PRESSURE,
                RingMetricType.BLOOD_GLUCOSE,
                RingMetricType.STRESS,
                RingMetricType.ECG,
                RingMetricType.BLOOD_COMPONENT,
                RingMetricType.BODY_COMPOSITION,
            ),
            gateway.measuredTypes,
        )
        assertTrue(RingMetricType.MET in repository.supportedMetrics)
        assertTrue(RingMetricType.MET !in repository.manuallyMeasurableMetrics)
    }

    @Test
    fun productConfiguredHrvStressAndMetUseSyncForRealHistoryOnly() = runTest {
        val gateway = FakeHBandGateway(capabilitiesValue = HBandCapabilities(ecg = true))
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(
                age = 35,
                gender = "female",
                heightCm = 165.0,
                weightKg = 55.0,
            )
        }

        repository.connect(DEVICE)
        repository.measure(RingMetricType.HRV)
        repository.measure(RingMetricType.STRESS)
        repository.measure(RingMetricType.MET)
        repository.syncAll()

        assertTrue(RingMetricType.HRV in repository.supportedMetrics)
        assertTrue(RingMetricType.STRESS in repository.supportedMetrics)
        assertTrue(RingMetricType.MET in repository.supportedMetrics)
        assertTrue(setOf(RingMetricType.HRV, RingMetricType.STRESS, RingMetricType.MET)
            .none { it in repository.manuallyMeasurableMetrics })
        assertTrue(gateway.measuredTypes.isEmpty())
        assertTrue(setOf(RingMetricType.HRV, RingMetricType.STRESS, RingMetricType.MET)
            .all { it in gateway.lastSyncMetrics })
    }

    @Test
    fun backgroundSyncReconnectsOnlyBoundDeviceWhenRealProfileIsAvailable() = runTest {
        val store = HBandBindingStore().apply {
            recordConnectedDevice(WearableVendor.HBAND, DEVICE)
        }
        val gateway = FakeHBandGateway(capabilitiesValue = HBandCapabilities(heartRate = true, ecg = true))
        val repository = repository(FakeHBandDao(), store, gateway).apply {
            wearableUserProfile = BaselineHealthProfile(
                age = 35,
                gender = "female",
                heightCm = 165.0,
                weightKg = 55.0,
            )
        }

        repository.syncAll()

        assertEquals(1, gateway.connectCalls)
        assertEquals(DEVICE.address, gateway.lastConnectedAddress)
        assertEquals(1, gateway.syncCalls)
    }

    @Test
    fun backgroundSyncWithoutBindingDoesNotScanOrCallSdk() = runTest {
        val gateway = FakeHBandGateway()
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(
                age = 35,
                gender = "female",
                heightCm = 165.0,
                weightKg = 55.0,
            )
        }

        val result = repository.syncAll()

        assertEquals(0, gateway.connectCalls)
        assertEquals(0, gateway.syncCalls)
        assertEquals(0, result.recordsWritten)
    }

    @Test
    fun foregroundDailySyncWithoutBindingDoesNotScanOrReconnect() = runTest {
        val gateway = FakeHBandGateway()
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway)

        val result = repository.sync(
            setOf(RingMetricType.SLEEP, RingMetricType.STEPS, RingMetricType.ACTIVITY),
        )

        assertEquals(0, result.recordsWritten)
        assertEquals(0, gateway.connectCalls)
        assertEquals(0, gateway.syncCalls)
    }

    @Test
    fun foregroundDailySyncRetriesTheEncryptedBoundDeviceWhenDisconnected() = runTest {
        val store = HBandBindingStore().apply {
            recordConnectedDevice(WearableVendor.HBAND, DEVICE)
        }
        val gateway = FakeHBandGateway(capabilitiesValue = HBandCapabilities(ecg = true)).apply {
            connectFailuresRemaining = 2
        }
        val repository = repository(FakeHBandDao(), store, gateway).apply {
            wearableUserProfile = BaselineHealthProfile(
                age = 35,
                gender = "female",
                heightCm = 165.0,
                weightKg = 55.0,
            )
        }

        val result = repository.sync(
            setOf(RingMetricType.SLEEP, RingMetricType.STEPS, RingMetricType.ACTIVITY),
        )

        assertEquals(0, result.recordsWritten)
        assertEquals(3, gateway.connectCalls)
        assertEquals(1, gateway.syncCalls)
    }

    @Test
    fun guestSessionReconnectsInMemoryUntilExplicitDisconnectOrLogin() = runTest {
        var currentUser: String? = null
        val gateway = FakeHBandGateway(HBandCapabilities(ecg = true))
        val store = HBandBindingStore()
        val repository = repository(FakeHBandDao(), store, gateway) { currentUser }

        repository.connect(DEVICE)
        assertEquals(null, store.activeBinding.value.address)

        gateway.simulateAsyncDisconnect()
        assertEquals(RingConnectionState.DISCONNECTED, repository.connectionState.value)

        assertTrue(repository.autoConnect())
        assertEquals(RingConnectionState.CONNECTED, repository.connectionState.value)
        assertEquals(DEVICE, repository.connectedDevice.value)
        assertEquals(null, store.activeBinding.value.address)

        gateway.simulateAsyncDisconnect()
        currentUser = "signed-in-user"
        assertTrue(!repository.autoConnect())

        currentUser = null
        repository.connect(DEVICE)
        repository.disconnect()
        assertTrue(!repository.autoConnect())
    }

    @Test
    fun batteryInfoFlowsFromGatewayAndClearsOnDisconnect() = runTest {
        val gateway = FakeHBandGateway(HBandCapabilities(ecg = true)).apply {
            batteryOnConnect = RingBatteryInfo(levelPercent = 82, isCharging = true)
        }
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(35, "female", 165.0, 55.0)
        }

        repository.connect(DEVICE)
        assertEquals(RingBatteryInfo(82, isCharging = true), repository.batteryInfo.value)

        gateway.simulateAsyncDisconnect()
        assertEquals(null, repository.batteryInfo.value)
    }

    @Test
    fun mapHBandBatteryDataUsesPercentOrLevelFallbackAndChargingFlag() {
        assertEquals(
            RingBatteryInfo(85, isCharging = false),
            mapHBandBatteryData(isPercent = true, batteryPercent = 85, batteryLevel = 3, powerModel = 0),
        )
        assertEquals(
            RingBatteryInfo(75, isCharging = true),
            mapHBandBatteryData(isPercent = false, batteryPercent = 0, batteryLevel = 3, powerModel = 1),
        )
        assertEquals(
            RingBatteryInfo(100, isCharging = false),
            mapHBandBatteryData(isPercent = false, batteryPercent = 0, batteryLevel = 4, powerModel = 0),
        )
    }

    @Test
    fun recentDailyDataUsesTwoDayOverlapAndKeepsOriginHistory() = runTest {
        val now = System.currentTimeMillis()
        val dao = FakeHBandDao().apply {
            activities += RingActivityEntity(
                id = "activity",
                startedAt = now - 60_000,
                endedAt = now,
                activityType = "daily",
                steps = 100,
                distanceMeters = 50.0,
                caloriesKcal = 10.0,
                durationMinutes = 1,
                averageHeartRate = null,
                source = HBAND_DATA_SOURCE,
                ownerUserId = "local-device",
                deviceId = DEVICE.address,
            )
            sleep += RingSleepSessionEntity(
                id = "sleep",
                startedAt = now - 8 * 60 * 60 * 1_000,
                endedAt = now - 60_000,
                deepMinutes = 60,
                lightMinutes = 240,
                awakeMinutes = 10,
                remMinutes = 0,
                interruptionMinutes = 0,
                source = HBAND_DATA_SOURCE,
                ownerUserId = "local-device",
                deviceId = DEVICE.address,
            )
        }
        val gateway = FakeHBandGateway(capabilitiesValue = HBandCapabilities(ecg = true))
        val repository = repository(dao, HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(35, "female", 165.0, 55.0)
        }
        repository.connect(DEVICE)

        repository.sync(
            setOf(
                RingMetricType.SLEEP,
                RingMetricType.STEPS,
                RingMetricType.ACTIVITY,
                RingMetricType.HEART_RATE,
                RingMetricType.BLOOD_OXYGEN,
                RingMetricType.BLOOD_PRESSURE,
                RingMetricType.TEMPERATURE,
                RingMetricType.HRV,
                RingMetricType.STRESS,
            ),
        )

        assertEquals(2, gateway.lastSyncOptions?.historyDays)
        assertEquals(true, gateway.lastSyncOptions?.includeOriginHistory)
    }

    @Test
    fun recentRowsFromAnotherOwnerOrDeviceDoNotShortenIncrementalHistory() = runTest {
        val now = System.currentTimeMillis()
        val dao = FakeHBandDao().apply {
            activities += RingActivityEntity(
                id = "other-owner-activity",
                startedAt = now - 60_000,
                endedAt = now,
                activityType = "daily",
                steps = 100,
                distanceMeters = 50.0,
                caloriesKcal = 10.0,
                durationMinutes = 1,
                averageHeartRate = null,
                source = HBAND_DATA_SOURCE,
                ownerUserId = "other-user",
                deviceId = DEVICE.address,
            )
            sleep += RingSleepSessionEntity(
                id = "other-device-sleep",
                startedAt = now - 8 * 60 * 60 * 1_000,
                endedAt = now - 60_000,
                deepMinutes = 60,
                lightMinutes = 240,
                awakeMinutes = 10,
                remMinutes = 0,
                interruptionMinutes = 0,
                source = HBAND_DATA_SOURCE,
                ownerUserId = "local-device",
                deviceId = "different-device",
            )
        }
        val gateway = FakeHBandGateway(capabilitiesValue = HBandCapabilities(ecg = true))
        val repository = repository(dao, HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(35, "female", 165.0, 55.0)
        }
        repository.connect(DEVICE)

        repository.sync(setOf(RingMetricType.SLEEP, RingMetricType.STEPS, RingMetricType.ACTIVITY))

        assertEquals(null, gateway.lastSyncOptions?.historyDays)
        assertEquals(true, gateway.lastSyncOptions?.includeOriginHistory)
    }

    @Test
    fun featureSettingsAreCapabilityGatedBeforeReachingSdk() = runTest {
        val gateway = FakeHBandGateway(
            capabilitiesValue = HBandCapabilities(
                bloodGlucoseCalibration = true,
                womensHealth = true,
            ),
        )
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway)

        assertEquals(
            setOf(RingFeatureType.BLOOD_GLUCOSE_CALIBRATION, RingFeatureType.WOMENS_HEALTH),
            repository.supportedFeatures,
        )
        assertTrue(repository.setBloodGlucoseCalibration(BloodGlucoseCalibration(true, 5.6)))
        assertTrue(repository.setMenstrualCycle(MenstrualCycleConfig(5, 28, 1_700_000_000_000L)))
        assertEquals(1, gateway.bloodGlucoseSettingCalls)
        assertEquals(1, gateway.menstrualSettingCalls)

        val unsupportedGateway = FakeHBandGateway()
        val unsupportedRepository = repository(FakeHBandDao(), HBandBindingStore(), unsupportedGateway)
        assertTrue(!unsupportedRepository.setBloodGlucoseCalibration(BloodGlucoseCalibration(true, 5.6)))
        assertEquals(0, unsupportedGateway.bloodGlucoseSettingCalls)
    }

    @Test
    fun wearableDailySettingsAndFindDeviceFlowThroughGatewayAndResetOnDisconnect() = runTest {
        val gateway = FakeHBandGateway(
            capabilitiesValue = HBandCapabilities(
                ecg = true,
                raiseToWake = true,
                sedentaryReminder = true,
                findDeviceByPhone = true,
            ),
        ).apply {
            dailySettingsOnConnect = WearableDailySettings(
                isSupported = true,
                supportsAutoHeartRate = true,
                autoHeartRateEnabled = true,
                supportsRaiseToWake = true,
                raiseToWakeEnabled = false,
                supportsSedentaryReminder = true,
                sedentaryReminderEnabled = true,
                supportsTimeFormat24h = true,
                timeFormat24hEnabled = true,
                supportsFindDevice = true,
            )
        }
        val repository = repository(FakeHBandDao(), HBandBindingStore(), gateway).apply {
            wearableUserProfile = BaselineHealthProfile(35, "female", 165.0, 55.0)
        }

        // Disconnected operations do not hit SDK.
        assertEquals(WearableDailySettings(), repository.refreshWearableDailySettings())
        assertTrue(!repository.setWearableDailySetting(WearableDailySettingToggle.RAISE_TO_WAKE, true))
        assertTrue(!repository.findWearableDevice())
        assertEquals(0, gateway.refreshDailySettingsCalls)

        repository.connect(DEVICE)
        val refreshed = repository.refreshWearableDailySettings()
        assertEquals(true, refreshed.autoHeartRateEnabled)
        assertEquals(false, repository.wearableDailySettings.value.raiseToWakeEnabled)

        assertTrue(repository.setWearableDailySetting(WearableDailySettingToggle.RAISE_TO_WAKE, true))
        assertEquals(true, repository.wearableDailySettings.value.raiseToWakeEnabled)
        assertTrue(repository.findWearableDevice())
        assertEquals(1, gateway.findDeviceCalls)

        repository.disconnect()
        assertEquals(WearableDailySettings(), repository.wearableDailySettings.value)
    }

    private fun repository(dao: RingDataDao, store: ActiveWearableBindingStore, gateway: HBandSdkGateway, owner: () -> String? = { "local-device" }) =
        HBandRingRepository(
            dao,
            store,
            gateway,
            emptySet(),
            setOf(
                RingMetricType.HEART_RATE,
                RingMetricType.STEPS,
                RingMetricType.ACTIVITY,
                RingMetricType.SLEEP,
                RingMetricType.BLOOD_OXYGEN,
                RingMetricType.HRV,
                RingMetricType.BLOOD_PRESSURE,
                RingMetricType.BLOOD_GLUCOSE,
                RingMetricType.STRESS,
                RingMetricType.MET,
                RingMetricType.ECG,
                RingMetricType.BLOOD_COMPONENT,
                RingMetricType.BODY_COMPOSITION,
            ),
            userIdProvider = owner,
        )

    private companion object {
        val DEVICE = RingDevice("AA:BB:CC:DD:EE:FF", "HBand", -40)
    }
}

private class FakeHBandGateway(
    capabilitiesValue: HBandCapabilities = HBandCapabilities(),
    private val payload: HBandPayload = HBandPayload(),
) : HBandSdkGateway {
    private val state = MutableStateFlow(RingConnectionState.DISCONNECTED)
    private val device = MutableStateFlow<RingDevice?>(null)
    private val battery = MutableStateFlow<RingBatteryInfo?>(null)
    private val dailySettingsState = MutableStateFlow(WearableDailySettings())
    private val capabilityState = MutableStateFlow(capabilitiesValue)
    private val liveEcgState = MutableStateFlow(RingEcgLiveState())
    var batteryOnConnect: RingBatteryInfo? = null
    var dailySettingsOnConnect: WearableDailySettings = WearableDailySettings()
    var lastProfile: HBandUserProfile? = null
    var connectCalls = 0
    var connectFailuresRemaining = 0
    var measureCalls = 0
    val measuredTypes = mutableListOf<RingMetricType>()
    val historyFallbackRequests = mutableListOf<Boolean>()
    var syncCalls = 0
    var lastSyncMetrics = emptySet<RingMetricType>()
    var lastConnectedAddress: String? = null
    var bloodGlucoseSettingCalls = 0
    var menstrualSettingCalls = 0
    var refreshDailySettingsCalls = 0
    var findDeviceCalls = 0
    override val connectionState: StateFlow<RingConnectionState> = state
    override val connectedDevice: StateFlow<RingDevice?> = device
    override val batteryInfo: StateFlow<RingBatteryInfo?> = battery
    override val dailySettings: StateFlow<WearableDailySettings> = dailySettingsState
    override val capabilities: StateFlow<HBandCapabilities> = capabilityState
    override val liveEcg: StateFlow<RingEcgLiveState> = liveEcgState
    override suspend fun scan() = emptyList<RingDevice>()
    override suspend fun connect(device: RingDevice, profile: HBandUserProfile?): HBandConnectionInfo {
        lastProfile = profile
        connectCalls++
        if (connectFailuresRemaining > 0) {
            connectFailuresRemaining--
            state.value = RingConnectionState.ERROR
            throw IllegalStateException("simulated connection failure")
        }
        lastConnectedAddress = device.address
        this.device.value = device
        battery.value = batteryOnConnect
        dailySettingsState.value = dailySettingsOnConnect
        state.value = RingConnectionState.CONNECTED
        return HBandConnectionInfo(device, "device:1", "1.0", capabilityState.value)
    }
    override suspend fun disconnect() {
        device.value = null
        battery.value = null
        dailySettingsState.value = WearableDailySettings()
        state.value = RingConnectionState.DISCONNECTED
    }
    fun simulateAsyncDisconnect() {
        device.value = null
        battery.value = null
        dailySettingsState.value = WearableDailySettings()
        state.value = RingConnectionState.DISCONNECTED
    }
    var lastSyncOptions: HBandSyncOptions? = null
    override suspend fun sync(metrics: Set<RingMetricType>, options: HBandSyncOptions): HBandPayload {
        syncCalls++
        lastSyncMetrics = metrics
        lastSyncOptions = options
        return payload
    }
    override suspend fun measure(type: RingMetricType, allowHistoryFallback: Boolean): HBandPayload {
        measureCalls++
        measuredTypes += type
        historyFallbackRequests += allowHistoryFallback
        return payload
    }
    override suspend fun setBloodGlucoseCalibration(config: BloodGlucoseCalibration): Boolean {
        bloodGlucoseSettingCalls++
        return true
    }
    override suspend fun setMenstrualCycle(config: MenstrualCycleConfig): Boolean {
        menstrualSettingCalls++
        return true
    }
    override suspend fun refreshDailySettings(): WearableDailySettings {
        refreshDailySettingsCalls++
        return dailySettingsState.value
    }
    override suspend fun setDailySetting(toggle: WearableDailySettingToggle, enabled: Boolean): Boolean {
        dailySettingsState.value = when (toggle) {
            WearableDailySettingToggle.AUTO_HEART_RATE ->
                dailySettingsState.value.copy(autoHeartRateEnabled = enabled)
            WearableDailySettingToggle.AUTO_BLOOD_PRESSURE ->
                dailySettingsState.value.copy(autoBloodPressureEnabled = enabled)
            WearableDailySettingToggle.AUTO_BLOOD_OXYGEN ->
                dailySettingsState.value.copy(autoBloodOxygenEnabled = enabled)
            WearableDailySettingToggle.RAISE_TO_WAKE ->
                dailySettingsState.value.copy(raiseToWakeEnabled = enabled)
            WearableDailySettingToggle.SEDENTARY_REMINDER ->
                dailySettingsState.value.copy(sedentaryReminderEnabled = enabled)
            WearableDailySettingToggle.TIME_FORMAT_24H ->
                dailySettingsState.value.copy(timeFormat24hEnabled = enabled)
        }
        return true
    }
    override suspend fun findWearableDevice(): Boolean {
        findDeviceCalls++
        return true
    }
}

private class HBandBindingStore : ActiveWearableBindingStore {
    private val binding = MutableStateFlow(ActiveWearableBinding(HBAND_PRODUCT_CODE, WearableVendor.HBAND, null, null, null, null, null, 0, 0))
    override val activeBinding: StateFlow<ActiveWearableBinding> = binding
    override fun boundToCurrentUser(): Boolean = true
    override fun activateProduct(profile: WearableProductProfile, changedAt: Long) {
        binding.value = binding.value.copy(productCode = profile.productCode, vendor = profile.vendor)
    }
    override fun recordConnectedDevice(vendor: WearableVendor, device: RingDevice, modelCode: String?, firmwareVersion: String?, capabilityJson: String?, changedAt: Long) {
        binding.value = binding.value.copy(vendor = vendor, address = device.address, deviceName = device.name, modelCode = modelCode, firmwareVersion = firmwareVersion, capabilityJson = capabilityJson, boundAt = changedAt, lastDeviceChangedAt = changedAt)
    }
}

private class FakeHBandDao : RingDataDao {
    val measurements = mutableListOf<RingMeasurementEntity>()
    val sleep = mutableListOf<RingSleepSessionEntity>()
    val activities = mutableListOf<RingActivityEntity>()
    override suspend fun insertMeasurements(records: List<RingMeasurementEntity>) { measurements += records }
    override suspend fun insertSleepSessions(records: List<RingSleepSessionEntity>) { sleep += records }
    override suspend fun insertActivities(records: List<RingActivityEntity>) { activities += records }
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
    override suspend fun getMeasurementsSince(since: Long) = emptyList<RingMeasurementEntity>()
    override suspend fun getMeasurementsSinceForOwner(since: Long, ownerUserId: String) = measurements.filter { it.ownerUserId == ownerUserId && it.measuredAt >= since }
    override suspend fun getMeasurementsSinceForBinding(since: Long, ownerUserId: String, deviceId: String, source: String) = emptyList<RingMeasurementEntity>()
    override suspend fun getLatestMeasuredAtForBinding(ownerUserId: String, deviceId: String, source: String): Long? = null
    override suspend fun getLatestMeasurement(metricType: String): RingMeasurementEntity? = null
    override suspend fun getActivitiesSince(since: Long) = activities.filter { it.startedAt >= since }.sortedByDescending { it.startedAt }
    override suspend fun getActivitiesSinceForOwner(since: Long, ownerUserId: String) = activities.filter { it.ownerUserId == ownerUserId && it.startedAt >= since }.sortedByDescending { it.startedAt }
    override suspend fun getSleepSessionsSince(since: Long) = sleep.filter { it.endedAt >= since }.sortedByDescending { it.startedAt }
    override suspend fun getSleepSessionsSinceForOwner(since: Long, ownerUserId: String) = sleep.filter { it.ownerUserId == ownerUserId && it.endedAt >= since }.sortedByDescending { it.startedAt }
    override suspend fun deleteMeasurementsBySource(source: String, owner: String) { measurements.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteSleepSessionsBySource(source: String, owner: String) { sleep.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteActivitiesBySource(source: String, owner: String) { activities.removeAll { it.source == source && it.ownerUserId == owner } }
    override suspend fun deleteSignalChunksBySource(source: String, owner: String) = Unit
    override suspend fun deleteMeasurementsByOwner(ownerUserId: String) { measurements.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteSleepSessionsByOwner(ownerUserId: String) { sleep.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteActivitiesByOwner(ownerUserId: String) { activities.removeAll { it.ownerUserId == ownerUserId } }
    override suspend fun deleteSignalChunksByOwner(ownerUserId: String) = Unit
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
    override suspend fun deleteSignalChunksByOwnerPrefix(ownerPrefix: String) = Unit
}
