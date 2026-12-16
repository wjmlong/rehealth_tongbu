package com.rehealth.genie.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.MetricDetailSourceData
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.RingViewModel
import com.rehealth.genie.ui.theme.Canvas as AppCanvas
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

private val HR_ACCENT = Color(0xFFFF6078)
private val SPO2_ACCENT = Color(0xFF148BFF)
private val BP_ACCENT = Color(0xFF8B63F6)
private val BP_DBP_ACCENT = Color(0xFF148BFF)
private val SLEEP_ACCENT = Color(0xFF9668EF)
private val STEPS_ACCENT = Color(0xFF20B77A)

private val SLEEP_DEEP_COLOR = Color(0xFF6A48D7)
private val SLEEP_LIGHT_COLOR = Color(0xFF9668EF)
private val SLEEP_REM_COLOR = Color(0xFF148BFF)
private val SLEEP_AWAKE_COLOR = Color(0xFFFF9F43)

private val SHORT_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.CHINA)

@Composable
internal fun MetricDetailScreen(
    metricType: RingMetricType,
    state: RingUiState,
    ringViewModel: RingViewModel,
    onBack: () -> Unit,
    onMeasure: (RingMetricType) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val application = context.applicationContext as ReHealthApplication
    val ownerKey = remember(application.sessionStore.userId, application.sessionStore.username) {
        accountOwnerKey(application.sessionStore.userId, application.sessionStore.username)
    }
    val today = currentLocalDay()
    val canonicalMetric = remember(metricType) { resolveDetailMetricType(metricType) ?: metricType }
    var selectedDate by remember(ownerKey, canonicalMetric) { mutableStateOf(today) }
    var selectedPointIndex by remember(ownerKey, canonicalMetric, selectedDate) { mutableStateOf<Int?>(null) }
    var sourceData by remember(ownerKey, canonicalMetric) {
        mutableStateOf(MetricDetailSourceData(canonicalMetric, selectedDate))
    }

    LaunchedEffect(ownerKey, canonicalMetric, selectedDate, today, state.activeProductCode, state.lastSyncAt) {
        application.database.invalidationTracker
            .createFlow("ring_measurements", "ring_activities", "ring_sleep_sessions")
            .collectLatest {
                sourceData = ringViewModel.loadMetricDetail(
                    metric = canonicalMetric,
                    selectedDate = selectedDate,
                    today = today,
                )
            }
    }

    val accentColor = remember(canonicalMetric) { metricAccentColor(canonicalMetric) }
    val canManualMeasure = state.connectedDevice != null && canonicalMetric in state.manuallyMeasurableMetrics
    val isMeasuringThisMetric = state.measuringMetric == canonicalMetric

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AppCanvas)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            MetricDetailTopBar(
                title = metricDetailTitle(canonicalMetric),
                subtitle = metricDetailSubtitle(canonicalMetric),
                accentColor = accentColor,
                metric = canonicalMetric,
                onBack = onBack,
            )
        }

        item(key = "date-pager") {
            DateNavigatorBar(
                selectedDate = selectedDate,
                today = today,
                accentColor = accentColor,
                onPreviousDay = { selectedDate = selectedDate.minusDays(1) },
                onNextDay = {
                    if (canNavigateNextDay(selectedDate, today)) {
                        selectedDate = minOf(selectedDate.plusDays(1), today)
                    }
                },
                onJumpToday = { selectedDate = today },
            )
        }

        if (isMeasuringThisMetric) {
            item(key = "measuring-banner") {
                MeasuringProgressBanner(
                    message = state.message ?: "请保持设备佩戴稳定，正在测量",
                    progress = state.syncProgress,
                    accentColor = accentColor,
                )
            }
        }

        when (canonicalMetric) {
            RingMetricType.HEART_RATE,
            RingMetricType.BLOOD_OXYGEN,
            RingMetricType.BLOOD_PRESSURE,
            -> {
                val daySummary = buildContinuousMetricDaySummary(
                    metric = canonicalMetric,
                    selectedDate = selectedDate,
                    measurements = sourceData.measurements,
                )
                val activeIndex = selectedPointIndex
                    ?.takeIf { it in daySummary.points.indices }
                    ?: daySummary.points.lastIndex.takeIf { it >= 0 }
                val activePoint = activeIndex?.let { daySummary.points[it] }

                item(key = "continuous-chart") {
                    ContinuousMetricChartCard(
                        metric = canonicalMetric,
                        summary = daySummary,
                        activeIndex = activeIndex,
                        activePoint = activePoint,
                        hasManualSelection = selectedPointIndex != null,
                        isGuestMode = sourceData.isGuestMode,
                        today = today,
                        accentColor = accentColor,
                        onSelectPoint = { index -> selectedPointIndex = index },
                        onResetSelection = { selectedPointIndex = null },
                        onJumpToDate = { target -> selectedDate = target },
                    )
                }

                item(key = "continuous-stats") {
                    ContinuousMetricStatsCard(
                        metric = canonicalMetric,
                        summary = daySummary,
                        accentColor = accentColor,
                    )
                }

                if (canManualMeasure) {
                    item(key = "measure-action") {
                        ManualMeasureActionButton(
                            metric = canonicalMetric,
                            isMeasuring = isMeasuringThisMetric,
                            enabled = !state.isSyncing && !isMeasuringThisMetric,
                            progress = state.syncProgress,
                            onClick = {
                                if (selectedDate != today) selectedDate = today
                                Toast.makeText(
                                    context,
                                    "开始测量${metricShortName(canonicalMetric)}，请保持设备佩戴稳定",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                onMeasure(canonicalMetric)
                            },
                        )
                    }
                }

                item(key = "records-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "当日测量明细",
                            color = Ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "${daySummary.count} 条记录",
                            color = Muted,
                            fontSize = 11.sp,
                        )
                    }
                }

                if (daySummary.points.isEmpty()) {
                    item(key = "records-empty") {
                        EmptyDetailHintCard(
                            text = if (sourceData.isGuestMode && selectedDate.isBefore(today.minusDays(6))) {
                                "游客模式仅在本机保留最近 7 天穿戴健康数据"
                            } else {
                                "该日期暂无${metricShortName(canonicalMetric)}测量记录"
                            },
                        )
                    }
                } else {
                    val reversedWithIndex = daySummary.points.indices.reversed().map { idx ->
                        idx to daySummary.points[idx]
                    }
                    itemsIndexed(reversedWithIndex, key = { _, pair -> pair.second.id }) { _, (originalIndex, point) ->
                        val isRowSelected = originalIndex == activeIndex
                        MeasurementHistoryRow(
                            metric = canonicalMetric,
                            point = point,
                            selected = isRowSelected,
                            accentColor = accentColor,
                            onClick = { selectedPointIndex = originalIndex },
                        )
                    }
                }
            }

            RingMetricType.SLEEP -> {
                val sleepSummary = buildSleepDetailSummary(
                    selectedDate = selectedDate,
                    today = today,
                    sessions = sourceData.sleepSessions,
                )

                item(key = "sleep-overview") {
                    SleepOverviewCard(
                        summary = sleepSummary,
                        isGuestMode = sourceData.isGuestMode,
                        today = today,
                        onJumpToDate = { target -> selectedDate = target },
                    )
                }

                item(key = "sleep-stages") {
                    SleepStagesCard(summary = sleepSummary)
                }

                item(key = "sleep-trend") {
                    SevenDaySleepTrendCard(
                        summary = sleepSummary,
                        onSelectDate = { target -> selectedDate = target },
                    )
                }
            }

            RingMetricType.STEPS, RingMetricType.ACTIVITY -> {
                val stepsSummary = buildStepsDetailSummary(
                    selectedDate = selectedDate,
                    today = today,
                    activities = sourceData.activities,
                    stepMeasurements = sourceData.measurements,
                )

                item(key = "steps-overview") {
                    StepsGoalOverviewCard(
                        summary = stepsSummary,
                        isGuestMode = sourceData.isGuestMode,
                        today = today,
                        onJumpToDate = { target -> selectedDate = target },
                    )
                }

                item(key = "steps-trend") {
                    SevenDayStepsTrendCard(
                        summary = stepsSummary,
                        onSelectDate = { target -> selectedDate = target },
                    )
                }
            }

            else -> Unit
        }

        item(key = "medical-disclaimer") {
            DetailMedicalDisclaimerCard()
        }
    }
}

