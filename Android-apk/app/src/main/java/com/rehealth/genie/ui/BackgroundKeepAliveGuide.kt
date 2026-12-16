package com.rehealth.genie.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted

internal enum class KeepAliveRomFamily {
    COLOR_OS,
    MIUI_HYPER_OS,
    HARMONY_MAGIC_OS,
    ORIGIN_OS,
    GENERIC_ANDROID,
}

internal data class RomKeepAliveGuide(
    val romFamily: KeepAliveRomFamily,
    val romLabel: String,
    val isIgnoringBatteryOptimizations: Boolean,
    val statusText: String,
    val pathInstruction: String,
    val autoStartTip: String,
)

internal fun resolveRomKeepAliveGuide(
    manufacturer: String?,
    brand: String?,
    isIgnoringBatteryOptimizations: Boolean,
): RomKeepAliveGuide {
    val fingerprint = listOfNotNull(manufacturer, brand)
        .joinToString(" ")
        .trim()
        .lowercase()

    val (romFamily, romLabel, pathInstruction) = when {
        listOf("oneplus", "oppo", "realme").any { it in fingerprint } -> Triple(
            KeepAliveRomFamily.COLOR_OS,
            "一加 / OPPO / realme（ColorOS）",
            "设置 → 应用 → 应用管理 → 睿禾精灵 → 耗电管理 → 开启“允许完全后台行为”与“允许应用自启动”",
        )
        listOf("xiaomi", "redmi", "poco").any { it in fingerprint } -> Triple(
            KeepAliveRomFamily.MIUI_HYPER_OS,
            "小米 / Redmi（澎湃 OS / MIUI）",
            "设置 → 应用设置 → 睿禾精灵 → 省电策略 → 选择“无限制”并开启自启动",
        )
        listOf("huawei", "honor").any { it in fingerprint } -> Triple(
            KeepAliveRomFamily.HARMONY_MAGIC_OS,
            "华为 / 荣耀（HarmonyOS / MagicOS）",
            "设置 → 应用和服务 → 应用启动管理 → 找到睿禾精灵关闭“自动管理”，勾选允许后台活动",
        )
        listOf("vivo", "iqoo").any { it in fingerprint } -> Triple(
            KeepAliveRomFamily.ORIGIN_OS,
            "vivo / iQOO（OriginOS）",
            "设置 → 电池 → 后台耗电管理 → 找到睿禾精灵选择“允许后台高耗电”",
        )
        else -> Triple(
            KeepAliveRomFamily.GENERIC_ANDROID,
            "标准 Android 电池策略",
            "设置 → 应用 → 睿禾精灵 → 电池 → 选择“不受限制”",
        )
    }

    val statusText = if (isIgnoringBatteryOptimizations) {
        "系统后台运行保护已开启"
    } else {
        "锁屏不断连 · 后台运行保护"
    }
    val autoStartTip = if (isIgnoringBatteryOptimizations) {
        "已豁免系统电池优化；若仍偶发断连，可确认自启动已开启：$pathInstruction"
    } else {
        "为防止手机锁屏后误杀蓝牙连接，建议开启无限制后台耗电：$pathInstruction"
    }

    return RomKeepAliveGuide(
        romFamily = romFamily,
        romLabel = romLabel,
        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
        statusText = statusText,
        pathInstruction = pathInstruction,
        autoStartTip = autoStartTip,
    )
}

internal fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return runCatching { powerManager.isIgnoringBatteryOptimizations(context.packageName) }
        .getOrDefault(false)
}

internal fun buildAppKeepAliveSettingsIntents(packageName: String): List<Intent> = listOf(
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)

internal fun openAppKeepAliveSettings(context: Context): Boolean {
    for (intent in buildAppKeepAliveSettingsIntents(context.packageName)) {
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true
    }
    return false
}

@Composable
internal fun BackgroundKeepAliveGuideCard(
    guide: RomKeepAliveGuide,
    onOpenSettings: () -> Unit,
) {
    var expandedWhenProtected by remember(guide.isIgnoringBatteryOptimizations) {
        mutableStateOf(false)
    }

    ReHealthCardBlock {
        if (guide.isIgnoringBatteryOptimizations) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expandedWhenProtected = !expandedWhenProtected },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MintSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = Mint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp, end = 8.dp),
                ) {
                    Text(
                        guide.statusText,
                        color = Mint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${guide.romLabel} · 点击查看自启动建议",
                        color = Muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Icon(
                    if (expandedWhenProtected) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expandedWhenProtected) "收起" else "展开",
                    tint = Muted,
                )
            }
            AnimatedVisibility(visible = expandedWhenProtected) {
                Column(Modifier.padding(top = 10.dp)) {
                    KeepAlivePathBox(
                        romLabel = guide.romLabel,
                        pathInstruction = guide.pathInstruction,
                    )
                    TextButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("前往应用后台设置", color = Mint, fontSize = 12.sp)
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFF4E3)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.BatteryChargingFull,
                        contentDescription = null,
                        tint = Color(0xFFB77416),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    Text(
                        guide.statusText,
                        color = Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "开启后台运行权限，避免锁屏后系统断连影响自动同步",
                        color = Muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            KeepAlivePathBox(
                romLabel = guide.romLabel,
                pathInstruction = guide.pathInstruction,
                modifier = Modifier.padding(top = 10.dp),
            )
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Mint),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
            ) {
                Text("前往应用后台设置", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun KeepAlivePathBox(
    romLabel: String,
    pathInstruction: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF6FAF9))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            romLabel,
            color = Ink,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            pathInstruction,
            color = Muted,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}
