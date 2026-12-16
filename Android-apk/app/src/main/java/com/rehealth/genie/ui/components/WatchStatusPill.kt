package com.rehealth.genie.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted

internal enum class WatchPillTone {
    CONNECTED,
    SYNCING,
    PENDING,
    DISCONNECTED_BOUND,
    UNBOUND,
}

internal data class WatchStatusPillPresentation(
    val text: String,
    val tone: WatchPillTone,
    val batteryLevel: Int? = null,
    val isCharging: Boolean = false,
)

internal fun watchStatusPillPresentation(state: RingUiState): WatchStatusPillPresentation {
    val isCloudMode = state.acquisitionMode == RingAcquisitionMode.CLOUD
    val deviceName = state.connectedDevice?.name?.takeIf(String::isNotBlank)
        ?: if (isCloudMode) "云米云端手表" else "穿戴设备"

    return when {
        state.isSyncing -> WatchStatusPillPresentation(
            text = "$deviceName · 同步中 ${state.syncProgress.coerceIn(0, 100)}%",
            tone = WatchPillTone.SYNCING,
        )
        state.connectionState == RingConnectionState.CONNECTING -> WatchStatusPillPresentation(
            text = if (isCloudMode) "正在连接云米云端手表…" else "正在连接穿戴设备…",
            tone = WatchPillTone.PENDING,
        )
        state.isScanning || state.connectionState == RingConnectionState.SCANNING -> WatchStatusPillPresentation(
            text = "正在搜索设备…",
            tone = WatchPillTone.PENDING,
        )
        state.connectedDevice != null -> {
            val battery = state.batteryLevel?.coerceIn(0, 100)
            val text = when {
                battery != null && state.isBatteryCharging -> "$deviceName · 充电中 $battery%"
                battery != null -> "$deviceName · 已连接 · $battery%"
                else -> "$deviceName · 已连接"
            }
            WatchStatusPillPresentation(
                text = text,
                tone = WatchPillTone.CONNECTED,
                batteryLevel = battery,
                isCharging = state.isBatteryCharging,
            )
        }
        isCloudMode -> WatchStatusPillPresentation(
            text = "未绑定云米手表 · 点击绑定",
            tone = WatchPillTone.UNBOUND,
        )
        state.hasBoundBluetoothDevice -> WatchStatusPillPresentation(
            text = "穿戴设备未连接 · 点击管理",
            tone = WatchPillTone.DISCONNECTED_BOUND,
        )
        else -> WatchStatusPillPresentation(
            text = "未连接手表 · 点击连接",
            tone = WatchPillTone.UNBOUND,
        )
    }
}

@Composable
internal fun WatchStatusPill(
    state: RingUiState,
    onOpenDeviceBinding: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val presentation = watchStatusPillPresentation(state)
    val isLowBattery = presentation.tone == WatchPillTone.CONNECTED &&
        !presentation.isCharging &&
        (presentation.batteryLevel ?: 100) <= 20

    val backgroundColor = when {
        isLowBattery || presentation.tone == WatchPillTone.DISCONNECTED_BOUND -> Color(0xFFFFF8EB)
        presentation.tone == WatchPillTone.UNBOUND -> Color.White
        else -> MintSoft
    }
    val borderColor = when {
        isLowBattery || presentation.tone == WatchPillTone.DISCONNECTED_BOUND -> Color(0xFFF0D7A7)
        presentation.tone == WatchPillTone.UNBOUND -> Line
        else -> Mint.copy(alpha = 0.25f)
    }
    val accentColor = when {
        isLowBattery || presentation.tone == WatchPillTone.DISCONNECTED_BOUND -> Color(0xFFD38B18)
        presentation.tone == WatchPillTone.UNBOUND -> Muted
        else -> Mint
    }
    val leadingIcon = when {
        presentation.tone == WatchPillTone.SYNCING -> Icons.Outlined.Sync
        presentation.tone == WatchPillTone.CONNECTED && presentation.isCharging -> Icons.Outlined.BatteryChargingFull
        else -> Icons.Outlined.Watch
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(backgroundColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onOpenDeviceBinding)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accentColor),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = presentation.text,
            color = if (presentation.tone == WatchPillTone.UNBOUND) Muted else Ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = "管理穿戴设备",
            tint = Muted,
            modifier = Modifier.size(15.dp),
        )
    }
}
