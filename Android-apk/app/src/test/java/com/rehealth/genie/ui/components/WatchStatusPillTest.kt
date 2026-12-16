package com.rehealth.genie.ui.components

import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchStatusPillTest {
    @Test
    fun `connected device formats name status and battery percent`() {
        val presentation = watchStatusPillPresentation(
            RingUiState(
                connectedDevice = RingDevice("AA:BB:CC:DD", "MT116", -48),
                connectionState = RingConnectionState.CONNECTED,
                batteryLevel = 85,
                isBatteryCharging = false,
            ),
        )

        assertEquals(WatchPillTone.CONNECTED, presentation.tone)
        assertEquals("MT116 · 已连接 · 85%", presentation.text)
        assertEquals(85, presentation.batteryLevel)
    }

    @Test
    fun `connected charging device highlights charging percentage`() {
        val presentation = watchStatusPillPresentation(
            RingUiState(
                connectedDevice = RingDevice("AA:BB:CC:DD", "MT116", -48),
                connectionState = RingConnectionState.CONNECTED,
                batteryLevel = 85,
                isBatteryCharging = true,
            ),
        )

        assertEquals(WatchPillTone.CONNECTED, presentation.tone)
        assertEquals("MT116 · 充电中 85%", presentation.text)
    }

    @Test
    fun `connected device without battery omits percentage`() {
        val presentation = watchStatusPillPresentation(
            RingUiState(
                connectedDevice = RingDevice("AA:BB:CC:DD", "MT116", -48),
                connectionState = RingConnectionState.CONNECTED,
                batteryLevel = null,
            ),
        )

        assertEquals(WatchPillTone.CONNECTED, presentation.tone)
        assertEquals("MT116 · 已连接", presentation.text)
        assertNull(presentation.batteryLevel)
    }

    @Test
    fun `connected device with blank name falls back to wearable label`() {
        val presentation = watchStatusPillPresentation(
            RingUiState(
                connectedDevice = RingDevice("AA:BB:CC:DD", " ", -52),
                connectionState = RingConnectionState.CONNECTED,
                batteryLevel = 72,
            ),
        )

        assertEquals("穿戴设备 · 已连接 · 72%", presentation.text)
    }

    @Test
    fun `syncing takes precedence over connected text and clamps progress`() {
        val presentation = watchStatusPillPresentation(
            RingUiState(
                connectedDevice = RingDevice("AA:BB:CC:DD", "MT116", -48),
                connectionState = RingConnectionState.SYNCING,
                isSyncing = true,
                syncProgress = 45,
                batteryLevel = 85,
            ),
        )

        assertEquals(WatchPillTone.SYNCING, presentation.tone)
        assertEquals("MT116 · 同步中 45%", presentation.text)
    }

    @Test
    fun `connecting and scanning show clear pending states`() {
        val connecting = watchStatusPillPresentation(
            RingUiState(connectionState = RingConnectionState.CONNECTING),
        )
        assertEquals(WatchPillTone.PENDING, connecting.tone)
        assertEquals("正在连接穿戴设备…", connecting.text)

        val scanning = watchStatusPillPresentation(
            RingUiState(isScanning = true, connectionState = RingConnectionState.DISCONNECTED),
        )
        assertEquals(WatchPillTone.PENDING, scanning.tone)
        assertEquals("正在搜索设备…", scanning.text)
    }

    @Test
    fun `bound disconnected and unbound states adapt cleanly for bluetooth and cloud`() {
        val boundDisconnected = watchStatusPillPresentation(
            RingUiState(
                acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                hasBoundBluetoothDevice = true,
            ),
        )
        assertEquals(WatchPillTone.DISCONNECTED_BOUND, boundDisconnected.tone)
        assertEquals("穿戴设备未连接 · 点击管理", boundDisconnected.text)

        val unboundBluetooth = watchStatusPillPresentation(
            RingUiState(
                acquisitionMode = RingAcquisitionMode.BLUETOOTH,
                hasBoundBluetoothDevice = false,
            ),
        )
        assertEquals(WatchPillTone.UNBOUND, unboundBluetooth.tone)
        assertEquals("未连接手表 · 点击连接", unboundBluetooth.text)

        val unboundCloud = watchStatusPillPresentation(
            RingUiState(acquisitionMode = RingAcquisitionMode.CLOUD),
        )
        assertEquals(WatchPillTone.UNBOUND, unboundCloud.tone)
        assertEquals("未绑定云米手表 · 点击绑定", unboundCloud.text)

        val connectedCloud = watchStatusPillPresentation(
            RingUiState(
                acquisitionMode = RingAcquisitionMode.CLOUD,
                connectedDevice = RingDevice("86123456", "", null),
                connectionState = RingConnectionState.CONNECTED,
            ),
        )
        assertEquals(WatchPillTone.CONNECTED, connectedCloud.tone)
        assertEquals("云米云端手表 · 已连接", connectedCloud.text)
    }
}
