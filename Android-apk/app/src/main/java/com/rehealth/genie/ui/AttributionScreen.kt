package com.rehealth.genie.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rehealth.genie.BuildConfig
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.data.profileAvatarStorageKey
import com.rehealth.genie.network.PatientProfilePayload
import com.rehealth.genie.network.dto.BehaviorRecordDto
import com.rehealth.genie.network.dto.InsurancePlanBindingDto
import com.rehealth.genie.network.dto.InstitutionCarePlanDto
import com.rehealth.genie.network.dto.InstitutionCarePlanItemDto
import com.rehealth.genie.phm.AttributionHistoryPoint
import com.rehealth.genie.rdi.RdiPeriodImpact
import com.rehealth.genie.rdi.RdiPeriodImpactFactor
import com.rehealth.genie.rdi.RdiScenarioIntervention
import com.rehealth.genie.rhi.RhiDailyScore
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.simulationDevice
import com.rehealth.genie.ui.theme.AttributionDimensions as Dimensions
import com.rehealth.genie.ui.theme.AttributionMotion as Motion
import com.rehealth.genie.ui.theme.AttributionOpacity as Opacity
import com.rehealth.genie.ui.theme.AttributionPalette as Palette
import com.rehealth.genie.ui.theme.AttributionTypography as Type
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException

internal sealed interface InsightTopNoticePresentation {
    data class GuestGuide(
        val title: String,
        val description: String,
        val actionLabel: String,
    ) : InsightTopNoticePresentation

    data class OfflineSummary(
        val message: String,
        val canRetry: Boolean,
    ) : InsightTopNoticePresentation

    data class Loading(
        val message: String,
    ) : InsightTopNoticePresentation
}

internal fun resolveInsightTopNotice(
    isGuest: Boolean,
    evaluation: AttributionRiskEvaluation?,
    refreshPhase: AttributionRefreshPhase,
    refreshMessage: String?,
): InsightTopNoticePresentation? = when {
    isGuest -> InsightTopNoticePresentation.GuestGuide(
        title = "登录开启云端深度健康洞察",
        description = "当前穿戴设备数据与健康指数保存在本机；登录并完善健康档案后，可获取心血管风险评估、影响因素分析与个性化改善建议",
        actionLabel = "去登录",
    )
    evaluation?.reachable == false || refreshPhase == AttributionRefreshPhase.ERROR ->
        InsightTopNoticePresentation.OfflineSummary(
            message = "云端评估服务暂未连接，当前展示本机健康数据小结",
            canRetry = true,
        )
    refreshPhase == AttributionRefreshPhase.LOADING ||
        refreshPhase == AttributionRefreshPhase.REFRESHING ->
        InsightTopNoticePresentation.Loading(
            message = refreshMessage ?: "正在同步云端健康洞察数据",
        )
    else -> null
}

@Composable
fun AttributionScreen(
    ringState: RingUiState,
    evaluation: AttributionRiskEvaluation?,
    onGenerateIntervention: () -> Unit,
    onGoToLogin: () -> Unit = {},
    onRefreshEvaluation: () -> Unit = {},
) {
    val application = LocalContext.current.applicationContext as ReHealthApplication
    val behaviorOwnerKey = remember(application.sessionStore.userId, application.sessionStore.username) {
        accountOwnerKey(application.sessionStore.userId, application.sessionStore.username)
    }
    val dietEntryViewModel: DietEntryViewModel = viewModel(
        key = scopedViewModelKey("diet-entry", behaviorOwnerKey),
        factory = DietEntryViewModel.Factory(LocalContext.current),
    )
    val dietEntryState by dietEntryViewModel.state.collectAsState()
    val activeWearableBinding by application.activeWearableStore.activeBinding.collectAsState()
    val rhiViewModel: RhiViewModel = viewModel(
        key = scopedViewModelKey("rhi", behaviorOwnerKey),
        factory = RhiViewModel.Factory(LocalContext.current),
    )
    val rhiPeriodSummary by rhiViewModel.periodSummary.collectAsState()
    val rhiRefreshError by rhiViewModel.refreshError.collectAsState()
    val rdiViewModel: RdiViewModel = viewModel(
        key = scopedViewModelKey("rdi", behaviorOwnerKey),
        factory = RdiViewModel.Factory(LocalContext.current),
    )
    val rdiPeriodSummary by rdiViewModel.periodSummary.collectAsState()
    val behaviorViewModel: BehaviorRecordViewModel = viewModel(
        key = scopedViewModelKey("behavior-records", behaviorOwnerKey),
        factory = remember(application) { BehaviorRecordViewModel.Factory(application) },
    )
    val behaviorState by behaviorViewModel.state.collectAsState()
    val feedbackViewModel: InterventionFeedbackViewModel = viewModel(
        key = scopedViewModelKey("insurance-feedback", behaviorOwnerKey),
        factory = InterventionFeedbackViewModel.Factory(LocalContext.current),
    )
    val feedbackState by feedbackViewModel.uiState.collectAsState()

    LaunchedEffect(behaviorOwnerKey) {
        behaviorViewModel.refreshToday()
        feedbackViewModel.refreshActiveBindings()
        feedbackViewModel.refreshInstitutionCarePlans()
    }

    var selectedPeriod by remember(behaviorOwnerKey) { mutableStateOf(AttributionPeriod.DAYS_7) }
    val day = currentLocalDay()
    val historyViewModel: AttributionHistoryViewModel = viewModel(
        key = "attribution-history-$behaviorOwnerKey-$day",
    )
    val refreshState by historyViewModel.state.collectAsState()
    val rdiScenarioInterventions = remember(ringState.patientMvp?.interventionPlan) {
        ringState.patientMvp?.interventionPlan.orEmpty().map { intervention ->
            RdiScenarioIntervention(
                id = intervention.id,
                title = intervention.title,
                action = intervention.action,
                duration = intervention.duration,
                status = intervention.status,
            )
        }
    }

    LaunchedEffect(behaviorOwnerKey, activeWearableBinding.address, activeWearableBinding.vendor) {
        dietEntryViewModel.preparePendingUploads()
    }

    LaunchedEffect(
        behaviorOwnerKey,
        selectedPeriod,
        day,
        ringState.measurements,
        ringState.lastSyncAt,
        ringState.patientMvp?.profile?.updatedAt,
    ) {
        rhiViewModel.refresh(
            selectedPeriod.days.toInt(),
            AttributionDataProvenance.trustedProfile(ringState.patientMvp),
        )
    }

    LaunchedEffect(
        behaviorOwnerKey,
        selectedPeriod,
        day,
        ringState.measurements,
        ringState.lastSyncAt,
        activeWearableBinding.address,
        activeWearableBinding.vendor,
        rdiScenarioInterventions,
    ) {
        rdiViewModel.refresh(selectedPeriod.days.toInt(), rdiScenarioInterventions)
    }

    LaunchedEffect(
        behaviorOwnerKey,
        ringState.lastSyncAt,
        ringState.patientMvp?.updatedAt,
        evaluation?.riskScore,
        evaluation?.confirmed,
    ) {
        historyViewModel.refresh(
            AttributionHistoryRevision(
                ringState.lastSyncAt,
                ringState.patientMvp?.updatedAt,
                evaluation?.riskScore,
                evaluation?.confirmed,
            ),
        )
    }

    val remote = refreshState.data ?: AttributionRemoteData(emptyList(), null)
    val attributionProfile = AttributionDataProvenance.trustedProfile(ringState.patientMvp)
    val uiState = AttributionUiMapper.map(
        AttributionUiInput(
            period = selectedPeriod,
            today = day,
            evaluation = evaluation,
            remote = remote,
            rdiSummary = rdiPeriodSummary,
            refreshPhase = refreshState.phase,
            refreshError = refreshState.errorMessage,
            activity = ringState.activity?.takeIf { com.rehealth.genie.ring.isDisplayableSource(it.source, activeWearableBinding.vendor == com.rehealth.genie.ring.provider.WearableVendor.MOCK && BuildConfig.DEBUG) }?.let { activity ->
                AttributionActivityInput(
                    startedAt = activity.startedAt,
                    activityType = activity.activityType,
                    steps = activity.steps,
                    durationMinutes = activity.durationMinutes,
                    caloriesKcal = activity.caloriesKcal,
                    distanceMeters = activity.distanceMeters,
                    source = activity.source,
                    replay = activity.source.equals("ring_sim", ignoreCase = true),
                )
            },
            allowDebugReplay = BuildConfig.DEBUG,
            factorValues = mergedAttributionFactorValues(
                evaluatedValues = evaluation?.factorValues.orEmpty(),
                profile = attributionProfile,
            ),
            interventions = ringState.patientMvp?.interventionPlan.orEmpty().map { intervention ->
                AttributionInterventionInput(
                    id = intervention.id,
                    title = intervention.title,
                    action = intervention.action,
                    duration = intervention.duration,
                    reason = intervention.reason,
                    status = intervention.status,
                )
            },
            interventionSourceMode = ringState.patientMvp?.risk?.mode,
        ),
    )
    val rhiImprovement = AttributionUiMapper.mapRhiImprovement(
        summary = rhiPeriodSummary,
        period = selectedPeriod,
        today = LocalDate.now(),
    )
    val isGuest = !application.sessionStore.isLoggedIn || evaluation?.isGuest == true

    AttributionContent(
        state = uiState,
        evaluation = evaluation,
        isGuest = isGuest,
        simulated = application.activeWearableStore.simulationDevice() != null,
        rhiImprovement = rhiImprovement,
        rhiError = rhiRefreshError,
        dietEntryState = dietEntryState,
        onSaveDietRecord = dietEntryViewModel::save,
        onClearDietMessage = dietEntryViewModel::clearMessage,
        isInterventionGenerating = ringState.isInterventionGenerating,
        interventionGenerationError = ringState.interventionGenerationError,
        onGenerateIntervention = onGenerateIntervention,
        onGoToLogin = onGoToLogin,
        onPeriodSelected = { selectedPeriod = it },
        onRetry = {
            historyViewModel.retry()
            onRefreshEvaluation()
            rhiViewModel.refresh(
                selectedPeriod.days.toInt(),
                AttributionDataProvenance.trustedProfile(ringState.patientMvp),
            )
            rdiViewModel.refresh(selectedPeriod.days.toInt(), rdiScenarioInterventions)
            behaviorViewModel.refreshToday()
            feedbackViewModel.refreshInstitutionCarePlans()
        },
        rdiPeriodImpact = rdiPeriodSummary?.impact?.takeIf {
            it.periodDays == selectedPeriod.days.toInt()
        },
        behaviorRecords = behaviorState.records,
        feedbackState = feedbackState,
        onSubmitFeedback = feedbackViewModel::submitInstitutionFeedback,
        onSubmitInstitutionCarePlanFeedback = feedbackViewModel::submitInstitutionCarePlanFeedback,
    )
}

