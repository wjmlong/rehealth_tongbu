package com.rehealth.genie.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.rehealth.genie.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rehealth.genie.qa.FullChainSimulationReport
import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.WearableDailySettingToggle
import com.rehealth.genie.ring.WearableDailySettings
import com.rehealth.genie.ring.provider.DEFAULT_MRD_PRODUCT_CODE
import com.rehealth.genie.ui.theme.Canvas
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted

private enum class PendingBluetoothAction { NONE, SCAN, RECONNECT }

internal enum class DeviceActionMode {
    CONNECTED,
    BOUND_DISCONNECTED,
    UNBOUND_BLUETOOTH,
    UNBOUND_CLOUD,
}

internal data class DeveloperDebugTapState(
    val tapCount: Int = 0,
    val lastTapAtMillis: Long = 0L,
    val visible: Boolean = false,
)

internal const val DEVELOPER_DEBUG_TAP_THRESHOLD = 5
internal const val DEVELOPER_DEBUG_TAP_WINDOW_MILLIS = 2_000L

internal fun registerDeveloperDebugTitleTap(
    current: DeveloperDebugTapState,
    nowMillis: Long,
    tapWindowMillis: Long = DEVELOPER_DEBUG_TAP_WINDOW_MILLIS,
    threshold: Int = DEVELOPER_DEBUG_TAP_THRESHOLD,
): DeveloperDebugTapState {
    val withinWindow = current.tapCount > 0 && (nowMillis - current.lastTapAtMillis) <= tapWindowMillis
    val nextCount = if (withinWindow) current.tapCount + 1 else 1
    return if (nextCount >= threshold) {
        DeveloperDebugTapState(
            tapCount = 0,
            lastTapAtMillis = 0L,
            visible = !current.visible,
        )
    } else {
        DeveloperDebugTapState(
            tapCount = nextCount,
            lastTapAtMillis = nowMillis,
            visible = current.visible,
        )
    }
}

internal fun formatBatteryBadgeText(batteryLevel: Int?, isCharging: Boolean): String? {
    val level = batteryLevel?.coerceIn(0, 100) ?: return null
    return if (isCharging) "充电中 · $level%" else "电量 $level%"
}

internal fun effectiveConnectionState(state: RingUiState): RingConnectionState = when {
    state.isSyncing -> RingConnectionState.SYNCING
    state.isScanning -> RingConnectionState.SCANNING
    else -> state.connectionState
}

internal fun deviceDisplayName(state: RingUiState): String = when {
    state.connectedDevice != null ->
        state.connectedDevice.name?.takeIf { it.isNotBlank() }
            ?: if (state.acquisitionMode == RingAcquisitionMode.CLOUD) "云米云端手表" else "穿戴设备"
    state.hasBoundBluetoothDevice -> "已绑定穿戴设备"
    else -> "尚未连接穿戴设备"
}

internal fun resolveDeviceActionMode(state: RingUiState): DeviceActionMode = when {
    state.connectedDevice != null -> DeviceActionMode.CONNECTED
    state.acquisitionMode == RingAcquisitionMode.CLOUD -> DeviceActionMode.UNBOUND_CLOUD
    state.hasBoundBluetoothDevice -> DeviceActionMode.BOUND_DISCONNECTED
    else -> DeviceActionMode.UNBOUND_BLUETOOTH
}

internal fun shouldShowCloudBindingRetry(state: RingUiState): Boolean =
    state.acquisitionMode == RingAcquisitionMode.BLUETOOTH &&
        state.connectedDevice != null &&
        state.cloudBindingFailed

internal fun shouldShowWearableDailySettingsCard(state: RingUiState): Boolean =
    state.acquisitionMode == RingAcquisitionMode.BLUETOOTH &&
        state.connectedDevice != null &&
        state.wearableDailySettings.hasAnyControl

internal fun formatSedentaryReminderSubtitle(thresholdMinutes: Int): String {
    val resolved = thresholdMinutes.takeIf { it > 0 }
        ?: WearableDailySettings.DEFAULT_SEDENTARY_THRESHOLD_MINUTES
    return if (resolved % 60 == 0) {
        "久坐超过 ${resolved / 60} 小时震动提醒活动"
    } else {
        "久坐超过 $resolved 分钟震动提醒活动"
    }
}

