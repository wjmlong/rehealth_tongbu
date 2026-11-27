package com.rehealth.genie.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rehealth.genie.data.sync.QueueState

/**
 * D3 queue status banner shown at top of screen.
 *
 * States:
 * - Active + terminal failure (`dead_letter` in feedback or upload queue): show explicit failure banner
 * - Active + uploading/pending: "Syncing N ..." (blue)
 * - Paused: "Session expired, tap to login" (clickable)
 * - Active + no pending or failed items: Hidden
 */
internal enum class QueueBannerKind {
    HIDDEN,
    PAUSED,
    FAILED,
    SYNCING,
}

internal data class QueueBannerPresentation(
    val kind: QueueBannerKind,
    val title: String,
    val subtitle: String? = null,
)

internal fun queueBannerPresentation(
    queueState: QueueState,
    pendingCount: Int,
    failedCount: Int,
    isLoggedIn: Boolean = true,
): QueueBannerPresentation = if (!isLoggedIn) {
    QueueBannerPresentation(kind = QueueBannerKind.HIDDEN, title = "")
} else {
    when (queueState) {
        QueueState.Paused -> {
            val total = (pendingCount + failedCount).coerceAtLeast(0)
            QueueBannerPresentation(
                kind = QueueBannerKind.PAUSED,
                title = "会话已过期",
                subtitle = if (total > 0) {
                    "点击重新登录以恢复同步（待处理 $total 条记录）"
                } else {
                    "点击重新登录以恢复数据同步"
                },
            )
        }
        QueueState.Active -> when {
            failedCount > 0 -> QueueBannerPresentation(
                kind = QueueBannerKind.FAILED,
                title = "$failedCount 条本地记录同步失败，请检查登录和网络后重试" +
                    if (pendingCount > 0) "；另有 $pendingCount 条等待同步" else "",
            )
            pendingCount > 0 -> QueueBannerPresentation(
                kind = QueueBannerKind.SYNCING,
                title = "正在同步 $pendingCount 条待上传记录...",
            )
            else -> QueueBannerPresentation(kind = QueueBannerKind.HIDDEN, title = "")
        }
    }
}

@Composable
fun QueueStatusBanner(
    queueState: QueueState,
    pendingCount: Int,
    failedCount: Int,
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoggedIn: Boolean = true,
) {
    val presentation = queueBannerPresentation(queueState, pendingCount, failedCount, isLoggedIn)
    when (presentation.kind) {
        QueueBannerKind.PAUSED -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable(onClick = onLoginClick)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = presentation.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    presentation.subtitle?.let { subtitle ->
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
        QueueBannerKind.FAILED -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = presentation.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        QueueBannerKind.SYNCING -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Sync,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = presentation.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        QueueBannerKind.HIDDEN -> Unit
    }
}