@Composable
private fun MetricDetailTopBar(
    title: String,
    subtitle: String,
    accentColor: Color,
    metric: RingMetricType,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = Ink)
        }
        Column(Modifier.weight(1f).padding(start = 2.dp)) {
            Text(title, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = metricIcon(metric),
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun DateNavigatorBar(
    selectedDate: LocalDate,
    today: LocalDate,
    accentColor: Color,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onJumpToday: () -> Unit,
) {
    val nextEnabled = canNavigateNextDay(selectedDate, today)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onPreviousDay)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "前一天", tint = Ink, modifier = Modifier.size(18.dp))
                Text("前一天", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = selectedDate != today, onClick = onJumpToday)
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = formatMetricDetailDateLabel(selectedDate, today),
                    color = Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selectedDate != today) {
                    Text(
                        text = "点击回到今天",
                        color = accentColor,
                        fontSize = 10.sp,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = nextEnabled, onClick = onNextDay)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "后一天",
                    color = if (nextEnabled) Ink else Muted.copy(alpha = 0.45f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "后一天",
                    tint = if (nextEnabled) Ink else Muted.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun MeasuringProgressBanner(
    message: String,
    progress: Int,
    accentColor: Color,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MintSoft),
        border = BorderStroke(1.dp, Mint.copy(alpha = 0.25f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = accentColor,
                )
                Text(
                    text = message,
                    color = Ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            LinearProgressIndicator(
                progress = { progress.coerceIn(0, 100) / 100f },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)),
                color = accentColor,
                trackColor = Color.White,
            )
        }
    }
}

