package com.rehealth.genie.ring

import com.rehealth.genie.data.sync.RingCloudClient
import com.rehealth.genie.network.PatientInterventionPayload
import com.rehealth.genie.network.PatientMvpPayload
import com.rehealth.genie.network.dto.DeviceBindResponseDto
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.data.RingMeasurementEntity
import com.rehealth.genie.ring.data.RingSignalChunkEntity
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ring.provider.ActiveRingRepository
import com.rehealth.genie.ring.provider.ActiveWearableBinding
import com.rehealth.genie.ring.provider.ActiveWearableBindingStore
import com.rehealth.genie.ring.provider.ActiveWearableManager
import com.rehealth.genie.ring.provider.HBAND_PRODUCT_CODE
import com.rehealth.genie.ring.provider.RingProviderRegistry
import com.rehealth.genie.ring.provider.WearableProductProfile
import com.rehealth.genie.ring.provider.WearableVendor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class RingViewModelTest {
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
    fun `bluetooth connect updates battery triggers full daily sync and avoids ring wording`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            batteryOnConnect = RingBatteryInfo(levelPercent = 88, isCharging = true)
            syncRecordsWritten = 4
        }
        val connectGate = CompletableDeferred<Unit>()
        repo.connectGate = connectGate
        val vm = RingViewModel(
            repository = repo,
            dao = FakeViewModelRingDao(),
            currentUserIdProvider = { "user-1" },
            reconnectDelaysMillis = emptyList(),
        )

        vm.connect(RingDevice("AA:BB:CC:DD:EE:FF", null, -48))
        runCurrent()
        assertEquals("正在连接 穿戴设备", vm.uiState.value.message)
        assertFalse(vm.uiState.value.message.orEmpty().contains("智能戒指"))

        connectGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)
        assertEquals(88, vm.uiState.value.batteryLevel)
        assertTrue(vm.uiState.value.isBatteryCharging)
        assertEquals(1, repo.syncCalls)
        assertEquals(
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
            repo.lastSyncMetrics,
        )
        assertNotNull(vm.uiState.value.lastSyncAt)
    }

    @Test
    fun `unexpected disconnect triggers backoff reconnect and succeeds on retry`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            batteryOnConnect = RingBatteryInfo(levelPercent = 76, isCharging = false)
            autoConnectResults.addAll(listOf(false, false, true))
        }
        val vm = RingViewModel(
            repository = repo,
            dao = FakeViewModelRingDao(),
            currentUserIdProvider = { "user-1" },
            reconnectDelaysMillis = listOf(100L, 200L, 300L),
        )

        vm.connect(TEST_DEVICE)
        advanceUntilIdle()
        assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)

        repo.simulateUnexpectedDisconnect()
        runCurrent()
        assertEquals(RingConnectionState.DISCONNECTED, vm.uiState.value.connectionState)
        assertNull(vm.uiState.value.batteryLevel)
        assertEquals(0, repo.autoConnectCalls)

        advanceTimeBy(99L)
        runCurrent()
        assertEquals(0, repo.autoConnectCalls)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, repo.autoConnectCalls)

        advanceTimeBy(200L)
        runCurrent()
        assertEquals(2, repo.autoConnectCalls)

        advanceTimeBy(300L)
        runCurrent()
        assertEquals(3, repo.autoConnectCalls)
        assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)
        assertEquals(76, vm.uiState.value.batteryLevel)
    }

    @Test
    fun `unexpected disconnect stops after max configured attempts`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            autoConnectResults.addAll(listOf(false, false, false, true))
        }
        val vm = RingViewModel(
            repository = repo,
            dao = FakeViewModelRingDao(),
            currentUserIdProvider = { "user-1" },
            reconnectDelaysMillis = listOf(50L, 100L, 150L),
        )

        vm.connect(TEST_DEVICE)
        advanceUntilIdle()

        repo.simulateUnexpectedDisconnect()
        advanceUntilIdle()

        assertEquals(3, repo.autoConnectCalls)
        assertEquals(RingConnectionState.DISCONNECTED, vm.uiState.value.connectionState)
    }

    @Test
    fun `user disconnect suppresses auto reconnect and foreground restore until next connect`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository()
        val storeScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val manager = createWearableManager(storeScope, repo, address = TEST_DEVICE.address, boundToUser = true)
            val vm = RingViewModel(
                repository = repo,
                dao = FakeViewModelRingDao(),
                wearableManager = manager,
                currentUserIdProvider = { "user-1" },
                reconnectDelaysMillis = listOf(100L, 200L),
            )

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()

            vm.disconnect()
            advanceUntilIdle()
            assertEquals(0, repo.autoConnectCalls)

            vm.restoreLastConnection()
            advanceUntilIdle()
            assertEquals(0, repo.autoConnectCalls)

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()
            repo.autoConnectResults.add(true)
            repo.simulateUnexpectedDisconnect()
            advanceUntilIdle()
            assertEquals(1, repo.autoConnectCalls)
        } finally {
            storeScope.cancel()
        }
    }

    @Test
    fun `clearPatientSession cancels pending reconnect and suppresses restore`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            batteryOnConnect = RingBatteryInfo(levelPercent = 65, isCharging = false)
            autoConnectResults.add(true)
        }
        val vm = RingViewModel(
            repository = repo,
            dao = FakeViewModelRingDao(),
            currentUserIdProvider = { "user-1" },
            reconnectDelaysMillis = listOf(500L, 1_000L),
        )

        vm.connect(TEST_DEVICE)
        advanceUntilIdle()

        repo.simulateUnexpectedDisconnect()
        advanceTimeBy(100L)
        runCurrent()
        assertEquals(0, repo.autoConnectCalls)

        vm.clearPatientSession()
        advanceUntilIdle()
        assertEquals(0, repo.autoConnectCalls)
        assertNull(vm.uiState.value.batteryLevel)

        vm.restoreLastConnection()
        advanceUntilIdle()
        assertEquals(0, repo.autoConnectCalls)
    }

    @Test
    fun `guest restoreLastConnection reconnects only when active guest session exists and not manually disconnected`() =
        runTest(dispatcher) {
            val repo = FakeViewModelRingRepository().apply {
                autoConnectResults.add(true)
            }
            val vm = RingViewModel(
                repository = repo,
                dao = FakeViewModelRingDao(),
                currentUserIdProvider = { null },
                reconnectDelaysMillis = emptyList(),
            )

            vm.restoreLastConnection()
            advanceUntilIdle()
            assertEquals(0, repo.autoConnectCalls)

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()

            repo.simulateUnexpectedDisconnect()
            advanceUntilIdle()
            assertEquals(0, repo.autoConnectCalls)

            vm.restoreLastConnection()
            advanceUntilIdle()
            assertEquals(1, repo.autoConnectCalls)
            assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)

            vm.disconnect()
            advanceUntilIdle()
            vm.restoreLastConnection()
            advanceUntilIdle()
            assertEquals(1, repo.autoConnectCalls)
        }

    @Test
    fun `signedIn restoreLastConnection enforces binding ownership and allows fresh login after logout`() =
        runTest(dispatcher) {
            val repo = FakeViewModelRingRepository().apply {
                autoConnectResults.addAll(listOf(true, true))
            }
            val storeScope = CoroutineScope(SupervisorJob() + dispatcher)
            try {
                val store = FakeBindingStore(TEST_DEVICE.address, isBoundToUser = false)
                val manager = createWearableManager(storeScope, repo, store)
                val vm = RingViewModel(
                    repository = repo,
                    dao = FakeViewModelRingDao(),
                    wearableManager = manager,
                    currentUserIdProvider = { "user-1" },
                    reconnectDelaysMillis = emptyList(),
                )

                vm.restoreLastConnection()
                advanceUntilIdle()
                assertEquals(0, repo.autoConnectCalls)

                store.isBoundToUser = true
                vm.restoreLastConnection()
                advanceUntilIdle()
                assertEquals(1, repo.autoConnectCalls)

                vm.disconnect()
                vm.clearPatientSession()
                advanceUntilIdle()

                vm.onSessionEntered()
                vm.restoreLastConnection()
                advanceUntilIdle()
                assertEquals(2, repo.autoConnectCalls)
            } finally {
                storeScope.cancel()
            }
        }

    @Test
    fun `reconnectBoundDevice clears manual disconnect suppression and recovers connection`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            batteryOnConnect = RingBatteryInfo(levelPercent = 91, isCharging = false)
            autoConnectResults.addAll(listOf(true, true))
        }
        val storeScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val manager = createWearableManager(storeScope, repo, address = TEST_DEVICE.address, boundToUser = true)
            val vm = RingViewModel(
                repository = repo,
                dao = FakeViewModelRingDao(),
                wearableManager = manager,
                currentUserIdProvider = { "user-1" },
                reconnectDelaysMillis = listOf(50L),
            )

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()
            assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)

            vm.disconnect()
            advanceUntilIdle()
            assertEquals(RingConnectionState.DISCONNECTED, vm.uiState.value.connectionState)
            assertTrue(vm.uiState.value.hasBoundBluetoothDevice)

            vm.restoreLastConnection()
            advanceUntilIdle()
            assertEquals(0, repo.autoConnectCalls)

            vm.reconnectBoundDevice()
            advanceUntilIdle()
            assertEquals(1, repo.autoConnectCalls)
            assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)
            assertEquals(91, vm.uiState.value.batteryLevel)

            repo.simulateUnexpectedDisconnect()
            advanceUntilIdle()
            assertEquals(2, repo.autoConnectCalls)
            assertEquals(RingConnectionState.CONNECTED, vm.uiState.value.connectionState)
        } finally {
            storeScope.cancel()
        }
    }

    @Test
    fun `reconnectBoundDevice updates message when bound watch is unreachable`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            autoConnectResults.add(false)
        }
        val storeScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val manager = createWearableManager(storeScope, repo, address = TEST_DEVICE.address, boundToUser = true)
            val vm = RingViewModel(
                repository = repo,
                dao = FakeViewModelRingDao(),
                wearableManager = manager,
                currentUserIdProvider = { "user-1" },
                reconnectDelaysMillis = emptyList(),
            )

            vm.disconnect()
            advanceUntilIdle()

            vm.reconnectBoundDevice()
            advanceUntilIdle()

            assertEquals(1, repo.autoConnectCalls)
            assertEquals(RingConnectionState.DISCONNECTED, vm.uiState.value.connectionState)
            assertEquals("未能恢复设备连接，请检查设备电量和蓝牙", vm.uiState.value.message)
        } finally {
            storeScope.cancel()
        }
    }

    @Test
    fun `cloudBindingFailed tracks bind failure retry success and disconnect reset`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository().apply {
            syncRecordsWritten = 2
        }
        val cloud = FakeViewModelRingCloudClient().apply {
            bindResults.addAll(
                listOf(
                    Result.failure(IllegalStateException("network down")),
                    Result.failure(IllegalStateException("still offline")),
                    Result.success(DeviceBindResponseDto(deviceId = "d-1", status = "bound", persisted = true)),
                    Result.failure(IllegalStateException("offline again")),
                ),
            )
        }
        val storeScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val store = FakeBindingStore(TEST_DEVICE.address, isBoundToUser = true)
            val manager = createWearableManager(storeScope, repo, store)
            val vm = RingViewModel(
                repository = repo,
                dao = FakeViewModelRingDao(),
                cloudClient = cloud,
                wearableManager = manager,
                currentUserIdProvider = { "user-1" },
                reconnectDelaysMillis = emptyList(),
            )

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()
            assertEquals(1, cloud.bindCalls)
            assertTrue(vm.uiState.value.cloudBindingFailed)

            vm.confirmCloudBinding()
            advanceUntilIdle()
            assertEquals(2, cloud.bindCalls)
            assertTrue(vm.uiState.value.cloudBindingFailed)

            vm.confirmCloudBinding()
            advanceUntilIdle()
            assertEquals(3, cloud.bindCalls)
            assertFalse(vm.uiState.value.cloudBindingFailed)
            assertEquals("云端绑定已确认", vm.uiState.value.message)

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()
            assertEquals(4, cloud.bindCalls)
            assertTrue(vm.uiState.value.cloudBindingFailed)

            vm.disconnect()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.cloudBindingFailed)
        } finally {
            storeScope.cancel()
        }
    }

    @Test
    fun `guest connect skips cloud binding and keeps cloudBindingFailed false`() = runTest(dispatcher) {
        val repo = FakeViewModelRingRepository()
        val cloud = FakeViewModelRingCloudClient()
        val vm = RingViewModel(
            repository = repo,
            dao = FakeViewModelRingDao(),
            cloudClient = cloud,
            currentUserIdProvider = { null },
            reconnectDelaysMillis = emptyList(),
        )

        vm.connect(TEST_DEVICE)
        advanceUntilIdle()

        assertEquals(0, cloud.bindCalls)
        assertFalse(vm.uiState.value.cloudBindingFailed)
    }

    @Test
    fun `daily settings refresh automatically after sync and support toggles find watch and disconnect reset`() =
        runTest(dispatcher) {
            val repo = FakeViewModelRingRepository().apply {
                dailySettingsOnConnect = WearableDailySettings(
                    isSupported = true,
                    supportsAutoHeartRate = true,
                    autoHeartRateEnabled = false,
                    supportsRaiseToWake = true,
                    raiseToWakeEnabled = true,
                    supportsSedentaryReminder = true,
                    sedentaryReminderEnabled = false,
                    supportsTimeFormat24h = true,
                    timeFormat24hEnabled = true,
                    supportsFindDevice = true,
                )
            }
            val vm = RingViewModel(
                repository = repo,
                dao = FakeViewModelRingDao(),
                currentUserIdProvider = { "user-1" },
                reconnectDelaysMillis = emptyList(),
            )

            vm.connect(TEST_DEVICE)
            advanceUntilIdle()

            assertEquals(1, repo.refreshDailySettingsCalls)
            assertEquals(false, vm.uiState.value.wearableDailySettings.autoHeartRateEnabled)
            assertEquals(true, vm.uiState.value.wearableDailySettings.raiseToWakeEnabled)

            val toggleGate = CompletableDeferred<Unit>()
            repo.dailySettingGate = toggleGate
            vm.setWearableDailySetting(WearableDailySettingToggle.AUTO_HEART_RATE, true)
            runCurrent()
            assertEquals(WearableDailySettingToggle.AUTO_HEART_RATE, vm.uiState.value.configuringDailySetting)
            // Concurrent toggles and find-device calls are ignored while a write is in flight.
            vm.setWearableDailySetting(WearableDailySettingToggle.RAISE_TO_WAKE, false)
            vm.findWearableDevice()
            runCurrent()
            assertEquals(1, repo.setDailySettingCalls)
            assertEquals(0, repo.findDeviceCalls)

            toggleGate.complete(Unit)
            advanceUntilIdle()
            assertNull(vm.uiState.value.configuringDailySetting)
            assertEquals(true, vm.uiState.value.wearableDailySettings.autoHeartRateEnabled)
            assertEquals("已开启手表自动心率监测", vm.uiState.value.message)

            repo.nextFindDeviceResult = true
            vm.findWearableDevice()
            advanceUntilIdle()
            assertEquals(1, repo.findDeviceCalls)
            assertFalse(vm.uiState.value.isFindingWearableDevice)
            assertEquals("手表已震动提醒，请留意身边设备", vm.uiState.value.message)

            repo.nextDailySettingResult = false
            vm.setWearableDailySetting(WearableDailySettingToggle.SEDENTARY_REMINDER, true)
            advanceUntilIdle()
            assertEquals(false, vm.uiState.value.wearableDailySettings.sedentaryReminderEnabled)
            assertEquals("久坐提醒设置未生效，请确认手表保持连接后重试", vm.uiState.value.message)

            vm.disconnect()
            advanceUntilIdle()
            assertEquals(WearableDailySettings(), vm.uiState.value.wearableDailySettings)
            assertNull(vm.uiState.value.configuringDailySetting)
            assertFalse(vm.uiState.value.isFindingWearableDevice)
        }

    private fun createWearableManager(
        scope: CoroutineScope,
        repository: RingRepository,
        address: String?,
        boundToUser: Boolean,
    ): ActiveWearableManager = createWearableManager(
        scope,
        repository,
        FakeBindingStore(address, isBoundToUser = boundToUser),
    )

    private fun createWearableManager(
        scope: CoroutineScope,
        repository: RingRepository,
        store: FakeBindingStore,
    ): ActiveWearableManager {
        val profile = WearableProductProfile(
            productCode = HBAND_PRODUCT_CODE,
            vendor = WearableVendor.HBAND,
            displayName = "HBand",
            modelNameHints = emptySet(),
            expectedMetrics = setOf(RingMetricType.HEART_RATE, RingMetricType.SLEEP, RingMetricType.STEPS),
        )
        val registry = RingProviderRegistry(mapOf(WearableVendor.HBAND to { repository }))
        val activeRepo = ActiveRingRepository(scope, store, registry)
        return ActiveWearableManager(store, listOf(profile), registry, activeRepo)
    }

    private companion object {
        val TEST_DEVICE = RingDevice("AA:BB:CC:DD:EE:FF", "MT116", -50)
    }
}

