package com.rehealth.genie.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.canonicalSleepMinutes
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

internal const val MICRO_GOAL_WALK_6000 = "walk_6000"
internal const val MICRO_GOAL_SYNC_VITALS = "sync_vitals"
internal const val MICRO_GOAL_HYDRATE_REST = "hydrate_rest"
internal const val MICRO_GOAL_SLEEP_ON_TIME = "sleep_on_time"
internal const val DAILY_BRIEFING_STEP_TARGET = 6_000L

internal enum class BriefingTone {
    NEUTRAL,
    POSITIVE,
    GENTLE_ATTENTION,
}

internal data class DailyMicroGoal(
    val id: String,
    val title: String,
    val subtitle: String,
    val isAutoCompleted: Boolean,
    val isManuallyChecked: Boolean,
) {
    val isCompleted: Boolean
        get() = isAutoCompleted || isManuallyChecked
}

internal data class HomeDailyBriefing(
    val hasData: Boolean,
    val statusLabel: String,
    val tone: BriefingTone,
    val headline: String,
    val detailSummary: String,
    val metricChips: List<String>,
    val microGoals: List<DailyMicroGoal>,
    val chatPrompt: String,
) {
    val completedGoalCount: Int
        get() = microGoals.count { it.isCompleted }
}

internal fun dailyBriefingPrefsKey(ownerKey: String, date: LocalDate): String =
    "checked_${ownerKey}_$date"

internal fun toggleCheckedGoalIds(current: Set<String>, goalId: String): Set<String> =
    if (goalId in current) current - goalId else current + goalId