@Composable
private fun ContinuousMetricChartCard(
    metric: RingMetricType,
    summary: ContinuousMetricDaySummary,
    activeIndex: Int?,
    activePoint: MetricTimelinePoint?,
    hasManualSelection: Boolean,
    isGuestMode: Boolean,
    today: LocalDate,
    accentColor: Color,
    onSelectPoint: (Int) -> Unit,
    onResetSelection: () -> Unit,
    onJumpToDate: (LocalDate) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Top active point bubble / status bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.08f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    if (activePoint != null) {
                        Text(
                            text = if (hasManualSelection) "选中读数 · ${activePoint.sourceLabel}" else "当日最新 · ${activePoint.sourceLabel}",
                            color = Muted,
                            fontSize = 10.sp,
                        )
                        Text(
                            text = formatTimelinePointBubble(metric, activePoint),
                            color = Ink,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    } else {
                        Text("当日读数", color = Muted, fontSize = 10.sp)
                        Text(
                            text = if (isGuestMode && summary.date.isBefore(today.minusDays(6))) {
                                "超出游客 7 天保存窗口"
                            } else {
                                "暂无${metricShortName(metric)}数据"
                            },
                            color = Muted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                if (hasManualSelection && summary.points.isNotEmpty()) {
                    Text(
                        text = "回到最新",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onResetSelection)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                } else if (activePoint == null && summary.latestAvailableDate != null && summary.latestAvailableDate != summary.date) {
                    val latest = summary.latestAvailableDate
                    Text(
                        text = "查看 ${latest.format(SHORT_DATE_FMT)}",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { onJumpToDate(latest) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (metric == RingMetricType.BLOOD_PRESSURE) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendChip(color = BP_ACCENT, label = "收缩压（高压）")
                    LegendChip(color = BP_DBP_ACCENT, label = "舒张压（低压）")
                    Spacer(Modifier.weight(1f))
                    Text("点击或滑动曲线选点", color = Muted, fontSize = 9.sp)
                }
            } else if (summary.points.isNotEmpty()) {
                Text("点击或左右滑动图表查看各时刻读数", color = Muted, fontSize = 10.sp)
            }

            val yMax = summary.yBounds.maxValue
            val yMin = summary.yBounds.minValue
            val yMid = (yMax + yMin) / 2f

            Row(
                modifier = Modifier.fillMaxWidth().height(196.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.width(34.dp).fillMaxHeight().padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(yMax.roundToInt().toString(), color = Muted, fontSize = 9.sp)
                    Text(yMid.roundToInt().toString(), color = Muted, fontSize = 9.sp)
                    Text(yMin.roundToInt().toString(), color = Muted, fontSize = 9.sp)
                }
                Spacer(Modifier.width(6.dp))

                val latestPoints by rememberUpdatedState(summary.points)
                val latestOnSelect by rememberUpdatedState(onSelectPoint)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFAFDFC))
                        .border(1.dp, Line, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val target = (offset.x / w).coerceIn(0f, 1f)
                                    findNearestTimelinePointIndex(latestPoints, target)?.let(latestOnSelect)
                                }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val target = (change.position.x / w).coerceIn(0f, 1f)
                                    findNearestTimelinePointIndex(latestPoints, target)?.let(latestOnSelect)
                                }
                            },
                    ) {
                        val w = size.width
                        val h = size.height
                        val range = max(1f, yMax - yMin)
                        val gridColor = Color(0xFFE4ECE9)
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

                        // Horizontal reference lines (top, mid, bottom)
                        listOf(0f, 0.5f, 1f).forEach { frac ->
                            val y = h * frac
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (frac == 0.5f) dashEffect else null,
                            )
                        }
                        // Vertical 6h guide lines (06:00, 12:00, 18:00)
                        listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                            val x = w * frac
                            drawLine(
                                color = gridColor.copy(alpha = 0.7f),
                                start = Offset(x, 0f),
                                end = Offset(x, h),
                                strokeWidth = 0.8.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                        }

                        if (summary.points.isEmpty()) return@Canvas

                        fun yFor(value: Double): Float {
                            val norm = ((value.toFloat() - yMin) / range).coerceIn(0f, 1f)
                            return h - norm * h
                        }

                        // Highlight vertical crosshair at active point
                        activeIndex?.takeIf { it in summary.points.indices }?.let { idx ->
                            val activeX = summary.points[idx].xFraction * w
                            drawLine(
                                color = accentColor.copy(alpha = 0.35f),
                                start = Offset(activeX, 0f),
                                end = Offset(activeX, h),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                        }

                        if (metric == RingMetricType.BLOOD_PRESSURE) {
                            summary.points.forEachIndexed { idx, point ->
                                val x = point.xFraction * w
                                val ySbp = yFor(point.primaryValue)
                                val yDbp = yFor(point.secondaryValue ?: point.primaryValue)
                                val isActive = idx == activeIndex
                                val topY = minOf(ySbp, yDbp)
                                val bottomY = maxOf(ySbp, yDbp)
                                val barW = if (isActive) 9.dp.toPx() else 6.dp.toPx()

                                if (isActive) {
                                    drawRoundRect(
                                        color = accentColor.copy(alpha = 0.16f),
                                        topLeft = Offset(x - barW, topY - 6.dp.toPx()),
                                        size = Size(barW * 2f, (bottomY - topY) + 12.dp.toPx()),
                                        cornerRadius = CornerRadius(barW, barW),
                                    )
                                }
                                drawLine(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(BP_ACCENT, BP_DBP_ACCENT),
                                        startY = topY,
                                        endY = bottomY,
                                    ),
                                    start = Offset(x, topY),
                                    end = Offset(x, bottomY),
                                    strokeWidth = barW,
                                    cap = StrokeCap.Round,
                                )
                                val dotR = if (isActive) 4.5.dp.toPx() else 3.2.dp.toPx()
                                drawCircle(BP_ACCENT, radius = dotR, center = Offset(x, ySbp))
                                drawCircle(BP_DBP_ACCENT, radius = dotR, center = Offset(x, yDbp))
                                if (isActive) {
                                    drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(x, ySbp))
                                    drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(x, yDbp))
                                }
                            }
                        } else {
                            val offsets = summary.points.map { point ->
                                Offset(point.xFraction * w, yFor(point.primaryValue))
                            }
                            if (offsets.size >= 2) {
                                val strokePath = Path().apply {
                                    moveTo(offsets.first().x, offsets.first().y)
                                    for (i in 1 until offsets.size) {
                                        val prev = offsets[i - 1]
                                        val curr = offsets[i]
                                        val midX = (prev.x + curr.x) / 2f
                                        cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                                    }
                                }
                                val fillPath = Path().apply {
                                    addPath(strokePath)
                                    lineTo(offsets.last().x, h)
                                    lineTo(offsets.first().x, h)
                                    close()
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = 0.28f),
                                            accentColor.copy(alpha = 0.02f),
                                        ),
                                        startY = 0f,
                                        endY = h,
                                    ),
                                )
                                drawPath(
                                    path = strokePath,
                                    color = accentColor,
                                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }

                            val baseDotRadius = if (offsets.size > 48) 2.dp.toPx() else 3.2.dp.toPx()
                            offsets.forEachIndexed { idx, pt ->
                                val isActive = idx == activeIndex
                                if (isActive) {
                                    drawCircle(
                                        color = accentColor.copy(alpha = 0.22f),
                                        radius = 10.dp.toPx(),
                                        center = pt,
                                    )
                                    drawCircle(
                                        color = accentColor,
                                        radius = 5.5.dp.toPx(),
                                        center = pt,
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = 2.5.dp.toPx(),
                                        center = pt,
                                    )
                                } else {
                                    drawCircle(
                                        color = accentColor,
                                        radius = baseDotRadius,
                                        center = pt,
                                    )
                                }
                            }
                        }
                    }

                    if (summary.points.isEmpty()) {
                        Text(
                            text = "当日 00:00 – 24:00 暂无数据",
                            color = Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            // X-axis time ticks aligned with chart plot area
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 44.dp, end = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { tick ->
                    Text(
                        text = tick,
                        color = Muted,
                        fontSize = 9.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendChip(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun ContinuousMetricStatsCard(
    metric: RingMetricType,
    summary: ContinuousMetricDaySummary,
    accentColor: Color,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (metric) {
                RingMetricType.HEART_RATE -> {
                    StatColumn(
                        label = "日均心率",
                        value = summary.avgPrimary?.let { "${it.roundToInt()} bpm" } ?: "--",
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f),
                    )
                    StatColumn(
                        label = "最低心率",
                        value = summary.minPrimary?.let { "${it.roundToInt()} bpm" } ?: "--",
                        accentColor = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    StatColumn(
                        label = "最高心率",
                        value = summary.maxPrimary?.let { "${it.roundToInt()} bpm" } ?: "--",
                        accentColor = Ink,
                        modifier = Modifier.weight(1f),
                    )
                }
                RingMetricType.BLOOD_OXYGEN -> {
                    StatColumn(
                        label = "日均血氧",
                        value = summary.avgPrimary?.let { "${it.roundToInt()}%" } ?: "--",
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f),
                    )
                    StatColumn(
                        label = "最低血氧",
                        value = summary.minPrimary?.let { "${it.roundToInt()}%" } ?: "--",
                        accentColor = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    StatColumn(
                        label = "最高血氧",
                        value = summary.maxPrimary?.let { "${it.roundToInt()}%" } ?: "--",
                        accentColor = Ink,
                        modifier = Modifier.weight(1f),
                    )
                }
                RingMetricType.BLOOD_PRESSURE -> {
                    val avgBpText = if (summary.avgPrimary != null && summary.avgSecondary != null) {
                        "${summary.avgPrimary.roundToInt()}/${summary.avgSecondary.roundToInt()}"
                    } else {
                        "--"
                    }
                    StatColumn(
                        label = "平均收缩/舒张",
                        value = if (avgBpText == "--") "--" else "$avgBpText mmHg",
                        accentColor = accentColor,
                        modifier = Modifier.weight(1.2f),
                    )
                    StatColumn(
                        label = "平均脉压差",
                        value = summary.avgPulsePressure?.let { "${it.roundToInt()} mmHg" } ?: "--",
                        accentColor = Ink,
                        modifier = Modifier.weight(1f),
                    )
                    StatColumn(
                        label = "测量次数",
                        value = "${summary.count} 次",
                        accentColor = Ink,
                        modifier = Modifier.weight(0.8f),
                    )
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun StatColumn(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF7FBF9))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = value,
            color = accentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun MeasurementHistoryRow(
    metric: RingMetricType,
    point: MetricTimelinePoint,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val valueText = when (metric) {
        RingMetricType.HEART_RATE -> "${point.primaryValue.roundToInt()} bpm"
        RingMetricType.BLOOD_OXYGEN -> "${point.primaryValue.roundToInt()}%"
        RingMetricType.BLOOD_PRESSURE -> "${point.primaryValue.roundToInt()}/${point.secondaryValue?.roundToInt() ?: "--"} mmHg"
        else -> point.primaryValue.roundToInt().toString()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accentColor.copy(alpha = 0.09f) else Color.White)
            .border(
                width = 1.dp,
                color = if (selected) accentColor.copy(alpha = 0.4f) else Line,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (selected) accentColor else accentColor.copy(alpha = 0.45f)),
        )
        Text(
            text = point.timeLabel,
            color = Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 10.dp),
        )
        Text(
            text = point.sourceLabel,
            color = Muted,
            fontSize = 10.sp,
            modifier = Modifier.padding(start = 8.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = valueText,
            color = if (selected) accentColor else Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ManualMeasureActionButton(
    metric: RingMetricType,
    isMeasuring: Boolean,
    enabled: Boolean,
    progress: Int,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Mint),
    ) {
        if (isMeasuring) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = Color.White,
            )
            Text(
                text = "正在测量${metricShortName(metric)} ${progress.coerceIn(0, 100)}%",
                modifier = Modifier.padding(start = 8.dp),
                fontWeight = FontWeight.SemiBold,
            )
        } else {
            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = "立即测量${metricShortName(metric)}",
                modifier = Modifier.padding(start = 6.dp),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SleepOverviewCard(
    summary: SleepDetailSummary,
    isGuestMode: Boolean,
    today: LocalDate,
    onJumpToDate: (LocalDate) -> Unit,
) {
    val totalMinutes = summary.totalMinutes
    val statusBadge = when {
        totalMinutes == null || totalMinutes <= 0 -> null
        totalMinutes >= 540 -> "睡眠较长"
        totalMinutes >= 420 -> "睡眠充足"
        totalMinutes >= 360 -> "睡眠略短"
        else -> "睡眠偏少"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("总睡眠时长", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                if (statusBadge != null) {
                    Text(
                        text = statusBadge,
                        color = SLEEP_ACCENT,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SLEEP_ACCENT.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                } else if (summary.latestAvailableDate != null && summary.latestAvailableDate != summary.date) {
                    val latest = summary.latestAvailableDate
                    Text(
                        text = "查看 ${latest.format(SHORT_DATE_FMT)}",
                        color = SLEEP_ACCENT,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SLEEP_ACCENT.copy(alpha = 0.12f))
                            .clickable { onJumpToDate(latest) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = formatMinutesAsHoursAndMinutes(totalMinutes),
                color = if (totalMinutes != null && totalMinutes > 0) Ink else Muted,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )

            if (summary.bedtimeText != null && summary.wakeTimeText != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF8F6FE))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("入睡时间", color = Muted, fontSize = 10.sp)
                        Text(summary.bedtimeText, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("→", color = SLEEP_ACCENT, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text("醒来时间", color = Muted, fontSize = 10.sp)
                        Text(summary.wakeTimeText, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Text(
                    text = if (isGuestMode && summary.date.isBefore(today.minusDays(6))) {
                        "游客模式仅在本机保留最近 7 天睡眠记录"
                    } else {
                        "该日期暂无睡眠数据（按醒来自然日统计）"
                    },
                    color = Muted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun SleepStagesCard(summary: SleepDetailSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("睡眠结构分期", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (summary.hasStageBreakdown) {
                val activeSegments = summary.stages.filter { it.minutes > 0 }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFFF1EFF7)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    activeSegments.forEach { slice ->
                        Box(
                            modifier = Modifier
                                .weight(slice.ratio.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .background(sleepStageColor(slice.kind)),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    summary.stages.chunked(2).forEach { rowStages ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowStages.forEach { slice ->
                                SleepStageTile(
                                    slice = slice,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            } else if ((summary.totalMinutes ?: 0) > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SLEEP_ACCENT),
                )
                Text(
                    text = "当前设备记录未提供深睡/浅睡/REM/清醒分期明细，展示有效总睡眠时长。",
                    color = Muted,
                    fontSize = 11.sp,
                )
            } else {
                Text(
                    text = "同步或佩戴手表入睡后，此处将展示深睡、浅睡、REM 与清醒时长占比。",
                    color = Muted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun SleepStageTile(
    slice: SleepStageSlice,
    modifier: Modifier = Modifier,
) {
    val color = sleepStageColor(slice.kind)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF9F9FC))
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Text(
                text = slice.kind.label,
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = slice.percentText,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = if (slice.minutes > 0) formatMinutesAsHoursAndMinutes(slice.minutes) else "0分钟",
            color = Ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun SevenDaySleepTrendCard(
    summary: SleepDetailSummary,
    onSelectDate: (LocalDate) -> Unit,
) {
    val bars = summary.sevenDayBars
    val maxMinutes = max(480, bars.maxOfOrNull { it.totalMinutes } ?: 480)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("近 7 天睡眠时长", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("点击任意日期柱条可切换查看当日分期", color = Muted, fontSize = 10.sp)
                }
                Text(
                    text = "7日均 ${formatCompactHoursAndMinutes(summary.sevenDayAverageMinutes?.roundToInt())}",
                    color = SLEEP_ACCENT,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SLEEP_ACCENT.copy(alpha = 0.12f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }

            // Duration labels above bars
            Row(modifier = Modifier.fillMaxWidth()) {
                bars.forEach { bar ->
                    val label = if (bar.totalMinutes > 0) {
                        String.format(Locale.US, "%.1fh", bar.totalMinutes / 60.0)
                    } else {
                        ""
                    }
                    Text(
                        text = label,
                        color = if (bar.isSelected) SLEEP_ACCENT else Muted,
                        fontSize = 9.sp,
                        fontWeight = if (bar.isSelected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val latestBars by rememberUpdatedState(bars)
            val latestOnSelect by rememberUpdatedState(onSelectDate)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val idx = findTappedBarIndex(
                                tapX = offset.x,
                                canvasWidth = size.width.toFloat(),
                                barCount = latestBars.size,
                            )
                            if (idx != null) latestOnSelect(latestBars[idx].date)
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val goalY = h - (480f / maxMinutes.toFloat()) * h
                drawLine(
                    color = SLEEP_ACCENT.copy(alpha = 0.25f),
                    start = Offset(0f, goalY),
                    end = Offset(w, goalY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                )
                drawLine(
                    color = Line,
                    start = Offset(0f, h),
                    end = Offset(w, h),
                    strokeWidth = 1.dp.toPx(),
                )

                val slotW = w / bars.size.coerceAtLeast(1)
                val barW = (slotW * 0.44f).coerceIn(10.dp.toPx(), 24.dp.toPx())
                bars.forEachIndexed { idx, bar ->
                    val centerX = slotW * (idx + 0.5f)
                    if (bar.totalMinutes > 0) {
                        val barH = ((bar.totalMinutes.toFloat() / maxMinutes.toFloat()) * h)
                            .coerceAtLeast(6.dp.toPx())
                        val barColor = if (bar.isSelected) SLEEP_ACCENT else SLEEP_ACCENT.copy(alpha = 0.34f)
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(centerX - barW / 2f, h - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        )
                    } else {
                        drawRoundRect(
                            color = if (bar.isSelected) SLEEP_ACCENT.copy(alpha = 0.45f) else Line,
                            topLeft = Offset(centerX - barW / 2f, h - 3.dp.toPx()),
                            size = Size(barW, 3.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                bars.forEach { bar ->
                    Text(
                        text = bar.dayLabel,
                        color = if (bar.isSelected) SLEEP_ACCENT else Muted,
                        fontSize = 10.sp,
                        fontWeight = if (bar.isSelected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectDate(bar.date) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StepsGoalOverviewCard(
    summary: StepsDetailSummary,
    isGuestMode: Boolean,
    today: LocalDate,
    onJumpToDate: (LocalDate) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("当日累计步数", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                if (summary.steps == 0L && summary.latestAvailableDate != null && summary.latestAvailableDate != summary.date) {
                    val latest = summary.latestAvailableDate
                    Text(
                        text = "查看 ${latest.format(SHORT_DATE_FMT)}",
                        color = STEPS_ACCENT,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MintSoft)
                            .clickable { onJumpToDate(latest) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                } else {
                    Text(
                        text = "达成 ${summary.completionPercent}%",
                        color = STEPS_ACCENT,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MintSoft)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Circular step goal ring
                Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 10.dp.toPx()
                        drawCircle(
                            color = MintSoft,
                            style = Stroke(width = stroke),
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(Color(0xFF14A86B), Color(0xFF28D68D), Color(0xFF14A86B)),
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * summary.progressFraction,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formatSteps(summary.steps.toDouble()),
                            color = Ink,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "目标 ${formatSteps(summary.goalSteps.toDouble())}",
                            color = Muted,
                            fontSize = 9.sp,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StepsSubMetricTile(
                        label = "折算距离",
                        value = summary.distanceKm?.let {
                            String.format(Locale.getDefault(), "%.2f km", it)
                        } ?: "--",
                    )
                    StepsSubMetricTile(
                        label = "活动消耗",
                        value = summary.caloriesKcal?.let {
                            "${it.roundToInt()} kcal"
                        } ?: "--",
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { summary.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)),
                    color = STEPS_ACCENT,
                    trackColor = MintSoft,
                )
                Row(Modifier.fillMaxWidth()) {
                    Text("0 步", color = Muted, fontSize = 9.sp)
                    Spacer(Modifier.weight(1f))
                    Text("每日目标 ${formatSteps(summary.goalSteps.toDouble())} 步", color = Muted, fontSize = 9.sp)
                }
            }

            if (summary.steps == 0L && isGuestMode && summary.date.isBefore(today.minusDays(6))) {
                Text(
                    text = "游客模式仅在本机保留最近 7 天步数与活动记录",
                    color = Muted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun StepsSubMetricTile(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF7FBF9))
            .border(1.dp, Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(value, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SevenDayStepsTrendCard(
    summary: StepsDetailSummary,
    onSelectDate: (LocalDate) -> Unit,
) {
    val bars = summary.sevenDayBars
    val maxSteps = max(summary.goalSteps, bars.maxOfOrNull { it.steps } ?: summary.goalSteps)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("近 7 天步数趋势", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("按每日累计最大值统计 · 点击柱条切换日期", color = Muted, fontSize = 10.sp)
                }
                Text(
                    text = "7日均 ${summary.sevenDayAverageSteps?.let { formatSteps(it) } ?: "--"} 步",
                    color = STEPS_ACCENT,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MintSoft)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                bars.forEach { bar ->
                    val label = when {
                        bar.steps >= 1_000L -> String.format(Locale.US, "%.1fk", bar.steps / 1000.0)
                        bar.steps > 0L -> bar.steps.toString()
                        else -> ""
                    }
                    Text(
                        text = label,
                        color = if (bar.isSelected) STEPS_ACCENT else Muted,
                        fontSize = 9.sp,
                        fontWeight = if (bar.isSelected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val latestBars by rememberUpdatedState(bars)
            val latestOnSelect by rememberUpdatedState(onSelectDate)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val idx = findTappedBarIndex(
                                tapX = offset.x,
                                canvasWidth = size.width.toFloat(),
                                barCount = latestBars.size,
                            )
                            if (idx != null) latestOnSelect(latestBars[idx].date)
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val goalY = h - (summary.goalSteps.toFloat() / maxSteps.toFloat()) * h
                drawLine(
                    color = STEPS_ACCENT.copy(alpha = 0.28f),
                    start = Offset(0f, goalY),
                    end = Offset(w, goalY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                )
                drawLine(
                    color = Line,
                    start = Offset(0f, h),
                    end = Offset(w, h),
                    strokeWidth = 1.dp.toPx(),
                )

                val slotW = w / bars.size.coerceAtLeast(1)
                val barW = (slotW * 0.44f).coerceIn(10.dp.toPx(), 24.dp.toPx())
                bars.forEachIndexed { idx, bar ->
                    val centerX = slotW * (idx + 0.5f)
                    if (bar.steps > 0L) {
                        val barH = ((bar.steps.toFloat() / maxSteps.toFloat()) * h)
                            .coerceAtLeast(6.dp.toPx())
                        val barColor = if (bar.isSelected) STEPS_ACCENT else STEPS_ACCENT.copy(alpha = 0.34f)
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(centerX - barW / 2f, h - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        )
                    } else {
                        drawRoundRect(
                            color = if (bar.isSelected) STEPS_ACCENT.copy(alpha = 0.45f) else Line,
                            topLeft = Offset(centerX - barW / 2f, h - 3.dp.toPx()),
                            size = Size(barW, 3.dp.toPx()),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                bars.forEach { bar ->
                    Text(
                        text = bar.dayLabel,
                        color = if (bar.isSelected) STEPS_ACCENT else Muted,
                        fontSize = 10.sp,
                        fontWeight = if (bar.isSelected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectDate(bar.date) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDetailHintCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DetailMedicalDisclaimerCard() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MintSoft)
            .border(1.dp, Mint.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Outlined.Shield, contentDescription = null, tint = Mint, modifier = Modifier.size(18.dp))
        Text(
            text = "以上穿戴设备数据与趋势仅供日常健康参考，不能替代医疗诊断；如感身体不适请及时就医。",
            color = Ink,
            fontSize = 10.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

private fun metricAccentColor(metric: RingMetricType): Color = when (metric) {
    RingMetricType.HEART_RATE -> HR_ACCENT
    RingMetricType.BLOOD_OXYGEN -> SPO2_ACCENT
    RingMetricType.BLOOD_PRESSURE -> BP_ACCENT
    RingMetricType.SLEEP -> SLEEP_ACCENT
    RingMetricType.STEPS, RingMetricType.ACTIVITY -> STEPS_ACCENT
    else -> Mint
}

private fun metricIcon(metric: RingMetricType) = when (metric) {
    RingMetricType.HEART_RATE -> Icons.Outlined.FavoriteBorder
    RingMetricType.BLOOD_OXYGEN -> Icons.Outlined.DataUsage
    RingMetricType.BLOOD_PRESSURE -> Icons.Outlined.FavoriteBorder
    RingMetricType.SLEEP -> Icons.Outlined.Bedtime
    RingMetricType.STEPS, RingMetricType.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsWalk
    else -> Icons.Outlined.DataUsage
}

private fun metricShortName(metric: RingMetricType): String = when (metric) {
    RingMetricType.HEART_RATE -> "心率"
    RingMetricType.BLOOD_OXYGEN -> "血氧"
    RingMetricType.BLOOD_PRESSURE -> "血压"
    RingMetricType.SLEEP -> "睡眠"
    RingMetricType.STEPS, RingMetricType.ACTIVITY -> "步数"
    else -> "健康指标"
}

private fun sleepStageColor(kind: SleepStageKind): Color = when (kind) {
    SleepStageKind.DEEP -> SLEEP_DEEP_COLOR
    SleepStageKind.LIGHT -> SLEEP_LIGHT_COLOR
    SleepStageKind.REM -> SLEEP_REM_COLOR
    SleepStageKind.AWAKE -> SLEEP_AWAKE_COLOR
}
