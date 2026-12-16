package com.rehealth.genie.ui

import android.os.Build
import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.WearableDailySettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceBindingScreenTest {
    @Test
    fun bluetoothScanRequiresPermissionAndIdleState() {
        assertFalse(canStartBluetoothScan(permissionGranted = false, isScanning = false, isSyncing = false))
        assertFalse(canStartBluetoothScan(permissionGranted = true, isScanning = true, isSyncing = false))
        assertFalse(canStartBluetoothScan(permissionGranted = true, isScanning = false, isSyncing = true))
        assertTrue(canStartBluetoothScan(permissionGranted = true, isScanning = false, isSyncing = false))
    }

    @Test
    fun backgroundCollectionRequiresBindingAndBluetoothPermissionButCanAlwaysBeStopped() {
        assertFalse(canChangeBackgroundCollection(false, false, false))
        assertFalse(canChangeBackgroundCollection(false, true, false))
        assertFalse(canChangeBackgroundCollection(false, false, true))
        assertTrue(canChangeBackgroundCollection(false, true, true))
        assertTrue(canChangeBackgroundCollection(true, false, false))
    }

    @Test
    fun notificationPermissionIsRequestedOnlyOnAndroid13AndLater() {
        assertFalse(requiresNotificationPermission(Build.VERSION_CODES.S_V2, permissionGranted = false))
        assertTrue(requiresNotificationPermission(Build.VERSION_CODES.TIRAMISU, permissionGranted = false))
        assertFalse(requiresNotificationPermission(Build.VERSION_CODES.TIRAMISU, permissionGranted = true))
    }

    @Test
    fun developerDebugTitleTapTogglesVisibilityAfterFiveConsecutiveTaps() {
        var state = DeveloperDebugTapState()
        assertFalse(state.visible)

        repeat(4) { index ->
            state = registerDeveloperDebugTitleTap(state, nowMillis = 1_000L + index * 200L)
            assertFalse(state.visible)
            assertEquals(index + 1, state.tapCount)
        }

        state = registerDeveloperDebugTitleTap(state, nowMillis = 1_800L)
        assertTrue(state.visible)
        assertEquals(0, state.tapCount)

        repeat(4) { index ->
            state = registerDeveloperDebugTitleTap(state, nowMillis = 5_000L + index * 200L)
            assertTrue(state.visible)
        }
        state = registerDeveloperDebugTitleTap(state, nowMillis = 5_800L)
        assertFalse(state.visible)
        assertEquals(0, state.tapCount)
    }

    @Test
    fun developerDebugTitleTapResetsStreakAfterTimeoutWindow() {
        var state = DeveloperDebugTapState()
        repeat(4) { index ->
            state = registerDeveloperDebugTitleTap(state, nowMillis = 1_000L + index * 200L)
        }
        assertEquals(4, state.tapCount)

        state = registerDeveloperDebugTitleTap(
            state,
            nowMillis = 1_600L + DEVELOPER_DEBUG_TAP_WINDOW_MILLIS + 1L,
        )
        assertFalse(state.visible)
        assertEquals(1, state.tapCount)
    }

    @Test
    fun batteryBadgeTextFormatsPercentChargingAndClampsBounds() {
        assertNull(formatBatteryBadgeText(null, isCharging = false))
        assertNull(formatBatteryBadgeText(null, isCharging = true))
        assertEquals("电量 85%", formatBatteryBadgeText(85, isCharging = false))
        assertEquals("充电中 · 85%", formatBatteryBadgeText(85, isCharging = true))
        assertEquals("电量 100%", formatBatteryBadgeText(120, isCharging = false))
        assertEquals("充电中 · 0%", formatBatteryBadgeText(-5, isCharging = true))
    }

    @Test
    fun deviceDisplayNameReflectsConnectedBoundAndUnboundStates() {
        assertEquals(
            "MT116",
            deviceDisplayName(RingUiState(connectedDevice = RingDevice("AA:BB", "MT116", -45))),
        )
        assertEquals(
            "穿戴设备",
            deviceDisplayName(RingUiState(connectedDevice = RingDevice("AA:BB", null, -45))),
        )
        assertEquals(
            "云米云端手表",
            deviceDisplayName(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.CLOUD,
                    connectedDevice = RingDevice("12345678", "", null),
                ),
            ),
        )
        assertEquals(
            "已绑定穿戴设备",
            deviceDisplayName(RingUiState(hasBoundBluetoothDevice = true)),
        )
        assertEquals(
            "尚未连接穿戴设备",
            deviceDisplayName(RingUiState(hasBoundBluetoothDevice = false)),
        )
    }

    @Test
    fun deviceActionModeResolvesConnectedBoundUnboundAndCloudModes() {
        assertEquals(
            DeviceActionMode.CONNECTED,
            resolveDeviceActionMode(
                RingUiState(connectedDevice = RingDevice("AA:BB", "MT116", -50)),
            ),
        )
        assertEquals(
            DeviceActionMode.BOUND_DISCONNECTED,
            resolveDeviceActionMode(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = null,
                    hasBoundBluetoothDevice = true,
                ),
            ),
        )
        assertEquals(
            DeviceActionMode.UNBOUND_BLUETOOTH,
            resolveDeviceActionMode(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = null,
                    hasBoundBluetoothDevice = false,
                ),
            ),
        )
        assertEquals(
            DeviceActionMode.UNBOUND_CLOUD,
            resolveDeviceActionMode(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.CLOUD,
                    connectedDevice = null,
                    hasBoundBluetoothDevice = false,
                ),
            ),
        )
    }

    @Test
    fun cloudBindingRetryShowsOnlyForConnectedBluetoothFailure() {
        val device = RingDevice("AA:BB", "MT116", -42)
        assertTrue(
            shouldShowCloudBindingRetry(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = device,
                    cloudBindingFailed = true,
                ),
            ),
        )
        assertFalse(
            shouldShowCloudBindingRetry(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = device,
                    cloudBindingFailed = false,
                ),
            ),
        )
        assertFalse(
            shouldShowCloudBindingRetry(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = null,
                    cloudBindingFailed = true,
                ),
            ),
        )
        assertFalse(
            shouldShowCloudBindingRetry(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.CLOUD,
                    connectedDevice = device,
                    cloudBindingFailed = true,
                ),
            ),
        )
    }

    @Test
    fun effectiveConnectionStatePrioritizesSyncingAndScanning() {
        assertEquals(
            RingConnectionState.SYNCING,
            effectiveConnectionState(
                RingUiState(
                    connectionState = RingConnectionState.CONNECTED,
                    isSyncing = true,
                ),
            ),
        )
        assertEquals(
            RingConnectionState.SCANNING,
            effectiveConnectionState(
                RingUiState(
                    connectionState = RingConnectionState.DISCONNECTED,
                    isScanning = true,
                ),
            ),
        )
        assertEquals(
            RingConnectionState.CONNECTING,
            effectiveConnectionState(
                RingUiState(connectionState = RingConnectionState.CONNECTING),
            ),
        )
    }

    @Test
    fun wearableDailySettingsCardVisibilityRequiresConnectedBluetoothAndSupportedControl() {
        val device = RingDevice("AA:BB", "MT116", -48)
        val supported = WearableDailySettings(
            isSupported = true,
            supportsAutoHeartRate = true,
            autoHeartRateEnabled = true,
        )

        assertTrue(
            shouldShowWearableDailySettingsCard(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = device,
                    wearableDailySettings = supported,
                ),
            ),
        )
        assertFalse(
            shouldShowWearableDailySettingsCard(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = null,
                    wearableDailySettings = supported,
                ),
            ),
        )
        assertFalse(
            shouldShowWearableDailySettingsCard(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.CLOUD,
                    connectedDevice = device,
                    wearableDailySettings = supported,
                ),
            ),
        )
        assertFalse(
            shouldShowWearableDailySettingsCard(
                RingUiState(
                    acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                    connectedDevice = device,
                    wearableDailySettings = WearableDailySettings(isSupported = true),
                ),
            ),
        )
    }

    @Test
    fun sedentaryReminderSubtitleFormatsHoursOrMinutes() {
        assertEquals("久坐超过 1 小时震动提醒活动", formatSedentaryReminderSubtitle(60))
        assertEquals("久坐超过 2 小时震动提醒活动", formatSedentaryReminderSubtitle(120))
        assertEquals("久坐超过 45 分钟震动提醒活动", formatSedentaryReminderSubtitle(45))
        assertEquals("久坐超过 1 小时震动提醒活动", formatSedentaryReminderSubtitle(0))
    }
}