internal fun buildHomeDailyBriefing(
    state: RingUiState,
    today: LocalDate,
    checkedGoalIds: Set<String>,
    zoneId: ZoneId = ZoneId.systemDefault(),
): HomeDailyBriefing {
    val heartRateEntity = state.measurements[RingMetricType.HEART_RATE]
    val heartRateBpm = heartRateEntity?.primaryValue
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.roundToInt()

    val spo2Entity = state.measurements[RingMetricType.BLOOD_OXYGEN]
    val bloodOxygenPct = spo2Entity?.primaryValue
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.roundToInt()

    val sleepEntity = state.sleep
    val sleepMinutes = sleepEntity?.let(::canonicalSleepMinutes)?.takeIf { it > 0 }
    val deepSleepRatioPercent = if (
        sleepEntity != null &&
        sleepMinutes != null &&
        sleepMinutes > 0 &&
        sleepEntity.deepMinutes > 0
    ) {
        ((sleepEntity.deepMinutes * 100.0) / sleepMinutes).roundToInt().coerceIn(1, 100)
    } else {
        null
    }

    val todaySteps: Long? = state.todayActivitySteps?.takeIf { it >= 0L }
        ?: state.activity?.takeIf {
            it.steps > 0 && (it.startedAt <= 0L || isSameLocalDay(it.startedAt, today, zoneId))
        }?.steps?.toLong()
        ?: state.measurements[RingMetricType.STEPS]?.takeIf {
            it.primaryValue.isFinite() && it.primaryValue >= 0.0 &&
                (it.measuredAt <= 0L || isSameLocalDay(it.measuredAt, today, zoneId))
        }?.primaryValue?.roundToInt()?.toLong()

    val hasTodayHeartRate = heartRateEntity != null &&
        heartRateBpm != null &&
        isSameLocalDay(heartRateEntity.measuredAt, today, zoneId)
    val hasTodaySpo2 = spo2Entity != null &&
        bloodOxygenPct != null &&
        isSameLocalDay(spo2Entity.measuredAt, today, zoneId)
    val hasTodayVitals = hasTodayHeartRate || hasTodaySpo2

    val hasAnyWearableData = sleepMinutes != null ||
        heartRateBpm != null ||
        bloodOxygenPct != null ||
        (todaySteps != null && todaySteps > 0L) ||
        state.todayActivitySteps != null ||
        state.activity != null ||
        state.measurements.isNotEmpty()

    val stepsReached = (todaySteps ?: 0L) >= DAILY_BRIEFING_STEP_TARGET
    val shortSleep = sleepMinutes != null && sleepMinutes < 360
    val adequateSleep = sleepMinutes != null && sleepMinutes >= 420
    val lowDeepSleep = deepSleepRatioPercent != null && deepSleepRatioPercent < 15

    val microGoals = buildDailyMicroGoals(
        todaySteps = todaySteps,
        stepsReached = stepsReached,
        hasTodayVitals = hasTodayVitals,
        preferSleepGoal = shortSleep || lowDeepSleep,
        checkedGoalIds = checkedGoalIds,
    )

    if (!hasAnyWearableData) {
        return HomeDailyBriefing(
            hasData = false,
            statusLabel = "待同步",
            tone = BriefingTone.NEUTRAL,
            headline = "连接手表同步一次，自动生成今日身体状态简报与微行动建议",
            detailSummary = "佩戴手表同步睡眠、心率、血氧与步数后，这里会每日自动生成恢复解读。",
            metricChips = emptyList(),
            microGoals = microGoals,
            chatPrompt = "我还没有同步穿戴设备数据，可以先告诉我佩戴手表关注心率、血氧和睡眠有哪些实用建议吗？",
        )
    }

    val metricChips = buildList {
        if (sleepMinutes != null) {
            val sleepShort = "${sleepMinutes / 60}h${sleepMinutes % 60}m"
            add(
                if (deepSleepRatioPercent != null) {
                    "睡眠 $sleepShort · 深睡 $deepSleepRatioPercent%"
                } else {
                    "睡眠 $sleepShort"
                },
            )
        }
        if (heartRateBpm != null) add("心率 $heartRateBpm bpm")
        if (bloodOxygenPct != null) add("血氧 $bloodOxygenPct%")
        if (todaySteps != null) add("今日 ${formatBriefingNumber(todaySteps)} 步")
    }

    val lowSpo2 = bloodOxygenPct != null && bloodOxygenPct < 95
    val highHr = heartRateBpm != null && heartRateBpm >= 100
    val lowHr = heartRateBpm != null && heartRateBpm < 50
    val hrBalanced = heartRateBpm == null || heartRateBpm in 50..99
    val spo2Balanced = bloodOxygenPct == null || bloodOxygenPct >= 95

    val statusLabel: String
    val tone: BriefingTone
    val headline: String
    val detailSummary: String

    when {
        lowSpo2 -> {
            statusLabel = "温和关注"
            tone = BriefingTone.GENTLE_ATTENTION
            headline = "最新血氧为 $bloodOxygenPct%，略低于常见静息区间，建议先在通风处静坐深呼吸后复测"
            detailSummary = "表带佩戴过松或刚结束活动也可能影响读数；若伴持续胸闷或气短等不适，请及时就医。"
        }
        highHr || lowHr -> {
            statusLabel = "注意节律"
            tone = BriefingTone.GENTLE_ATTENTION
            headline = if (highHr) {
                "最新心率 $heartRateBpm bpm 偏快，若非刚运动或饮用咖啡茶饮，建议静坐放松 5 分钟后复测"
            } else {
                "最新心率 $heartRateBpm bpm 偏慢，今日请放缓动作节奏并留意自身体感，避免突然剧烈活动"
            }
            detailSummary = buildBriefingDetail(
                deepSleepRatioPercent = deepSleepRatioPercent,
                heartRateBpm = heartRateBpm,
                bloodOxygenPct = bloodOxygenPct,
                todaySteps = todaySteps,
                extraNote = "作息与情绪波动会影响心率读数；如伴头晕乏力等不适请咨询医生。",
            )
        }
        shortSleep -> {
            statusLabel = "注意精力分配"
            tone = BriefingTone.GENTLE_ATTENTION
            val sleepText = formatChineseSleepDuration(sleepMinutes!!)
            headline = if (stepsReached) {
                "最近睡眠约 $sleepText（不足 6 小时），今日已完成 ${formatBriefingNumber(todaySteps!!)} 步表现很棒，午间建议小憩 15–20 分钟补足精力"
            } else {
                "最近睡眠约 $sleepText（不足 6 小时），今日注意合理分配精力，午间建议小憩 15–20 分钟并少喝浓茶咖啡"
            }
            detailSummary = buildBriefingDetail(
                deepSleepRatioPercent = deepSleepRatioPercent,
                heartRateBpm = heartRateBpm,
                bloodOxygenPct = bloodOxygenPct,
                todaySteps = todaySteps,
                extraNote = "今晚尽量 23:30 前放下手机入睡，帮助身体恢复。",
            )
        }
        adequateSleep && hrBalanced && spo2Balanced && (heartRateBpm != null || bloodOxygenPct != null) -> {
            statusLabel = "恢复良好"
            tone = BriefingTone.POSITIVE
            val sleepText = formatChineseSleepDuration(sleepMinutes!!)
            val deepText = deepSleepRatioPercent?.let { "（深睡占比 $it%）" }.orEmpty()
            headline = if (stepsReached) {
                "睡眠充足（$sleepText$deepText）、心率血氧平稳，且今日已走 ${formatBriefingNumber(todaySteps!!)} 步达标，继续保持好节奏"
            } else {
                "睡眠充足（$sleepText$deepText）且心率血氧平稳，今日恢复状态良好，适合安排快走、慢跑等中等强度活动"
            }
            detailSummary = buildBriefingDetail(
                deepSleepRatioPercent = deepSleepRatioPercent,
                heartRateBpm = heartRateBpm,
                bloodOxygenPct = bloodOxygenPct,
                todaySteps = todaySteps,
                extraNote = if (lowDeepSleep) "深睡占比偏低，睡前减少蓝光刺激有助于提升深睡质量。" else null,
            )
        }
        stepsReached -> {
            statusLabel = "步数达标"
            tone = BriefingTone.POSITIVE
            headline = "今日累计步行已达 ${formatBriefingNumber(todaySteps!!)} 步，达成每日微目标！晚间适当拉伸并注意补水"
            detailSummary = buildBriefingDetail(
                deepSleepRatioPercent = deepSleepRatioPercent,
                heartRateBpm = heartRateBpm,
                bloodOxygenPct = bloodOxygenPct,
                todaySteps = todaySteps,
                extraNote = sleepMinutes?.let { "最近睡眠 ${formatChineseSleepDuration(it)}，规律作息更能巩固活动收益。" },
            )
        }
        else -> {
            statusLabel = "状态平稳"
            tone = BriefingTone.NEUTRAL
            headline = when {
                sleepMinutes != null ->
                    "最近睡眠 ${formatChineseSleepDuration(sleepMinutes)}，日间保持温和规律的节奏，适合穿插轻松步行与拉伸"
                heartRateBpm != null || bloodOxygenPct != null ->
                    "当前已同步静息体征平稳，工作学习间隙记得起身活动并规律补水"
                else ->
                    "今日已累计步行 ${formatBriefingNumber(todaySteps ?: 0L)} 步，继续佩戴手表可同步更多体征生成完整简报"
            }
            detailSummary = buildBriefingDetail(
                deepSleepRatioPercent = deepSleepRatioPercent,
                heartRateBpm = heartRateBpm,
                bloodOxygenPct = bloodOxygenPct,
                todaySteps = todaySteps,
                extraNote = if (lowDeepSleep) "深睡占比约 $deepSleepRatioPercent%，睡前远离电子屏幕有助于提高睡眠质量。" else null,
            )
        }
    }

    val contextTokens = metricChips.joinToString("，").ifBlank { "已有部分穿戴记录" }
    val chatPrompt = "请结合我今日的身体状态简报（$contextTokens；状态判断：$headline）展开聊聊，给出今天作息、活动和饮食上的温和生活建议。"

    return HomeDailyBriefing(
        hasData = true,
        statusLabel = statusLabel,
        tone = tone,
        headline = headline,
        detailSummary = detailSummary,
        metricChips = metricChips,
        microGoals = microGoals,
        chatPrompt = chatPrompt,
    )
}