private class FakeViewModelRingRepository : RingRepository {
    private val mutableConnectionState = MutableStateFlow(RingConnectionState.DISCONNECTED)
    private val mutableConnectedDevice = MutableStateFlow<RingDevice?>(null)
    private val mutableBatteryInfo = MutableStateFlow<RingBatteryInfo?>(null)
    private val mutableDailySettings = MutableStateFlow(WearableDailySettings())

    var connectGate: CompletableDeferred<Unit>? = null
    var dailySettingGate: CompletableDeferred<Unit>? = null
    var batteryOnConnect: RingBatteryInfo? = null
    var dailySettingsOnConnect: WearableDailySettings = WearableDailySettings()
    var syncRecordsWritten = 0
    var syncCalls = 0
    var refreshDailySettingsCalls = 0
    var setDailySettingCalls = 0
    var findDeviceCalls = 0
    var nextDailySettingResult = true
    var nextFindDeviceResult = true
    var lastSyncMetrics: Set<RingMetricType> = emptySet()
    var autoConnectCalls = 0
    val autoConnectResults = ArrayDeque<Boolean>()
    private var lastDevice: RingDevice = RingDevice("AA:BB:CC:DD:EE:FF", "MT116", -50)

    override val connectionState: StateFlow<RingConnectionState> = mutableConnectionState
    override val connectedDevice: StateFlow<RingDevice?> = mutableConnectedDevice
    override val batteryInfo: StateFlow<RingBatteryInfo?> = mutableBatteryInfo
    override val wearableDailySettings: StateFlow<WearableDailySettings> = mutableDailySettings
    override val supportedMetrics: Set<RingMetricType> = setOf(
        RingMetricType.SLEEP,
        RingMetricType.STEPS,
        RingMetricType.ACTIVITY,
        RingMetricType.HEART_RATE,
        RingMetricType.BLOOD_OXYGEN,
        RingMetricType.BLOOD_PRESSURE,
        RingMetricType.TEMPERATURE,
        RingMetricType.HRV,
        RingMetricType.STRESS,
    )

