package com.rehealth.genie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.features.HealthFeatureExtractor
import com.rehealth.genie.features.HealthMemorySnapshot
import com.rehealth.genie.features.CvdFeatureVector
import com.rehealth.genie.rhi.toClinicalBloodPressureValues
import com.rehealth.genie.rhi.toClinicalLabValues
import com.rehealth.genie.ring.isDisplayableSource
import com.rehealth.genie.ring.simulationDevice
import com.rehealth.genie.data.sync.withoutRestoreMirrors
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.provider.WearableVendor
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted
import java.util.Locale

internal fun String?.riskLevelLabel(): String = when (this?.lowercase()) {
    "low" -> "低"
    "moderate" -> "中"
    "medium" -> "中"
    "high" -> "高"
    "very_high" -> "很高"
    null -> "待评估"
    else -> this
}

internal fun Double?.riskScoreLabel(): String =
    this?.takeIf { it.isFinite() && it in 0.0..1.0 }
        ?.let { String.format(Locale.US, "%.1f%%", it * 100.0) }
        ?: "--"

private val CUFF_BP_FIELDS = setOf("sbp", "dbp")
private val HOSPITAL_LAB_FIELDS = setOf(
    "fasting_glucose",
    "total_cholesterol",
    "ldl",
    "hdl",
    "triglycerides",
)

internal fun missingClinicalInputHint(missingFields: List<String>): String? {
    if (missingFields.isEmpty()) return null
    val normalized = missingFields.map { it.trim().lowercase(Locale.US) }.toSet()
    val missingCuff = CUFF_BP_FIELDS.any(normalized::contains)
    val missingLabs = HOSPITAL_LAB_FIELDS.any(normalized::contains)
    return when {
        missingCuff && missingLabs -> "缺少经核对的上臂袖带血压与医院血检，暂按保守口径评估；请在“我的 → 健康档案”补全"
        missingCuff -> "缺少经核对的上臂袖带血压，暂按保守口径评估；请在“我的 → 健康档案”补全"
        missingLabs -> "缺少经核对的医院血检，暂按保守口径评估；请在“我的 → 健康档案”补全"
        else -> null
    }
}

internal fun remoteFeatureConservativeHint(status: RemoteFeatureEvaluateStatus?): String {
    if (status == null) {
        return "正在整理本机健康特征并请求云端心血管风险评估（仅供参考，非医疗诊断）…"
    }
    val missingHint = missingClinicalInputHint(status.missingFields)
    return when {
        status.isMock == true -> buildString {
            append("云端当前返回模拟评估（未接入真实临床模型），暂不展示风险百分比")
            if (missingHint != null) append("；$missingHint")
        }
        !status.reachable -> buildString {
            append(status.summary)
            if (missingHint != null) append("；$missingHint")
        }
        status.confirmedRiskScore == null -> buildString {
            append("云端心血管风险结果待确认，暂不展示风险百分比")
            if (missingHint != null) append("；$missingHint")
        }
        missingHint != null -> "${status.summary}（$missingHint）"
        else -> status.summary
    }
}

/**
 * Minimal remote feature-evaluate UI status. Holds only display strings, not raw health data.
 * Built to keep business logic outside the composable: parsing happens in
 * [refreshRemoteFeatureEvaluateStatus]; the composable only renders [summary].
 */
internal data class RemoteFeatureEvaluateStatus(
    val reachable: Boolean,
    val isGuest: Boolean = false,
    val modelVersion: String?,
    val isMock: Boolean?,
    val riskLevel: String?,
    val riskScore: Double?,
    val featureContributions: Map<String, Double> = emptyMap(),
    val factorContributions: Map<String, Double> = emptyMap(),
    val factorContributionVersion: String? = null,
    val factorMeasuredComponents: Map<String, Double> = emptyMap(),
    val factorControlSupportComponents: Map<String, Double> = emptyMap(),
    val factorValues: Map<String, String> = emptyMap(),
    val requestId: String? = null,
    val fallbackReason: String? = null,
    val missingFields: List<String> = emptyList(),
    val qualityWarnings: List<String> = emptyList(),
    val summary: String,
) {
    val confirmedRiskScore: Double?
        get() = riskScore?.takeIf { reachable && isMock == false && it.isFinite() && it in 0.0..1.0 }

    val riskPercentageLabel: String
        get() = confirmedRiskScore.riskScoreLabel()

    val modeLabel: String
        get() = when {
            isGuest -> "需登录"
            isMock == true -> "模拟未确认"
            reachable && confirmedRiskScore != null -> "云端模型"
            reachable -> "结果待确认"
            else -> "不可用"
        }
}

internal fun RemoteFeatureEvaluateStatus.toAttributionRiskEvaluation(): AttributionRiskEvaluation =
    AttributionRiskEvaluation(
        riskScore = riskScore,
        riskLevel = riskLevel,
        contributions = factorContributions,
        confirmed = reachable && isMock == false,
        factorConfirmed =
            (reachable && factorContributionVersion == FACTOR16_RULE_VERSION) ||
                (
                    DebugMockFactor16Replay.matchesRuleVersion(factorContributionVersion)
                    ),
        factorValues = factorValues,
        contributionRuleVersion = factorContributionVersion,
        measuredComponents = factorMeasuredComponents,
        controlSupportComponents = factorControlSupportComponents,
        isMock = isMock,
        reachable = reachable,
        isGuest = isGuest,
        missingFields = missingFields,
    )