private fun buildDailyMicroGoals(
    todaySteps: Long?,
    stepsReached: Boolean,
    hasTodayVitals: Boolean,
    preferSleepGoal: Boolean,
    checkedGoalIds: Set<String>,
): List<DailyMicroGoal> {
    val walkGoal = DailyMicroGoal(
        id = MICRO_GOAL_WALK_6000,
        title = "今日累计步行 6,000 步",
        subtitle = when {
            stepsReached -> "已完成 ${formatBriefingNumber(todaySteps ?: DAILY_BRIEFING_STEP_TARGET)} 步 · 自动达成"
            todaySteps != null -> "当前 ${formatBriefingNumber(todaySteps)} / 6,000 步"
            else -> "饭后或午间轻快步行 15–20 分钟"
        },
        isAutoCompleted = stepsReached,
        isManuallyChecked = MICRO_GOAL_WALK_6000 in checkedGoalIds,
    )

    val vitalsGoal = DailyMicroGoal(
        id = MICRO_GOAL_SYNC_VITALS,
        title = "佩戴手表完成一次心率/血氧记录",
        subtitle = if (hasTodayVitals) {
            "今日已有心率/血氧记录 · 自动达成"
        } else {
            "同步手表或主动测一次静息体征"
        },
        isAutoCompleted = hasTodayVitals,
        isManuallyChecked = MICRO_GOAL_SYNC_VITALS in checkedGoalIds,
    )

    val habitGoal = if (preferSleepGoal) {
        DailyMicroGoal(
            id = MICRO_GOAL_SLEEP_ON_TIME,
            title = "今晚 23:30 前放下手机准备入睡",
            subtitle = "减少睡前蓝光暴露，留足夜间修复时间",
            isAutoCompleted = false,
            isManuallyChecked = MICRO_GOAL_SLEEP_ON_TIME in checkedGoalIds,
        )
    } else {
        DailyMicroGoal(
            id = MICRO_GOAL_HYDRATE_REST,
            title = "午后起身活动 5 分钟并补水",
            subtitle = "打断久坐节律，帮助维持下午专注与循环",
            isAutoCompleted = false,
            isManuallyChecked = MICRO_GOAL_HYDRATE_REST in checkedGoalIds,
        )
    }

    return listOf(walkGoal, vitalsGoal, habitGoal)
}