    override suspend fun scan(): List<RingDevice> = listOf(lastDevice)

    override suspend fun connect(device: RingDevice) {
        mutableConnectionState.value = RingConnectionState.CONNECTING
        connectGate?.await()
        lastDevice = device
        mutableConnectedDevice.value = device
        mutableBatteryInfo.value = batteryOnConnect
        mutableDailySettings.value = dailySettingsOnConnect
        mutableConnectionState.value = RingConnectionState.CONNECTED
    }

    override suspend fun autoConnect(): Boolean {
        autoConnectCalls += 1
        val next = autoConnectResults.removeFirstOrNull() ?: false
        if (next) {
            mutableConnectedDevice.value = lastDevice
            mutableBatteryInfo.value = batteryOnConnect
            mutableDailySettings.value = dailySettingsOnConnect
            mutableConnectionState.value = RingConnectionState.CONNECTED
        }
        return next
    }

    override suspend fun disconnect() {
        mutableConnectedDevice.value = null
        mutableBatteryInfo.value = null
        mutableDailySettings.value = WearableDailySettings()
        mutableConnectionState.value = RingConnectionState.DISCONNECTED
    }

    fun simulateUnexpectedDisconnect() {
        mutableConnectedDevice.value = null
        mutableBatteryInfo.value = null
        mutableDailySettings.value = WearableDailySettings()
        mutableConnectionState.value = RingConnectionState.DISCONNECTED
    }