internal suspend fun refreshRemoteFeatureEvaluateStatus(
    application: com.rehealth.genie.ReHealthApplication,
    state: RingUiState,
    target: androidx.compose.runtime.MutableState<RemoteFeatureEvaluateStatus?>,
) {
    val now = System.currentTimeMillis()
    val since = now - RISK_FEATURE_LOOKBACK_MILLIS
    val dao = application.database.ringDataDao()
    val ownerUserId = application.sessionStore.userId?.takeIf(String::isNotBlank)
    val measurements = ownerUserId?.let { userId ->
        runCatching { dao.getMeasurementsSinceForOwner(since, userId) }.getOrDefault(emptyList())
    }.orEmpty()
    val activities = ownerUserId?.let { userId ->
        runCatching { dao.getActivitiesSinceForOwner(since, userId) }.getOrDefault(emptyList())
    }.orEmpty()
    val manualInput = ownerUserId?.let { userId ->
        runCatching { application.database.rhiManualHealthInputDao().get(userId) }.getOrNull()
    }
    val isDebugMockWearable =
        application.activeWearableStore.activeBinding.value.vendor == WearableVendor.MOCK
    val replay = application.activeWearableStore.simulationDevice()
    fun matchesSource(source: String, deviceId: String?): Boolean =
        if (replay == null) isDisplayableSource(source, allowPreview = false)
        else source == "synthetic_qa" && deviceId == replay.address
    val remoteProfile = AttributionDataProvenance.trustedProfile(state.patientMvp)
    val debugMockProfile = DebugMockFactor16Replay.completeBaselineProfile(
        profile = application.activeWearableStore.readUserProfile(application.sessionStore.userId),
        enabled = remoteProfile == null && isDebugMockWearable,
        nowMillis = now,
    )
    val snapshot = HealthMemorySnapshot.fromPatientProfile(
            profile = AttributionDataProvenance.trustedProfile(state.patientMvp),
            labs = manualInput?.toClinicalLabValues(),
            clinicalBloodPressure = manualInput?.toClinicalBloodPressureValues(),
            ringMeasurements = measurements.filter { matchesSource(it.source, it.deviceId) }.withoutRestoreMirrors(),
            ringActivities = activities.filter { matchesSource(it.source, it.deviceId) },
            ringSleepSessions = state.sleep?.takeIf { matchesSource(it.source, it.deviceId) }?.let { listOf(it) }.orEmpty(),
        ).let { base ->
            if (base.profile == null && debugMockProfile != null) {
                base.copy(profile = debugMockProfile)
            } else {
                base
            }
        }
    val vector = HealthFeatureExtractor(nowProvider = { now }).extract(
        snapshot,
    )

    if (!application.sessionStore.isLoggedIn) {
        target.value = RemoteFeatureEvaluateStatus(
            reachable = false,
            isGuest = true,
            modelVersion = null,
            isMock = null,
            riskLevel = null,
            riskScore = null,
            missingFields = vector.missingFields,
            factorValues = vector.toAttributionFactorValues(),
            fallbackReason = "guest_mode",
            summary = "当前为游客本地模式，登录并完善健康档案后可获取云端心血管风险评估",
        )
        return
    }

    if (ownerUserId != application.sessionStore.userId) return
    // The server excludes this existing full-chain request namespace from clinical history.
    val replayId = replay?.let { "qa-50m-${java.util.UUID.randomUUID()}" }
    val outcome = application.remotePhmService.evaluateFeatures(vector, replayId)
    if (ownerUserId != application.sessionStore.userId) return
    val result = outcome.result
    val debugReplayCandidate = DebugMockFactor16Replay.evaluate(
        vector = vector,
        enabled = isDebugMockWearable && replay == null,
        nowMillis = now,
    )
    if (result != null) {
        application.riskHistoryRepository.recordConfirmedRemoteRisk(result)
        val serverHasCompleteFactor16 =
            result.normalizedFactorContributionVersion == FACTOR16_RULE_VERSION &&
                AttributionUiMapper.CANONICAL_FACTOR_KEYS.all(
                    result.normalizedFactorContributions::containsKey,
                )
        val debugReplay = debugReplayCandidate.takeUnless { serverHasCompleteFactor16 }
        target.value = RemoteFeatureEvaluateStatus(
            reachable = true,
            modelVersion = result.normalizedModelVersion,
            isMock = result.normalizedIsMock,
            riskLevel = result.normalizedRiskLevel,
            riskScore = result.normalizedRiskScore,
            featureContributions = result.normalizedFeatureContributions,
            factorContributions = debugReplay?.contributions ?: result.normalizedFactorContributions,
            factorContributionVersion =
                debugReplay?.ruleVersion ?: result.normalizedFactorContributionVersion,
            factorMeasuredComponents =
                debugReplay?.measuredComponents ?: result.normalizedFactorMeasuredComponents,
            factorControlSupportComponents =
                debugReplay?.controlSupportComponents
                    ?: result.normalizedFactorControlSupportComponents,
            factorValues = vector.toAttributionFactorValues(),
            requestId = result.normalizedRequestId ?: outcome.requestId,
            missingFields = result.normalizedMissingFields,
            qualityWarnings = result.normalizedQualityWarnings,
            summary = result.summary ?: if (result.normalizedIsMock == true) {
                "云端当前返回模拟评估，未作为真实心血管风险展示。"
            } else {
                "已结合本机健康特征完成云端心血管风险评估（CVD-16）。"
            },
        )
    } else {
        target.value = RemoteFeatureEvaluateStatus(
            reachable = false,
            modelVersion = null,
            isMock = null,
            riskLevel = null,
            riskScore = null,
            factorContributions = debugReplayCandidate?.contributions.orEmpty(),
            factorContributionVersion = debugReplayCandidate?.ruleVersion,
            factorMeasuredComponents = debugReplayCandidate?.measuredComponents.orEmpty(),
            factorControlSupportComponents =
                debugReplayCandidate?.controlSupportComponents.orEmpty(),
            requestId = outcome.requestId,
            fallbackReason = outcome.failureReason,
            missingFields = vector.missingFields,
            factorValues = vector.toAttributionFactorValues(),
            summary = "云端评估服务暂未连接，当前展示本机健康数据" +
                "（${remoteFeatureErrorReason(outcome.error)}）",
        )
    }
}