@Composable
internal fun AttributionContent(
    state: AttributionUiState,
    evaluation: AttributionRiskEvaluation?,
    isGuest: Boolean = evaluation?.isGuest == true,
    simulated: Boolean = false,
    rhiImprovement: AttributionRhiImprovementUi,
    rhiError: String?,
    dietEntryState: DietEntryUiState,
    onSaveDietRecord: (com.rehealth.genie.diet.DietRecordDraft) -> Unit,
    onClearDietMessage: () -> Unit,
    isInterventionGenerating: Boolean,
    interventionGenerationError: String?,
    onGenerateIntervention: () -> Unit,
    onGoToLogin: () -> Unit = {},
    onPeriodSelected: (AttributionPeriod) -> Unit,
    onRetry: () -> Unit,
    rdiPeriodImpact: RdiPeriodImpact?,
    behaviorRecords: List<BehaviorRecordDto>,
    feedbackState: FeedbackUiState,
    onSubmitFeedback: (InsurancePlanBindingDto, String, String, String?) -> Unit,
    onSubmitInstitutionCarePlanFeedback: (InstitutionCarePlanDto, InstitutionCarePlanItemDto, String, String?) -> Unit,
) {
    val isCloudOffline = !isGuest && (evaluation?.reachable == false || state.refreshPhase == AttributionRefreshPhase.ERROR)
    val topNotice = resolveInsightTopNotice(
        isGuest = isGuest,
        evaluation = evaluation,
        refreshPhase = state.refreshPhase,
        refreshMessage = state.refreshMessage,
    )
    val isAttributionRefreshing = state.refreshPhase == AttributionRefreshPhase.LOADING ||
        state.refreshPhase == AttributionRefreshPhase.REFRESHING
    ReHealthPullToRefreshBox(
        externalRefreshing = isAttributionRefreshing,
        onRefresh = onRetry,
        modifier = Modifier.fillMaxSize().background(Palette.Page).statusBarsPadding(),
        indicatorColor = Palette.Accent,
        indicatorContainerColor = Palette.Surface,
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Dimensions.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SectionGap),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("健康洞察", color = Palette.TextPrimary, style = Type.PageTitle)
                    Text(
                        if (simulated) "模拟数据 · 近 ${state.period.selectorLabel} · 仅供演示"
                        else "个人健康趋势与影响因素分析 · 近 ${state.period.selectorLabel}",
                        color = Palette.TextSecondary,
                        style = Type.PageSubtitle,
                        modifier = Modifier.padding(top = Dimensions.PageSubtitleTop),
                    )
                }
                IconButton(onClick = onRetry) {
                    Icon(Icons.Outlined.Refresh, "刷新洞察数据", tint = Palette.Accent)
                }
            }
        }
        item {
            AttributionPeriodSelector(state.period, onPeriodSelected)
        }
        topNotice?.let { notice ->
            item {
                when (notice) {
                    is InsightTopNoticePresentation.GuestGuide ->
                        InsightGuestGuideCard(
                            guide = notice,
                            onGoToLogin = onGoToLogin,
                        )
                    is InsightTopNoticePresentation.OfflineSummary ->
                        AttributionRefreshBanner(
                            message = notice.message,
                            loading = false,
                            canRetry = notice.canRetry,
                            softOffline = true,
                            onRetry = onRetry,
                        )
                    is InsightTopNoticePresentation.Loading ->
                        AttributionRefreshBanner(
                            message = notice.message,
                            loading = true,
                            canRetry = false,
                            softOffline = false,
                            onRetry = onRetry,
                        )
                }
            }
        }
        item { AttributionSummaryCard(state, evaluation, rhiImprovement, rhiError) }
        item {
            AttributionRiskTrendCard(
                period = state.period,
                history = state.selectedHistory,
                scenario = state.rdiScenario,
                impact = rdiPeriodImpact,
            )
        }
        item {
            AttributionDietCard(
                state = dietEntryState,
                onSave = onSaveDietRecord,
                onClearMessage = onClearDietMessage,
            )
        }
        item { AttributionActivityCard(state.activity, behaviorRecords) }
        item {
            AttributionFactorsCard(
                groups = state.factorGroups,
                factorConfirmed = evaluation?.factorConfirmed == true,
                isGuest = isGuest,
                isCloudOffline = isCloudOffline,
            )
        }
        item {
            AttributionPlanCard(
                interventions = state.interventions,
                isGuest = isGuest,
                isCloudOffline = isCloudOffline,
                isGenerating = isInterventionGenerating,
                generationError = interventionGenerationError,
                onGenerate = onGenerateIntervention,
                onGoToLogin = onGoToLogin,
                feedbackState = feedbackState,
                onSubmitFeedback = onSubmitFeedback,
                onSubmitInstitutionCarePlanFeedback = onSubmitInstitutionCarePlanFeedback,
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Dimensions.DisclaimerRadius))
                    .background(Palette.AccentSoft).padding(Dimensions.DisclaimerPadding),
            ) {
                Icon(
                    Icons.Outlined.Shield,
                    null,
                    tint = Palette.Accent,
                    modifier = Modifier.size(Dimensions.DisclaimerIcon),
                )
                Text(
                    "健康洞察结果仅用于健康管理参考。\n不代表医学诊断，也不能替代医生建议。",
                    color = Palette.TextSecondary,
                    style = Type.Body,
                    modifier = Modifier.weight(1f).padding(start = Dimensions.DisclaimerIconGap),
                )
            }
        }
    }
    }
}