@Composable
internal fun DeviceBindingScreen(
    state: RingUiState,
    guestBluetooth: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onConnect: (RingDevice) -> Unit,
    onReconnect: () -> Unit = {},
    onDisconnect: () -> Unit,
    onConfirmCloudBinding: () -> Unit,
    onSync: () -> Unit,
    onRefreshDailySettings: () -> Unit = {},
    onToggleDailySetting: (WearableDailySettingToggle, Boolean) -> Unit = { _, _ -> },
    onFindWearableDevice: () -> Unit = {},
    onStartBackgroundCollection: () -> Unit = {},
    onStopBackgroundCollection: () -> Unit = {},
    onMeasurementIntervalChanged: (Int) -> Unit = {},
    onUploadIntervalChanged: (Int) -> Unit = {},
    onSwitchProduct: (String) -> Unit = {},
    simulationAvailable: Boolean = false,
    simulationRunning: Boolean = false,
    simulationReport: FullChainSimulationReport? = null,
    onRunFullChainSimulation: () -> Unit = {},
    onboarding: Boolean = false,
    onComplete: (() -> Unit)? = null,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionGranted by remember {
        mutableStateOf(hasBluetoothPermission(context))
    }
    var ignoringBatteryOptimizations by remember {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = hasBluetoothPermission(context)
                ignoringBatteryOptimizations = isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var developerDebugTapState by remember { mutableStateOf(DeveloperDebugTapState()) }
    var pendingBluetoothAction by remember { mutableStateOf(PendingBluetoothAction.NONE) }
    var advancedSamplingExpanded by remember { mutableStateOf(false) }
    var viomiImei by remember(state.activeProductCode) { mutableStateOf("") }
    var viomiEditorExpanded by remember(state.activeProductCode) { mutableStateOf(false) }
    var notificationPermissionDenied by remember { mutableStateOf(false) }
    var customMeasurementInterval by remember(state.measurementIntervalMinutes) {
        mutableStateOf(state.measurementIntervalMinutes.toString())
    }
    var customUploadInterval by remember(state.uploadIntervalMinutes) {
        mutableStateOf(state.uploadIntervalMinutes.toString())
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results.values.all { it }
        permissionGranted = granted
        val nextAction = pendingBluetoothAction
        pendingBluetoothAction = PendingBluetoothAction.NONE
        if (granted) {
            when (nextAction) {
                PendingBluetoothAction.SCAN -> onScan()
                PendingBluetoothAction.RECONNECT -> onReconnect()
                PendingBluetoothAction.NONE -> Unit
            }
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationPermissionDenied = !granted
        if (granted) onStartBackgroundCollection()
    }
    val busyBluetoothOperation = state.isScanning ||
        state.isSyncing ||
        state.connectionState == RingConnectionState.CONNECTING
    val triggerBluetoothScan: () -> Unit = {
        if (canStartBluetoothScan(permissionGranted, state.isScanning, state.isSyncing) &&
            state.connectionState != RingConnectionState.CONNECTING
        ) {
            onScan()
        } else if (!permissionGranted && !busyBluetoothOperation) {
            pendingBluetoothAction = PendingBluetoothAction.SCAN
            permissionLauncher.launch(requiredBluetoothPermissions())
        }
    }
    val triggerReconnect: () -> Unit = {
        if (state.acquisitionMode == RingAcquisitionMode.BLUETOOTH && !permissionGranted) {
            if (!busyBluetoothOperation) {
                pendingBluetoothAction = PendingBluetoothAction.RECONNECT
                permissionLauncher.launch(requiredBluetoothPermissions())
            }
        } else if (!busyBluetoothOperation) {
            onReconnect()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Canvas).statusBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val titleInteractionSource = remember { MutableInteractionSource() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回", tint = Ink)
                }
                Column(
                    modifier = Modifier.clickable(
                        interactionSource = titleInteractionSource,
                        indication = null,
                    ) {
                        developerDebugTapState = registerDeveloperDebugTitleTap(
                            current = developerDebugTapState,
                            nowMillis = System.currentTimeMillis(),
                        )
                    },
                ) {
                    Text(
                        if (onboarding) "连接你的健康设备" else "设备管理",
                        color = Ink,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when {
                            guestBluetooth -> "游客可连接手表并同步到本机，登录后可绑定账号"
                            onboarding -> "连接后即可进入主页"
                            else -> "管理穿戴设备连接、电量与健康数据同步"
                        },
                        color = Muted,
                        fontSize = 11.sp,
                    )
                }
            }
        }
        if (developerDebugTapState.visible) {
            item {
                DeviceBindingDebugSection(
                    state = state,
                    onSwitchProduct = onSwitchProduct,
                    simulationAvailable = simulationAvailable,
                    simulationRunning = simulationRunning,
                    simulationReport = simulationReport,
                    onRunFullChainSimulation = onRunFullChainSimulation,
                )
            }
        }
        if (state.acquisitionMode == RingAcquisitionMode.BLUETOOTH && !permissionGranted) {
            item {
                BluetoothPermissionGuideCard(
                    onRequestPermission = {
                        pendingBluetoothAction = PendingBluetoothAction.NONE
                        permissionLauncher.launch(requiredBluetoothPermissions())
                    },
                )
            }
        }
        item {
            MyDeviceStatusCard(
                state = state,
                busyBluetoothOperation = busyBluetoothOperation,
                onSync = onSync,
                onDisconnect = onDisconnect,
                onReconnect = triggerReconnect,
                onScan = triggerBluetoothScan,
                onRetryCloudBinding = onConfirmCloudBinding,
            )
        }
        if (shouldShowWearableDailySettingsCard(state)) {
            item {
                WearableDailySettingsCard(
                    state = state,
                    busy = busyBluetoothOperation ||
                        state.connectionState != RingConnectionState.CONNECTED ||
                        state.configuringDailySetting != null ||
                        state.isFindingWearableDevice,
                    onRefresh = onRefreshDailySettings,
                    onToggle = onToggleDailySetting,
                    onFindDevice = onFindWearableDevice,
                )
            }
        }
        if (state.acquisitionMode == RingAcquisitionMode.CLOUD) {
            item {
                ViomiBindingCard(
                    connected = state.connectedDevice != null,
                    expanded = state.connectedDevice == null || viomiEditorExpanded,
                    imei = viomiImei,
                    isSyncing = state.isSyncing,
                    onImeiChanged = { viomiImei = it.filter(Char::isDigit).take(32) },
                    onToggleExpanded = { viomiEditorExpanded = !viomiEditorExpanded },
                    onBind = {
                        viomiEditorExpanded = false
                        onConnect(RingDevice(viomiImei, "云米云端手表", null))
                    },
                )
            }
        }
        if (state.acquisitionMode == RingAcquisitionMode.BLUETOOTH && state.isScanning && state.devices.isEmpty()) {
            item {
                ReHealthCardBlock {
                    Text("正在搜索附近的穿戴设备…", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "请将手表靠近手机并保持屏幕唤醒或电量充足",
                        color = Muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        color = Mint,
                        trackColor = MintSoft,
                    )
                }
            }
        }
        if (state.acquisitionMode == RingAcquisitionMode.BLUETOOTH && state.devices.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 4.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "附近发现的设备 (${state.devices.size})",
                        color = Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text("点击连接即可同步", color = Muted, fontSize = 11.sp)
                }
            }
            items(state.devices, key = { it.address }) { device ->
                ScannedDeviceCard(
                    device = device,
                    isConnected = state.connectedDevice?.address == device.address,
                    connectEnabled = state.connectedDevice?.address != device.address &&
                        !state.isSyncing &&
                        state.connectionState != RingConnectionState.CONNECTING,
                    onConnect = { onConnect(device) },
                )
            }
        }
        if (!guestBluetooth) {
            item {
                AdvancedSamplingCard(
                    state = state,
                    expanded = advancedSamplingExpanded,
                    permissionGranted = permissionGranted,
                    customMeasurementInterval = customMeasurementInterval,
                    customUploadInterval = customUploadInterval,
                    notificationPermissionDenied = notificationPermissionDenied,
                    onToggleExpanded = { advancedSamplingExpanded = !advancedSamplingExpanded },
                    onCustomMeasurementIntervalChange = {
                        customMeasurementInterval = it.filter(Char::isDigit).take(2)
                    },
                    onCustomUploadIntervalChange = {
                        customUploadInterval = it.filter(Char::isDigit).take(4)
                    },
                    onMeasurementIntervalChanged = onMeasurementIntervalChanged,
                    onUploadIntervalChanged = onUploadIntervalChanged,
                    onToggleBackgroundCollection = {
                        if (state.backgroundCollectionEnabled) {
                            onStopBackgroundCollection()
                        } else if (
                            state.acquisitionMode == RingAcquisitionMode.BLUETOOTH &&
                            requiresNotificationPermission(context)
                        ) {
                            notificationPermissionLauncher.launch(POST_NOTIFICATIONS_PERMISSION)
                        } else {
                            onStartBackgroundCollection()
                        }
                    },
                )
            }
        }
        if (state.acquisitionMode == RingAcquisitionMode.BLUETOOTH) {
            item {
                val keepAliveGuide = remember(ignoringBatteryOptimizations) {
                    resolveRomKeepAliveGuide(
                        manufacturer = Build.MANUFACTURER,
                        brand = Build.BRAND,
                        isIgnoringBatteryOptimizations = ignoringBatteryOptimizations,
                    )
                }
                BackgroundKeepAliveGuideCard(
                    guide = keepAliveGuide,
                    onOpenSettings = { openAppKeepAliveSettings(context) },
                )
            }
        }
        if (onboarding) {
            item {
                OnboardingActionBlock(
                    isConnected = state.connectedDevice != null,
                    onComplete = { onComplete?.invoke() },
                )
            }
        }
    }
}