    override suspend fun syncAll(): RingSyncResult = sync(supportedMetrics)

    override suspend fun sync(
        metrics: Set<RingMetricType>,
        onProgress: (Int) -> Unit,
    ): RingSyncResult {
        syncCalls += 1
        lastSyncMetrics = metrics
        onProgress(100)
        return RingSyncResult(
            collectedTypes = metrics,
            recordsWritten = syncRecordsWritten,
            completedAt = 1_700_000_000_000L,
            requiresUpload = false,
        )
    }

    override suspend fun measure(type: RingMetricType): RingSyncResult =
        RingSyncResult(emptySet(), 0, 1_700_000_000_000L)

    override suspend fun sendCommand(data: ByteArray): Boolean = false

    override suspend fun refreshWearableDailySettings(): WearableDailySettings {
        refreshDailySettingsCalls += 1
        return mutableDailySettings.value
    }

    override suspend fun setWearableDailySetting(
        toggle: WearableDailySettingToggle,
        enabled: Boolean,
    ): Boolean {
        setDailySettingCalls += 1
        dailySettingGate?.await()
        if (!nextDailySettingResult) return false
        mutableDailySettings.value = when (toggle) {
            WearableDailySettingToggle.AUTO_HEART_RATE ->
                mutableDailySettings.value.copy(autoHeartRateEnabled = enabled)
            WearableDailySettingToggle.AUTO_BLOOD_PRESSURE ->
                mutableDailySettings.value.copy(autoBloodPressureEnabled = enabled)
            WearableDailySettingToggle.AUTO_BLOOD_OXYGEN ->
                mutableDailySettings.value.copy(autoBloodOxygenEnabled = enabled)
            WearableDailySettingToggle.RAISE_TO_WAKE ->
                mutableDailySettings.value.copy(raiseToWakeEnabled = enabled)
            WearableDailySettingToggle.SEDENTARY_REMINDER ->
                mutableDailySettings.value.copy(sedentaryReminderEnabled = enabled)
            WearableDailySettingToggle.TIME_FORMAT_24H ->
                mutableDailySettings.value.copy(timeFormat24hEnabled = enabled)
        }
        return true
    }