@Composable
private fun AttributionPeriodSelector(
    selected: AttributionPeriod,
    onSelected: (AttributionPeriod) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Dimensions.SelectorRadius))
            .background(Palette.Surface).padding(Dimensions.SelectorPadding).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Dimensions.SelectorGap),
    ) {
        AttributionPeriod.entries.forEach { period ->
            val active = selected == period
            Box(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(Dimensions.SelectorItemRadius))
                    .background(if (active) Palette.Accent else Palette.Transparent)
                    .selectable(
                        selected = active,
                        role = Role.Tab,
                        onClick = { onSelected(period) },
                    )
                    .padding(vertical = Dimensions.SelectorItemVerticalPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    period.selectorLabel,
                    color = if (active) Palette.OnAccent else Palette.TextSecondary,
                    style = Type.Selector,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun InsightGuestGuideCard(
    guide: InsightTopNoticePresentation.GuestGuide,
    onGoToLogin: () -> Unit,
) {
    AttributionCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Palette.AccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = Palette.Accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Dimensions.FactorContentGap),
            ) {
                Text(guide.title, color = Palette.TextPrimary, style = Type.CardTitle)
                Text(
                    guide.description,
                    color = Palette.TextSecondary,
                    style = Type.Body,
                    modifier = Modifier.padding(top = Dimensions.SummarySupportingTop),
                )
                Button(
                    onClick = onGoToLogin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Dimensions.MessageTop),
                    shape = RoundedCornerShape(Dimensions.PlanButtonRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.Accent,
                        contentColor = Palette.OnAccent,
                    ),
                ) {
                    Text(guide.actionLabel, style = Type.ButtonLabel)
                }
            }
        }
    }
}

@Composable
private fun AttributionRefreshBanner(
    message: String,
    loading: Boolean,
    canRetry: Boolean,
    softOffline: Boolean = false,
    onRetry: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Dimensions.BannerRadius))
            .background(if (canRetry && !softOffline) Palette.SurfaceWarning else Palette.AccentSoft)
            .padding(
                horizontal = Dimensions.BannerHorizontalPadding,
                vertical = Dimensions.BannerVerticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(Dimensions.BannerSpinner),
                color = Palette.Accent,
                strokeWidth = Dimensions.BannerSpinnerStroke,
            )
            Spacer(Modifier.width(Dimensions.BannerSpinnerGap))
        }
        Text(message, color = Palette.TextSecondary, style = Type.Body, modifier = Modifier.weight(1f))
        if (canRetry) {
            TextButton(onClick = onRetry) { Text("重试", color = Palette.Accent, style = Type.Body) }
        }
    }
}

internal data class AttributionCloudRiskPresentation(
    val riskText: String,
    val levelText: String,
    val statusHint: String,
    val confirmed: Boolean,
)

internal fun attributionCloudRiskPresentation(
    evaluation: AttributionRiskEvaluation?,
): AttributionCloudRiskPresentation {
    if (evaluation == null) {
        return AttributionCloudRiskPresentation(
            riskText = "--",
            levelText = "评估中",
            statusHint = "正在请求云端心血管风险评估（仅供参考，非医疗诊断）",
            confirmed = false,
        )
    }
    if (evaluation.isGuest) {
        return AttributionCloudRiskPresentation(
            riskText = "--",
            levelText = "需登录",
            statusHint = "当前为游客本地模式，登录并完善健康档案后可获取云端心血管风险评估",
            confirmed = false,
        )
    }
    val validScore = evaluation.riskScore?.takeIf {
        evaluation.confirmed && it.isFinite() && it in 0.0..1.0
    }
    val missingHint = missingClinicalInputHint(evaluation.missingFields)
    return if (validScore != null) {
        AttributionCloudRiskPresentation(
            riskText = String.format(Locale.US, "%.1f%%", validScore * 100.0),
            levelText = evaluation.riskLevel.riskLevelLabel(),
            statusHint = missingHint
                ?: "已由云端风险模型计算（CVD-16 · 概率百分比，非医疗诊断）",
            confirmed = true,
        )
    } else {
        val hint = when {
            evaluation.isMock == true -> buildString {
                append("云端当前返回模拟评估，暂不展示风险百分比")
                if (missingHint != null) append("；$missingHint")
            }
            !evaluation.reachable -> buildString {
                append("云端心血管风险评估暂未连接，联网后将自动更新")
                if (missingHint != null) append("；$missingHint")
            }
            else -> missingHint ?: "云端心血管风险结果待确认，暂不展示风险百分比"
        }
        AttributionCloudRiskPresentation(
            riskText = "--",
            levelText = "待确认",
            statusHint = hint,
            confirmed = false,
        )
    }
}

@Composable
private fun AttributionSummaryCard(
    state: AttributionUiState,
    evaluation: AttributionRiskEvaluation?,
    rhiImprovement: AttributionRhiImprovementUi,
    rhiError: String?,
) {
    val cloudRisk = attributionCloudRiskPresentation(evaluation)
    AttributionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("综合健康指数", color = Palette.TextPrimary, style = Type.CardTitle)
                Text(
                    rhiImprovement.improvementText,
                    color = when {
                        rhiImprovement.improvementPoints == null -> Palette.TextSecondary
                        rhiImprovement.improvementPoints >= 0.0 -> Palette.Accent
                        else -> Palette.ImprovementWorsening
                    },
                    style = Type.SummaryScore,
                    modifier = Modifier.padding(top = Dimensions.SummaryScoreTop),
                )
                Text(
                    "0–100 分 · 分数越高越健康（RHI-100）",
                    color = Palette.TextSecondary,
                    style = Type.Micro,
                )
                Text(
                    rhiError ?: rhiImprovement.comparisonText,
                    color = Palette.TextSecondary,
                    style = Type.Detail,
                    modifier = Modifier.padding(top = Dimensions.SummarySupportingTop),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("日常动态健康分", color = Palette.TextSecondary, style = Type.Body)
                Text(
                    state.currentRiskText,
                    color = Palette.TextPrimary,
                    style = Type.RiskScore,
                    modifier = Modifier.padding(top = Dimensions.PageSubtitleTop),
                )
                Text(
                    "0–100 · 越低短期负荷越低（RDI）",
                    color = Palette.TextSecondary,
                    style = Type.Micro,
                )
                Text(
                    if (state.selectedHistory.isEmpty()) {
                        "本周期暂无有效记录"
                    } else {
                        "${state.period.selectorLabel} · ${state.selectedHistory.size} 个有效日"
                    },
                    color = Palette.Accent,
                    style = Type.Detail,
                    modifier = Modifier.padding(top = Dimensions.SummarySupportingTop),
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = Dimensions.FactorRowTop)
                .clip(RoundedCornerShape(Dimensions.ContentRadius))
                .background(Palette.SurfaceSubtle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "心血管风险评估",
                    color = Palette.TextPrimary,
                    style = Type.Detail,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${cloudRisk.riskText} · ${cloudRisk.levelText}",
                    color = if (cloudRisk.confirmed) Palette.Accent else Palette.TextSecondary,
                    style = Type.Detail,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                cloudRisk.statusHint,
                color = Palette.TextSecondary,
                style = Type.Micro,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (rhiImprovement.selectedHistory.size >= 2) {
            RhiHistoryChart(
                history = rhiImprovement.selectedHistory,
                modifier = Modifier.fillMaxWidth().height(Dimensions.HistoryChartHeight)
                    .padding(top = Dimensions.HistoryChartTop),
            )
        } else {
            Box(
                modifier = Modifier.fillMaxWidth().height(Dimensions.HistoryEmptyHeight)
                    .padding(top = Dimensions.HistoryChartTop)
                    .clip(RoundedCornerShape(Dimensions.ContentRadius)).background(Palette.SurfaceSubtle),
                contentAlignment = Alignment.Center,
            ) {
                Text("综合健康指数趋势正在积累", color = Palette.TextSecondary, style = Type.Body)
            }
        }
    }
}

@Composable
private fun AttributionRiskTrendCard(
    period: AttributionPeriod,
    history: List<AttributionHistoryPoint>,
    scenario: AttributionRdiScenarioUi,
    impact: RdiPeriodImpact?,
) {
    AttributionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("日常动态健康分趋势", color = Palette.TextPrimary, style = Type.CardTitle)
                Text(
                    "0–100 · ${period.selectorLabel}近期可干预负荷推演（RDI，非医疗诊断）",
                    color = Palette.TextSecondary,
                    style = Type.Detail,
                )
            }
            Text(
                if (history.isEmpty()) "积累中" else "${history.size} 个有效日",
                color = Palette.Accent,
                style = Type.Detail,
                modifier = Modifier.clip(CircleShape).background(Palette.AccentSoft)
                    .padding(
                        horizontal = Dimensions.StatusHorizontalPadding,
                        vertical = Dimensions.StatusVerticalPadding,
                ),
            )
        }
        AttributionRdiTrendContent(history, scenario)
        RdiImpactSection(period.days.toInt(), impact)
        Text(
            "30 天情景模拟（维持现状 vs 执行计划）仅反映近期可干预负荷推演，不代表未来疾病发生概率或医疗诊断。",
            color = Palette.TextSecondary,
            style = Type.Micro,
            modifier = Modifier.padding(top = Dimensions.AttTop),
        )
    }
}

