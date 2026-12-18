package com.rehealth.genie.ui.garden

import com.rehealth.genie.ui.BriefingTone
import com.rehealth.genie.ui.DailyMicroGoal
import com.rehealth.genie.ui.HomeDailyBriefing

internal const val WATER = "garden_water"
internal const val STRETCH = "garden_stretch"

internal enum class GardenScene(val label: String) {
    MINT("默认背景"), DAY("晴光小院"), NIGHT("花灯月夜");

    companion object {
        fun fromSaved(name: String?): GardenScene = entries.firstOrNull { it.name == name } ?: MINT
    }
}

internal enum class SpiritMood { WAITING, CALM, BRIGHT, REST }

internal data class GardenState(
    val mood: SpiritMood,
    val goals: List<DailyMicroGoal>,
) {
    val earned = goals.count { it.isCompleted }

    fun message(greeting: String): String = when (mood) {
        SpiritMood.WAITING -> "$greeting，点我看看今天的状态吧"
        SpiritMood.CALM -> "一起伸个懒腰，给今天添点元气吧"
        SpiritMood.BRIGHT -> if (earned > 0) "收到你的元气啦！小苗也在长大" else "今天精神不错，和我去散散步吧"
        SpiritMood.REST -> "我们慢一点吧，点我看看今日简报"
    }
}

internal fun gardenState(briefing: HomeDailyBriefing, checked: Set<String>): GardenState {
    // A check-in is a habit marker, never a synthetic wearable sample or medical score.
    val goals = listOf(
        DailyMicroGoal(WATER, "喝过水了", "记录今天的补水习惯", false, WATER in checked),
        DailyMicroGoal(STRETCH, "伸展一下", "记录一次起身伸展", false, STRETCH in checked),
    ) + briefing.microGoals
    val mood = when {
        briefing.tone == BriefingTone.GENTLE_ATTENTION -> SpiritMood.REST
        goals.any { it.isCompleted } || briefing.tone == BriefingTone.POSITIVE -> SpiritMood.BRIGHT
        !briefing.hasData -> SpiritMood.WAITING
        else -> SpiritMood.CALM
    }
    return GardenState(mood, goals)
}