@Composable
private fun WearableDailySettingsCard(
    state: RingUiState,
    busy: Boolean,
    onRefresh: () -> Unit,
    onToggle: (WearableDailySettingToggle, Boolean) -> Unit,
    onFindDevice: () -> Unit,
) {
    val settings = state.wearableDailySettings
    ReHealthCardBlock {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "手表日常设置",
                    color = Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    when {
                        state.configuringDailySetting != null -> "正在写入手表设置，请稍候…"
                        settings.isLoading -> "正在读取手表当前开关状态…"
                        else -> "开关状态与手表同步，无需额外安装其他应用"
                    },
                    color = Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            TextButton(
                onClick = onRefresh,
                enabled = !busy && !settings.isLoading,
            ) {
                Text("刷新", color = Mint, fontSize = 12.sp)
            }
        }

        val toggleItems = listOfNotNull(
            settings.takeIf { it.supportsAutoHeartRate }?.let {
                DailyToggleRowSpec(
                    toggle = WearableDailySettingToggle.AUTO_HEART_RATE,
                    title = "手表自动心率监测",
                    subtitle = "佩戴时由手表固件自动定时记录心率，连接即同步",
                    checked = it.autoHeartRateEnabled,
                )
            },
            settings.takeIf { it.supportsAutoBloodPressure }?.let {
                DailyToggleRowSpec(
                    toggle = WearableDailySettingToggle.AUTO_BLOOD_PRESSURE,
                    title = "手表自动血压监测",
                    subtitle = "佩戴时由手表固件自动记录血压变化",
                    checked = it.autoBloodPressureEnabled,
                )
            },
            settings.takeIf { it.supportsAutoBloodOxygen }?.let {
                DailyToggleRowSpec(
                    toggle = WearableDailySettingToggle.AUTO_BLOOD_OXYGEN,
                    title = "夜间自动血氧监测",
                    subtitle = "夜间佩戴时自动监测血氧波动",
                    checked = it.autoBloodOxygenEnabled,
                )
            },
            settings.takeIf { it.supportsRaiseToWake }?.let {
                DailyToggleRowSpec(
                    toggle = WearableDailySettingToggle.RAISE_TO_WAKE,
                    title = "抬腕亮屏",
                    subtitle = "抬起手腕自动点亮表盘",
                    checked = it.raiseToWakeEnabled,
                )
            },
            settings.takeIf { it.supportsSedentaryReminder }?.let {
                DailyToggleRowSpec(
                    toggle = WearableDailySettingToggle.SEDENTARY_REMINDER,
                    title = "久坐提醒",
                    subtitle = formatSedentaryReminderSubtitle(it.sedentaryThresholdMinutes),
                    checked = it.sedentaryReminderEnabled,
                )
            },
            settings.takeIf { it.supportsTimeFormat24h }?.let {
                DailyToggleRowSpec(
                    toggle = WearableDailySettingToggle.TIME_FORMAT_24H,
                    title = "24 小时制",
                    subtitle = "切换表盘时间显示格式",
                    checked = it.timeFormat24hEnabled,
                )
            },
        )

        Column(
            modifier = Modifier.padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            toggleItems.forEach { item ->
                DailySettingSwitchRow(
                    title = item.title,
                    subtitle = item.subtitle,
                    checked = item.checked == true,
                    enabled = !busy && !settings.isLoading && item.checked != null,
                    onCheckedChange = { checked -> onToggle(item.toggle, checked) },
                )
            }
        }

        if (settings.supportsFindDevice) {
            OutlinedButton(
                onClick = onFindDevice,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (busy) Color(0xFFD6E0DD) else Mint),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
            ) {
                Icon(
                    Icons.Outlined.Vibration,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    if (state.isFindingWearableDevice) "正在呼叫手表震动…" else "查找手表",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

private data class DailyToggleRowSpec(
    val toggle: WearableDailySettingToggle,
    val title: String,
    val subtitle: String,
    val checked: Boolean?,
)

@Composable
private fun DailySettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Mint,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFFD6E0DD),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun BluetoothPermissionGuideCard(onRequestPermission: () -> Unit) {
    ReHealthCardBlock {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(MintSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Bluetooth, null, tint = Mint)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text("需要蓝牙权限", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "用于搜索并连接附近的穿戴手表，健康数据先保存在本机",
                    color = Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
            ) {
                Text("去授权", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun MyDeviceStatusCard(
    state: RingUiState,
    busyBluetoothOperation: Boolean,
    onSync: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onScan: () -> Unit,
    onRetryCloudBinding: () -> Unit,
) {
    val effectiveState = effectiveConnectionState(state)
    val batteryBadge = formatBatteryBadgeText(state.batteryLevel, state.isBatteryCharging)
    val statusColors = connectionPillColors(effectiveState)

    ReHealthCardBlock {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "我的设备",
                color = Muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (batteryBadge != null) {
                    val isLowBattery = !state.isBatteryCharging && (state.batteryLevel ?: 100) <= 20
                    val badgeBg = if (isLowBattery) Color(0xFFFFF3E0) else MintSoft
                    val badgeFg = if (isLowBattery) Color(0xFFB76E16) else Mint
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(badgeBg)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            if (state.isBatteryCharging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(batteryBadge, color = badgeFg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(statusColors.first)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        connectionLabel(effectiveState),
                        color = statusColors.second,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val highlightIcon = state.connectedDevice != null || state.hasBoundBluetoothDevice
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (highlightIcon) MintSoft else Color(0xFFF3F6F5)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(
                        if (state.activeProductCode == DEFAULT_MRD_PRODUCT_CODE) R.drawable.smart_ring
                        else R.drawable.mt116_watch,
                    ),
                    contentDescription = deviceDisplayName(state),
                    modifier = Modifier.size(56.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    deviceDisplayName(state),
                    color = Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                val secondaryInfo = when {
                    state.connectedDevice != null && state.acquisitionMode == RingAcquisitionMode.CLOUD ->
                        "IMEI ••••${state.connectedDevice.address.takeLast(4)}"
                    state.connectedDevice != null ->
                        "${state.connectedDevice.address} · RSSI ${state.connectedDevice.rssi?.let { "$it dBm" } ?: "--"}"
                    state.hasBoundBluetoothDevice ->
                        "已保存本账号手表绑定，点击下方按钮即可快速重连"
                    state.acquisitionMode == RingAcquisitionMode.CLOUD ->
                        "请在下方输入手表 IMEI 完成云端绑定"
                    else ->
                        "搜索并连接附近的穿戴手表"
                }
                Text(
                    secondaryInfo,
                    color = Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }

        Text(
            if (state.acquisitionMode == RingAcquisitionMode.CLOUD) {
                "支持从云米云端同步心率、血氧、血压等健康数据"
            } else {
                "支持同步心率、血氧、血压、睡眠、步数等日常健康数据"
            },
            color = Muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 10.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF6FAF9))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "本机已保存 ${state.collectedMetricCount} 项数据",
                color = Ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "最近同步：${state.lastSyncAt?.let(::formatSyncTime) ?: "暂未同步"}",
                color = Muted,
                fontSize = 11.sp,
            )
        }

        if (shouldShowCloudBindingRetry(state)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFFF7E8))
                    .clickable(onClick = onRetryCloudBinding)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "云端绑定未完成，点击重试",
                    color = Color(0xFFB77416),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "重试",
                    color = Color(0xFFB77416),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (state.message != null) {
            Text(
                state.message,
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (state.isSyncing) {
            LinearProgressIndicator(
                progress = { state.syncProgress / 100f },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                color = Mint,
                trackColor = MintSoft,
            )
            Text(
                "正在同步 ${state.syncProgress}%",
                color = Mint,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        DevicePrimaryActions(
            state = state,
            actionMode = resolveDeviceActionMode(state),
            busyBluetoothOperation = busyBluetoothOperation,
            onSync = onSync,
            onDisconnect = onDisconnect,
            onReconnect = onReconnect,
            onScan = onScan,
        )
    }
}

@Composable
private fun DevicePrimaryActions(
    state: RingUiState,
    actionMode: DeviceActionMode,
    busyBluetoothOperation: Boolean,
    onSync: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onScan: () -> Unit,
) {
    when (actionMode) {
        DeviceActionMode.CONNECTED -> {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onSync,
                    enabled = !state.isSyncing && !state.isScanning,
                    modifier = Modifier.weight(1.25f).height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) {
                    Text(
                        if (state.isSyncing) "同步中 ${state.syncProgress}%" else "立即同步",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFFD6E0DD)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink),
                ) {
                    Text("断开连接", fontWeight = FontWeight.Medium)
                }
            }
            if (state.acquisitionMode == RingAcquisitionMode.BLUETOOTH) {
                TextButton(
                    onClick = onScan,
                    enabled = !busyBluetoothOperation,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                ) {
                    Text(
                        if (state.isScanning) "正在搜索其他设备…" else "搜索其他设备",
                        color = Mint,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        DeviceActionMode.BOUND_DISCONNECTED -> {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onReconnect,
                    enabled = !busyBluetoothOperation,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) {
                    Text(
                        if (state.connectionState == RingConnectionState.CONNECTING) "正在重连…" else "重新连接",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = onScan,
                    enabled = !busyBluetoothOperation,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Mint),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
                ) {
                    Text(
                        if (state.isScanning) "搜索中…" else "搜索附近设备",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        DeviceActionMode.UNBOUND_BLUETOOTH -> {
            Button(
                onClick = onScan,
                enabled = !busyBluetoothOperation,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(50.dp),
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
            ) {
                Text(
                    if (state.isScanning) "正在搜索附近穿戴设备…" else "搜索附近穿戴设备",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        DeviceActionMode.UNBOUND_CLOUD -> Unit
    }
}

@Composable
private fun ViomiBindingCard(
    connected: Boolean,
    expanded: Boolean,
    imei: String,
    isSyncing: Boolean,
    onImeiChanged: (String) -> Unit,
    onToggleExpanded: () -> Unit,
    onBind: () -> Unit,
) {
    ReHealthCardBlock {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (connected) Modifier.clickable(onClick = onToggleExpanded) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (connected) "更换云米云端手表" else "绑定云米云端手表",
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "输入手表 IMEI。云米密钥和 AccessToken 只保存在 ReHealth 后端。",
                    color = Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (connected) {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = Muted,
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                OutlinedTextField(
                    value = imei,
                    onValueChange = onImeiChanged,
                    label = { Text("手表 IMEI") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                Button(
                    onClick = onBind,
                    enabled = imei.length >= 8 && !isSyncing,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) {
                    Text("验证并绑定")
                }
            }
        }
    }
}

@Composable
private fun ScannedDeviceCard(
    device: RingDevice,
    isConnected: Boolean,
    connectEnabled: Boolean,
    onConnect: () -> Unit,
) {
    ReHealthCardBlock {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).background(MintSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Devices, null, tint = Mint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 8.dp)) {
                Text(
                    device.name?.takeIf { it.isNotBlank() } ?: "穿戴设备",
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${device.address} · ${device.rssi?.let { "$it dBm" } ?: "--"}",
                    color = Muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Button(
                onClick = onConnect,
                enabled = connectEnabled,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
            ) {
                Text(if (isConnected) "已连接" else "连接")
            }
        }
    }
}

@Composable
private fun AdvancedSamplingCard(
    state: RingUiState,
    expanded: Boolean,
    permissionGranted: Boolean,
    customMeasurementInterval: String,
    customUploadInterval: String,
    notificationPermissionDenied: Boolean,
    onToggleExpanded: () -> Unit,
    onCustomMeasurementIntervalChange: (String) -> Unit,
    onCustomUploadIntervalChange: (String) -> Unit,
    onMeasurementIntervalChanged: (Int) -> Unit,
    onUploadIntervalChanged: (Int) -> Unit,
    onToggleBackgroundCollection: () -> Unit,
) {
    val isCloudMode = state.acquisitionMode == RingAcquisitionMode.CLOUD
    ReHealthCardBlock {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleExpanded),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MintSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.NotificationsActive, null, tint = Mint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text(
                    if (isCloudMode) "云端主动测量（可选）" else "高级后台主动采样（可选）",
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
                Text(
                    when {
                        state.backgroundCollectionEnabled ->
                            "已开启 · 每 ${state.measurementIntervalMinutes} 分钟主动测量"
                        isCloudMode ->
                            "默认关闭 · 由云米服务器定时调度测量"
                        else ->
                            "默认关闭 · 日常佩戴由手表自动记录并在连接时同步"
                    },
                    color = if (state.backgroundCollectionEnabled) Mint else Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = Muted,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(top = 12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF6FAF9))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(
                        if (isCloudMode) {
                            "开启后将由服务器定时唤醒云米手表主动测量，会增加手表耗电。"
                        } else {
                            "开启后手机会常驻通知栏定时唤醒手表加测，会增加手表与手机耗电。"
                        },
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }
                IntervalSelectorSection(
                    title = "测量间隔",
                    options = listOf(3, 5, 10, 15, 30, 60),
                    selected = state.measurementIntervalMinutes,
                    optionLabel = { "$it 分钟" },
                    customValue = customMeasurementInterval,
                    customLabel = "自定义 3–60 分钟",
                    validRange = 3..60,
                    onCustomValueChange = onCustomMeasurementIntervalChange,
                    onSelected = onMeasurementIntervalChanged,
                )
                if (!isCloudMode) {
                    IntervalSelectorSection(
                        title = "上传间隔（数据先保存在本机）",
                        options = listOf(30, 60, 120, 240, 720, 1440),
                        selected = state.uploadIntervalMinutes,
                        optionLabel = ::formatInterval,
                        customValue = customUploadInterval,
                        customLabel = "自定义 30–1440 分钟",
                        validRange = 30..1440,
                        onCustomValueChange = onCustomUploadIntervalChange,
                        onSelected = onUploadIntervalChanged,
                    )
                }
                Button(
                    onClick = onToggleBackgroundCollection,
                    enabled = if (isCloudMode) {
                        state.connectedDevice != null
                    } else {
                        canChangeBackgroundCollection(
                            backgroundCollectionEnabled = state.backgroundCollectionEnabled,
                            bluetoothPermissionGranted = permissionGranted,
                            hasBoundBluetoothDevice = state.hasBoundBluetoothDevice,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.backgroundCollectionEnabled) Color(0xFFF1F4F3) else Mint,
                        contentColor = if (state.backgroundCollectionEnabled) Ink else Color.White,
                    ),
                ) {
                    Text(if (state.backgroundCollectionEnabled) "关闭主动测量" else "启用主动测量")
                }
                if (notificationPermissionDenied) {
                    Text(
                        "需要通知权限才能清晰展示后台采集状态，请授权后重试。",
                        color = Color(0xFFC76555),
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingActionBlock(
    isConnected: Boolean,
    onComplete: () -> Unit,
) {
    Column {
        Button(
            onClick = onComplete,
            enabled = isConnected,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint),
        ) {
            Text(
                if (isConnected) "完成设置，进入主页" else "请先连接设备",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            "连接成功后，我们会同步设备数据并进入主页。",
            color = Muted,
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        )
        // 暂时没有设备：跳过配对，直接进入主页（仍会标记首次引导已完成）
        OutlinedButton(
            onClick = onComplete,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
            border = BorderStroke(1.dp, Mint),
        ) {
            Text("暂时没有设备，先跳过", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun IntervalSelectorSection(
    title: String,
    options: List<Int>,
    selected: Int,
    optionLabel: (Int) -> String,
    customValue: String,
    customLabel: String,
    validRange: IntRange,
    onCustomValueChange: (String) -> Unit,
    onSelected: (Int) -> Unit,
) {
    Text(
        title,
        color = Ink,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = 12.dp),
    )
    IntervalButtons(
        options = options,
        selected = selected,
        label = optionLabel,
        onSelected = onSelected,
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = customValue,
            onValueChange = onCustomValueChange,
            label = { Text(customLabel, fontSize = 10.sp) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = { customValue.toIntOrNull()?.let(onSelected) },
            enabled = customValue.toIntOrNull() in validRange,
            colors = ButtonDefaults.buttonColors(containerColor = Mint),
        ) { Text("应用") }
    }
}

@Composable
private fun IntervalButtons(
    options: List<Int>,
    selected: Int,
    label: (Int) -> String,
    onSelected: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
        options.chunked(2).forEach { rowOptions ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                rowOptions.forEach { option ->
                    OutlinedButton(
                        onClick = { onSelected(option) },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, if (option == selected) Mint else Color(0xFFDCE5E2)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (option == selected) MintSoft else Color.Transparent,
                            contentColor = if (option == selected) Mint else Ink,
                        ),
                    ) {
                        Text(label(option), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private fun formatInterval(minutes: Int): String = when {
    minutes < 60 -> "$minutes 分钟"
    minutes % 60 == 0 -> "${minutes / 60} 小时"
    else -> "${minutes / 60} 小时 ${minutes % 60} 分"
}

private fun requiredBluetoothPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

private fun hasBluetoothPermission(context: Context): Boolean {
    return requiredBluetoothPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

internal fun canStartBluetoothScan(
    permissionGranted: Boolean,
    isScanning: Boolean,
    isSyncing: Boolean,
): Boolean = permissionGranted && !isScanning && !isSyncing

internal fun canChangeBackgroundCollection(
    backgroundCollectionEnabled: Boolean,
    bluetoothPermissionGranted: Boolean,
    hasBoundBluetoothDevice: Boolean,
): Boolean = backgroundCollectionEnabled ||
    (bluetoothPermissionGranted && hasBoundBluetoothDevice)

internal fun requiresNotificationPermission(context: Context): Boolean =
    requiresNotificationPermission(
        sdkInt = Build.VERSION.SDK_INT,
        permissionGranted = ContextCompat.checkSelfPermission(
            context,
            POST_NOTIFICATIONS_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED,
    )

internal fun requiresNotificationPermission(
    sdkInt: Int,
    permissionGranted: Boolean,
): Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU && !permissionGranted

private const val POST_NOTIFICATIONS_PERMISSION = "android.permission.POST_NOTIFICATIONS"

private fun connectionLabel(state: RingConnectionState): String = when (state) {
    RingConnectionState.SCANNING -> "搜索中"
    RingConnectionState.CONNECTING -> "连接中"
    RingConnectionState.CONNECTED -> "已连接"
    RingConnectionState.SYNCING -> "同步中"
    RingConnectionState.ERROR -> "异常"
    RingConnectionState.UNSUPPORTED -> "不支持蓝牙"
    RingConnectionState.PERMISSION_REQUIRED -> "需要权限"
    RingConnectionState.BLUETOOTH_OFF -> "蓝牙未开启"
    RingConnectionState.DISCONNECTED -> "未连接"
}

private fun connectionPillColors(state: RingConnectionState): Pair<Color, Color> = when (state) {
    RingConnectionState.CONNECTED,
    RingConnectionState.SYNCING,
    RingConnectionState.CONNECTING,
    RingConnectionState.SCANNING -> MintSoft to Mint
    RingConnectionState.ERROR,
    RingConnectionState.PERMISSION_REQUIRED,
    RingConnectionState.BLUETOOTH_OFF -> Color(0xFFFDECE9) to Color(0xFFC76555)
    RingConnectionState.DISCONNECTED,
    RingConnectionState.UNSUPPORTED -> Color(0xFFF1F4F3) to Muted
}