@Composable
private fun AttributionRdiTrendContent(
    history: List<AttributionHistoryPoint>,
    scenario: AttributionRdiScenarioUi,
) {
    val forecast = scenario.asForecastUi(history.firstOrNull()?.riskScore)
    if (history.size >= 2) {
        if (forecast != null) {
            AttributionForecastChart(
                history = history,
                forecast = forecast,
                modifier = Modifier.fillMaxWidth().height(Dimensions.ForecastChartHeight)
                    .padding(top = Dimensions.ForecastChartTop),
            )
        } else {
            AttributionRdiHistoryChart(
                history = history,
                modifier = Modifier.fillMaxWidth().height(Dimensions.ForecastChartHeight)
                    .padding(top = Dimensions.ForecastChartTop),
            )
        }
    } else {
        AttributionCompactMessage("日常动态健康分历史不足 2 个有效日，暂不能绘制变化曲线。")
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = Dimensions.LegendTop)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimensions.LegendGap),
        ) {
            AttributionTrendLegend(
                color = Palette.ForecastActual,
                label = "已发生的日常动态健康分（0–100）",
                modifier = Modifier.weight(1f),
            )
            AttributionTrendLegend(
                color = Palette.ForecastNoAction,
                label = if (scenario.forecastAvailable) "维持现状" else "维持现状（暂不可用）",
                dashed = true,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(Dimensions.LegendGap),
        ) {
            AttributionTrendLegend(
                color = Palette.Accent,
                label = if (scenario.forecastAvailable) "执行计划" else "执行计划（暂不可用）",
                dashed = true,
                modifier = Modifier.weight(1f),
            )
            AttributionTrendLegend(
                color = Palette.ForecastInterval,
                label = if (scenario.intervalAvailable) "95% 情景区间" else "95% 区间（暂不可用）",
                interval = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = Dimensions.ForecastMetricsTop),
        horizontalArrangement = Arrangement.spacedBy(Dimensions.ForecastMetricGap),
    ) {
        AttributionForecastMetric(
            label = "维持现状",
            value = scenario.noActionScore.asRdiScenarioValue(),
            color = Palette.ForecastNoAction,
            modifier = Modifier.weight(1f),
        )
        AttributionForecastMetric(
            label = "执行计划",
            value = scenario.withPlanScore.asRdiScenarioValue(),
            color = Palette.Accent,
            modifier = Modifier.weight(1f),
        )
        AttributionForecastMetric(
            label = "预计降低",
            value = scenario.expectedReduction.asRdiScenarioValue(),
            color = Palette.ForecastReduction,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun AttributionRdiScenarioUi.asForecastUi(historyAnchor: Double? = null): AttributionForecastUi? {
    if (!forecastAvailable) return null
    val count = minOf(noAction.size, withPlan.size)
    if (count < 2) return null
    val rawNoAction = noAction.take(count).map { it / 100.0 }
    val rawWithPlan = withPlan.take(count).map { it / 100.0 }
    val rawLower = ciLower.take(count).map { it / 100.0 }
    val rawUpper = ciUpper.take(count).map { it / 100.0 }
    val anchor = historyAnchor?.takeIf { it.isFinite() && it in 0.0..1.0 }
    val offset = anchor?.minus(rawWithPlan.first()) ?: 0.0
    fun anchored(values: List<Double>): List<Double> = values.mapIndexed { index, value ->
        if (index == 0 && anchor != null) anchor else (value + offset).coerceIn(0.0, 1.0)
    }
    return AttributionForecastUi(
        noAction = anchored(rawNoAction),
        withPlan = anchored(rawWithPlan),
        ciLower = anchored(rawLower),
        ciUpper = anchored(rawUpper),
        d30NoAction = noActionScore?.div(100.0),
        d30WithPlan = withPlanScore?.div(100.0),
        riskReduction = expectedReduction?.div(100.0),
    )
}

@Composable
private fun RdiImpactSection(
    periodDays: Int,
    data: RdiPeriodImpact?,
) {
    HorizontalDivider(
        color = Palette.Border,
        modifier = Modifier.padding(top = Dimensions.FactorGroupTop),
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = Dimensions.FactorGroupTop)
            .clip(RoundedCornerShape(Dimensions.ContentRadius))
            .background(Palette.SurfaceSubtle)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${rdiImpactPeriodLabel(periodDays)}风险变化贡献",
                color = Palette.TextPrimary,
                style = Type.CardTitle,
                modifier = Modifier.weight(1f),
            )
            Text(
                rdiImpactEvidenceLabel(data),
                color = Palette.Accent,
                style = Type.Micro,
                modifier = Modifier.clip(CircleShape).background(Palette.AccentSoft)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        val contributions = data?.factors.orEmpty()
        if (contributions.isNotEmpty()) {
            contributions.forEachIndexed { index, contribution ->
                RdiImpactContributionRow(
                    rank = index + 1,
                    contribution = contribution,
                    periodLabel = rdiImpactPeriodLabel(periodDays),
                )
                if (index < contributions.lastIndex) {
                    HorizontalDivider(
                        color = Palette.Border,
                        modifier = Modifier.padding(start = 38.dp, top = 10.dp),
                    )
                }
            }
        } else {
            Text(
                "正在积累更多有效数据",
                color = Palette.TextSecondary,
                style = Type.Detail,
                modifier = Modifier.padding(top = Dimensions.FactorRowTop),
            )
        }
    }
}

@Composable
private fun RdiImpactContributionRow(
    rank: Int,
    contribution: RdiPeriodImpactFactor,
    periodLabel: String,
) {
    val points = contribution.changePoints
    val improvesRisk = points < 0.0
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = Dimensions.FactorRowTop),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(Dimensions.FactorRankSize).clip(CircleShape).background(Palette.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                rank.toString(),
                color = Palette.Accent,
                style = Type.Selector,
                fontWeight = FontWeight.Bold,
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = Dimensions.FactorContentGap)) {
            Text(
                rdiImpactFactorLabel(contribution.factorCode),
                color = Palette.TextPrimary,
                style = Type.FactorTitle,
            )
            Text(
                "较${periodLabel}起点 · ${rdiFactorEvidenceLabel(contribution.dataConfidence)}",
                color = Palette.TextSecondary,
                style = Type.Micro,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.padding(start = Dimensions.LegendLabelGap),
        ) {
            Text(
                rdiImpactDirectionLabel(points),
                color = if (improvesRisk) Palette.Accent else Palette.ContributionRisk,
                style = Type.Micro,
            )
            Text(
                rdiImpactSignedPointsText(points),
                color = if (improvesRisk) Palette.Accent else Palette.ContributionRisk,
                style = Type.FactorScore,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

internal fun rdiImpactDirectionLabel(points: Double): String = when {
    points < 0.0 -> "降低风险"
    points > 0.0 -> "增加风险"
    else -> "风险持平"
}

internal fun rdiImpactSignedPointsText(points: Double): String =
    String.format(Locale.US, "%+.1f 分", points)

internal fun rdiImpactPeriodLabel(periodDays: Int): String = when (periodDays) {
    7 -> "本周"
    30 -> "本月"
    90 -> "本季度"
    else -> "本周期"
}

internal fun rdiImpactEvidenceLabel(data: RdiPeriodImpact?): String = when {
    data?.dataConfidence == null -> "数据积累中"
    data.validDays < data.periodDays / 2 -> "数据依据有限"
    data.dataConfidence >= 0.85 -> "数据依据充分"
    data.dataConfidence >= 0.60 -> "数据依据一般"
    else -> "数据依据有限"
}

private fun rdiFactorEvidenceLabel(confidence: Double): String = when {
    confidence >= 0.85 -> "依据充分"
    confidence >= 0.60 -> "依据一般"
    else -> "依据有限"
}

private fun rdiImpactFactorLabel(factorCode: String): String = when (factorCode) {
    "steps" -> "日均步数"
    "verified_activity_minutes" -> "明确运动时长"
    "sleep_duration" -> "睡眠时长"
    "sleep_regularity" -> "睡眠规律性"
    "sleep_efficiency" -> "睡眠效率"
    "sleep_consistency_reward" -> "连续有效睡眠"
    "hrv_personal_trend" -> "HRV 个人趋势"
    "resting_hr" -> "日均心率趋势"
    "bp_sbp_dbp" -> "血压趋势"
    "weight_trend" -> "体重趋势"
    else -> factorCode.removePrefix("diet_").replace('_', ' ')
}

internal fun rdiImpactStatusLabel(status: String?): String = when (status?.lowercase(Locale.US)) {
    "confirmed" -> "已建立个人基线"
    "provisional" -> "初步结果"
    "accumulating" -> "基线建立中"
    null -> "计算中"
    else -> "状态待确认"
}

@Composable
private fun AttributionActivityCard(
    activity: AttributionActivityUi?,
    behaviorRecords: List<BehaviorRecordDto>,
) {
    AttributionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("今日行为记录", color = Palette.TextPrimary, style = Type.CardTitle)
                Text("穿戴设备活动与拍照生成的饮食/OCR记录", color = Palette.TextSecondary, style = Type.Detail)
            }
            Text(
                if (activity == null && behaviorRecords.isEmpty()) "待记录" else "已记录",
                color = Palette.Accent,
                style = Type.Detail,
                modifier = Modifier.clip(CircleShape).background(Palette.AccentSoft)
                    .padding(
                        horizontal = Dimensions.StatusHorizontalPadding,
                        vertical = Dimensions.StatusVerticalPadding,
                    ),
            )
        }
        if (activity == null && behaviorRecords.isEmpty()) {
            AttributionCompactMessage("暂无可展示的真实活动记录；同步穿戴设备后自动更新。")
        } else if (activity != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Dimensions.ActivityContentTop)
                    .clip(RoundedCornerShape(Dimensions.ActivityContentRadius))
                    .background(Palette.ActivitySurface).padding(Dimensions.ActivityContentPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(Dimensions.ActivityBadgeSize).clip(CircleShape)
                        .background(Palette.ActivityBadge),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("行", color = Palette.ActivityAccent, style = Type.ActivityGlyph)
                }
                Column(Modifier.weight(1f).padding(start = Dimensions.ActivityTextGap)) {
                    Text(
                        activityTypeLabel(activity.activityType),
                        color = Palette.TextPrimary,
                        style = Type.Selector,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        formatActivityTime(activity.startedAt),
                        color = Palette.TextSecondary,
                        style = Type.Micro,
                        modifier = Modifier.padding(top = Dimensions.ActivitySupportingTop),
                    )
                }
                Text(
                    activity.provenanceLabel,
                    color = Palette.Accent,
                    style = Type.Micro,
                    textAlign = TextAlign.End,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = Dimensions.ActivityMetricsTop),
                horizontalArrangement = Arrangement.spacedBy(Dimensions.ActivityMetricGap),
            ) {
                AttributionActivityMetric("步数", "${activity.steps}", Modifier.weight(1f))
                AttributionActivityMetric("时长", "${activity.durationMinutes} 分", Modifier.weight(1f))
                AttributionActivityMetric("热量", "${activity.caloriesKcal.toInt()} kcal", Modifier.weight(1f))
                AttributionActivityMetric(
                    "距离",
                    String.format(Locale.US, "%.1f km", activity.distanceMeters / 1_000.0),
                    Modifier.weight(1f),
                )
            }
        }
        behaviorRecords.take(5).forEach { record ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Dimensions.ActivityContentTop)
                    .clip(RoundedCornerShape(Dimensions.ActivityContentRadius))
                    .background(Palette.ActivitySurface).padding(Dimensions.ActivityContentPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(Dimensions.ActivityBadgeSize).clip(CircleShape).background(Palette.ActivityBadge),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (record.category == "FOOD") "餐" else "文",
                        color = Palette.ActivityAccent,
                        style = Type.ActivityGlyph,
                    )
                }
                Column(Modifier.weight(1f).padding(start = Dimensions.ActivityTextGap)) {
                    Text(
                        record.title ?: "照片记录",
                        color = Palette.TextPrimary,
                        style = Type.Selector,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        record.summary ?: "已完成图像识别",
                        color = Palette.TextSecondary,
                        style = Type.Micro,
                        maxLines = 2,
                    )
                }
                record.caloriesKcal?.let {
                    Text(
                        "约 ${it.toInt()} kcal",
                        color = Palette.Accent,
                        style = Type.Micro,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun AttributionFactorsCard(
    groups: List<AttributionFactorGroupUi>,
    factorConfirmed: Boolean,
    isGuest: Boolean,
    isCloudOffline: Boolean,
) {
    var expandedFactor by remember { mutableStateOf<String?>(null) }
    val factors = groups.flatMap { it.factors }
    val absoluteContributions = factors.mapNotNull { factor ->
        factor.contribution?.let { contribution -> kotlin.math.abs(contribution) }
    }
    val maxContribution = absoluteContributions.maxOrNull()
        ?.takeIf { it > 0.0 }
        ?: 1.0
    val totalContribution = absoluteContributions.sum().takeIf { it > 0.0 }
    val ranks = factors.mapIndexed { index, factor -> factor.key to index + 1 }.toMap()
    AttributionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("关键影响因素分析", color = Palette.TextPrimary, style = Type.CardTitle, modifier = Modifier.weight(1f))
            Text("16 项因素评估 · 点击查看", color = Palette.TextSecondary, style = Type.Detail)
        }
        if (!factorConfirmed || absoluteContributions.isEmpty()) {
            AttributionCompactMessage(
                when {
                    isGuest -> "登录后可结合健康档案生成影响因素量化分析；展开下方条目可查看当前指标与通用建议。"
                    isCloudOffline -> "云端影响因素分析暂未连接；展开下方条目可查看当前指标与通用建议。"
                    else -> "暂未获取完整因素影响量化分；展开下方条目可查看当前指标与通用建议。"
                },
            )
        }
        groups.forEach { group ->
            Text(
                group.title,
                color = Palette.Accent,
                style = Type.Body,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = Dimensions.FactorGroupTop),
            )
            group.factors.forEach { factor ->
                AttributionFactorRow(
                    rank = ranks.getValue(factor.key),
                    factor = factor,
                    maxContribution = maxContribution,
                    totalContribution = totalContribution,
                    expanded = expandedFactor == factor.key,
                    onClick = {
                        expandedFactor = if (expandedFactor == factor.key) null else factor.key
                    },
                )
            }
        }
    }
}

