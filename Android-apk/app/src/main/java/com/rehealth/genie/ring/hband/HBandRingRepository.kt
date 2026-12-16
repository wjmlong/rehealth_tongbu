package com.rehealth.genie.ring.hband

import com.google.gson.Gson
import com.rehealth.genie.features.BaselineHealthProfile
import com.rehealth.genie.ring.RingBatteryInfo
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingRepository
import com.rehealth.genie.ring.RingSyncResult
import com.rehealth.genie.ring.BloodGlucoseCalibration
import com.rehealth.genie.ring.MenstrualCycleConfig
import com.rehealth.genie.ring.RingFeatureRepository
import com.rehealth.genie.ring.RingFeatureType
import com.rehealth.genie.ring.RingEcgRepository
import com.rehealth.genie.ring.RingEcgLiveState
import com.rehealth.genie.ring.WearableDailySettingToggle
import com.rehealth.genie.ring.WearableDailySettings
import com.rehealth.genie.ring.WearableUserProfileSink
import com.rehealth.genie.ring.data.guestWatchOwner
import com.rehealth.genie.ring.data.guestWriteMutex
import kotlinx.coroutines.sync.withLock
import com.rehealth.genie.ring.data.recentGuestRows
import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.provider.ActiveWearableBindingStore
import com.rehealth.genie.ring.provider.WearableVendor
import kotlin.math.roundToInt
import kotlin.math.ceil
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

