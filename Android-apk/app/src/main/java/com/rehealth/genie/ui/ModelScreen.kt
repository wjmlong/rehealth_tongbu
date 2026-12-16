package com.rehealth.genie.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.phm.ModelInputStage
import com.rehealth.genie.phm.ModelInputStatus
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted

@Composable
internal fun ModelScreen(
    state: RingUiState,
    canonicalRiskStatus: androidx.compose.runtime.State<RemoteFeatureEvaluateStatus?>,
    isLoggedIn: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    val inputs = remember(state.measurements, state.sleep, state.activity) {
        modelInputsFromRingState(state)
    }
    val readyCoreCount = inputs.count { it.stage == ModelInputStage.FEATURE_EXTRACTED }
    val featureCount = state.supportedFeatures.size
    val confirmedRisk = canonicalRiskStatus.value?.confirmedRiskScore != null
    val step2Complete = readyCoreCount > 0 || canonicalRiskStatus.value?.factorValues?.isNotEmpty() == true
    val step4Complete = state.patientMvp?.interventionPlan?.isNotEmpty() == true
    val riskStatus = canonicalRiskStatus.value
    Page(
        title = "健康评估引擎与数据隐私",
        subtitle = "端侧特征整理与云端心血管风险评估（CVD-16）· 仅供健康参考",
        onBack = onBack,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReHealthCardBlock {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MintSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.SmartToy, null, tint = Mint, modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            if (readyCoreCount > 0) "本机特征已采集" else "等待穿戴数据采集",
                            color = if (readyCoreCount > 0) Mint else Ink,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                        Text(
                            "核心穿戴指标已就绪 $readyCoreCount/5 项 · 设备扩展能力 $featureCount 项",
                            color = Muted,
                            fontSize = 11.sp,
                        )
                    }
                    Text(
                        "$readyCoreCount/5",
                        color = if (readyCoreCount > 0) Mint else Muted,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            SectionTitle("云端心血管风险评估状态（CVD-16）")
            ReHealthCardBlock {
                RemoteFeatureEvaluateRow(canonicalRiskStatus)
            }
            SectionTitle("端侧学习流程")
            ReHealthCardBlock {
                ModelPipelineRow(
                    "1",
                    "穿戴数据采集",
                    if (readyCoreCount > 0) "已采集 $readyCoreCount/5 项核心指标" else "等待绑定穿戴设备并同步",
                    readyCoreCount > 0,
                )
                ModelPipelineRow(
                    "2",
                    "本地特征工程",
                    if (step2Complete) "趋势与 16 维特征已整理" else "等待穿戴数据或档案特征",
                    step2Complete,
                )
                ModelPipelineRow(
                    "3",
                    "云端心血管风险评估",
                    if (confirmedRisk) "已返回风险百分比（CVD-16 · 非医疗诊断）" else "待确认或等待补充输入",
                    confirmedRisk,
                )
                ModelPipelineRow(
                    "4",
                    "个性化学习",
                    if (step4Complete) "已生成个性化干预建议" else "随每日同步与登录档案持续更新",
                    step4Complete,
                )
            }
            SectionTitle("穿戴健康数据输入")
            ReHealthCardBlock {
                inputs.forEachIndexed { index, input ->
                    ModelInputRow(input)
                    if (index != inputs.lastIndex) HorizontalDivider(color = Line)
                }
            }
            SectionTitle("本机特征与评估状态")
            ReHealthCardBlock {
                StatusRow("穿戴核心指标", "$readyCoreCount/5 项已采集")
                StatusRow("云端模型版本", riskStatus?.modelVersion?.takeIf(String::isNotBlank) ?: "未评估")
                StatusRow("评估状态", riskStatus?.modeLabel ?: "检查中")
                StatusRow("最近设备同步", state.lastSyncAt?.let(::formatSyncTime) ?: "待同步")
            }
            SectionTitle("隐私与数据状态")
            ReHealthCardBlock {
                modelPrivacyStatusRows(isLoggedIn).forEach { (label, value) ->
                    StatusRow(label, value)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(MintSoft).padding(14.dp),
            ) {
                Icon(Icons.Outlined.Shield, null, tint = Mint, modifier = Modifier.size(18.dp))
                Text(
                    "穿戴数据先在本机形成趋势与特征；风险百分比与健康建议仅供管理参考，不能替代医疗诊断。",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                "PHM Core 1.0.0 · 特征引擎 0.1.0 · 风险模型 0.1.0",
                color = Muted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ModelPipelineRow(step: String, title: String, status: String, complete: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(30.dp).clip(CircleShape)
                .background(if (complete) Mint else Color(0xFFFFF2D8)),
            contentAlignment = Alignment.Center,
        ) {
            Text(step, color = if (complete) Color.White else Color(0xFFD38B18), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(status, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Text(if (complete) "完成" else "进行中", color = if (complete) Mint else Color(0xFFD38B18), fontSize = 11.sp)
    }
}

@Composable
private fun ModelInputRow(input: ModelInputStatus) {
    val status = when (input.stage) {
        ModelInputStage.READY -> "数据就绪"
        ModelInputStage.FEATURE_EXTRACTED -> "特征已提取"
        ModelInputStage.LEARNING -> "参与学习"
        ModelInputStage.AWAITING_DATA -> "待采集"
    }
    val color = when (input.stage) {
        ModelInputStage.READY -> Color(0xFF6587FF)
        ModelInputStage.FEATURE_EXTRACTED -> Color(0xFF2DA8A0)
        ModelInputStage.LEARNING -> Mint
        ModelInputStage.AWAITING_DATA -> Muted
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(32.dp).clip(CircleShape).background(color.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.DataUsage, null, tint = color, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(input.label, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(input.feature, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        }
        Text(
            status,
            color = color,
            fontSize = 10.sp,
            modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.1f))
                .padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

internal fun modelInputsFromRingState(state: RingUiState): List<ModelInputStatus> =
    listOf(
        ModelInputStatus(
            RingMetricType.HEART_RATE,
            "心率",
            "静息心率、日内波动",
            stageForMeasurement(state, RingMetricType.HEART_RATE),
        ),
        ModelInputStatus(
            RingMetricType.BLOOD_OXYGEN,
            "血氧",
            "均值、低值时长",
            stageForMeasurement(state, RingMetricType.BLOOD_OXYGEN),
        ),
        ModelInputStatus(
            RingMetricType.BLOOD_PRESSURE,
            "血压",
            "收缩压、舒张压",
            stageForMeasurement(state, RingMetricType.BLOOD_PRESSURE),
        ),
        ModelInputStatus(
            RingMetricType.SLEEP,
            "睡眠",
            "时长、阶段、连续性",
            if (state.sleep != null) ModelInputStage.FEATURE_EXTRACTED else ModelInputStage.AWAITING_DATA,
        ),
        ModelInputStatus(
            RingMetricType.STEPS,
            "步数",
            "活动天数、运动频率",
            if (state.activity != null || state.measurements[RingMetricType.STEPS] != null) {
                ModelInputStage.FEATURE_EXTRACTED
            } else {
                ModelInputStage.AWAITING_DATA
            },
        ),
    )

private fun stageForMeasurement(state: RingUiState, type: RingMetricType): ModelInputStage =
    if (state.measurements[type] != null) ModelInputStage.FEATURE_EXTRACTED else ModelInputStage.AWAITING_DATA

internal fun modelPrivacyStatusRows(isLoggedIn: Boolean): List<Pair<String, String>> = listOf(
    "云端健康数据同步" to if (isLoggedIn) {
        "已开启（HTTPS 队列同步）"
    } else {
        "未开启（仅保存在本机 7 天）"
    },
    "本地存储保护" to "应用私有沙盒隔离（登录凭证 AES-256 加密）",
    "照片原图云端留存" to "否（仅提取结构化健康记录）",
    "匿名模型训练共享" to "未开启",
)

@Composable
internal fun StatusRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
        Text(
            value,
            color = when {
                value.contains("待") -> Color(0xFFE39A22)
                value.startsWith("未开启") -> Muted
                else -> Mint
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}