    override suspend fun findWearableDevice(): Boolean {
        findDeviceCalls += 1
        return nextFindDeviceResult
    }
}

private class FakeBindingStore(
    address: String?,
    var isBoundToUser: Boolean,
) : ActiveWearableBindingStore {
    private val binding = MutableStateFlow(
        ActiveWearableBinding(
            productCode = HBAND_PRODUCT_CODE,
            vendor = WearableVendor.HBAND,
            address = address,
            deviceName = "MT116",
            modelCode = null,
            firmwareVersion = null,
            capabilityJson = null,
            boundAt = if (address != null) 1L else 0L,
            lastDeviceChangedAt = if (address != null) 1L else 0L,
        ),
    )
    override val activeBinding: StateFlow<ActiveWearableBinding> = binding.asStateFlow()
    override fun boundToCurrentUser(): Boolean = isBoundToUser
    override fun activateProduct(profile: WearableProductProfile, changedAt: Long) = Unit
    override fun recordConnectedDevice(
        vendor: WearableVendor,
        device: RingDevice,
        modelCode: String?,
        firmwareVersion: String?,
        capabilityJson: String?,
        changedAt: Long,
    ) {
        binding.value = binding.value.copy(vendor = vendor, address = device.address, deviceName = device.name)
    }
}

private class FakeViewModelRingDao : RingDataDao {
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
    override suspend fun getMeasurementsSince(since: Long) = emptyList<RingMeasurementEntity>()
    override suspend fun getMeasurementsSinceForOwner(since: Long, ownerUserId: String) = emptyList<RingMeasurementEntity>()
    override suspend fun getMeasurementsSinceForBinding(since: Long, ownerUserId: String, deviceId: String, source: String) = emptyList<RingMeasurementEntity>()
    override suspend fun getLatestMeasuredAtForBinding(ownerUserId: String, deviceId: String, source: String): Long? = null
    override suspend fun getLatestMeasurement(metricType: String): RingMeasurementEntity? = null
    override suspend fun getActivitiesSince(since: Long) = emptyList<RingActivityEntity>()
    override suspend fun getActivitiesSinceForOwner(since: Long, ownerUserId: String) = emptyList<RingActivityEntity>()
    override suspend fun getSleepSessionsSince(since: Long) = emptyList<RingSleepSessionEntity>()
    override suspend fun getSleepSessionsSinceForOwner(since: Long, ownerUserId: String) = emptyList<RingSleepSessionEntity>()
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

private class FakeViewModelRingCloudClient : RingCloudClient {
    override val isLoggedIn: Boolean = true
    var bindCalls = 0
    val bindResults = ArrayDeque<Result<DeviceBindResponseDto>>()

    override suspend fun bindDevice(device: RingDevice): Result<DeviceBindResponseDto> {
        bindCalls += 1
        return bindResults.removeFirstOrNull()
            ?: Result.success(DeviceBindResponseDto(deviceId = "default", status = "bound", persisted = true))
    }

    override suspend fun enqueueLatestTelemetry(
        device: RingDevice,
        collectedAt: Long,
        trigger: String,
        triggerUpload: Boolean,
    ): Result<String> = Result.success("batch-1")

    override suspend fun enqueueManualMeasurements(
        device: RingDevice,
        collectedAt: Long,
        measurements: List<RingMeasurementEntity>,
    ): Result<String> = Result.success("manual-1")

    override suspend fun fetchPatientMvp(): Result<PatientMvpPayload> =
        Result.failure(UnsupportedOperationException())

    override suspend fun restoreRecentTelemetryOncePerSession(): Result<Int> = Result.success(0)

    override suspend fun generateIntervention(): Result<List<PatientInterventionPayload>> =
        Result.failure(UnsupportedOperationException())
}