@Composable
private fun AttributionFactorRow(
    rank: Int,
    factor: AttributionFactorUi,
    maxContribution: Double,
    totalContribution: Double?,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val contribution = factor.contribution
    val evidence = attributionFactorEvidence(factor)
    val fraction by animateFloatAsState(
        targetValue = contribution?.let { (kotlin.math.abs(it) / maxContribution).toFloat().coerceIn(0f, 1f) } ?: 0f,
        animationSpec = tween(Motion.ProgressMillis),
        label = "attribution-${factor.key}",
    )
    val contributionColor = when {
        contribution == null -> Palette.TextSecondary
        contribution >= 0.0 -> Palette.ContributionRisk
        else -> Palette.Accent
    }
    val contributionScore = contribution?.let { String.format(Locale.US, "%+.3f", it) } ?: "--"
    val contributionShare = if (contribution == null || totalContribution == null) {
        "贡献占比 --"
    } else {
        val percentage = kotlin.math.abs(contribution) / totalContribution * 100.0
        "绝对贡献占比 ${String.format(Locale.US, "%.1f%%", percentage)}"
    }
    Column(
        modifier = Modifier.fillMaxWidth()
            .semantics {
                stateDescription = if (expanded) "已展开" else "已收起"
            }
            .clickable(role = Role.Button, onClickLabel = if (expanded) "收起依据" else "查看依据", onClick = onClick)
            .padding(top = Dimensions.FactorRowTop),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(Dimensions.FactorRankSize).clip(CircleShape).background(Palette.AccentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(rank.toString(), color = Palette.Accent, style = Type.Selector, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(start = Dimensions.FactorContentGap)) {
                Text(factor.label, color = Palette.TextPrimary, style = Type.FactorTitle)
                Text(
                    factor.value ?: "当前值未提供",
                    color = Palette.TextSecondary,
                    style = Type.Detail,
                    modifier = Modifier.padding(top = Dimensions.FactorSupportingTop),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    contributionScore,
                    color = contributionColor,
                    style = Type.FactorScore,
                )
                Text(
                    contributionShare,
                    color = Palette.TextSecondary,
                    style = Type.Micro,
                    modifier = Modifier.padding(top = Dimensions.FactorSupportingTop),
                )
                Text(
                    if (expanded) "收起" else "详情",
                    color = Palette.TextSecondary,
                    style = Type.Micro,
                    modifier = Modifier.padding(top = Dimensions.FactorSupportingTop),
                )
            }
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth()
                .padding(start = Dimensions.FactorIndent, top = Dimensions.FactorBarTop)
                .height(Dimensions.FactorBarHeight).clip(CircleShape),
            color = contributionColor,
            trackColor = Palette.FactorTrack,
        )
        if (expanded) {
            Column(
                Modifier.fillMaxWidth().padding(start = Dimensions.FactorIndent, top = Dimensions.FactorDetailTop)
                    .clip(RoundedCornerShape(Dimensions.ContentRadius))
                    .background(Palette.SurfaceSubtle).padding(Dimensions.FactorDetailPadding),
            ) {
                Text(
                    evidence.explanation,
                    color = Palette.TextPrimary,
                    style = Type.Detail,
                )
                Text(
                    "建议：${evidence.recommendation}",
                    color = Palette.Accent,
                    style = Type.Detail,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = Dimensions.FactorEvidenceTop),
                )
            }
        }
        if (rank != AttributionUiMapper.CANONICAL_FACTOR_KEYS.size) {
            HorizontalDivider(
                color = Palette.Border,
                modifier = Modifier.padding(start = Dimensions.FactorIndent, top = Dimensions.FactorDividerTop),
            )
        }
    }
}