class HBandRingRepository internal constructor(
    private val dao: RingDataDao,
    private val activeWearableStore: ActiveWearableBindingStore,
    private val gateway: HBandSdkGateway,
    private val modelNameHints: Set<String>,
    private val expectedMetrics: Set<RingMetricType>,
    private val userIdProvider: () -> String? = { "local-device" },
) : RingRepository, WearableUserProfileSink, RingFeatureRepository, RingEcgRepository {
    override var wearableUserProfile: BaselineHealthProfile? = null
    @Volatile
    private var guestSessionDevice: RingDevice? = null
    override val connectionState: StateFlow<RingConnectionState> = gateway.connectionState
    override val connectedDevice: StateFlow<RingDevice?> = gateway.connectedDevice
    override val batteryInfo: StateFlow<RingBatteryInfo?> = gateway.batteryInfo
    override val wearableDailySettings: StateFlow<WearableDailySettings> = gateway.dailySettings
    override val liveEcg: StateFlow<RingEcgLiveState> = gateway.liveEcg
    override val supportedMetrics: Set<RingMetricType>
        get() {
            val reported = gateway.capabilities.value.supportedMetrics intersect expectedMetrics
            val compatibilityMeasurements = if (connectedDevice.value == null) {
                emptySet()
            } else {
                expectedMetrics intersect HISTORY_FALLBACK_METRICS
            }
            return reported + compatibilityMeasurements
        }
    override val supportedFeatures: Set<RingFeatureType>
        get() = gateway.capabilities.value.supportedFeatures
    override val manuallyMeasurableMetrics: Set<RingMetricType>
        get() = MANUAL_METRICS.filterTo(mutableSetOf()) { type ->
            type in expectedMetrics &&
                (type !in MINI_CHECKUP_MANUAL_METRICS || gateway.capabilities.value.miniCheckup) &&
                gateway.capabilities.value.measurementRoute(type, allowHistoryFallback = false) !=
                HBandMeasurementRoute.UNSUPPORTED
        }

    override suspend fun scan(): List<RingDevice> {
        val boundAddress = activeBindingAddress()
        return gateway.scan().sortedWith(
            compareByDescending<RingDevice> { it.address.equals(boundAddress, ignoreCase = true) }
                .thenByDescending { device -> modelNameHints.any { device.name.orEmpty().contains(it, true) } }
                .thenByDescending { it.rssi ?: Int.MIN_VALUE },
        )
    }

    override suspend fun connect(device: RingDevice) {
        val owner = userIdProvider()?.takeIf(String::isNotBlank)
        if (owner != null) {
            guestSessionDevice = null
        }
        val profile = owner?.let {
            wearableUserProfile.toHBandProfile()
                ?: error("连接 HBand 设备前请先完善性别、年龄、身高和体重")
        }
        val info = gateway.connect(device, profile) ?: error("HBand 设备连接或初始化失败")
        check(RingMetricType.ECG !in expectedMetrics || info.capabilities.ecg) {
            "当前 HBand 设备的稳定能力报告未声明 ECG；请确认 MT116 是带 ECG 电极的硬件版本并检查厂商固件"
        }
        // Guest connections are session-only. Never leave an unowned binding for the next login.
        val currentOwner = userIdProvider()?.takeIf(String::isNotBlank)
        if (owner == null && currentOwner == null) {
            guestSessionDevice = info.device
            return
        }
        guestSessionDevice = null
        if (owner == null || owner != currentOwner) return
        activeWearableStore.recordConnectedDevice(
            vendor = WearableVendor.HBAND,
            device = info.device,
            modelCode = info.modelCode,
            firmwareVersion = info.firmwareVersion,
            capabilityJson = Gson().toJson(info.capabilities),
        )
    }

    override suspend fun autoConnect(): Boolean {
        val owner = userIdProvider()?.takeIf(String::isNotBlank)
        if (owner != null) {
            guestSessionDevice = null
        }
        if (gateway.transportConnected) return true
        val device = if (owner == null) {
            guestSessionDevice ?: return false
        } else {
            val binding = activeWearableStore.activeBinding.value
            if (binding.vendor != WearableVendor.HBAND || binding.address.isNullOrBlank()) return false
            // Never reconnect a device that was bound by another account.
            if (!activeWearableStore.boundToCurrentUser()) return false
            RingDevice(binding.address, binding.deviceName, null)
        }
        AUTO_CONNECT_RETRY_DELAYS_MILLIS.forEachIndexed { index, retryDelayMillis ->
            if (index > 0) delay(retryDelayMillis)
            val connected = runCatching {
                connect(device)
                gateway.transportConnected
            }.getOrDefault(false)
            if (connected) return true
        }
        return false
    }

    override suspend fun disconnect() {
        guestSessionDevice = null
        gateway.disconnect()
    }

    override suspend fun syncAll(): RingSyncResult {
        if (!gateway.transportConnected && !autoConnect()) return emptyResult()
        return collectForOwner { gateway.sync(supportedMetrics) }
    }

    override suspend fun sync(
        metrics: Set<RingMetricType>,
        onProgress: (Int) -> Unit,
    ): RingSyncResult {
        if (!gateway.transportConnected && !autoConnect()) return emptyResult()
        val requested = metrics intersect supportedMetrics
        if (requested.isEmpty()) return emptyResult()
        val options = if (requested.all { it in DAILY_SYNC_METRICS }) {
            incrementalDailyOptions(onProgress)
        } else {
            HBandSyncOptions(onProgress = onProgress)
        }
        return collectForOwner { gateway.sync(requested, options) }
    }

    override suspend fun measure(type: RingMetricType): RingSyncResult {
        if (type !in supportedMetrics || type !in manuallyMeasurableMetrics) return emptyResult()
        return collectForOwner {
            gateway.measure(
                type = type,
                allowHistoryFallback = type in HISTORY_FALLBACK_METRICS,
            )
        }
    }

    override suspend fun sendCommand(data: ByteArray): Boolean = false

    override suspend fun refreshWearableDailySettings(): WearableDailySettings {
        if (!gateway.transportConnected) return WearableDailySettings()
        return gateway.refreshDailySettings()
    }

    override suspend fun setWearableDailySetting(
        toggle: WearableDailySettingToggle,
        enabled: Boolean,
    ): Boolean {
        if (!gateway.transportConnected) return false
        return gateway.setDailySetting(toggle, enabled)
    }

    override suspend fun findWearableDevice(): Boolean {
        if (!gateway.transportConnected) return false
        return gateway.findWearableDevice()
    }

    override suspend fun setBloodGlucoseCalibration(config: BloodGlucoseCalibration): Boolean {
        if (RingFeatureType.BLOOD_GLUCOSE_CALIBRATION !in supportedFeatures) return false
        return gateway.setBloodGlucoseCalibration(config)
    }

    override suspend fun setMenstrualCycle(config: MenstrualCycleConfig): Boolean {
        if (RingFeatureType.WOMENS_HEALTH !in supportedFeatures) return false
        return gateway.setMenstrualCycle(config)
    }

    private suspend fun collectForOwner(read: suspend () -> HBandPayload): RingSyncResult {
        val account = userIdProvider()?.takeIf(String::isNotBlank)
        if (account != null) {
            guestSessionDevice = null
        }
        val address = connectedDevice.value?.address
        val payload = read()
        if (address.isNullOrBlank()) return emptyResult()
        val owner = account ?: guestWatchOwner(address)
        if (account != userIdProvider()?.takeIf(String::isNotBlank) || address != connectedDevice.value?.address) {
            return emptyResult()
        }
        val now = System.currentTimeMillis()
        val mapped = HBandDataMapper.toEntities(payload, "$owner|$address").ownedBy(owner, address)
        val batch = if (account == null) mapped.recentGuestRows(now) else mapped
        if (batch.size > 0) {
            if (account == null) {
                guestWriteMutex.withLock {
                    if (!userIdProvider().isNullOrBlank()) return emptyResult()
                    dao.insertBatch(batch)
                }
            } else {
                dao.insertBatch(batch)
            }
        }
        return RingSyncResult(
            HBandDataMapper.collectedTypes(batch),
            batch.size,
            now,
            requiresUpload = account != null,
            persistedMeasurements = if (account == null) emptyList() else batch.measurements,
        )
    }

    private fun emptyResult() = RingSyncResult(emptySet(), 0, System.currentTimeMillis())

    private fun activeBindingAddress(): String? = activeWearableStore.activeBinding.value
        .takeIf { it.vendor == WearableVendor.HBAND }
        ?.address

    private suspend fun incrementalDailyOptions(onProgress: (Int) -> Unit): HBandSyncOptions {
        val now = System.currentTimeMillis()
        val floor = now - MAX_INCREMENTAL_LOOKBACK_MILLIS
        val account = userIdProvider()?.takeIf(String::isNotBlank)
        val deviceKey = connectedDevice.value?.address
            ?: (if (account == null) guestSessionDevice?.address else activeBindingAddress())
            ?: return HBandSyncOptions(
                historyDays = if (account == null) GUEST_MAX_HISTORY_DAYS else null,
                onProgress = onProgress,
            )
        val ownerUserId = account ?: guestWatchOwner(deviceKey)
        val maxHistoryDays = if (account == null) GUEST_MAX_HISTORY_DAYS else MAX_INCREMENTAL_DAYS
        val latestActivity = dao.getActivitiesSinceForOwner(floor, ownerUserId)
            .firstOrNull {
                it.deviceId.equals(deviceKey, ignoreCase = true) && it.source == HBAND_DATA_SOURCE
            }
            ?.startedAt
        val latestSleep = dao.getSleepSessionsSinceForOwner(floor, ownerUserId)
            .firstOrNull {
                it.deviceId.equals(deviceKey, ignoreCase = true) && it.source == HBAND_DATA_SOURCE
            }
            ?.endedAt
        val lastCompleteDailyAt = listOfNotNull(latestActivity, latestSleep).minOrNull()
        if (latestActivity == null || latestSleep == null || lastCompleteDailyAt == null) {
            return HBandSyncOptions(
                historyDays = if (account == null) GUEST_MAX_HISTORY_DAYS else null,
                onProgress = onProgress,
            )
        }
        val elapsedDays = ceil((now - lastCompleteDailyAt).coerceAtLeast(0L) / DAY_MILLIS.toDouble())
            .toInt()
        val historyDays = (elapsedDays + OVERLAP_DAYS).coerceIn(MIN_INCREMENTAL_DAYS, maxHistoryDays)
        return HBandSyncOptions(
            historyDays = historyDays,
            includeOriginHistory = true,
            onProgress = onProgress,
        )
    }

    private fun BaselineHealthProfile?.toHBandProfile(): HBandUserProfile? {
        val source = this ?: return null
        val age = source.age?.takeIf { it in 1..120 } ?: return null
        val height = source.heightCm?.roundToInt()?.takeIf { it in 50..250 } ?: return null
        val weight = source.weightKg?.roundToInt()?.takeIf { it in 10..300 } ?: return null
        val sex = when (source.gender?.trim()?.lowercase()) {
            "male", "man", "m", "男" -> HBandSex.MALE
            "female", "woman", "f", "女" -> HBandSex.FEMALE
            else -> return null
        }
        return HBandUserProfile(sex, height, weight, age, DEFAULT_STEP_GOAL)
    }

    private companion object {
        // A product control setting required by PersonInfoData, not generated health telemetry.
        const val DEFAULT_STEP_GOAL = 10_000
        const val DAY_MILLIS = 86_400_000L
        const val MAX_INCREMENTAL_LOOKBACK_MILLIS = 30L * DAY_MILLIS
        const val MIN_INCREMENTAL_DAYS = 2
        const val GUEST_MAX_HISTORY_DAYS = 7
        const val MAX_INCREMENTAL_DAYS = 30
        const val OVERLAP_DAYS = 1
        val DAILY_SYNC_METRICS = setOf(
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
        val MANUAL_METRICS = setOf(
            RingMetricType.HEART_RATE,
            RingMetricType.BLOOD_OXYGEN,
            RingMetricType.HRV,
            RingMetricType.BLOOD_PRESSURE,
            RingMetricType.BLOOD_GLUCOSE,
            RingMetricType.TEMPERATURE,
            RingMetricType.STRESS,
            RingMetricType.ECG,
            RingMetricType.BLOOD_COMPONENT,
            RingMetricType.BODY_COMPOSITION,
        )
        val MINI_CHECKUP_MANUAL_METRICS = setOf(
            RingMetricType.HRV,
            RingMetricType.STRESS,
        )
        val HISTORY_FALLBACK_METRICS = setOf(
            RingMetricType.HRV,
            RingMetricType.STRESS,
            RingMetricType.MET,
        )
        val AUTO_CONNECT_RETRY_DELAYS_MILLIS = longArrayOf(0L, 1_000L, 3_000L)
    }
}