private fun buildBriefingDetail(
    deepSleepRatioPercent: Int?,
    heartRateBpm: Int?,
    bloodOxygenPct: Int?,
    todaySteps: Long?,
    extraNote: String?,
): String {
    val parts = buildList {
        if (heartRateBpm != null && bloodOxygenPct != null) {
            add("心率 $heartRateBpm bpm · 血氧 $bloodOxygenPct%")
        } else if (heartRateBpm != null) {
            add("最新心率 $heartRateBpm bpm")
        } else if (bloodOxygenPct != null) {
            add("最新血氧 $bloodOxygenPct%")
        }
        if (deepSleepRatioPercent != null) {
            add("深睡占比 $deepSleepRatioPercent%")
        }
        if (todaySteps != null && todaySteps > 0L) {
            add("今日已步行 ${formatBriefingNumber(todaySteps)} 步".replace("步行", "步行"))
        }
        extraNote?.takeIf(String::isNotBlank)?.let(::add)
    }
    return parts.joinToString(" · ").ifBlank { "持续佩戴手表并规律同步，可获得更贴合日常节奏的提醒。" }
}

private fun isSameLocalDay(timestampMillis: Long, targetDay: LocalDate, zoneId: ZoneId): Boolean =
    timestampMillis > 0L &&
        Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate() == targetDay