internal fun remoteFeatureErrorReason(error: com.rehealth.genie.network.RemotePhmError?): String =
    when (error) {
        is com.rehealth.genie.network.RemotePhmError.BackendUnavailable -> "服务暂不可达"
        is com.rehealth.genie.network.RemotePhmError.Timeout -> "请求超时"
        is com.rehealth.genie.network.RemotePhmError.HttpStatusError -> when (error.code) {
            401, 403 -> "登录已失效"
            else -> "服务异常 ${error.code}"
        }
        is com.rehealth.genie.network.RemotePhmError.ModelServiceUnavailable -> "模型服务暂不可用"
        is com.rehealth.genie.network.RemotePhmError.InvalidDto -> "响应格式异常"
        is com.rehealth.genie.network.RemotePhmError.MissingFeatureFields -> "特征字段不足"
        is com.rehealth.genie.network.RemotePhmError.Unknown, null -> "服务暂不可用"
    }

private fun CvdFeatureVector.toAttributionFactorValues(): Map<String, String> = buildMap {
    age?.let { put("age", "$it 岁") }
    gender?.let { put("gender", if (it == 1) "男" else "女") }
    bmi?.let { put("bmi", String.format(java.util.Locale.US, "%.1f", it)) }
    sbp?.let { put("sbp", String.format(java.util.Locale.US, "%.1f mmHg", it)) }
    dbp?.let { put("dbp", String.format(java.util.Locale.US, "%.1f mmHg", it)) }
    fastingGlucose?.let { put("fasting_glucose", String.format(java.util.Locale.US, "%.2f mmol/L", it)) }
    totalCholesterol?.let { put("total_cholesterol", String.format(java.util.Locale.US, "%.2f mmol/L", it)) }
    ldl?.let { put("ldl", String.format(java.util.Locale.US, "%.2f mmol/L", it)) }
    hdl?.let { put("hdl", String.format(java.util.Locale.US, "%.2f mmol/L", it)) }
    triglycerides?.let { put("triglycerides", String.format(java.util.Locale.US, "%.2f mmol/L", it)) }
    exerciseDays?.let { put("exercise_days", "$it 天/周") }
    smoking?.let { put("smoking", if (it == 1) "是" else "否") }
    drinking?.let { put("drinking", if (it == 1) "是" else "否") }
    diabetesHistory?.let { put("diabetes_history", if (it == 1) "有" else "无") }
    hypertensionHistory?.let { put("hypertension_history", if (it == 1) "有" else "无") }
    familyHistory?.let { put("family_history", if (it == 1) "有" else "无") }
}

private const val RISK_FEATURE_LOOKBACK_MILLIS = 7L * 24L * 60L * 60L * 1000L

@Composable
internal fun RemoteFeatureEvaluateRow(status: androidx.compose.runtime.State<RemoteFeatureEvaluateStatus?>) {
    val current = status.value
    val isConfirmed = current?.confirmedRiskScore != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isConfirmed) MintSoft else Color(0xFFFFF2D8)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.SmartToy,
                "云端心血管风险评估",
                tint = if (isConfirmed) Mint else Color(0xFFD38B18),
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("心血管风险评估", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                remoteFeatureConservativeHint(current),
                color = Muted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(current?.modeLabel ?: "检查中", color = Muted, fontSize = 11.sp)
            Text(
                current?.riskPercentageLabel ?: "--",
                color = if (isConfirmed) Mint else Muted,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )
            if (isConfirmed && !current?.riskLevel.isNullOrBlank()) {
                Text("${current?.riskLevel.riskLevelLabel()}风险", color = Muted, fontSize = 10.sp)
            }
        }
    }
}