@Composable
private fun AttributionPlanCard(
    interventions: List<AttributionInterventionUi>,
    isGuest: Boolean,
    isCloudOffline: Boolean,
    isGenerating: Boolean,
    generationError: String?,
    onGenerate: () -> Unit,
    onGoToLogin: () -> Unit,
    feedbackState: FeedbackUiState,
    onSubmitFeedback: (InsurancePlanBindingDto, String, String, String?) -> Unit,
    onSubmitInstitutionCarePlanFeedback: (InstitutionCarePlanDto, InstitutionCarePlanItemDto, String, String?) -> Unit,
) {
    val hasPlan = interventions.isNotEmpty() || feedbackState.institutionCarePlans.isNotEmpty()
    var expanded by remember(interventions, feedbackState.institutionCarePlans) { mutableStateOf(hasPlan) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimensions.PlanCardRadius),
        colors = CardDefaults.cardColors(containerColor = Palette.Surface),
        border = BorderStroke(Dimensions.CardBorder, Palette.Border),
    ) {
        Column(Modifier.padding(Dimensions.PlanCardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("个性化干预计划", color = Palette.TextPrimary, style = Type.PlanTitle)
                    Text(
                        interventionPlanSubtitle(AttributionUiMapper.CANONICAL_FACTOR_KEYS.size),
                        color = Palette.TextSecondary,
                        style = Type.PlanSubtitle,
                        modifier = Modifier.padding(top = Dimensions.PlanSubtitleTop),
                    )
                }
                Text(
                    if (isGuest && !hasPlan) "登录后可用" else interventionPlanStateLabel(hasPlan, expanded),
                    color = Palette.Accent,
                    style = Type.PlanState,
                )
            }

            if (isGuest && !hasPlan) {
                AttributionCompactMessage("登录后可基于个人健康档案与穿戴趋势生成个性化改善计划。")
            } else if (feedbackState.isLoadingCarePlans && feedbackState.institutionCarePlans.isEmpty()) {
                AttributionCompactMessage("正在读取机构制定的当前计划…")
            } else if (!hasPlan) {
                AttributionCompactMessage(
                    if (isCloudOffline) {
                        "云端计划服务暂未连接，联网后可查看或生成个性化建议。"
                    } else {
                        "暂无可展示的服务端干预计划；本地启发式建议不会显示为真实计划。"
                    },
                )
            } else if (expanded) {
                Column(
                    modifier = Modifier.padding(top = Dimensions.PlanItemsTop),
                    verticalArrangement = Arrangement.spacedBy(Dimensions.PlanItemGap),
                ) {
                    feedbackState.institutionCarePlans.forEach { plan ->
                        AttributionInstitutionCarePlan(
                            plan = plan,
                            feedbackEnabled = !feedbackState.isSubmitting,
                            onSubmitFeedback = onSubmitInstitutionCarePlanFeedback,
                        )
                    }
                    if (feedbackState.institutionCarePlans.isNotEmpty() && interventions.isNotEmpty()) {
                        Text(
                            "个人健康建议",
                            color = Palette.TextSecondary,
                            style = Type.Detail,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    interventions.forEachIndexed { index, intervention ->
                        AttributionInterventionRow(
                            number = index + 1,
                            intervention = intervention,
                            bindings = feedbackState.activeBindings.filter { it.planId == intervention.id },
                            feedbackEnabled = !feedbackState.isSubmitting,
                            onSubmitFeedback = onSubmitFeedback,
                        )
                    }
                }
            }

            if (hasPlan) {
                Button(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth().padding(top = Dimensions.PlanButtonTop)
                        .height(Dimensions.PlanButtonHeight),
                    shape = RoundedCornerShape(Dimensions.PlanButtonRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.AccentSoft,
                        contentColor = Palette.Accent,
                    ),
                ) {
                    Text(interventionPlanToggleLabel(expanded), style = Type.PlanButtonLabel)
                }
            }

            if (!isGuest) {
                generationError?.let { error ->
                    Text(
                        text = error,
                        color = if (isCloudOffline) Palette.TextSecondary else Palette.ContributionRisk,
                        style = Type.Detail,
                        modifier = Modifier.padding(top = Dimensions.PlanFeedbackTop),
                    )
                }
            }

            feedbackState.message?.let { message ->
                Text(
                    text = message,
                    color = Palette.Accent,
                    style = Type.Detail,
                    modifier = Modifier.padding(top = Dimensions.PlanFeedbackTop),
                )
            }

            if (interventions.isEmpty()) {
                if (isGuest) {
                    Button(
                        onClick = onGoToLogin,
                        modifier = Modifier.fillMaxWidth().padding(top = Dimensions.PlanButtonTop)
                            .height(Dimensions.PlanButtonHeight),
                        shape = RoundedCornerShape(Dimensions.PlanButtonRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Palette.AccentSoft,
                            contentColor = Palette.Accent,
                        ),
                    ) {
                        Text("去登录开启个性化计划", style = Type.ButtonLabel)
                    }
                } else {
                    Button(
                        onClick = onGenerate,
                        enabled = !isGenerating,
                        modifier = Modifier.fillMaxWidth().padding(top = Dimensions.PlanButtonTop)
                            .height(Dimensions.PlanButtonHeight),
                        shape = RoundedCornerShape(Dimensions.PlanButtonRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Palette.Accent,
                            contentColor = Palette.OnAccent,
                        ),
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Palette.OnAccent,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                "正在生成今日计划",
                                style = Type.ButtonLabel,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        } else {
                            Text("生成个性化干预计划", style = Type.ButtonLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttributionInstitutionCarePlan(
    plan: InstitutionCarePlanDto,
    feedbackEnabled: Boolean,
    onSubmitFeedback: (InstitutionCarePlanDto, InstitutionCarePlanItemDto, String, String?) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Dimensions.ContentRadius))
            .background(Palette.AccentSoft).padding(Dimensions.MessagePadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(plan.title, color = Palette.TextPrimary, style = Type.PlanItemTitle)
                Text(
                    "${plan.organizationName ?: "健康管理机构"} · 版本 ${plan.revisionNo}",
                    color = Palette.TextSecondary,
                    style = Type.Detail,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                institutionAdherenceText(plan.adherence28d.scorePercent),
                color = Palette.Accent,
                style = Type.Detail,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
            )
        }
        plan.adherence28d.scorePercent?.takeIf { it.isFinite() && it in 0.0..100.0 }?.let { score ->
            LinearProgressIndicator(
                progress = { (score / 100.0).toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = Palette.Accent,
                trackColor = Palette.Border,
            )
            Text(
                "近 28 日：应评分 ${plan.adherence28d.expectedCount} 项，已反馈 ${plan.adherence28d.scoredCount} 项" +
                    if (plan.adherence28d.excludedCount > 0) "，不适用排除 ${plan.adherence28d.excludedCount} 项" else "",
                color = Palette.TextSecondary,
                style = Type.Micro,
            )
        }
        plan.summary?.takeIf(String::isNotBlank)?.let { summary ->
            Text(summary, color = Palette.TextSecondary, style = Type.PlanItemBody)
        }
        plan.items.forEachIndexed { index, item ->
            AttributionInstitutionCarePlanItem(
                number = index + 1,
                plan = plan,
                item = item,
                feedbackEnabled = feedbackEnabled,
                onSubmitFeedback = onSubmitFeedback,
            )
        }
    }
}

@Composable
private fun AttributionInstitutionCarePlanItem(
    number: Int,
    plan: InstitutionCarePlanDto,
    item: InstitutionCarePlanItemDto,
    feedbackEnabled: Boolean,
    onSubmitFeedback: (InstitutionCarePlanDto, InstitutionCarePlanItemDto, String, String?) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(Dimensions.InterventionRankSize).clip(CircleShape).background(Palette.Surface),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString().padStart(2, '0'), color = Palette.Accent, style = Type.PlanRank)
        }
        Column(Modifier.weight(1f).padding(start = Dimensions.InterventionContentGap)) {
            Text(item.title, color = Palette.TextPrimary, style = Type.PlanItemTitle)
            item.instructions?.takeIf(String::isNotBlank)?.let { instructions ->
                Text(
                    instructions,
                    color = Palette.TextSecondary,
                    style = Type.PlanItemBody,
                    modifier = Modifier.padding(top = Dimensions.InterventionSupportingTop),
                )
            }
            val occurrence = item.todayOccurrence
            Text(
                institutionTaskStatusLabel(item),
                color = if (occurrence != null) Palette.Accent else Palette.TextSecondary,
                style = Type.Detail,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (occurrence != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PlanFeedbackButton("完成", feedbackEnabled) {
                        onSubmitFeedback(plan, item, "completed", null)
                    }
                    PlanFeedbackButton("部分完成", feedbackEnabled) {
                        onSubmitFeedback(plan, item, "partially_completed", null)
                    }
                    PlanFeedbackButton("稍后", feedbackEnabled) {
                        onSubmitFeedback(plan, item, "skipped", null)
                    }
                    if (item.allowNotApplicable) {
                        PlanFeedbackButton("不适用", feedbackEnabled) {
                            onSubmitFeedback(plan, item, "not_applicable", null)
                        }
                    }
                }
            }
        }
    }
}

internal fun institutionAdherenceText(scorePercent: Double?): String =
    scorePercent?.takeIf { it.isFinite() && it in 0.0..100.0 }
        ?.let { String.format(Locale.US, "28 日依从性 %.1f%%", it) }
        ?: "28 日依从性积累中"

internal fun institutionTaskStatusLabel(item: InstitutionCarePlanItemDto): String {
    val occurrence = item.todayOccurrence
    if (occurrence == null) {
        return if (item.scheduleSupported) "今日无需执行" else "频率规则暂不支持评分"
    }
    return when (occurrence.feedbackType) {
        "completed" -> "今日任务 · 已完成（100 分）"
        "partially_completed" -> "今日任务 · 部分完成（50 分）"
        "skipped" -> "今日任务 · 稍后完成（0 分）"
        "not_applicable" -> "今日任务 · 不适用（不计入依从性）"
        else -> "今日任务 · 待反馈"
    }
}

@Composable
private fun AttributionInterventionRow(
    number: Int,
    intervention: AttributionInterventionUi,
    bindings: List<InsurancePlanBindingDto>,
    feedbackEnabled: Boolean,
    onSubmitFeedback: (InsurancePlanBindingDto, String, String, String?) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(Dimensions.InterventionRankSize).clip(CircleShape).background(Palette.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                number.toString().padStart(2, '0'),
                color = Palette.Accent,
                style = Type.PlanRank,
            )
        }
        Column(Modifier.weight(1f).padding(start = Dimensions.InterventionContentGap)) {
            Text(
                intervention.title,
                color = Palette.TextPrimary,
                style = Type.PlanItemTitle,
            )
            interventionPlanActionText(intervention.action, intervention.duration)?.let { action ->
                Text(
                    action,
                    color = Palette.TextSecondary,
                    style = Type.PlanItemBody,
                    modifier = Modifier.padding(top = Dimensions.InterventionSupportingTop),
                )
            }
            bindings.forEach { binding ->
                val planItemId = stablePlanItemId(intervention.id, number, intervention.title)
                Text(
                    "保险机构 ${binding.tenantId} · APP计划执行反馈",
                    color = Palette.TextSecondary,
                    style = Type.Detail,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PlanFeedbackButton("完成", feedbackEnabled) {
                        onSubmitFeedback(binding, planItemId, "completed", null)
                    }
                    PlanFeedbackButton("部分完成", feedbackEnabled) {
                        onSubmitFeedback(binding, planItemId, "partially_completed", null)
                    }
                    PlanFeedbackButton("稍后", feedbackEnabled) {
                        onSubmitFeedback(binding, planItemId, "skipped", null)
                    }
                    PlanFeedbackButton("不适用", feedbackEnabled) {
                        onSubmitFeedback(binding, planItemId, "not_applicable", null)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanFeedbackButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(label, style = Type.Detail)
    }
}

private fun stablePlanItemId(planId: String, position: Int, title: String): String =
    "$planId:item:$position:${title.hashCode().toUInt().toString(16)}".take(128)

@Composable
private fun AttributionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimensions.CardRadius),
        colors = CardDefaults.cardColors(containerColor = Palette.Surface),
        border = BorderStroke(Dimensions.CardBorder, Palette.Border),
    ) {
        Column(Modifier.padding(Dimensions.CardPadding), content = content)
    }
}

@Composable
private fun AttributionCompactMessage(message: String) {
    Text(
        message,
        color = Palette.TextSecondary,
        style = Type.Body,
        modifier = Modifier.fillMaxWidth().padding(top = Dimensions.MessageTop)
            .clip(RoundedCornerShape(Dimensions.ContentRadius))
            .background(Palette.SurfaceSubtle).padding(Dimensions.MessagePadding),
    )
}

@Composable
private fun AttributionLoadingMessage(message: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = Dimensions.MessageTop)
            .clip(RoundedCornerShape(Dimensions.ContentRadius))
            .background(Palette.SurfaceSubtle).padding(Dimensions.MessagePadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(Dimensions.MessageSpinner),
            color = Palette.Accent,
            strokeWidth = Dimensions.MessageSpinnerStroke,
        )
        Text(
            message,
            color = Palette.TextSecondary,
            style = Type.Body,
            modifier = Modifier.padding(start = Dimensions.MessageSpinnerGap),
        )
    }
}