private fun formatChineseSleepDuration(minutes: Int): String {
    val hours = minutes / 60
    val mins = minutes % 60
    return when {
        hours > 0 && mins > 0 -> "${hours}小时${mins}分钟"
        hours > 0 -> "${hours}小时"
        else -> "${mins}分钟"
    }
}

private fun formatBriefingNumber(value: Long): String = String.format(Locale.US, "%,d", value)

internal class HomeDailyBriefingStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCheckedGoalIds(ownerKey: String, date: LocalDate): Set<String> =
        prefs.getStringSet(dailyBriefingPrefsKey(ownerKey, date), emptySet())
            ?.toSet()
            .orEmpty()

    fun toggleGoal(ownerKey: String, date: LocalDate, goalId: String): Set<String> {
        val updated = toggleCheckedGoalIds(loadCheckedGoalIds(ownerKey, date), goalId)
        prefs.edit()
            .putStringSet(dailyBriefingPrefsKey(ownerKey, date), HashSet(updated))
            .apply()
        return updated
    }

    private companion object {
        const val PREFS_NAME = "rehealth_daily_briefing"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeDailyBriefingCard(
    briefing: HomeDailyBriefing,
    onToggleGoal: (DailyMicroGoal) -> Unit,
    onDiscussWithAssistant: () -> Unit,
) {
    val (badgeBg, badgeText) = when (briefing.tone) {
        BriefingTone.POSITIVE -> MintSoft to Mint
        BriefingTone.GENTLE_ATTENTION -> Color(0xFFFFF4E3) to Color(0xFFB77416)
        BriefingTone.NEUTRAL -> Color(0xFFF2F5F4) to Muted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = Mint,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "今日主动简报",
                    color = Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = briefing.statusLabel,
                    color = badgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                text = "让小禾灵展开聊聊 >",
                color = Mint,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDiscussWithAssistant)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = briefing.headline,
            color = Ink,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = briefing.detailSummary,
            color = Muted,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(top = 4.dp),
        )

        if (briefing.metricChips.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                briefing.metricChips.forEach { chip ->
                    Text(
                        text = chip,
                        color = Ink,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFFF4F9F7))
                            .border(1.dp, Line, CircleShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
        }

        HorizontalDivider(
            color = Line,
            modifier = Modifier.padding(vertical = 10.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "今日微行动",
                color = Ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${briefing.completedGoalCount}/${briefing.microGoals.size} 已完成",
                color = if (briefing.completedGoalCount == briefing.microGoals.size) Mint else Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            briefing.microGoals.forEach { goal ->
                MicroGoalRow(
                    goal = goal,
                    onClick = { onToggleGoal(goal) },
                )
            }
        }

        Text(
            text = "仅供日常健康管理参考，不替代医疗诊断",
            color = Muted,
            fontSize = 9.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun MicroGoalRow(
    goal: DailyMicroGoal,
    onClick: () -> Unit,
) {
    val completed = goal.isCompleted
    val rowBg = if (completed) MintSoft.copy(alpha = 0.45f) else Color(0xFFF8FBFA)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .border(1.dp, if (completed) Mint.copy(alpha = 0.25f) else Line, RoundedCornerShape(12.dp))
            .clickable(enabled = !goal.isAutoCompleted, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (completed) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = if (completed) "已完成" else "未完成",
            tint = if (completed) Mint else Muted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = goal.title,
                color = if (completed) Muted else Ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None,
            )
            Text(
                text = goal.subtitle,
                color = if (goal.isAutoCompleted) Mint else Muted,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (completed) MintSoft else Color.White)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when {
                    goal.isAutoCompleted -> "自动达成"
                    goal.isManuallyChecked -> "已打卡"
                    else -> "打卡"
                },
                color = if (completed) Mint else Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
