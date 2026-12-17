package com.rehealth.genie.ring.hband

import android.content.Context
import android.util.Log
import com.inuker.bluetooth.library.Code
import com.inuker.bluetooth.library.Constants
import com.inuker.bluetooth.library.connect.response.BleWriteResponse
import com.inuker.bluetooth.library.model.BleGattProfile
import com.inuker.bluetooth.library.search.SearchResult
import com.inuker.bluetooth.library.search.response.SearchResponse
import com.rehealth.genie.BuildConfig
import com.rehealth.genie.ring.RingBatteryInfo
import com.rehealth.genie.ring.RingBleGuards
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingEcgContactStatus
import com.rehealth.genie.ring.RingEcgLead
import com.rehealth.genie.ring.RingEcgLiveState
import com.rehealth.genie.ring.RingEcgMeasurementPhase
import com.rehealth.genie.ring.BloodGlucoseCalibration
import com.rehealth.genie.ring.MenstrualCycleConfig
import com.rehealth.genie.ring.WearableDailySettingToggle
import com.rehealth.genie.ring.WearableDailySettings
import com.veepoo.protocol.VPOperateManager
import com.veepoo.protocol.listener.base.IABleConnectStatusListener
import com.veepoo.protocol.listener.base.IBleWriteResponse
import com.veepoo.protocol.listener.base.IConnectResponse
import com.veepoo.protocol.listener.base.INotifyResponse
import com.veepoo.protocol.listener.data.IAllSetDataListener
import com.veepoo.protocol.listener.data.IBatteryDataListener
import com.veepoo.protocol.listener.data.IDeviceFuctionDataListener
import com.veepoo.protocol.listener.data.IBPDetectDataListener
import com.veepoo.protocol.listener.data.IBloodComponentDetectListener
import com.veepoo.protocol.listener.data.IBloodGlucoseChangeListener
import com.veepoo.protocol.listener.data.IBodyComponentDetectListener
import com.veepoo.protocol.listener.data.IBodyComponentReadDataListener
import com.veepoo.protocol.listener.data.ICustomSettingDataListener
import com.veepoo.protocol.listener.data.IECGDetectListener
import com.veepoo.protocol.listener.data.IECGReadDataListener
import com.veepoo.protocol.listener.data.IDeviceManualDetectDataListener
import com.veepoo.protocol.listener.data.IFindDevicelistener
import com.veepoo.protocol.listener.data.IHeartDataListener
import com.veepoo.protocol.listener.data.IHrvDetectListener
import com.veepoo.protocol.listener.data.ILongSeatDataListener
import com.veepoo.protocol.listener.data.IMetDetectListener
import com.veepoo.protocol.listener.data.INightTurnWristeDataListener
import com.veepoo.protocol.listener.data.IOriginDataListener
import com.veepoo.protocol.listener.data.IPersonInfoDataListener
import com.veepoo.protocol.listener.data.IPressureDetectListener
import com.veepoo.protocol.listener.data.IPwdDataListener
import com.veepoo.protocol.listener.data.ISleepDataListener
import com.veepoo.protocol.listener.data.ISocialMsgDataListener
import com.veepoo.protocol.listener.data.ISpo2hDataListener
import com.veepoo.protocol.listener.data.ISportDataListener
import com.veepoo.protocol.listener.data.ITemptureDataListener
import com.veepoo.protocol.listener.data.ITemptureDetectDataListener
import com.veepoo.protocol.listener.data.IWomenDataListener
import com.veepoo.protocol.listener.IMiniCheckupOptListener
import com.veepoo.protocol.model.datas.AllSetData
import com.veepoo.protocol.model.datas.BatteryData
import com.veepoo.protocol.model.datas.BloodComponent
import com.veepoo.protocol.model.datas.BloodComponentManualData
import com.veepoo.protocol.model.datas.BloodGlucoseManualData
import com.veepoo.protocol.model.datas.BloodOxygenManualData
import com.veepoo.protocol.model.datas.BloodPressureManualData
import com.veepoo.protocol.model.datas.BodyTemperatureManualData
import com.veepoo.protocol.model.datas.BodyComponent
import com.veepoo.protocol.model.datas.EmotionManualData
import com.veepoo.protocol.model.datas.FatigueManualData
import com.veepoo.protocol.model.datas.HeartRateManualData
import com.veepoo.protocol.model.datas.HrvManualData
import com.veepoo.protocol.model.datas.MealInfo
import com.veepoo.protocol.model.datas.MetoManualData
import com.veepoo.protocol.model.datas.MiniCheckupManualData
import com.veepoo.protocol.model.datas.MiniCheckupDetailData
import com.veepoo.protocol.model.datas.MiniCheckupResultData
import com.veepoo.protocol.model.datas.DeviceFunctionPackage1
import com.veepoo.protocol.model.datas.DeviceFunctionPackage2
import com.veepoo.protocol.model.datas.DeviceFunctionPackage3
import com.veepoo.protocol.model.datas.DeviceFunctionPackage4
import com.veepoo.protocol.model.datas.DeviceFunctionPackage5
import com.veepoo.protocol.model.datas.EcgDetectInfo
import com.veepoo.protocol.model.datas.EcgDetectResult
import com.veepoo.protocol.model.datas.EcgDetectState
import com.veepoo.protocol.model.datas.EcgDiagnosis
import com.veepoo.protocol.model.datas.FunctionDeviceSupportData
import com.veepoo.protocol.model.datas.FunctionSocailMsgData
import com.veepoo.protocol.model.datas.HeartData
import com.veepoo.protocol.model.datas.LongSeatData
import com.veepoo.protocol.model.datas.NightTurnWristeData
import com.veepoo.protocol.model.datas.OriginData
import com.veepoo.protocol.model.datas.OriginHalfHourData
import com.veepoo.protocol.model.datas.PersonInfoData
import com.veepoo.protocol.model.datas.PressureManualData
import com.veepoo.protocol.model.datas.PwdData
import com.veepoo.protocol.model.datas.SkinConductanceManualData
import com.veepoo.protocol.model.datas.SleepData
import com.veepoo.protocol.model.datas.SportData
import com.veepoo.protocol.model.datas.TemptureData
import com.veepoo.protocol.model.datas.TimeData
import com.veepoo.protocol.model.enums.DeviceManualDataType
import com.veepoo.protocol.model.enums.EAllSetStatus
import com.veepoo.protocol.model.enums.EAllSetType
import com.veepoo.protocol.model.enums.ECustomStatus
import com.veepoo.protocol.model.enums.EFunctionStatus
import com.veepoo.protocol.model.enums.ELongSeatStatus
import com.veepoo.protocol.model.enums.ENightTurnWristeStatus
import com.veepoo.protocol.model.enums.EBPDetectModel
import com.veepoo.protocol.model.enums.EBPDetectStatus
import com.veepoo.protocol.model.enums.EBloodGlucoseUnit
import com.veepoo.protocol.model.enums.EHeartStatus
import com.veepoo.protocol.model.enums.EBloodFatUnit
import com.veepoo.protocol.model.enums.EBloodGlucoseRiskLevel
import com.veepoo.protocol.model.enums.EBloodGlucoseStatus
import com.veepoo.protocol.model.enums.EEcgDataType
import com.veepoo.protocol.model.enums.EDeviceStatus
import com.veepoo.protocol.model.enums.ETemperatureUnit
import com.veepoo.protocol.model.enums.EUricAcidUnit
import com.veepoo.protocol.model.enums.HrvDetectState
import com.veepoo.protocol.model.enums.MetDetectState
import com.veepoo.protocol.model.enums.EWomenOprateStatus
import com.veepoo.protocol.model.enums.EWomenStatus
import com.veepoo.protocol.model.enums.EMiniCheckupTestErrorCode
import com.veepoo.protocol.model.settings.AllSetSetting
import com.veepoo.protocol.model.settings.CustomSetting
import com.veepoo.protocol.model.settings.CustomSettingData
import com.veepoo.protocol.model.settings.LongSeatSetting
import com.veepoo.protocol.model.settings.NightTurnWristSetting
import com.veepoo.protocol.model.settings.ReadOriginSetting
import com.veepoo.protocol.model.settings.WomenSetting
import com.veepoo.protocol.shareprence.VpSpGetUtil
import com.veepoo.protocol.util.EcgUtil
import com.veepoo.protocol.model.enums.EOprateStauts
import com.veepoo.protocol.model.enums.EPwdStatus
import com.veepoo.protocol.model.enums.ESex
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.TimeoutCancellationException