@Composable
private fun AttributionActivityMetric(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(Dimensions.ActivityMetricRadius)).background(Palette.SurfaceMetric)
            .padding(vertical = Dimensions.ActivityMetricVerticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = Palette.TextPrimary, style = Type.Detail, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(
            label,
            color = Palette.TextSecondary,
            style = Type.MetricLabel,
            modifier = Modifier.padding(top = Dimensions.ActivityMetricLabelTop),
        )
    }
}

@Composable
private fun AttributionTrendLegend(
    color: Color,
    label: String,
    modifier: Modifier,
    dashed: Boolean = false,
    interval: Boolean = false,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(20.dp).height(8.dp)) {
            if (interval) {
                drawRect(color.copy(alpha = 0.35f))
            } else {
                drawLine(
                    color = color,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = if (dashed) {
                        PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                    } else {
                        null
                    },
                )
            }
        }
        Text(
            label,
            color = Palette.TextSecondary,
            style = Type.Micro,
            modifier = Modifier.padding(start = Dimensions.LegendLabelGap),
        )
    }
}

@Composable
private fun AttributionForecastMetric(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(Dimensions.ContentRadius)).background(color.copy(alpha = Opacity.MetricTint))
            .padding(
                horizontal = Dimensions.ForecastMetricHorizontalPadding,
                vertical = Dimensions.ForecastMetricVerticalPadding,
            ),
    ) {
        Text(label, color = Palette.TextSecondary, style = Type.Micro)
        Text(
            value,
            color = color,
            style = Type.ForecastMetric,
            modifier = Modifier.padding(top = Dimensions.ForecastMetricValueTop),
        )
    }
}

@Composable
private fun RhiHistoryChart(history: List<RhiDailyScore>, modifier: Modifier) {
    Canvas(modifier) {
        val values = history.map { it.score.toFloat() }.filter { it.isFinite() && it in 0f..100f }
        if (values.size < 2) return@Canvas
        val rawMin = values.minOrNull() ?: return@Canvas
        val rawMax = values.maxOrNull() ?: return@Canvas
        val pad = ((rawMax - rawMin) * 0.15f).coerceAtLeast(1f)
        val minimum = (rawMin - pad).coerceAtLeast(0f)
        val maximum = (rawMax + pad).coerceAtMost(100f).coerceAtLeast(minimum + 0.1f)
        val range = maximum - minimum
        val top = Dimensions.HistoryChartInset.toPx()
        val bottom = size.height - Dimensions.HistoryChartInset.toPx()
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = size.width * index / values.lastIndex
            val y = (bottom - ((value - minimum) / range) * (bottom - top)).coerceIn(top, bottom)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(Palette.Accent, radius = Dimensions.HistoryChartDotRadius.toPx(), center = Offset(x, y))
        }
        drawPath(
            path,
            Palette.Accent,
            style = Stroke(width = Dimensions.HistoryChartStroke.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun AttributionRdiHistoryChart(
    history: List<AttributionHistoryPoint>,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val values = history.map(AttributionHistoryPoint::riskScore)
            .filter { it.isFinite() && it in 0.0..1.0 }
        if (values.size < 2) return@Canvas
        val rawMinimum = values.minOrNull() ?: return@Canvas
        val rawMaximum = values.maxOrNull() ?: return@Canvas
        val padding = ((rawMaximum - rawMinimum) * 0.15).coerceAtLeast(0.01)
        val minimum = (rawMinimum - padding).coerceAtLeast(0.0)
        val maximum = (rawMaximum + padding).coerceAtMost(1.0).coerceAtLeast(minimum + 0.01)
        val left = Dimensions.ForecastChartInset.toPx()
        val right = size.width - Dimensions.ForecastChartInset.toPx()
        val top = Dimensions.ForecastChartInset.toPx()
        val bottom = size.height - Dimensions.ForecastChartInset.toPx()
        repeat(4) { index ->
            val y = top + (bottom - top) * index / 3f
            drawLine(
                Palette.ChartGrid,
                Offset(left, y),
                Offset(right, y),
                Dimensions.ForecastGridStroke.toPx(),
            )
        }
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = left + (right - left) * index / values.lastIndex
            val y = bottom - ((value - minimum) / (maximum - minimum)).toFloat() * (bottom - top)
            val point = Offset(x, y.coerceIn(top, bottom))
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            drawCircle(
                Palette.ForecastActual,
                radius = Dimensions.ForecastDotRadius.toPx(),
                center = point,
            )
        }
        drawPath(
            path,
            Palette.ForecastActual,
            style = Stroke(width = Dimensions.ForecastPlanStroke.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun AttributionForecastChart(
    history: List<AttributionHistoryPoint>,
    forecast: AttributionForecastUi,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val count = minOf(forecast.noAction.size, forecast.withPlan.size)
        if (count < 2) return@Canvas
        val actualValues = history.map(AttributionHistoryPoint::riskScore)
            .filter { it.isFinite() && it in 0.0..1.0 }
        val allValues = buildList {
            addAll(actualValues)
            addAll(forecast.noAction.take(count))
            addAll(forecast.withPlan.take(count))
            addAll(forecast.ciLower.take(count))
            addAll(forecast.ciUpper.take(count))
        }.filter(Double::isFinite)
        val rawMinimum = allValues.minOrNull() ?: return@Canvas
        val rawMaximum = allValues.maxOrNull() ?: return@Canvas
        val padding = ((rawMaximum - rawMinimum) * 0.15).coerceAtLeast(0.01)
        val minimum = (rawMinimum - padding).coerceAtLeast(0.0)
        val maximum = (rawMaximum + padding).coerceAtMost(1.0).coerceAtLeast(minimum + 0.01)
        val left = Dimensions.ForecastChartInset.toPx()
        val right = size.width - Dimensions.ForecastChartInset.toPx()
        val top = Dimensions.ForecastChartInset.toPx()
        val bottom = size.height - Dimensions.ForecastChartInset.toPx()
        fun point(index: Int, value: Double, startX: Float, endX: Float, pointCount: Int): Offset {
            val x = if (pointCount <= 1) endX else startX + (endX - startX) * index / (pointCount - 1)
            val y = bottom - ((value - minimum) / (maximum - minimum)).toFloat() * (bottom - top)
            return Offset(x, y.coerceIn(top, bottom))
        }
        fun forecastPoint(index: Int, value: Double): Offset =
            point(index, value, left, right, count)
        repeat(4) { index ->
            val y = top + (bottom - top) * index / 3f
            drawLine(
                Palette.ChartGrid,
                Offset(left, y),
                Offset(right, y),
                Dimensions.ForecastGridStroke.toPx(),
            )
        }
        if (forecast.ciLower.size >= count && forecast.ciUpper.size >= count) {
            val confidencePath = Path()
            forecast.ciUpper.take(count).forEachIndexed { index, value ->
                val position = forecastPoint(index, value)
                if (index == 0) confidencePath.moveTo(position.x, position.y) else confidencePath.lineTo(position.x, position.y)
            }
            forecast.ciLower.take(count).asReversed().forEachIndexed { reverseIndex, value ->
                val index = count - reverseIndex - 1
                val position = forecastPoint(index, value)
                confidencePath.lineTo(position.x, position.y)
            }
            confidencePath.close()
            drawPath(confidencePath, Palette.ForecastInterval.copy(alpha = Opacity.ForecastInterval))
        }
        fun drawForecastSeries(values: List<Double>, color: Color, width: Float) {
            val path = Path()
            values.take(count).forEachIndexed { index, value ->
                val position = forecastPoint(index, value)
                if (index == 0) path.moveTo(position.x, position.y) else path.lineTo(position.x, position.y)
            }
            drawPath(
                path,
                color,
                style = Stroke(
                    width = width,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(8.dp.toPx(), 5.dp.toPx()),
                    ),
                ),
            )
        }
        if (actualValues.isNotEmpty()) {
            val actualPath = Path()
            actualValues.forEachIndexed { index, value ->
                val position = point(index, value, left, right, actualValues.size)
                if (index == 0) {
                    actualPath.moveTo(position.x, position.y)
                } else {
                    actualPath.lineTo(position.x, position.y)
                }
                drawCircle(
                    Palette.ForecastActual,
                    radius = Dimensions.ForecastDotRadius.toPx(),
                    center = position,
                )
            }
            drawPath(
                actualPath,
                Palette.ForecastActual,
                style = Stroke(width = Dimensions.ForecastPlanStroke.toPx(), cap = StrokeCap.Round),
            )
        }
        drawForecastSeries(
            forecast.noAction,
            Palette.ForecastNoAction,
            Dimensions.ForecastNoActionStroke.toPx(),
        )
        drawForecastSeries(
            forecast.withPlan,
            Palette.Accent,
            Dimensions.ForecastPlanStroke.toPx(),
        )
    }
}

internal fun mergedAttributionFactorValues(
    evaluatedValues: Map<String, String>,
    profile: PatientProfilePayload?,
): Map<String, String> = evaluatedValues + attributionFactorValues(profile)

internal fun attributionFactorValues(profile: PatientProfilePayload?): Map<String, String> = buildMap {
    profile?.age?.let { put("age", "$it 岁") }
    profile?.gender?.let { gender ->
        put("gender", when (gender.lowercase()) { "male" -> "男"; "female" -> "女"; else -> gender })
    }
    profile?.bmi?.let { put("bmi", String.format(Locale.US, "%.1f", it)) }
    profile?.smoking?.let { put("smoking", it.asYesNo()) }
    profile?.drinking?.let { put("drinking", it.asYesNo()) }
    profile?.diabetesHistory?.let { put("diabetes_history", it.asHistory()) }
    profile?.hypertensionHistory?.let { put("hypertension_history", it.asHistory()) }
    profile?.familyHistory?.let { put("family_history", it.asHistory()) }
}

private fun Boolean.asYesNo(): String = if (this) "是" else "否"

private fun Boolean.asHistory(): String = if (this) "有" else "无"

private fun Double?.asRiskIndex(): String = this?.let {
    String.format(Locale.US, "%.1f", it * 100.0)
} ?: "--"

private fun Double?.asRiskIndexDelta(): String = this?.let {
    String.format(Locale.US, "%.1f", it * 100.0)
} ?: "--"

private fun Double?.asRdiScenarioValue(): String = this?.let {
    String.format(Locale.US, "%.1f", it)
} ?: "暂不可用"

private fun riskLevelLabel(level: String?): String = when (level?.lowercase()) {
    "low" -> "低风险"
    "moderate", "medium" -> "中等风险"
    "high" -> "高风险"
    "very_high", "very high" -> "极高风险"
    null -> "等待已确认评估"
    else -> level
}

private fun activityTypeLabel(type: String): String = when (type.lowercase()) {
    "walking", "walk" -> "步行活动"
    "running", "run" -> "跑步活动"
    "cycling", "cycle" -> "骑行活动"
    "daily" -> "日常活动"
    else -> type.ifBlank { "穿戴设备活动" }
}

private fun formatActivityTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