/** The sole Android source file allowed to reference HBand/VeePoo SDK types. */
internal class RealHBandSdkGateway(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val queue: HBandCommandQueue = HBandCommandQueue(),
) : HBandSdkGateway {
    private val appContext = context.applicationContext
    private val manager = VPOperateManager.getMangerInstance(appContext)
    private val stateMachine = HBandConnectionStateMachine()
    private val scanned = ConcurrentHashMap<String, RingDevice>()
    private val mutableConnectionState = MutableStateFlow(RingConnectionState.DISCONNECTED)
    private val mutableConnectedDevice = MutableStateFlow<RingDevice?>(null)
    private val mutableBatteryInfo = MutableStateFlow<RingBatteryInfo?>(null)
    private val mutableDailySettings = MutableStateFlow(WearableDailySettings())
    private val mutableCapabilities = MutableStateFlow(HBandCapabilities())
    private val mutableLiveEcg = MutableStateFlow(RingEcgLiveState())
    private val statusListenerLock = Any()
    private var activeStatusListenerAddress: String? = null
    private var activeStatusListener: TrackedConnectStatusListener? = null
    @Volatile
    private var lastCustomSettingData: CustomSettingData? = null
    @Volatile
    private var lastNightTurnWristeData: NightTurnWristeData? = null
    @Volatile
    private var lastLongSeatData: LongSeatData? = null
    @Volatile
    private var lastSpo2AutoDetectData: AllSetData? = null
    @Volatile
    private var pwdNightTurnWristSupported: Boolean = false

    override val connectionState: StateFlow<RingConnectionState> = mutableConnectionState.asStateFlow()
    override val connectedDevice: StateFlow<RingDevice?> = mutableConnectedDevice.asStateFlow()
    override val batteryInfo: StateFlow<RingBatteryInfo?> = mutableBatteryInfo.asStateFlow()
    override val dailySettings: StateFlow<WearableDailySettings> = mutableDailySettings.asStateFlow()
    override val capabilities: StateFlow<HBandCapabilities> = mutableCapabilities.asStateFlow()
    override val liveEcg: StateFlow<RingEcgLiveState> = mutableLiveEcg.asStateFlow()
    override val transportConnected: Boolean
        get() = manager.isCurrentDeviceConnected && stateMachine.phase.value == HBandConnectionPhase.READY

    init {
        manager.init(appContext)
    }

    override suspend fun scan(): List<RingDevice> {
        if (!prepareBle()) return emptyList()
        stateMachine.startScan()
        publishState()
        val finished = CompletableDeferred<Unit>()
        val callback = object : SearchResponse {
            override fun onSearchStarted() = Unit
            override fun onDeviceFounded(device: SearchResult) {
                if (!runCatching { manager.isVPDevice(device.scanRecord) }.getOrDefault(false)) return
                val address = device.address?.takeIf(String::isNotBlank) ?: return
                val mapped = RingDevice(address, device.name?.takeIf(String::isNotBlank), device.rssi)
                scanned[mapped.address] = mapped
            }
            override fun onSearchStopped() { finished.complete(Unit) }
            override fun onSearchCanceled() { finished.complete(Unit) }
        }
        try {
            queue.execute(SCAN_TIMEOUT_MILLIS) {
                withContext(Dispatchers.Main.immediate) { manager.startScanDevice(callback) }
                finished.await()
            }
        } catch (error: Exception) {
            error.rethrowIfExternalCancellation()
            // A bounded scan returns candidates found before timeout.
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopScanDevice() }
            stateMachine.finishScan(manager.isCurrentDeviceConnected)
            publishState()
        }
        return scanned.values.sortedByDescending { it.rssi ?: Int.MIN_VALUE }.take(MAX_SCAN_RESULTS)
    }

    override suspend fun connect(device: RingDevice, profile: HBandUserProfile?): HBandConnectionInfo? {
        if (!prepareBle()) return null
        return try {
            queue.execute(CONNECT_TIMEOUT_MILLIS) { connectSerial(device, profile) }
        } catch (error: Exception) {
            resetAfterFailure()
            error.rethrowIfExternalCancellation()
            null
        }
    }

    private suspend fun connectSerial(device: RingDevice, profile: HBandUserProfile?): HBandConnectionInfo {
        unregisterConnectStatusListener()
        stateMachine.startConnect()
        stateMachine.waitForNotify()
        publishState()
        val notified = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main.immediate) {
            manager.connectDevice(
                device.address,
                object : IConnectResponse {
                    override fun connectState(code: Int, profile: BleGattProfile?, isOadModel: Boolean) {
                        handleVendorConnectionState(code, notified, completesNotify = false)
                    }
                },
                object : INotifyResponse {
                    override fun notifyState(code: Int) {
                        handleVendorConnectionState(code, notified, completesNotify = true)
                    }
                },
            )
        }
        check(notified.await()) { "HBand notify channel failed" }
        stateMachine.verifyPassword()
        publishState()

        val password = CompletableDeferred<PwdSnapshot>()
        val capabilityReports = HBandCapabilityReports()
        pwdNightTurnWristSupported = false
        withContext(Dispatchers.Main.immediate) {
            manager.confirmDevicePwd(
                writeResponse,
                passwordListener(password),
                capabilityListener(capabilityReports),
                socialListener,
                DEFAULT_DEVICE_PASSWORD,
                true,
            )
        }
        val pwd = password.await()
        check(pwd.success) { "HBand password confirmation failed" }
        stateMachine.readCapabilities()
        publishState()
        val reportedCapabilities = capabilityReports.awaitSettled()
        val vendorCapabilities = VpSpGetUtil.getVpSpVariInstance(appContext)
        val supported = reportedCapabilities.withOfficialAppMeasurementCapabilities(
            hrvFeature = vendorCapabilities.isSupportHRV,
            hrvAppDetect = vendorCapabilities.isSupportHrvAppDetect,
            metFeature = vendorCapabilities.isSupportMet,
            metAppDetect = vendorCapabilities.isSupportMetAppDetect,
        ).let { caps ->
            caps.copy(
                raiseToWake = caps.raiseToWake || pwd.nightTurnWristSupported || vendorCapabilities.isSupportNightturnSetting,
                sedentaryReminder = caps.sedentaryReminder || vendorCapabilities.isSupportLongseat,
                findDeviceByPhone = caps.findDeviceByPhone || vendorCapabilities.isSupportFindDeviceByPhone,
            )
        }
        pwdNightTurnWristSupported = pwd.nightTurnWristSupported
        debugLog {
            "capabilities hrvDirect=${supported.hrv} hrvHistory=${supported.hrvHistory} " +
                "stressDirect=${supported.stress} stressHistory=${supported.stressHistory} " +
                "metDirect=${supported.met} metHistory=${supported.metHistory} " +
                "miniCheckup=${supported.miniCheckup}"
        }
        if (profile != null) {
            stateMachine.syncProfile()
            publishState()
            syncPersonProfile(profile)
        }
        check(manager.isCurrentDeviceConnected) { "HBand device disconnected during initialization" }

        val statusListener = withContext(Dispatchers.Main.immediate) {
            registerConnectStatusListener(device.address)
        }
        check(!statusListener.disconnectedObserved.get() && manager.isCurrentDeviceConnected) {
            "HBand device disconnected during initialization"
        }

        mutableCapabilities.value = supported
        mutableConnectedDevice.value = device
        if (profile == null) stateMachine.guestReady() else stateMachine.ready()
        publishDailySettings()
        refreshBatterySafely()
        if (statusListener.disconnectedObserved.get() || !manager.isCurrentDeviceConnected) {
            markDisconnected("ble_status_disconnected")
            error("HBand device disconnected during initialization")
        }
        publishState()
        return HBandConnectionInfo(device, pwd.deviceNumber?.let { "device:$it" }, pwd.firmwareVersion, supported)
    }

    override suspend fun disconnect() {
        unregisterConnectStatusListener()
        try {
            queue.execute(COMMAND_TIMEOUT_MILLIS) {
                withContext(Dispatchers.Main.immediate) { manager.disconnectWatch(writeResponse) }
            }
        } catch (error: Exception) {
            if (error.isExternalCancellation()) {
                clearSessionState()
                stateMachine.disconnect()
                publishState()
                throw error
            }
        }
        clearSessionState()
        stateMachine.disconnect()
        publishState()
    }

    override suspend fun sync(
        metrics: Set<RingMetricType>,
        options: HBandSyncOptions,
    ): HBandPayload {
        if (!manager.isCurrentDeviceConnected) {
            markDisconnected("sync precondition")
            return HBandPayload()
        }
        if (stateMachine.phase.value != HBandConnectionPhase.READY) return HBandPayload()
        var accumulated = HBandPayload()
        return try {
            queue.execute(HISTORY_TIMEOUT_MILLIS) {
                stateMachine.startSync()
                publishState()
                val includeOrigin = options.includeOriginHistory && metrics.any { it in ORIGIN_HISTORY_METRICS }
                val stageCount = listOf(
                    RingMetricType.ECG in metrics,
                    RingMetricType.STEPS in metrics || RingMetricType.ACTIVITY in metrics,
                    RingMetricType.SLEEP in metrics,
                    includeOrigin,
                    metrics.any { it in DEVICE_MANUAL_HISTORY_METRICS },
                    RingMetricType.BODY_COMPOSITION in metrics,
                ).count { it }.coerceAtLeast(1)
                var completedStages = 0
                fun publishProgress(stageFraction: Float = 0f) {
                    val boundedFraction = stageFraction.coerceIn(0f, 1f)
                    val progress = 5 + (((completedStages + boundedFraction) / stageCount) * 90).toInt()
                    options.onProgress(progress.coerceIn(5, 95))
                }
                fun finishStage() {
                    completedStages++
                    publishProgress()
                }
                publishProgress()
                // ECG is attempted first because later vendor history reads can be long-running.
                if (RingMetricType.ECG in metrics) {
                    accumulated += optionalHistory { readEcgHistory() }
                    finishStage()
                }
                if (RingMetricType.STEPS in metrics || RingMetricType.ACTIVITY in metrics) {
                    accumulated += readDailySport()
                    finishStage()
                }
                if (RingMetricType.SLEEP in metrics) {
                    // Some HBand firmware returns origin data but omits sleep from readAllHealthData.
                    // Use the vendor's dedicated command and await completion before the next long read.
                    accumulated += readSleepHistory(options.historyDays) { publishProgress(it) }
                    finishStage()
                }
                if (includeOrigin) {
                    accumulated += readOriginHistory(metrics, options.historyDays) { publishProgress(it) }
                    finishStage()
                }
                if (metrics.any { it in DEVICE_MANUAL_HISTORY_METRICS }) {
                    accumulated += readManualMeasurementHistory(metrics) { publishProgress(it) }
                    finishStage()
                }
                if (RingMetricType.BODY_COMPOSITION in metrics) {
                    accumulated += optionalHistory { readBodyCompositionHistory() }
                    finishStage()
                }
                if (!manager.isCurrentDeviceConnected) {
                    markDisconnected("sync transport lost")
                    return@execute accumulated
                }
                refreshBatterySafely()
                if (!manager.isCurrentDeviceConnected) {
                    markDisconnected("sync transport lost")
                    return@execute accumulated
                }
                if (stateMachine.phase.value == HBandConnectionPhase.SYNCING) {
                    stateMachine.ready()
                }
                publishState()
                options.onProgress(100)
                accumulated
            }
        } catch (error: Exception) {
            if (error.isExternalCancellation()) {
                resetAfterFailure()
                throw error
            }
            if (manager.isCurrentDeviceConnected) {
                stateMachine.recoverReady()
                publishState()
            } else {
                markDisconnected("sync failed while transport was unavailable")
            }
            // Preserve completed reads when a later vendor command times out.
            accumulated
        }
    }

    override suspend fun measure(type: RingMetricType, allowHistoryFallback: Boolean): HBandPayload {
        val currentCapabilities = capabilities.value
        val route = currentCapabilities.measurementRoute(type, allowHistoryFallback)
        debugLog {
            "measure type=$type route=$route allowHistoryFallback=$allowHistoryFallback " +
                "direct=${currentCapabilities.supportsDirectMeasurement(type)} " +
                "miniCheckup=${currentCapabilities.miniCheckup}"
        }
        if (type !in MANUAL_METRICS || route == HBandMeasurementRoute.UNSUPPORTED) {
            return HBandPayload()
        }
        return try {
            queue.execute(MEASUREMENT_TIMEOUT_MILLIS) {
                stateMachine.startSync()
                publishState()
                try {
                    when (route) {
                        HBandMeasurementRoute.DIRECT -> when (type) {
                            RingMetricType.HEART_RATE -> measureHeartRate()
                            RingMetricType.BLOOD_OXYGEN -> measureBloodOxygen()
                            RingMetricType.HRV -> measureHrv()
                            RingMetricType.BLOOD_PRESSURE -> measureBloodPressure()
                            RingMetricType.BLOOD_GLUCOSE -> measureBloodGlucose()
                            RingMetricType.TEMPERATURE -> measureTemperature()
                            RingMetricType.STRESS -> measureStress()
                            RingMetricType.MET -> measureMet()
                            RingMetricType.ECG -> measureEcg()
                            RingMetricType.BLOOD_COMPONENT -> measureBloodComponent()
                            RingMetricType.BODY_COMPOSITION -> measureBodyComposition()
                            else -> HBandPayload()
                        }
                        HBandMeasurementRoute.MINI_CHECKUP -> measureMiniCheckup(type)
                        HBandMeasurementRoute.HISTORY -> readManualMeasurementHistory(setOf(type))
                        HBandMeasurementRoute.UNSUPPORTED -> HBandPayload()
                    }
                } finally {
                    if (manager.isCurrentDeviceConnected &&
                        stateMachine.phase.value == HBandConnectionPhase.SYNCING
                    ) {
                        stateMachine.ready()
                    } else if (!manager.isCurrentDeviceConnected) {
                        markDisconnected("measurement transport lost")
                    }
                    publishState()
                }
            }
        } catch (error: Exception) {
            if (error.isExternalCancellation()) {
                resetAfterFailure()
                throw error
            }
            if (manager.isCurrentDeviceConnected) {
                stateMachine.recoverReady()
                publishState()
            } else {
                markDisconnected("measurement failed while transport was unavailable")
            }
            HBandPayload()
        }
    }

    override suspend fun setBloodGlucoseCalibration(config: BloodGlucoseCalibration): Boolean {
        if (!manager.isCurrentDeviceConnected || !config.referenceValue.isFinite() || config.referenceValue <= 0.0) return false
        if (!capabilities.value.bloodGlucoseCalibration) return false
        return runCatching {
            queue.execute(COMMAND_TIMEOUT_MILLIS) {
                val result = CompletableDeferred<Boolean>()
                val listener = object : IBloodGlucoseChangeListener {
                    override fun onDetectError(operation: Int, status: EBloodGlucoseStatus) = Unit
                    override fun onBloodGlucoseDetect(progress: Int, value: Float, risk: EBloodGlucoseRiskLevel) = Unit
                    override fun onBloodGlucoseStopDetect() = Unit
                    override fun onBloodGlucoseAdjustingSettingSuccess(enabled: Boolean, value: Float) {
                        result.complete(enabled == config.enabled)
                    }
                    override fun onBloodGlucoseAdjustingSettingFailed() { result.complete(false) }
                    override fun onBloodGlucoseAdjustingReadSuccess(enabled: Boolean, value: Float) = Unit
                    override fun onBloodGlucoseAdjustingReadFailed() = Unit
                    override fun onBGMultipleAdjustingReadSuccess(
                        enabled: Boolean,
                        breakfast: MealInfo,
                        lunch: MealInfo,
                        dinner: MealInfo,
                    ) = Unit
                    override fun onBGMultipleAdjustingReadFailed() = Unit
                    override fun onBGMultipleAdjustingSettingSuccess() = Unit
                    override fun onBGMultipleAdjustingSettingFailed() = Unit
                }
                withContext(Dispatchers.Main.immediate) {
                    manager.setBloodGlucoseAdjustingData(
                        config.referenceValue.toFloat(),
                        config.enabled,
                        writeResponse,
                        listener,
                    )
                }
                result.await()
            }
        }.getOrDefault(false)
    }

    override suspend fun setMenstrualCycle(config: MenstrualCycleConfig): Boolean {
        if (!manager.isCurrentDeviceConnected || !capabilities.value.womensHealth) return false
        if (config.periodLengthDays !in 4..28 || config.cycleLengthDays < config.periodLengthDays || config.lastPeriodStartAt <= 0L) return false
        return runCatching {
            queue.execute(COMMAND_TIMEOUT_MILLIS) {
                val result = CompletableDeferred<Boolean>()
                val setting = WomenSetting(
                    EWomenStatus.MENES,
                    config.periodLengthDays,
                    config.cycleLengthDays,
                    TimeData(config.lastPeriodStartAt),
                )
                withContext(Dispatchers.Main.immediate) {
                    manager.settingWomenState(
                        writeResponse,
                        IWomenDataListener { data ->
                            when (data.oprateStatus) {
                                EWomenOprateStatus.SETTING_SUCCESS -> result.complete(true)
                                EWomenOprateStatus.SETTING_FAIL -> result.complete(false)
                                else -> Unit
                            }
                        },
                        setting,
                    )
                }
                result.await()
            }
        }.getOrDefault(false)
    }

    override suspend fun refreshDailySettings(): WearableDailySettings {
        if (!manager.isCurrentDeviceConnected) {
            clearSessionState()
            stateMachine.disconnect()
            publishState()
            return WearableDailySettings()
        }
        publishDailySettings(isLoading = true)
        return try {
            queue.execute(DAILY_SETTINGS_REFRESH_TIMEOUT_MILLIS) {
                if (!manager.isCurrentDeviceConnected) return@execute WearableDailySettings()
                readCustomSettingSafely()
                if (manager.isCurrentDeviceConnected) readNightTurnWristeSafely()
                if (manager.isCurrentDeviceConnected) readLongSeatSafely()
                if (manager.isCurrentDeviceConnected) readSpo2AutoDetectSafely()
                publishDailySettings(isLoading = false)
                mutableDailySettings.value
            }
        } catch (error: Exception) {
            error.rethrowIfExternalCancellation()
            publishDailySettings(isLoading = false)
            mutableDailySettings.value
        } finally {
            if (mutableDailySettings.value.isLoading) {
                publishDailySettings(isLoading = false)
            }
        }
    }

    override suspend fun setDailySetting(toggle: WearableDailySettingToggle, enabled: Boolean): Boolean {
        if (!manager.isCurrentDeviceConnected) {
            markDisconnected("daily setting precondition")
            return false
        }
        return try {
            queue.execute(COMMAND_TIMEOUT_MILLIS) {
                when (toggle) {
                    WearableDailySettingToggle.AUTO_HEART_RATE,
                    WearableDailySettingToggle.AUTO_BLOOD_PRESSURE,
                    WearableDailySettingToggle.TIME_FORMAT_24H,
                    -> updateCustomDailySetting(toggle, enabled)
                    WearableDailySettingToggle.AUTO_BLOOD_OXYGEN -> updateSpo2AutoDetect(enabled)
                    WearableDailySettingToggle.RAISE_TO_WAKE -> updateNightTurnWriste(enabled)
                    WearableDailySettingToggle.SEDENTARY_REMINDER -> updateLongSeat(enabled)
                }
            }
        } catch (error: Exception) {
            error.rethrowIfExternalCancellation()
            if (!manager.isCurrentDeviceConnected) {
                markDisconnected("daily setting failed while transport was unavailable")
            }
            false
        }
    }

    override suspend fun findWearableDevice(): Boolean {
        if (!manager.isCurrentDeviceConnected) {
            markDisconnected("find device precondition")
            return false
        }
        val vendorCaps = VpSpGetUtil.getVpSpVariInstance(appContext)
        if (!capabilities.value.findDeviceByPhone || !vendorCaps.isSupportFindDeviceByPhone) {
            return false
        }
        return try {
            queue.execute(COMMAND_TIMEOUT_MILLIS) {
                val result = CompletableDeferred<Boolean>()
                val listener = object : IFindDevicelistener {
                    override fun unSupportFindDeviceByPhone() { result.complete(false) }
                    override fun findedDevice() { result.complete(true) }
                    override fun unFindDevice() { result.complete(false) }
                    override fun findingDevice() { result.complete(true) }
                }
                withContext(Dispatchers.Main.immediate) {
                    manager.startFindDeviceByPhone(failFastWriteResponse(result, false), listener)
                }
                withTimeoutOrNull(UNIT_READ_TIMEOUT_MILLIS) { result.await() } ?: false
            }
        } catch (error: Exception) {
            error.rethrowIfExternalCancellation()
            if (!manager.isCurrentDeviceConnected) {
                markDisconnected("find device failed while transport was unavailable")
            }
            false
        }
    }

    private suspend fun measureHeartRate(): HBandPayload {
        val result = CompletableDeferred<HBandMetricSample>()
        val listener = IHeartDataListener { data: HeartData ->
            if (data.heartStatus == EHeartStatus.STATE_HEART_NORMAL && data.data > 0) {
                result.complete(HBandMetricSample(RingMetricType.HEART_RATE, clock(), data.data.toDouble(), "bpm"))
            }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectHeart(writeResponse, listener) }
        return try {
            HBandPayload(measurements = listOf(result.await()))
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectHeart(writeResponse) }
        }
    }

    private suspend fun measureBloodOxygen(): HBandPayload {
        val result = CompletableDeferred<HBandMetricSample?>()
        val listener = ISpo2hDataListener { data ->
            val value = data?.value ?: return@ISpo2hDataListener
            if (value in MIN_VALID_SPO2..MAX_VALID_SPO2) {
                result.complete(HBandMetricSample(RingMetricType.BLOOD_OXYGEN, clock(), value.toDouble(), "%"))
            }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectSPO2H(writeResponse, listener) }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectSPO2H(writeResponse, listener) }
        }
    }

    private suspend fun measureHrv(): HBandPayload {
        val result = CompletableDeferred<HBandMetricSample?>()
        val startResponse = BleWriteResponse { code ->
            if (code != Code.REQUEST_SUCCESS) result.complete(null)
        }
        val listener = object : IHrvDetectListener {
            override fun onHrvDetect(hrv: Int) {
                if (hrv > 0) result.complete(HBandMetricSample(RingMetricType.HRV, clock(), hrv.toDouble(), "ms"))
            }

            override fun onDetectFailed(detectState: HrvDetectState) {
                if (detectState != HrvDetectState.PROGRESS) result.complete(null)
            }

            override fun onDetectStop() {
                result.complete(null)
            }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectHrv(startResponse, listener) }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectHrv(sdkWriteResponse, listener) }
        }
    }

    private suspend fun measureBloodPressure(): HBandPayload {
        val result = CompletableDeferred<HBandMetricSample?>()
        val listener = IBPDetectDataListener { data ->
            when (data.status) {
                EBPDetectStatus.STATE_BP_NORMAL -> {
                    if (validBloodPressure(data.highPressure, data.lowPressure)) {
                        result.complete(
                            HBandMetricSample(
                                RingMetricType.BLOOD_PRESSURE,
                                clock(),
                                data.highPressure.toDouble(),
                                "mmHg",
                                data.lowPressure.toDouble(),
                            ),
                        )
                    }
                }
                EBPDetectStatus.STATE_BP_BUSY,
                EBPDetectStatus.STATE_BP_LOW_BATTERY,
                EBPDetectStatus.STATE_BP_CHARGING,
                EBPDetectStatus.STATE_BP_WEAR_OFF,
                -> result.complete(null)
                null -> Unit
            }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.startDetectBP(writeResponse, listener, EBPDetectModel.DETECT_MODEL_PUBLIC)
        }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) {
                manager.stopDetectBP(writeResponse, EBPDetectModel.DETECT_MODEL_PUBLIC)
            }
        }
    }

    private suspend fun measureBloodGlucose(): HBandPayload {
        val unit = readBloodGlucoseUnit()
        val result = CompletableDeferred<HBandMetricSample?>()
        val listener = object : IBloodGlucoseChangeListener {
            override fun onDetectError(operation: Int, status: EBloodGlucoseStatus) {
                result.complete(null)
            }

            override fun onBloodGlucoseDetect(
                progress: Int,
                value: Float,
                risk: EBloodGlucoseRiskLevel,
            ) {
                if (progress >= MEASUREMENT_COMPLETE_PROGRESS && value.isFinite() && value > 0f) {
                    result.complete(
                        HBandMetricSample(
                            RingMetricType.BLOOD_GLUCOSE,
                            clock(),
                            value.toDouble(),
                            unit,
                        ),
                    )
                }
            }

            override fun onBloodGlucoseStopDetect() { result.complete(null) }
            override fun onBloodGlucoseAdjustingSettingSuccess(enabled: Boolean, value: Float) = Unit
            override fun onBloodGlucoseAdjustingSettingFailed() = Unit
            override fun onBloodGlucoseAdjustingReadSuccess(enabled: Boolean, value: Float) = Unit
            override fun onBloodGlucoseAdjustingReadFailed() = Unit
            override fun onBGMultipleAdjustingReadSuccess(
                enabled: Boolean,
                breakfast: MealInfo,
                lunch: MealInfo,
                dinner: MealInfo,
            ) = Unit
            override fun onBGMultipleAdjustingReadFailed() = Unit
            override fun onBGMultipleAdjustingSettingSuccess() = Unit
            override fun onBGMultipleAdjustingSettingFailed() = Unit
        }
        withContext(Dispatchers.Main.immediate) { manager.startBloodGlucoseDetect(writeResponse, listener) }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopBloodGlucoseDetect(writeResponse, listener) }
        }
    }

    private suspend fun measureTemperature(): HBandPayload {
        val reportsFahrenheit = readTemperatureUnit() == ETemperatureUnit.FAHRENHEIT
        val result = CompletableDeferred<HBandMetricSample?>()
        val listener = ITemptureDetectDataListener { data ->
            val celsius = data?.tempture?.takeIf(Float::isFinite)?.let { value ->
                if (reportsFahrenheit) (value - 32f) * 5f / 9f else value
            }
            if (
                data?.deviceState == TEMPERATURE_DEVICE_READY &&
                data.progress >= MEASUREMENT_COMPLETE_PROGRESS &&
                celsius != null &&
                celsius in MIN_BODY_TEMPERATURE_C..MAX_BODY_TEMPERATURE_C
            ) {
                result.complete(HBandMetricSample(RingMetricType.TEMPERATURE, clock(), celsius.toDouble(), "°C"))
            } else if (data?.deviceState != null && data.deviceState != TEMPERATURE_DEVICE_READY) {
                result.complete(null)
            }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectTempture(writeResponse, listener) }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectTempture(writeResponse, listener) }
        }
    }

    private suspend fun measureStress(): HBandPayload {
        val result = CompletableDeferred<HBandMetricSample?>()
        val listener = object : IPressureDetectListener {
            override fun onDetecting(progress: Int) = Unit
            override fun onDetectSuccess(pressure: Int) {
                result.complete(
                    pressure.takeIf { it in MIN_STRESS_SCORE..MAX_STRESS_SCORE }?.let {
                        HBandMetricSample(RingMetricType.STRESS, clock(), it.toDouble(), "score")
                    },
                )
            }
            override fun onDetectFailed(detectState: com.veepoo.protocol.model.enums.PressureDetectState) {
                result.complete(null)
            }
            override fun onDetectStop() { result.complete(null) }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectPressure(sdkWriteResponse, listener) }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectPressure(sdkWriteResponse) }
        }
    }

    private suspend fun measureMet(): HBandPayload {
        val result = CompletableDeferred<HBandMetricSample?>()
        val startResponse = BleWriteResponse { code ->
            if (code != Code.REQUEST_SUCCESS) result.complete(null)
        }
        val listener = object : IMetDetectListener {
            override fun onMetDetect(progress: Int, met: Float) {
                if (progress >= MEASUREMENT_COMPLETE_PROGRESS && met.isFinite() && met > 0f) {
                    result.complete(HBandMetricSample(RingMetricType.MET, clock(), met.toDouble(), "MET"))
                }
            }
            override fun onDetectFailed(detectState: MetDetectState) {
                if (detectState != MetDetectState.PROGRESS) result.complete(null)
            }
            override fun onDetectStop() { result.complete(null) }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectMet(startResponse, listener) }
        return try {
            result.await()?.let { HBandPayload(measurements = listOf(it)) } ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectMet(sdkWriteResponse) }
        }
    }

    private suspend fun measureEcg(): HBandPayload {
        val result = CompletableDeferred<HBandEcgRecord?>()
        val callbackSamples = mutableListOf<Float>()
        var reportedFrequency: Int? = null
        var reportedDrawFrequency: Int? = null
        var observedHasSamples = false
        var observedCalibrated = false
        var contactStatus = RingEcgContactStatus.UNKNOWN
        val measurementStartedAt = clock()
        val ecgType = runCatching { VpSpGetUtil.getVpSpVariInstance(appContext).ecgType }
            .getOrDefault(UNKNOWN_ECG_TYPE)

        fun appendSamples(values: IntArray?, powers: IntArray?) {
            val converted = convertEcgSamples(values, powers, ecgType)
            if (converted.samples.isEmpty()) return
            observedCalibrated = if (observedHasSamples) {
                observedCalibrated && converted.isCalibrated
            } else {
                converted.isCalibrated
            }
            observedHasSamples = true
            synchronized(callbackSamples) {
                val remaining = (MAX_ECG_SAMPLES - callbackSamples.size).coerceAtLeast(0)
                converted.samples.take(remaining).forEach(callbackSamples::add)
                mutableLiveEcg.value = mutableLiveEcg.value.copy(
                    phase = RingEcgMeasurementPhase.MEASURING,
                    samplesMv = callbackSamples.takeLast(MAX_LIVE_ECG_SAMPLES).toFloatArray(),
                    isCalibrated = observedCalibrated,
                )
            }
        }

        fun completeCapture(
            measuredAt: Long?,
            frequency: Int?,
            drawFrequency: Int?,
            durationSeconds: Int?,
            lead: RingEcgLead,
            averageHeartRate: Int?,
            preferredSamples: IntArray?,
            preferredPowers: IntArray?,
            fallbackSamples: IntArray?,
        ) {
            if (result.isCompleted) return
            val preferred = convertEcgSamples(preferredSamples, preferredPowers, ecgType)
            val fallback = convertEcgSamples(fallbackSamples, preferredPowers, ecgType)
            val observed = synchronized(callbackSamples) { callbackSamples.toFloatArray() }
            val samples = preferred.samples.takeIf { it.isNotEmpty() }
                ?: fallback.samples.takeIf { it.isNotEmpty() }
                ?: observed
            val isCalibrated = when {
                preferred.samples.isNotEmpty() -> preferred.isCalibrated
                fallback.samples.isNotEmpty() -> fallback.isCalibrated
                else -> observedCalibrated
            }
            val validAverageHeartRate = averageHeartRate?.takeIf { it > 0 }
            if (samples.isEmpty() && validAverageHeartRate == null) return
            val validFrequency = frequency?.takeIf { it > 0 } ?: reportedFrequency
            val computedDuration = durationSeconds?.takeIf { it > 0 }
                ?: validFrequency?.takeIf { it > 0 }?.let { samples.size / it }?.takeIf { it > 0 }
            result.complete(
                HBandEcgRecord(
                    measuredAt = measuredAt?.takeIf { it > 0 } ?: clock(),
                    sampleRateHz = validFrequency,
                    drawFrequencyHz = drawFrequency?.takeIf { it > 0 } ?: reportedDrawFrequency,
                    durationSeconds = computedDuration,
                    lead = lead,
                    ecgType = ecgType.takeIf { it >= 0 },
                    samplesMv = samples.copyOf(MAX_ECG_SAMPLES.coerceAtMost(samples.size)),
                    averageHeartRate = validAverageHeartRate,
                    contactStatus = contactStatus,
                    calibrationType = HBAND_MV_CALIBRATION.takeIf { isCalibrated },
                ),
            )
            mutableLiveEcg.value = mutableLiveEcg.value.copy(
                phase = RingEcgMeasurementPhase.COMPLETE,
                sampleRateHz = validFrequency,
                drawFrequencyHz = drawFrequency?.takeIf { it > 0 } ?: reportedDrawFrequency,
                lead = lead,
                samplesMv = samples.takeLast(MAX_LIVE_ECG_SAMPLES).toFloatArray(),
                averageHeartRate = validAverageHeartRate,
                progress = MEASUREMENT_COMPLETE_PROGRESS,
                contactStatus = contactStatus,
                isCalibrated = isCalibrated,
                message = "ECG 测量完成，波形已保存到本机",
            )
        }

        val listener = object : IECGDetectListener {
            override fun onEcgDetectInfoChange(data: EcgDetectInfo?) {
                reportedFrequency = data?.frequency?.takeIf { it > 0 }
                reportedDrawFrequency = data?.drawFrequency?.takeIf { it > 0 }
                mutableLiveEcg.value = mutableLiveEcg.value.copy(
                    phase = RingEcgMeasurementPhase.MEASURING,
                    sampleRateHz = reportedFrequency,
                    drawFrequencyHz = reportedDrawFrequency,
                )
            }

            override fun onEcgDetectStateChange(data: EcgDetectState?) {
                if (data == null) return
                contactStatus = when (data.wear) {
                    ECG_WEAR_PASSED -> RingEcgContactStatus.GOOD
                    ECG_WEAR_FAILED -> RingEcgContactStatus.POOR
                    else -> contactStatus
                }
                mutableLiveEcg.value = mutableLiveEcg.value.copy(
                    phase = RingEcgMeasurementPhase.MEASURING,
                    currentHeartRate = data.hr1.takeIf { it > 0 },
                    averageHeartRate = data.hr2.takeIf { it > 0 },
                    progress = data.progress.coerceIn(0, MEASUREMENT_COMPLETE_PROGRESS),
                    contactStatus = contactStatus,
                    message = if (contactStatus == RingEcgContactStatus.POOR) {
                        "电极接触不良，请保持佩戴稳定并按设备提示触摸电极"
                    } else {
                        "正在采集单导联 ECG"
                    },
                )
                when {
                    data.dataType == ECG_NORMAL_END_DATA_TYPE || data.deviceState == EDeviceStatus.FINISH -> {
                        completeCapture(
                            measurementStartedAt,
                            reportedFrequency,
                            reportedDrawFrequency,
                            null,
                            RingEcgLead.UNKNOWN,
                            data.hr2,
                            null,
                            null,
                            null,
                        )
                    }
                    data.dataType == ECG_FAILURE_DATA_TYPE || data.deviceState in ECG_TERMINAL_FAILURE_STATES -> {
                        mutableLiveEcg.value = mutableLiveEcg.value.copy(
                            phase = RingEcgMeasurementPhase.FAILED,
                            contactStatus = contactStatus,
                            message = if (contactStatus == RingEcgContactStatus.POOR) {
                                "电极接触不良，ECG 测量已停止"
                            } else {
                                "ECG 测量未完成，请确认设备空闲且佩戴稳定"
                            },
                        )
                        result.complete(null)
                    }
                }
            }

            override fun onEcgDetectResultChange(data: EcgDetectResult?) {
                if (data?.isSuccess != true) return
                completeCapture(
                    data.timeBean?.toEpochMillis(),
                    data.frequency,
                    data.drawfrequency,
                    data.duration,
                    RingEcgLead.UNKNOWN,
                    data.aveHeart,
                    data.filterSignals,
                    data.powers,
                    data.originSign,
                )
            }

            override fun onEcgDetectDiagnosisChange(data: EcgDiagnosis?) {
                if (data?.isSuccess != true) return
                completeCapture(
                    data.timeBean?.toEpochMillis(),
                    data.frequency,
                    data.drawfrequency,
                    data.duration,
                    data.leadOffType.toRingEcgLead(),
                    data.heartRate,
                    data.filterSignals,
                    data.powers,
                    null,
                )
            }

            override fun onEcgADCChange(data: IntArray?, powers: IntArray?) {
                appendSamples(data, powers)
            }
        }

        mutableLiveEcg.value = RingEcgLiveState(
            phase = RingEcgMeasurementPhase.PREPARING,
            startedAt = measurementStartedAt,
            message = "请保持设备佩戴稳定并按设备提示触摸电极",
        )
        var started = false
        return try {
            withContext(Dispatchers.Main.immediate) { manager.startDetectECG(sdkWriteResponse, true, listener) }
            started = true
            val capture = result.await() ?: return HBandPayload()
            val summary = capture.averageHeartRate?.let {
                HBandMetricSample(RingMetricType.ECG, capture.measuredAt, it.toDouble(), "bpm")
            }
            HBandPayload(
                measurements = summary?.let(::listOf).orEmpty(),
                ecgRecords = listOf(capture),
            )
        } catch (error: Throwable) {
            mutableLiveEcg.value = mutableLiveEcg.value.copy(
                phase = RingEcgMeasurementPhase.FAILED,
                message = "ECG 测量启动失败，请重新连接设备后重试",
            )
            throw error
        } finally {
            if (started) {
                withContext(Dispatchers.Main.immediate) {
                    manager.stopDetectECG(sdkWriteResponse, true, listener)
                }
            }
        }
    }

    private suspend fun measureMiniCheckup(type: RingMetricType): HBandPayload {
        val result = CompletableDeferred<HBandPayload>()
        val listener = object : IMiniCheckupOptListener {
            override fun onMiniCheckupTestProgress(progress: Int) = Unit
            override fun onMiniCheckupStopSuccess() {
                debugLog { "miniCheckup type=$type stoppedWithoutResult" }
                result.complete(HBandPayload())
            }
            override fun onMiniCheckupTestFailed(errorCode: EMiniCheckupTestErrorCode) {
                debugLog { "miniCheckup type=$type failed=$errorCode" }
                result.complete(HBandPayload())
            }
            override fun onMiniCheckupSuccess(testResultData: MiniCheckupResultData) {
                debugLog {
                    "miniCheckup type=$type success hasHrv=${testResultData.hrv > 0} " +
                        "hasStress=${testResultData.stress in MIN_STRESS_SCORE..MAX_STRESS_SCORE}"
                }
                result.complete(
                    hBandMiniCheckupPayload(type, clock(), testResultData.hrv, testResultData.stress),
                )
            }
            override fun onMiniCheckupDetailTestSuccess(miniCheckupDetailData: MiniCheckupDetailData) {
                debugLog {
                    "miniCheckupDetail type=$type success hasHrv=${miniCheckupDetailData.hrv > 0} " +
                        "hasStress=${miniCheckupDetailData.stress in MIN_STRESS_SCORE..MAX_STRESS_SCORE}"
                }
                result.complete(
                    hBandMiniCheckupPayload(
                        type,
                        clock(),
                        miniCheckupDetailData.hrv,
                        miniCheckupDetailData.stress,
                    ),
                )
            }
        }
        withContext(Dispatchers.Main.immediate) { manager.startMiniCheckup(sdkWriteResponse, listener) }
        return try {
            result.await()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopMiniCheckup(sdkWriteResponse, listener) }
        }
    }

    private suspend fun measureBloodComponent(): HBandPayload {
        val units = readBloodComponentUnits()
        val result = CompletableDeferred<BloodComponent?>()
        val listener = object : IBloodComponentDetectListener {
            override fun onDetectFailed(errorState: com.veepoo.protocol.model.enums.EBloodComponentDetectState) {
                result.complete(null)
            }

            override fun onDetecting(progress: Int, bloodComponent: BloodComponent) = Unit

            override fun onDetectStop() {
                result.complete(null)
            }

            override fun onDetectComplete(bloodComponent: BloodComponent) {
                result.complete(bloodComponent)
            }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.startDetectBloodComponent(sdkWriteResponse, false, listener)
        }
        return try {
            result.await()?.toPayload(clock(), units) ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectBloodComponent(sdkWriteResponse) }
        }
    }

    private suspend fun measureBodyComposition(): HBandPayload {
        val result = CompletableDeferred<BodyComponent?>()
        var consecutiveLeadDrops = 0
        val listener = object : IBodyComponentDetectListener {
            override fun onDetecting(progress: Int, leadState: Int) {
                consecutiveLeadDrops = if (leadState == BODY_LEAD_DROPPED) consecutiveLeadDrops + 1 else 0
                if (consecutiveLeadDrops >= MAX_CONSECUTIVE_LEAD_DROPS) result.complete(null)
            }

            override fun onDetectSuccess(bodyComponent: BodyComponent) {
                result.complete(bodyComponent)
            }

            override fun onDetectFailed(detectState: com.veepoo.protocol.model.enums.DetectState) {
                result.complete(null)
            }

            override fun onDetectStop() {
                result.complete(null)
            }
        }
        withContext(Dispatchers.Main.immediate) { manager.startDetectBodyComponent(sdkWriteResponse, listener) }
        return try {
            result.await()?.toPayload(clock()) ?: HBandPayload()
        } finally {
            withContext(Dispatchers.Main.immediate) { manager.stopDetectBodyComponent(sdkWriteResponse) }
        }
    }

    private suspend fun readBloodComponentUnits(): BloodComponentUnits {
        val setting = lastCustomSettingData ?: readCustomSettingSnapshot(UNIT_READ_TIMEOUT_MILLIS)
            ?: return BloodComponentUnits()
        return BloodComponentUnits(
            uricAcid = when (setting.uricAcidUnit) {
                EUricAcidUnit.umol_L -> "µmol/L"
                EUricAcidUnit.mg_dl -> "mg/dL"
                else -> ""
            },
            bloodFat = when (setting.bloodFatUnit) {
                EBloodFatUnit.mmol_L -> "mmol/L"
                EBloodFatUnit.mg_dl -> "mg/dL"
                else -> ""
            },
        )
    }

    private suspend fun readBloodGlucoseUnit(): String {
        val setting = lastCustomSettingData ?: readCustomSettingSnapshot(UNIT_READ_TIMEOUT_MILLIS)
        return when (setting?.bloodGlucoseUnit) {
            EBloodGlucoseUnit.mmol_L -> "mmol/L"
            EBloodGlucoseUnit.mg_dl -> "mg/dL"
            else -> ""
        }
    }

    private suspend fun readTemperatureUnit(): ETemperatureUnit =
        (lastCustomSettingData ?: readCustomSettingSnapshot(UNIT_READ_TIMEOUT_MILLIS))
            ?.temperatureUnit
            ?: ETemperatureUnit.CELSIUS

    private suspend fun readCustomSettingSafely() {
        try {
            readCustomSettingSnapshot(DAILY_SETTING_READ_TIMEOUT_MILLIS)
        } catch (error: Throwable) {
            error.rethrowIfExternalCancellation()
            debugLog { "custom setting read skipped type=${error::class.java.simpleName}" }
        }
    }

    private suspend fun readCustomSettingSnapshot(timeoutMillis: Long): CustomSettingData? {
        if (!manager.isCurrentDeviceConnected) return null
        val page0 = CompletableDeferred<CustomSettingData?>()
        val page1 = CompletableDeferred<CustomSettingData?>()
        val listener = ICustomSettingDataListener { data ->
            if (data == null || data.status == ECustomStatus.FAIL) {
                page0.complete(null)
                page1.complete(null)
                return@ICustomSettingDataListener
            }
            if (data.index == 1) {
                page0.complete(data)
                page1.complete(data)
            } else {
                page0.complete(data)
            }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.readCustomSetting(failFastWriteResponse(page0, null), listener)
        }
        val first = withTimeoutOrNull(timeoutMillis) { page0.await() } ?: return null
        val resolved = if (first.index == 1) {
            first
        } else {
            withTimeoutOrNull(CUSTOM_SETTING_SECOND_PAGE_SETTLE_MILLIS) { page1.await() } ?: first
        }
        lastCustomSettingData = resolved
        return resolved
    }

    private suspend fun readNightTurnWristeSafely() {
        if (!manager.isCurrentDeviceConnected) return
        if (!capabilities.value.raiseToWake && !pwdNightTurnWristSupported) return
        try {
            val result = CompletableDeferred<NightTurnWristeData?>()
            val listener = INightTurnWristeDataListener { data ->
                if (data == null || data.oprateStauts != ENightTurnWristeStatus.SUCCESS) {
                    result.complete(null)
                } else {
                    result.complete(data)
                }
            }
            withContext(Dispatchers.Main.immediate) {
                manager.readNightTurnWriste(failFastWriteResponse(result, null), listener)
            }
            withTimeoutOrNull(DAILY_SETTING_READ_TIMEOUT_MILLIS) { result.await() }?.let { data ->
                lastNightTurnWristeData = data
            }
        } catch (error: Throwable) {
            error.rethrowIfExternalCancellation()
            debugLog { "night turn wrist read skipped type=${error::class.java.simpleName}" }
        }
    }

    private suspend fun readLongSeatSafely() {
        if (!manager.isCurrentDeviceConnected) return
        val vendorCaps = VpSpGetUtil.getVpSpVariInstance(appContext)
        if (!capabilities.value.sedentaryReminder || !vendorCaps.isSupportLongseat) return
        try {
            val result = CompletableDeferred<LongSeatData?>()
            val listener = ILongSeatDataListener { data ->
                when (data?.status) {
                    ELongSeatStatus.READ_SUCCESS,
                    ELongSeatStatus.OPEN_SUCCESS,
                    ELongSeatStatus.CLOSE_SUCCESS,
                    -> result.complete(data)
                    else -> result.complete(null)
                }
            }
            withContext(Dispatchers.Main.immediate) {
                manager.readLongSeat(failFastWriteResponse(result, null), listener)
            }
            withTimeoutOrNull(DAILY_SETTING_READ_TIMEOUT_MILLIS) { result.await() }?.let { data ->
                lastLongSeatData = data
            }
        } catch (error: Throwable) {
            error.rethrowIfExternalCancellation()
            debugLog { "long seat read skipped type=${error::class.java.simpleName}" }
        }
    }

    private suspend fun readSpo2AutoDetectSafely() {
        if (!manager.isCurrentDeviceConnected || !capabilities.value.bloodOxygen) return
        try {
            val result = CompletableDeferred<AllSetData?>()
            val listener = IAllSetDataListener { data ->
                if (data?.oprateResult == EAllSetStatus.READ_SUCCESS) {
                    result.complete(data)
                } else {
                    result.complete(null)
                }
            }
            withContext(Dispatchers.Main.immediate) {
                manager.readSpo2hAutoDetect(failFastWriteResponse(result, null), listener)
            }
            withTimeoutOrNull(SPO2_AUTO_DETECT_PROBE_TIMEOUT_MILLIS) { result.await() }?.let { data ->
                lastSpo2AutoDetectData = data
            }
        } catch (error: Throwable) {
            error.rethrowIfExternalCancellation()
            debugLog { "spo2 auto detect read skipped type=${error::class.java.simpleName}" }
        }
    }

    private suspend fun updateCustomDailySetting(
        toggle: WearableDailySettingToggle,
        enabled: Boolean,
    ): Boolean {
        val current = lastCustomSettingData ?: readCustomSettingSnapshot(UNIT_READ_TIMEOUT_MILLIS) ?: return false
        val supported = when (toggle) {
            WearableDailySettingToggle.AUTO_HEART_RATE -> current.autoHeartDetect.hasFunction()
            WearableDailySettingToggle.AUTO_BLOOD_PRESSURE -> current.autoBpDetect.hasFunction()
            WearableDailySettingToggle.TIME_FORMAT_24H -> true
            else -> false
        }
        if (!supported) return false

        val nextSetting = CustomSetting(current).apply {
            when (toggle) {
                WearableDailySettingToggle.AUTO_HEART_RATE -> setOpenAutoHeartDetect(enabled)
                WearableDailySettingToggle.AUTO_BLOOD_PRESSURE -> setOpenAutoBpDetect(enabled)
                WearableDailySettingToggle.TIME_FORMAT_24H -> setIs24Hour(enabled)
                else -> Unit
            }
        }
        val expectSecondPage = current.index == 1
        val page0 = CompletableDeferred<CustomSettingData?>()
        val page1 = CompletableDeferred<CustomSettingData?>()
        val listener = ICustomSettingDataListener { data ->
            if (data == null || data.status == ECustomStatus.FAIL) {
                page0.complete(null)
                page1.complete(null)
                return@ICustomSettingDataListener
            }
            if (data.status == ECustomStatus.SETTING_SUCCESS) {
                if (data.index == 1) {
                    page0.complete(data)
                    page1.complete(data)
                } else {
                    page0.complete(data)
                }
            }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.changeCustomSetting(failFastWriteResponse(page0, null), listener, nextSetting)
        }
        val first = withTimeoutOrNull(UNIT_READ_TIMEOUT_MILLIS) { page0.await() } ?: return false
        val resolved = if (first.index == 1 || !expectSecondPage) {
            first
        } else {
            withTimeoutOrNull(CUSTOM_SETTING_SECOND_PAGE_SETTLE_MILLIS) { page1.await() } ?: first
        }
        lastCustomSettingData = resolved
        publishDailySettings()
        return true
    }

    private suspend fun updateNightTurnWriste(enabled: Boolean): Boolean {
        if (!capabilities.value.raiseToWake && !pwdNightTurnWristSupported) return false
        val result = CompletableDeferred<NightTurnWristeData?>()
        val listener = INightTurnWristeDataListener { data ->
            if (data?.oprateStauts == ENightTurnWristeStatus.SUCCESS) {
                result.complete(data)
            } else {
                result.complete(null)
            }
        }
        val previous = lastNightTurnWristeData
        val vendorSupportsCustomTime = VpSpGetUtil.getVpSpVariInstance(appContext).isSupportNightturnSetting
        withContext(Dispatchers.Main.immediate) {
            if (previous != null &&
                previous.isSupportCustomSettingTime &&
                previous.startTime != null &&
                previous.endTime != null &&
                vendorSupportsCustomTime
            ) {
                val level = previous.level.takeIf { it > 0 } ?: previous.defaultLevel.coerceAtLeast(1)
                manager.settingNightTurnWriste(
                    failFastWriteResponse(result, null),
                    listener,
                    NightTurnWristSetting(enabled, previous.startTime, previous.endTime, level),
                )
            } else {
                manager.settingNightTurnWriste(failFastWriteResponse(result, null), listener, enabled)
            }
        }
        val updated = withTimeoutOrNull(UNIT_READ_TIMEOUT_MILLIS) { result.await() } ?: return false
        lastNightTurnWristeData = updated
        publishDailySettings()
        return true
    }

    private suspend fun updateLongSeat(enabled: Boolean): Boolean {
        val vendorCaps = VpSpGetUtil.getVpSpVariInstance(appContext)
        if (!capabilities.value.sedentaryReminder || !vendorCaps.isSupportLongseat) return false
        if (lastLongSeatData == null) readLongSeatSafely()
        val current = lastLongSeatData
        val setting = if (current != null &&
            current.threshold > 0 &&
            current.startHour in 0..23 &&
            current.endHour in 0..23
        ) {
            LongSeatSetting(
                current.startHour,
                current.startMinute.coerceIn(0, 59),
                current.endHour,
                current.endMinute.coerceIn(0, 59),
                current.threshold,
                enabled,
            )
        } else {
            LongSeatSetting(
                DEFAULT_LONG_SEAT_START_HOUR,
                0,
                DEFAULT_LONG_SEAT_END_HOUR,
                0,
                WearableDailySettings.DEFAULT_SEDENTARY_THRESHOLD_MINUTES,
                enabled,
            )
        }
        val result = CompletableDeferred<LongSeatData?>()
        val listener = ILongSeatDataListener { data ->
            val ok = when (data?.status) {
                ELongSeatStatus.OPEN_SUCCESS -> enabled
                ELongSeatStatus.CLOSE_SUCCESS -> !enabled
                ELongSeatStatus.READ_SUCCESS -> data.isOpen == enabled
                else -> false
            }
            result.complete(if (ok) data else null)
        }
        withContext(Dispatchers.Main.immediate) {
            manager.settingLongSeat(failFastWriteResponse(result, null), setting, listener)
        }
        val updated = withTimeoutOrNull(UNIT_READ_TIMEOUT_MILLIS) { result.await() } ?: return false
        lastLongSeatData = updated
        publishDailySettings()
        return true
    }

    private suspend fun updateSpo2AutoDetect(enabled: Boolean): Boolean {
        if (!capabilities.value.bloodOxygen) return false
        if (lastSpo2AutoDetectData == null) readSpo2AutoDetectSafely()
        val current = lastSpo2AutoDetectData ?: return false
        val setting = AllSetSetting(
            EAllSetType.SPO2H_NIGHT_AUTO_DETECT,
            current.startHour.takeIf { it in 0..23 } ?: DEFAULT_SPO2_AUTO_START_HOUR,
            current.startMinute.takeIf { it in 0..59 } ?: 0,
            current.endHour.takeIf { it in 0..23 } ?: DEFAULT_SPO2_AUTO_END_HOUR,
            current.endMinute.takeIf { it in 0..59 } ?: 0,
            ALL_SET_OPRATE_WRITE,
            if (enabled) 1 else 0,
        )
        val result = CompletableDeferred<AllSetData?>()
        val listener = IAllSetDataListener { data ->
            val ok = when (data?.oprateResult) {
                EAllSetStatus.SETTING_SUCCESS -> true
                EAllSetStatus.OPEN_SUCCESS -> enabled
                EAllSetStatus.CLOSE_SUCCESS -> !enabled
                else -> false
            }
            result.complete(if (ok) data else null)
        }
        withContext(Dispatchers.Main.immediate) {
            manager.settingSpo2hAutoDetect(failFastWriteResponse(result, null), listener, setting)
        }
        val updated = withTimeoutOrNull(UNIT_READ_TIMEOUT_MILLIS) { result.await() } ?: return false
        lastSpo2AutoDetectData = updated
        publishDailySettings()
        return true
    }

    private fun <T> failFastWriteResponse(
        deferred: CompletableDeferred<T>,
        failureValue: T,
    ) = IBleWriteResponse { code ->
        if (code != Code.REQUEST_SUCCESS) {
            deferred.complete(failureValue)
        }
    }

    private fun publishDailySettings(isLoading: Boolean = false) {
        val connected = manager.isCurrentDeviceConnected &&
            (stateMachine.phase.value == HBandConnectionPhase.READY ||
                stateMachine.phase.value == HBandConnectionPhase.SYNCING)
        if (!connected) {
            mutableDailySettings.value = WearableDailySettings()
            return
        }
        val custom = lastCustomSettingData?.let { data ->
            HBandCustomSettingSnapshot(
                supportsAutoHeartRate = data.autoHeartDetect.hasFunction(),
                autoHeartRateEnabled = data.autoHeartDetect.isOpen,
                supportsAutoBloodPressure = data.autoBpDetect.hasFunction(),
                autoBloodPressureEnabled = data.autoBpDetect.isOpen,
                is24Hour = data.isIs24Hour(),
            )
        }
        mutableDailySettings.value = mapHBandDailySettings(
            HBandDailySettingSnapshot(
                connected = true,
                capabilities = capabilities.value,
                isLoading = isLoading,
                custom = custom,
                raiseToWakeEnabled = lastNightTurnWristeData?.isNightTureWirsteStatusOpen,
                sedentaryReminderEnabled = lastLongSeatData?.isOpen,
                sedentaryThresholdMinutes = lastLongSeatData?.threshold,
                autoBloodOxygenEnabled = lastSpo2AutoDetectData?.let { it.isOpen == 1 },
            ),
        )
    }

    private fun BloodComponent.toPayload(measuredAt: Long, units: BloodComponentUnits): HBandPayload = HBandPayload(
        measurements = listOfNotNull(
            positiveSample(RingMetricType.URIC_ACID, measuredAt, uricAcid, units.uricAcid),
            positiveSample(RingMetricType.TOTAL_CHOLESTEROL, measuredAt, tCHO, units.bloodFat),
            positiveSample(RingMetricType.TRIGLYCERIDES, measuredAt, tAG, units.bloodFat),
            positiveSample(RingMetricType.HDL_CHOLESTEROL, measuredAt, hDL, units.bloodFat),
            positiveSample(RingMetricType.LDL_CHOLESTEROL, measuredAt, lDL, units.bloodFat),
        ),
    )

    private fun BodyComponent.toPayload(measuredAt: Long): HBandPayload = HBandPayload(
        measurements = listOfNotNull(
            positiveSample(RingMetricType.BMI, measuredAt, BMI, "kg/m²"),
            positiveSample(RingMetricType.BODY_FAT_PERCENT, measuredAt, bodyFatRate, "%"),
            positiveSample(RingMetricType.FAT_MASS, measuredAt, fatRate, "kg"),
            positiveSample(RingMetricType.FAT_FREE_MASS, measuredAt, FFM, "kg"),
            positiveSample(RingMetricType.MUSCLE_PERCENT, measuredAt, muscleRate, "%"),
            positiveSample(RingMetricType.MUSCLE_MASS, measuredAt, muscleMass, "kg"),
            positiveSample(RingMetricType.SUBCUTANEOUS_FAT_PERCENT, measuredAt, subcutaneousFat, "%"),
            positiveSample(RingMetricType.BODY_WATER_PERCENT, measuredAt, bodyWater, "%"),
            positiveSample(RingMetricType.WATER_MASS, measuredAt, waterContent, "kg"),
            positiveSample(RingMetricType.SKELETAL_MUSCLE_PERCENT, measuredAt, skeletalMuscleRate, "%"),
            positiveSample(RingMetricType.BONE_MASS, measuredAt, boneMass, "kg"),
            positiveSample(RingMetricType.PROTEIN_PERCENT, measuredAt, proteinProportion, "%"),
            positiveSample(RingMetricType.PROTEIN_MASS, measuredAt, proteinMass, "kg"),
            positiveSample(RingMetricType.BASAL_METABOLIC_RATE, measuredAt, basalMetabolicRate, "kcal/day"),
        ),
    )

    private fun positiveSample(type: RingMetricType, measuredAt: Long, value: Float, unit: String): HBandMetricSample? =
        value.takeIf { it.isFinite() && it > 0f }?.let {
            HBandMetricSample(type, measuredAt, it.toDouble(), unit)
        }

    private suspend fun optionalHistory(read: suspend () -> HBandPayload): HBandPayload =
        withTimeoutOrNull(HISTORY_OPERATION_TIMEOUT_MILLIS) { read() } ?: HBandPayload()

    private suspend fun awaitStageWithIdleTimeout(
        complete: CompletableDeferred<*>,
        lastActivityAt: AtomicLong,
        packetCount: AtomicInteger,
        maxTimeoutMillis: Long,
        idleAfterDataMillis: Long,
        noDataTimeoutMillis: Long,
        stageLabel: String,
    ) {
        val startedAt = clock()
        lastActivityAt.set(startedAt)
        withTimeoutOrNull(maxTimeoutMillis) {
            coroutineScope {
                val done = CompletableDeferred<Unit>()
                val awaiter = launch {
                    runCatching { complete.await() }
                    done.complete(Unit)
                }
                val watchdog = launch {
                    while (!done.isCompleted) {
                        delay(IDLE_POLL_INTERVAL_MILLIS)
                        if (!manager.isCurrentDeviceConnected) {
                            debugLog { "$stageLabel ended early: disconnected" }
                            done.complete(Unit)
                            break
                        }
                        val idleMillis = clock() - lastActivityAt.get()
                        val hasData = packetCount.get() > 0
                        val threshold = if (hasData) idleAfterDataMillis else noDataTimeoutMillis
                        if (idleMillis >= threshold) {
                            debugLog { "$stageLabel idle-completed packets=${packetCount.get()} idleMs=$idleMillis" }
                            done.complete(Unit)
                            break
                        }
                    }
                }
                try {
                    done.await()
                } finally {
                    awaiter.cancel()
                    watchdog.cancel()
                }
            }
        }
    }

    private suspend fun readTemperatureHistory(): HBandPayload {
        val records = mutableListOf<HBandMetricSample>()
        val complete = CompletableDeferred<Unit>()
        val reportsFahrenheit = readTemperatureUnit() == ETemperatureUnit.FAHRENHEIT
        val listener = object : ITemptureDataListener {
            override fun onTemptureDataListDataChange(data: List<TemptureData>?) {
                data.orEmpty().forEach { item ->
                    val measuredAt = item.getmTime()?.toEpochMillis() ?: return@forEach
                    val raw = item.tempture.takeIf { it.isFinite() && it > 0f } ?: return@forEach
                    val celsius = if (reportsFahrenheit) (raw - 32f) * 5f / 9f else raw
                    if (celsius in MIN_BODY_TEMPERATURE_C..MAX_BODY_TEMPERATURE_C) {
                        records += HBandMetricSample(
                            RingMetricType.TEMPERATURE,
                            measuredAt,
                            celsius.toDouble(),
                            "°C",
                        )
                    }
                }
            }
            override fun onReadOriginProgressDetail(day: Int, date: String?, total: Int, current: Int) = Unit
            override fun onReadOriginProgress(progress: Float) = Unit
            override fun onReadOriginComplete() { complete.complete(Unit) }
        }
        val watchDataDays = watchDataDays()
        withContext(Dispatchers.Main.immediate) {
            manager.readTemptureDataBySetting(
                writeResponse,
                listener,
                ReadOriginSetting(watchDataDays, 0, false, 0),
            )
        }
        complete.await()
        return HBandPayload(measurements = records)
    }

    private suspend fun readManualMeasurementHistory(
        metrics: Set<RingMetricType>,
        onProgress: (Float) -> Unit = {},
    ): HBandPayload {
        val requested = buildList {
            if (RingMetricType.BLOOD_PRESSURE in metrics) add(DeviceManualDataType.BLOOD_PRESSURE)
            if (RingMetricType.HEART_RATE in metrics) add(DeviceManualDataType.HEART_RATE)
            if (RingMetricType.BLOOD_GLUCOSE in metrics) add(DeviceManualDataType.BLOOD_GLUCOSE)
            if (RingMetricType.STRESS in metrics) add(DeviceManualDataType.STRESS)
            if (RingMetricType.BLOOD_OXYGEN in metrics) add(DeviceManualDataType.BLOOD_OXYGEN)
            if (RingMetricType.TEMPERATURE in metrics) add(DeviceManualDataType.BODY_TEMPERATURE)
            if (RingMetricType.MET in metrics) add(DeviceManualDataType.MET)
            if (RingMetricType.HRV in metrics) add(DeviceManualDataType.HRV)
            if (RingMetricType.BLOOD_COMPONENT in metrics) add(DeviceManualDataType.BLOOD_COMPOSITION)
        }
        if (requested.isEmpty()) return HBandPayload()

        val records = mutableListOf<HBandMetricSample>()
        val complete = CompletableDeferred<Boolean>()
        val lastActivityAt = AtomicLong(clock())
        val packetCount = AtomicInteger(0)
        fun markPacket() {
            lastActivityAt.set(clock())
            val count = packetCount.incrementAndGet()
            onProgress((count / 12f).coerceIn(0.1f, 0.9f))
        }
        val bloodGlucoseUnit = if (RingMetricType.BLOOD_GLUCOSE in metrics) readBloodGlucoseUnit() else ""
        val bloodComponentUnits = if (RingMetricType.BLOOD_COMPONENT in metrics) {
            readBloodComponentUnits()
        } else {
            BloodComponentUnits()
        }
        val reportsFahrenheit = RingMetricType.TEMPERATURE in metrics &&
            readTemperatureUnit() == ETemperatureUnit.FAHRENHEIT

        val listener = object : IDeviceManualDetectDataListener {
            override fun onBloodPressureDataChange(data: List<BloodPressureManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    if (validBloodPressure(item.systolic, item.diastolic)) {
                        records += HBandMetricSample(
                            RingMetricType.BLOOD_PRESSURE,
                            measuredAt,
                            item.systolic.toDouble(),
                            "mmHg",
                            item.diastolic.toDouble(),
                        )
                    }
                }
            }

            override fun onHeartRateDataChange(data: List<HeartRateManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    item.rate?.lastOrNull { it > 0 }?.let { value ->
                        records += HBandMetricSample(RingMetricType.HEART_RATE, measuredAt, value.toDouble(), "bpm")
                    }
                }
            }

            override fun onBloodGlucoseDataChange(data: List<BloodGlucoseManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    positiveSample(
                        RingMetricType.BLOOD_GLUCOSE,
                        measuredAt,
                        item.bloodGlucoseValue,
                        bloodGlucoseUnit,
                    )?.let(records::add)
                }
            }

            override fun onPressureManualDataChange(data: List<PressureManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    if (item.pressure in MIN_STRESS_SCORE..MAX_STRESS_SCORE) {
                        records += HBandMetricSample(RingMetricType.STRESS, measuredAt, item.pressure.toDouble(), "score")
                    }
                }
            }

            override fun onBloodOxygenDataChange(data: List<BloodOxygenManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    item.oxygen?.lastOrNull { it in MIN_VALID_SPO2..MAX_VALID_SPO2 }?.let { value ->
                        records += HBandMetricSample(RingMetricType.BLOOD_OXYGEN, measuredAt, value.toDouble(), "%")
                    }
                }
            }

            override fun onBodyTemperatureDataChange(data: List<BodyTemperatureManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    val raw = item.temperature.takeIf { it.isFinite() && it > 0f } ?: return@forEach
                    val celsius = if (reportsFahrenheit) (raw - 32f) * 5f / 9f else raw
                    if (celsius in MIN_BODY_TEMPERATURE_C..MAX_BODY_TEMPERATURE_C) {
                        records += HBandMetricSample(RingMetricType.TEMPERATURE, measuredAt, celsius.toDouble(), "°C")
                    }
                }
            }

            override fun onMetoManualDataChange(data: List<MetoManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    if (item.meto > 0) {
                        records += HBandMetricSample(RingMetricType.MET, measuredAt, item.meto.toDouble(), "MET")
                    }
                }
            }

            override fun onHrvManualDataChange(data: List<HrvManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    item.hrv?.lastOrNull { it > 0 }?.let { value ->
                        records += HBandMetricSample(RingMetricType.HRV, measuredAt, value.toDouble(), "ms")
                    }
                }
            }

            override fun onBloodComponentManualDataChange(data: List<BloodComponentManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    records += item.toPayload(measuredAt, bloodComponentUnits).measurements
                }
            }

            override fun onMiniCheckupManualDataChange(data: List<MiniCheckupManualData>?) {
                markPacket()
                data.orEmpty().forEach { item ->
                    val measuredAt = item.timeStamp.toEpochMillisFromSeconds() ?: return@forEach
                    if (RingMetricType.HRV in metrics) {
                        records += hBandMiniCheckupPayload(
                            RingMetricType.HRV,
                            measuredAt,
                            item.hrv,
                            item.pressure,
                        ).measurements
                    }
                    if (RingMetricType.STRESS in metrics) {
                        records += hBandMiniCheckupPayload(
                            RingMetricType.STRESS,
                            measuredAt,
                            item.hrv,
                            item.pressure,
                        ).measurements
                    }
                }
            }
            override fun onEmotionManualDataChange(data: List<EmotionManualData>?) = Unit
            override fun onFatigueManualDataChange(data: List<FatigueManualData>?) = Unit
            override fun onSkinConductanceManualDataChange(data: List<SkinConductanceManualData>?) = Unit
            override fun onReadProgress(progress: Float) {
                lastActivityAt.set(clock())
                onProgress(normalizeVendorProgress(progress))
            }
            override fun onReadComplete() {
                debugLog { "manualHistory metrics=$metrics completed records=${records.size}" }
                complete.complete(true)
            }
            override fun onReadFail() {
                debugLog { "manualHistory metrics=$metrics failed" }
                complete.complete(false)
            }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.readDeviceManualData(writeResponse, 0L, requested, emptyList(), listener)
        }
        awaitStageWithIdleTimeout(
            complete = complete,
            lastActivityAt = lastActivityAt,
            packetCount = packetCount,
            maxTimeoutMillis = MANUAL_HISTORY_TIMEOUT_MILLIS,
            idleAfterDataMillis = STAGE_IDLE_AFTER_DATA_MILLIS,
            noDataTimeoutMillis = STAGE_NO_DATA_TIMEOUT_MILLIS,
            stageLabel = "manualHistory",
        )
        return HBandPayload(measurements = records)
    }

    private suspend fun readEcgHistory(): HBandPayload {
        val result = CompletableDeferred<HBandPayload>()
        val listener = object : IECGReadDataListener {
            override fun readDataFinish(data: List<EcgDetectResult>?) {
                result.complete(ecgHistoryPayload(data.orEmpty().mapNotNull { it.toDomainEcgRecord() }))
            }

            override fun readDiagnosisDataFinish(data: List<EcgDiagnosis>?) {
                result.complete(ecgHistoryPayload(data.orEmpty().mapNotNull { it.toDomainEcgRecord() }))
            }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.readECGData(
                sdkWriteResponse,
                TimeData(0, 0, 0, 0, 0, 0, 0),
                EEcgDataType.ALL,
                listener,
            )
        }
        return result.await()
    }

    private suspend fun readBodyCompositionHistory(): HBandPayload {
        val result = CompletableDeferred<HBandPayload>()
        withContext(Dispatchers.Main.immediate) {
            manager.readBodyComponentData(
                sdkWriteResponse,
                object : IBodyComponentReadDataListener {
                    override fun readBodyComponentDataFinish(bodyComponentList: List<BodyComponent>?) {
                        result.complete(
                            bodyComponentList.orEmpty().fold(HBandPayload()) { payload, item ->
                                val measuredAt = item.timeBean?.toEpochMillis() ?: return@fold payload
                                payload + item.toPayload(measuredAt)
                            },
                        )
                    }
                },
            )
        }
        return result.await()
    }

    private fun BloodComponentManualData.toPayload(
        measuredAt: Long,
        units: BloodComponentUnits,
    ): HBandPayload = HBandPayload(
        measurements = listOfNotNull(
            positiveSample(RingMetricType.URIC_ACID, measuredAt, uricAcid, units.uricAcid),
            positiveSample(RingMetricType.TOTAL_CHOLESTEROL, measuredAt, gettCHO(), units.bloodFat),
            positiveSample(RingMetricType.TRIGLYCERIDES, measuredAt, gettAG(), units.bloodFat),
            positiveSample(RingMetricType.HDL_CHOLESTEROL, measuredAt, gethDL(), units.bloodFat),
            positiveSample(RingMetricType.LDL_CHOLESTEROL, measuredAt, getlDL(), units.bloodFat),
        ),
    )

    private fun EcgDetectResult.toDomainEcgRecord(): HBandEcgRecord? {
        if (!isSuccess) return null
        val rawSamples = filterSignals?.takeIf { it.isNotEmpty() }
            ?: originSign?.takeIf { it.isNotEmpty() }
            ?: IntArray(0)
        val ecgType = currentEcgType()
        val converted = convertEcgSamples(rawSamples, powers, ecgType)
        val averageHeartRate = aveHeart.takeIf { it > 0 }
        if (converted.samples.isEmpty() && averageHeartRate == null) return null
        return HBandEcgRecord(
            measuredAt = timeBean?.toEpochMillis() ?: return null,
            sampleRateHz = frequency.takeIf { it > 0 },
            drawFrequencyHz = drawfrequency.takeIf { it > 0 },
            durationSeconds = duration.takeIf { it > 0 },
            lead = RingEcgLead.UNKNOWN,
            ecgType = ecgType.takeIf { it >= 0 },
            samplesMv = converted.samples.copyOf(minOf(converted.samples.size, MAX_ECG_SAMPLES)),
            averageHeartRate = averageHeartRate,
            contactStatus = RingEcgContactStatus.UNKNOWN,
            calibrationType = HBAND_MV_CALIBRATION.takeIf { converted.isCalibrated },
        )
    }

    private fun EcgDiagnosis.toDomainEcgRecord(): HBandEcgRecord? {
        if (!isSuccess) return null
        val ecgType = currentEcgType()
        val converted = convertEcgSamples(filterSignals, powers, ecgType)
        val averageHeartRate = heartRate.takeIf { it > 0 }
        if (converted.samples.isEmpty() && averageHeartRate == null) return null
        return HBandEcgRecord(
            measuredAt = timeBean?.toEpochMillis() ?: return null,
            sampleRateHz = frequency.takeIf { it > 0 },
            drawFrequencyHz = drawfrequency.takeIf { it > 0 },
            durationSeconds = duration.takeIf { it > 0 },
            lead = leadOffType.toRingEcgLead(),
            ecgType = ecgType.takeIf { it >= 0 },
            samplesMv = converted.samples.copyOf(minOf(converted.samples.size, MAX_ECG_SAMPLES)),
            averageHeartRate = averageHeartRate,
            contactStatus = RingEcgContactStatus.UNKNOWN,
            calibrationType = HBAND_MV_CALIBRATION.takeIf { converted.isCalibrated },
        )
    }

    private fun currentEcgType(): Int = runCatching {
        VpSpGetUtil.getVpSpVariInstance(appContext).ecgType
    }.getOrDefault(UNKNOWN_ECG_TYPE)

    private fun Int.toRingEcgLead(): RingEcgLead = when (this) {
        ECG_LEAD_I -> RingEcgLead.LEAD_I
        ECG_LEAD_V1 -> RingEcgLead.LEAD_V1
        else -> RingEcgLead.UNKNOWN
    }

    private fun convertEcgSamples(values: IntArray?, powers: IntArray?, ecgType: Int): ConvertedEcgSamples {
        val source = values?.takeIf { it.isNotEmpty() } ?: return ConvertedEcgSamples()
        val raw = ArrayList<Int>(source.size)
        val converted = ArrayList<Float>(source.size)
        var conversionFailed = ecgType < 0
        source.forEachIndexed { index, value ->
            if (value == Int.MAX_VALUE) return@forEachIndexed
            raw += value
            if (!conversionFailed) {
                val gain = powers?.getOrNull(index)?.takeIf { it > 0 } ?: DEFAULT_ECG_GAIN
                val millivolts = runCatching {
                    EcgUtil.convertToMvWithValue(value, ecgType, false, gain)
                }.getOrNull()
                if (millivolts == null || !millivolts.isFinite()) {
                    conversionFailed = true
                } else {
                    converted += millivolts
                }
            }
        }
        if (raw.isEmpty()) return ConvertedEcgSamples()
        val rawHasSignal = raw.any { it != 0 }
        val conversionHasSignal = converted.any { kotlin.math.abs(it) > MIN_CALIBRATED_ECG_MAGNITUDE }
        if (!conversionFailed && converted.size == raw.size && (!rawHasSignal || conversionHasSignal)) {
            return ConvertedEcgSamples(converted.toFloatArray(), true)
        }
        val min = raw.minOrNull()?.toFloat() ?: 0f
        val max = raw.maxOrNull()?.toFloat() ?: 0f
        val center = (min + max) / 2f
        val scale = ((max - min) / 2f).takeIf { it > 0f } ?: 1f
        return ConvertedEcgSamples(FloatArray(raw.size) { index -> (raw[index] - center) / scale }, false)
    }

    private fun ecgHistoryPayload(records: List<HBandEcgRecord>): HBandPayload = HBandPayload(
        measurements = records.mapNotNull { record ->
            record.averageHeartRate?.let { heartRate ->
                HBandMetricSample(RingMetricType.ECG, record.measuredAt, heartRate.toDouble(), "bpm")
            }
        },
        ecgRecords = records,
    )

    private suspend fun readDailySport(): HBandPayload {
        val deferred = CompletableDeferred<SportData>()
        withContext(Dispatchers.Main.immediate) {
            manager.readSportStep(writeResponse, ISportDataListener { deferred.complete(it) })
        }
        val data = withTimeoutOrNull(DAILY_SPORT_TIMEOUT_MILLIS) { deferred.await() } ?: return HBandPayload()
        if (data.step <= 0 && data.dis <= 0.0 && data.kcal <= 0.0) return HBandPayload()
        val observedAt = clock()
        val start = Instant.ofEpochMilli(observedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return HBandPayload(
            // HBand SportUtil expresses distance in kilometres; Room stores metres.
            activities = listOf(HBandActivityRecord(start, observedAt, data.step, data.dis * METRES_PER_KILOMETRE, data.kcal)),
        )
    }

    private suspend fun readSleepHistory(
        requestedDays: Int?,
        onProgress: (Float) -> Unit,
    ): HBandPayload {
        val sleep = mutableListOf<HBandSleepRecord>()
        val complete = CompletableDeferred<Unit>()
        val lastActivityAt = AtomicLong(clock())
        val packetCount = AtomicInteger(0)
        val listener = object : ISleepDataListener {
            override fun onSleepDataChange(day: String?, data: SleepData?) {
                lastActivityAt.set(clock())
                packetCount.incrementAndGet()
                data?.toDomainSleep()?.let(sleep::add)
            }
            override fun onSleepProgress(progress: Float) {
                lastActivityAt.set(clock())
                onProgress(normalizeVendorProgress(progress))
            }
            override fun onSleepProgressDetail(day: String?, progress: Int) {
                lastActivityAt.set(clock())
                onProgress(normalizeVendorProgress(progress.toFloat()))
            }
            override fun onReadSleepComplete() { complete.complete(Unit) }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.readSleepData(writeResponse, listener, watchDataDays(requestedDays))
        }
        awaitStageWithIdleTimeout(
            complete = complete,
            lastActivityAt = lastActivityAt,
            packetCount = packetCount,
            maxTimeoutMillis = SLEEP_HISTORY_TIMEOUT_MILLIS,
            idleAfterDataMillis = STAGE_IDLE_AFTER_DATA_MILLIS,
            noDataTimeoutMillis = STAGE_NO_DATA_TIMEOUT_MILLIS,
            stageLabel = "sleepHistory",
        )
        return HBandPayload(sleep = sleep)
    }

    private suspend fun readOriginHistory(
        metrics: Set<RingMetricType>,
        requestedDays: Int?,
        onProgress: (Float) -> Unit,
    ): HBandPayload {
        val records = mutableListOf<HBandMetricSample>()
        val activities = HBandDailyActivityAccumulator()
        val complete = CompletableDeferred<Unit>()
        val lastActivityAt = AtomicLong(clock())
        val packetCount = AtomicInteger(0)
        var vendorReportedProgress = false
        val reportsFahrenheit = RingMetricType.TEMPERATURE in metrics &&
            readTemperatureUnit() == ETemperatureUnit.FAHRENHEIT
        val originDays = watchDataDays(requestedDays).coerceAtMost(MAX_ORIGIN_HISTORY_DAYS)
        val listener = object : IOriginDataListener {
            override fun onOringinFiveMinuteDataChange(data: OriginData?) {
                lastActivityAt.set(clock())
                val count = packetCount.incrementAndGet()
                if (!vendorReportedProgress) {
                    onProgress((count / 48f).coerceIn(0.08f, 0.92f))
                }
                if (data == null) return
                val measuredAt = data.getmTime()?.toEpochMillis() ?: return
                if (RingMetricType.STEPS in metrics || RingMetricType.ACTIVITY in metrics) {
                    activities.add(
                        measuredAt = measuredAt,
                        steps = data.stepValue,
                        distanceMeters = data.disValue * METRES_PER_KILOMETRE,
                        caloriesKcal = data.calValue,
                    )
                }
                if (RingMetricType.HEART_RATE in metrics && data.rateValue > 0) {
                    records += HBandMetricSample(RingMetricType.HEART_RATE, measuredAt, data.rateValue.toDouble(), "bpm")
                }
                if (RingMetricType.BLOOD_PRESSURE in metrics && validBloodPressure(data.highValue, data.lowValue)) {
                    records += HBandMetricSample(
                        RingMetricType.BLOOD_PRESSURE,
                        measuredAt,
                        data.highValue.toDouble(),
                        "mmHg",
                        data.lowValue.toDouble(),
                    )
                }
                if (RingMetricType.TEMPERATURE in metrics) {
                    val raw = data.temperature.takeIf { it.isFinite() && it > 0.0 }
                    val celsius = raw?.let { if (reportsFahrenheit) (it - 32.0) * 5.0 / 9.0 else it }
                    if (celsius != null && celsius in MIN_BODY_TEMPERATURE_C.toDouble()..MAX_BODY_TEMPERATURE_C.toDouble()) {
                        records += HBandMetricSample(RingMetricType.TEMPERATURE, measuredAt, celsius, "°C")
                    }
                }
            }
            override fun onOringinHalfHourDataChange(data: OriginHalfHourData?) {
                lastActivityAt.set(clock())
                val count = packetCount.incrementAndGet()
                if (!vendorReportedProgress) {
                    onProgress((count / 48f).coerceIn(0.08f, 0.92f))
                }
                if (data == null) return
                if (RingMetricType.HEART_RATE in metrics) {
                    data.halfHourRateDatas.orEmpty().forEach { item ->
                        val measuredAt = item.time?.toEpochMillis() ?: return@forEach
                        if (item.rateValue > 0) {
                            records += HBandMetricSample(RingMetricType.HEART_RATE, measuredAt, item.rateValue.toDouble(), "bpm")
                        }
                    }
                }
                if (RingMetricType.BLOOD_PRESSURE in metrics) {
                    data.halfHourBps.orEmpty().forEach { item ->
                        val measuredAt = item.time?.toEpochMillis() ?: return@forEach
                        if (validBloodPressure(item.highValue, item.lowValue)) {
                            records += HBandMetricSample(
                                RingMetricType.BLOOD_PRESSURE,
                                measuredAt,
                                item.highValue.toDouble(),
                                "mmHg",
                                item.lowValue.toDouble(),
                            )
                        }
                    }
                }
            }
            override fun onReadOriginProgressDetail(day: Int, date: String?, total: Int, current: Int) {
                lastActivityAt.set(clock())
                if (total > 0) {
                    vendorReportedProgress = true
                    onProgress((current.toFloat() / total).coerceIn(0f, 1f))
                }
            }
            override fun onReadOriginProgress(progress: Float) {
                lastActivityAt.set(clock())
                val normalized = normalizeVendorProgress(progress)
                if (normalized > 0f) {
                    vendorReportedProgress = true
                    onProgress(normalized)
                }
            }
            override fun onReadOriginComplete() { complete.complete(Unit) }
        }
        withContext(Dispatchers.Main.immediate) {
            manager.readOriginData(writeResponse, listener, originDays)
        }
        awaitStageWithIdleTimeout(
            complete = complete,
            lastActivityAt = lastActivityAt,
            packetCount = packetCount,
            maxTimeoutMillis = ORIGIN_HISTORY_TIMEOUT_MILLIS,
            idleAfterDataMillis = ORIGIN_IDLE_AFTER_DATA_MILLIS,
            noDataTimeoutMillis = STAGE_NO_DATA_TIMEOUT_MILLIS,
            stageLabel = "originHistory",
        )
        return HBandPayload(
            measurements = records,
            activities = activities.records(),
        )
    }

    private suspend fun syncPersonProfile(profile: HBandUserProfile) {
        val complete = CompletableDeferred<Boolean>()
        val data = PersonInfoData(
            if (profile.sex == HBandSex.MALE) ESex.MAN else ESex.WOMEN,
            profile.heightCm,
            profile.weightKg,
            profile.age,
            profile.stepGoal,
        )
        withContext(Dispatchers.Main.immediate) {
            manager.syncPersonInfo(writeResponse, IPersonInfoDataListener { complete.complete(it == EOprateStauts.OPRATE_SUCCESS) }, data)
        }
        check(complete.await()) { "HBand user profile sync failed" }
    }

    private fun passwordListener(result: CompletableDeferred<PwdSnapshot>) = object : IPwdDataListener {
        override fun onPwdDataChange(data: PwdData?) {
            if (data == null) return
            val terminal = data.getmStatus() in PASSWORD_TERMINAL_STATES
            if (terminal) {
                result.complete(
                    PwdSnapshot(
                        success = data.getmStatus() in PASSWORD_SUCCESS_STATES,
                        deviceNumber = data.deviceNumber.takeIf { it > 0 },
                        firmwareVersion = data.deviceVersion?.takeIf(String::isNotBlank),
                        nightTurnWristSupported = data.isOpenNightTurnWriste().hasFunction(),
                    ),
                )
            }
        }
        override fun onConnectionConfirmTimeout() {
            result.complete(PwdSnapshot(false, null, null, nightTurnWristSupported = false))
        }
    }

    private fun capabilityListener(reports: HBandCapabilityReports) = object : IDeviceFuctionDataListener {
        override fun onFunctionSupportDataChange(data: FunctionDeviceSupportData?) {
            if (data != null) {
                reports.reportAggregate(
                    HBandCapabilities(
                        steps = true,
                        sleep = true,
                        watchDataDays = data.wathcDay,
                        temperatureType = data.temptureType,
                        heartRate = data.heartDetect.hasFunction(),
                        bloodOxygen = data.spo2H.hasFunction(),
                        hrv = data.hrvAppDetectFunction.hasFunction(),
                        hrvHistory = supportsHBandHrvHistory(
                            deviceFeature = data.hrvFunction.hasFunction(),
                            hrvType = data.hrvType,
                        ),
                        bloodPressure = data.bp.hasFunction(),
                        bloodGlucose = data.bloodGlucose.hasFunction(),
                        temperature = data.temperatureFunction.hasFunction(),
                        stress = data.stress.hasFunction(),
                        stressHistory = supportsHBandMetricHistory(data.stressType),
                        met = data.met.hasFunction(),
                        metHistory = supportsHBandMetricHistory(data.metType),
                        miniCheckup = data.miniCheckup.hasFunction(),
                        ecg = data.ecg.hasFunction(),
                        bloodComponent = data.bloodComponent.hasFunction(),
                        bodyComposition = data.bodyComponent.hasFunction(),
                        // This MVP exposes the single-reference private calibration API only.
                        bloodGlucoseCalibration = data.bloodGlucoseAdjusting.hasFunction(),
                        womensHealth = data.women.hasFunction(),
                        raiseToWake = data.nightTurnSetting.hasFunction(),
                        sedentaryReminder = data.longseat.hasFunction(),
                        findDeviceByPhone = data.findDeviceByPhone.hasFunction(),
                    ),
                )
            }
        }
        override fun onDeviceFunctionPackage1Report(data: DeviceFunctionPackage1?) {
            if (data == null) return
            reports.reportPackage(
                1,
                HBandCapabilityPatch(
                    heartRate = data.heartRateDetect.hasFunction(),
                    bloodOxygen = data.spo2H.hasFunction(),
                    bloodPressure = data.bloodPressure.hasFunction(),
                    womensHealth = data.women.hasFunction(),
                    raiseToWake = data.nightTurnSetting.hasFunction(),
                    sedentaryReminder = data.sedentaryRemind.hasFunction(),
                ),
            )
        }

        override fun onDeviceFunctionPackage2Report(data: DeviceFunctionPackage2?) {
            if (data == null) return
            reports.reportPackage(
                2,
                HBandCapabilityPatch(
                    watchDataDays = data.watchDataDayNumber,
                    hrv = data.hrvAppDetectFunction.hasFunction(),
                    hrvHistory = supportsHBandHrvHistory(
                        deviceFeature = data.hrvFunction.hasFunction(),
                        hrvType = data.hrvType,
                    ),
                    ecg = data.ecgFunction.hasFunction(),
                ),
            )
        }

        override fun onDeviceFunctionPackage3Report(data: DeviceFunctionPackage3?) {
            if (data == null) return
            reports.reportPackage(
                3,
                HBandCapabilityPatch(
                    temperatureType = data.temperatureType,
                    bloodGlucose = data.bloodGlucose.hasFunction(),
                    temperature = data.temperatureFunction.hasFunction(),
                    stress = data.stressFunction.hasFunction(),
                    bloodGlucoseCalibration = data.bloodGlucoseAdjusting.hasFunction(),
                    findDeviceByPhone = data.findDeviceByPhoneFunction.hasFunction(),
                ),
            )
        }

        override fun onDeviceFunctionPackage4Report(data: DeviceFunctionPackage4?) {
            if (data == null) return
            reports.reportPackage(
                4,
                HBandCapabilityPatch(
                    bloodComponent = data.bloodComponent.hasFunction(),
                    bodyComposition = data.bodyComponent.hasFunction(),
                    miniCheckup = data.miniCheckup.hasFunction(),
                ),
            )
        }
        override fun onDeviceFunctionPackage5Report(data: DeviceFunctionPackage5?) = Unit
    }

    private val socialListener = object : ISocialMsgDataListener {
        override fun onSocialMsgSupportDataChange(data: FunctionSocailMsgData?) = Unit
        override fun onSocialMsgSupportDataChange2(data: FunctionSocailMsgData?) = Unit
    }

    private fun EFunctionStatus?.hasFunction(): Boolean = this?.isHaveFunction == true

    private inline fun debugLog(message: () -> String) {
        if (BuildConfig.DEBUG) Log.d(TAG, message())
    }

    private fun validBloodPressure(systolic: Int, diastolic: Int): Boolean =
        systolic in 70..250 && diastolic in 40..150 && systolic > diastolic

    private fun SleepData.toDomainSleep(): HBandSleepRecord? {
        val start = sleepDown?.toEpochMillis() ?: return null
        var end = sleepUp?.toEpochMillis() ?: return null
        if (end <= start) end += ONE_DAY_MILLIS
        val deep = deepSleepTime.coerceAtLeast(0)
        val light = lowSleepTime.coerceAtLeast(0)
        // allSleepTime is the vendor's authoritative sleep duration. sleepDown/sleepUp
        // represent the clock span and may include awake periods, so never derive the
        // displayed duration from that span or inflate the total to match stage fields.
        val total = allSleepTime.coerceAtLeast(0)
        if (total <= 0) return null
        // SleepData exposes wakeCount but not awake duration. The remainder can also be
        // precise-sleep REM/insomnia, so labelling it as awake would invent a stage.
        return HBandSleepRecord(start, end, deep, light, awakeMinutes = 0, totalMinutes = total)
    }

    private fun TimeData.toEpochMillis(): Long? = runCatching { toCalendar().timeInMillis }.getOrNull()?.takeIf { it > 0 }

    private fun Int.toEpochMillisFromSeconds(): Long? =
        takeIf { it > 0 }?.toLong()?.times(MILLIS_PER_SECOND)

    private fun watchDataDays(requestedDays: Int? = null): Int {
        val supportedDays = capabilities.value.watchDataDays
        .takeIf { it > 0 }
        ?.coerceAtMost(MAX_WATCH_DATA_DAYS)
        ?: DEFAULT_WATCH_DATA_DAYS
        return requestedDays?.coerceIn(1, supportedDays) ?: supportedDays
    }

    private fun normalizeVendorProgress(progress: Float): Float = when {
        !progress.isFinite() || progress <= 0f -> 0f
        progress <= 1f -> progress
        else -> (progress / 100f).coerceAtMost(1f)
    }

    private fun prepareBle(): Boolean {
        mutableConnectionState.value = when {
            !RingBleGuards.isBluetoothAvailable(appContext) -> RingConnectionState.UNSUPPORTED
            !RingBleGuards.hasCollectionPermission(appContext) -> RingConnectionState.PERMISSION_REQUIRED
            !RingBleGuards.isBluetoothEnabled(appContext) -> RingConnectionState.BLUETOOTH_OFF
            else -> return true
        }
        return false
    }

    private fun handleVendorConnectionState(
        code: Int,
        pendingConnection: CompletableDeferred<Boolean>,
        completesNotify: Boolean,
    ) {
        if (code == Code.REQUEST_SUCCESS) {
            if (completesNotify) pendingConnection.complete(true)
            return
        }
        pendingConnection.complete(false)
        if (stateMachine.phase.value == HBandConnectionPhase.READY ||
            stateMachine.phase.value == HBandConnectionPhase.SYNCING
        ) {
            markDisconnected("vendor callback code=$code")
        }
    }

    private fun markDisconnected(reason: String) {
        debugLog { "connection lost: $reason" }
        unregisterConnectStatusListener()
        clearSessionState()
        stateMachine.disconnect()
        publishState()
    }

    private fun publishState() { mutableConnectionState.value = stateMachine.ringState }

    private fun registerConnectStatusListener(address: String): TrackedConnectStatusListener {
        unregisterConnectStatusListener()
        val listener = TrackedConnectStatusListener(address)
        synchronized(statusListenerLock) {
            activeStatusListenerAddress = address
            activeStatusListener = listener
        }
        manager.registerConnectStatusListener(address, listener)
        return listener
    }

    private fun unregisterConnectStatusListener() {
        val (address, listener) = synchronized(statusListenerLock) {
            val existingAddress = activeStatusListenerAddress
            val existingListener = activeStatusListener
            activeStatusListenerAddress = null
            activeStatusListener = null
            existingAddress to existingListener
        }
        if (!address.isNullOrBlank() && listener != null) {
            runCatching { manager.unregisterConnectStatusListener(address, listener) }
        }
    }

    private suspend fun refreshBatterySafely() {
        if (!manager.isCurrentDeviceConnected) return
        try {
            val result = CompletableDeferred<BatteryData?>()
            val writeCallback = IBleWriteResponse { code ->
                if (code != Code.REQUEST_SUCCESS) result.complete(null)
            }
            val listener = IBatteryDataListener { data ->
                result.complete(data)
            }
            withContext(Dispatchers.Main.immediate) {
                manager.readBattery(writeCallback, listener)
            }
            val data = withTimeoutOrNull(UNIT_READ_TIMEOUT_MILLIS) { result.await() } ?: return
            mutableBatteryInfo.value = mapHBandBatteryData(
                isPercent = data.isPercent,
                batteryPercent = data.batteryPercent,
                batteryLevel = data.batteryLevel,
                powerModel = data.powerModel,
            )
        } catch (error: Throwable) {
            error.rethrowIfExternalCancellation()
            debugLog { "battery read skipped type=${error::class.java.simpleName}" }
        }
    }

    private inner class TrackedConnectStatusListener(
        private val targetAddress: String,
    ) : IABleConnectStatusListener() {
        val disconnectedObserved = AtomicBoolean(false)

        override fun onConnectStatusChanged(mac: String?, status: Int) {
            val stillActive = synchronized(statusListenerLock) {
                activeStatusListener === this &&
                    activeStatusListenerAddress.equals(mac ?: targetAddress, ignoreCase = true)
            }
            if (!stillActive) return
            if (status == Constants.STATUS_DISCONNECTED) {
                disconnectedObserved.set(true)
                val phase = stateMachine.phase.value
                if (phase == HBandConnectionPhase.READY || phase == HBandConnectionPhase.SYNCING) {
                    markDisconnected("ble_status_disconnected")
                }
            }
        }
    }

    private fun Throwable.rethrowIfExternalCancellation() {
        if (isExternalCancellation()) throw this
    }

    private fun Throwable.isExternalCancellation(): Boolean =
        this is CancellationException && this !is TimeoutCancellationException

    private suspend fun resetAfterFailure() {
        unregisterConnectStatusListener()
        runCatching {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                manager.disconnectWatch(writeResponse)
            }
        }
        clearSessionState()
        stateMachine.fail()
        publishState()
    }

    private fun clearSessionState() {
        mutableConnectedDevice.value = null
        mutableBatteryInfo.value = null
        mutableCapabilities.value = HBandCapabilities()
        mutableLiveEcg.value = RingEcgLiveState()
        mutableDailySettings.value = WearableDailySettings()
        lastCustomSettingData = null
        lastNightTurnWristeData = null
        lastLongSeatData = null
        lastSpo2AutoDetectData = null
        pwdNightTurnWristSupported = false
    }

    private data class PwdSnapshot(
        val success: Boolean,
        val deviceNumber: Int?,
        val firmwareVersion: String?,
        val nightTurnWristSupported: Boolean,
    )
    private data class BloodComponentUnits(val uricAcid: String = "", val bloodFat: String = "")
    private data class ConvertedEcgSamples(
        val samples: FloatArray = FloatArray(0),
        val isCalibrated: Boolean = false,
    )

    private companion object {
        const val TAG = "HBandMetricFlow"
        const val DEFAULT_DEVICE_PASSWORD = "0000" // Official SDK demo default; physical-device QA is still required.
        const val DEFAULT_WATCH_DATA_DAYS = 3
        const val MAX_WATCH_DATA_DAYS = 30
        const val MAX_SCAN_RESULTS = 30
        const val SCAN_TIMEOUT_MILLIS = 10_000L
        const val CONNECT_TIMEOUT_MILLIS = 35_000L
        const val COMMAND_TIMEOUT_MILLIS = 8_000L
        const val HISTORY_TIMEOUT_MILLIS = 75_000L
        const val HISTORY_OPERATION_TIMEOUT_MILLIS = 12_000L
        const val DAILY_SPORT_TIMEOUT_MILLIS = 6_000L
        const val SLEEP_HISTORY_TIMEOUT_MILLIS = 12_000L
        const val ORIGIN_HISTORY_TIMEOUT_MILLIS = 20_000L
        const val MANUAL_HISTORY_TIMEOUT_MILLIS = 14_000L
        const val STAGE_IDLE_AFTER_DATA_MILLIS = 3_500L
        const val ORIGIN_IDLE_AFTER_DATA_MILLIS = 4_500L
        const val STAGE_NO_DATA_TIMEOUT_MILLIS = 6_500L
        const val IDLE_POLL_INTERVAL_MILLIS = 400L
        const val MAX_ORIGIN_HISTORY_DAYS = 2
        const val MEASUREMENT_TIMEOUT_MILLIS = 45_000L
        const val UNIT_READ_TIMEOUT_MILLIS = 2_000L
        const val DAILY_SETTING_READ_TIMEOUT_MILLIS = 2_500L
        const val SPO2_AUTO_DETECT_PROBE_TIMEOUT_MILLIS = 1_500L
        const val DAILY_SETTINGS_REFRESH_TIMEOUT_MILLIS = 12_000L
        const val CUSTOM_SETTING_SECOND_PAGE_SETTLE_MILLIS = 200L
        const val DEFAULT_LONG_SEAT_START_HOUR = 8
        const val DEFAULT_LONG_SEAT_END_HOUR = 22
        const val DEFAULT_SPO2_AUTO_START_HOUR = 22
        const val DEFAULT_SPO2_AUTO_END_HOUR = 8
        const val ALL_SET_OPRATE_WRITE = 0
        const val ONE_DAY_MILLIS = 86_400_000L
        const val MILLIS_PER_SECOND = 1_000L
        const val METRES_PER_KILOMETRE = 1_000.0
        const val MAX_ECG_SAMPLES = 120_000
        const val MAX_LIVE_ECG_SAMPLES = 2_500
        const val DEFAULT_ECG_GAIN = 20
        const val UNKNOWN_ECG_TYPE = -1
        const val ECG_LEAD_I = 0
        const val ECG_LEAD_V1 = 1
        const val ECG_WEAR_PASSED = 0
        const val ECG_WEAR_FAILED = 1
        const val MIN_CALIBRATED_ECG_MAGNITUDE = 0.000_001f
        const val HBAND_MV_CALIBRATION = "HBAND_ECG_UTIL_MV_V1"
        const val MIN_VALID_SPO2 = 1
        const val MAX_VALID_SPO2 = 100
        const val MIN_BODY_TEMPERATURE_C = 25f
        const val MAX_BODY_TEMPERATURE_C = 45f
        const val TEMPERATURE_DEVICE_READY = 0
        const val MIN_STRESS_SCORE = 1
        const val MAX_STRESS_SCORE = 100
        const val MEASUREMENT_COMPLETE_PROGRESS = 100
        const val ECG_FAILURE_DATA_TYPE = 3
        const val ECG_NORMAL_END_DATA_TYPE = 4
        const val BODY_LEAD_DROPPED = 1
        const val MAX_CONSECUTIVE_LEAD_DROPS = 4
        val PASSWORD_SUCCESS_STATES = setOf(EPwdStatus.CHECK_SUCCESS, EPwdStatus.CHECK_AND_TIME_SUCCESS)
        val PASSWORD_TERMINAL_STATES = PASSWORD_SUCCESS_STATES + setOf(EPwdStatus.CHECK_FAIL, EPwdStatus.UNKNOW)
        val ECG_TERMINAL_FAILURE_STATES = setOf(
            EDeviceStatus.BUSY,
            EDeviceStatus.CHARGING,
            EDeviceStatus.CHARG_LOW,
            EDeviceStatus.UNPASS_WEAR,
            EDeviceStatus.KEEP_QUIT,
        )
        val MANUAL_METRICS = setOf(
            RingMetricType.HEART_RATE,
            RingMetricType.BLOOD_OXYGEN,
            RingMetricType.HRV,
            RingMetricType.BLOOD_PRESSURE,
            RingMetricType.BLOOD_GLUCOSE,
            RingMetricType.TEMPERATURE,
            RingMetricType.STRESS,
            RingMetricType.MET,
            RingMetricType.ECG,
            RingMetricType.BLOOD_COMPONENT,
            RingMetricType.BODY_COMPOSITION,
        )
        val DEVICE_MANUAL_HISTORY_METRICS = setOf(
            RingMetricType.HEART_RATE,
            RingMetricType.BLOOD_OXYGEN,
            RingMetricType.HRV,
            RingMetricType.BLOOD_PRESSURE,
            RingMetricType.BLOOD_GLUCOSE,
            RingMetricType.TEMPERATURE,
            RingMetricType.STRESS,
            RingMetricType.MET,
            RingMetricType.BLOOD_COMPONENT,
        )
        val ORIGIN_HISTORY_METRICS = setOf(
            RingMetricType.STEPS,
            RingMetricType.ACTIVITY,
            RingMetricType.HEART_RATE,
            RingMetricType.BLOOD_PRESSURE,
            RingMetricType.TEMPERATURE,
        )
        val writeResponse = IBleWriteResponse { }
        val sdkWriteResponse = BleWriteResponse { }
    }
}
