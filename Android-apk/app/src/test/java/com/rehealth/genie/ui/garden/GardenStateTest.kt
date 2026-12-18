package com.rehealth.genie.ui.garden

import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ui.BriefingTone
import com.rehealth.genie.ui.MICRO_GOAL_WALK_6000
import com.rehealth.genie.ui.buildHomeDailyBriefing
import com.rehealth.genie.ui.toggleCheckedGoalIds
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GardenStateTest {
    private val today = LocalDate.of(2026, 12, 17)

    @Test
    fun firstVisitAndUnknownSceneUseTheMintBackdrop() {
        assertEquals(GardenScene.MINT, GardenScene.fromSaved(null))
        assertEquals(GardenScene.MINT, GardenScene.fromSaved("unknown"))
    }

    @Test
    fun worldPickerRestoresEachSceneIncludingAnExplicitReturnToMint() {
        val scenes = listOf(GardenScene.MINT, GardenScene.DAY, GardenScene.NIGHT)
        assertEquals(scenes, GardenScene.entries.toList())
        for (scene in scenes) assertEquals(scene, GardenScene.fromSaved(scene.name))
    }

    @Test
    fun noSamplesOrActionsShowsWaitingInsteadOfAnInventedScore() {
        val briefing = buildHomeDailyBriefing(RingUiState(), today, emptySet())
        val garden = gardenState(briefing, emptySet())
        assertEquals(SpiritMood.WAITING, garden.mood)
        assertEquals(0, garden.earned)
        assertEquals(5, garden.goals.map { it.id }.distinct().size)
        assertTrue(garden.message("早上好").startsWith("早上好"))
    }

    @Test
    fun checkInsCanBeUndoneAndDoNotCreateWearableData() {
        val checked = setOf(WATER, STRETCH)
        val briefing = buildHomeDailyBriefing(RingUiState(), today, checked)
        val garden = gardenState(briefing, checked)
        assertFalse(briefing.hasData)
        assertEquals(2, garden.earned)
        assertEquals(SpiritMood.BRIGHT, garden.mood)
        assertEquals(garden.earned, briefing.copy(microGoals = garden.goals).completedGoalCount)
        val remaining = toggleCheckedGoalIds(checked, WATER)
        assertEquals(STRETCH, gardenState(briefing, remaining).goals.single { it.isCompleted }.id)
        assertEquals(SpiritMood.WAITING, gardenState(briefing, toggleCheckedGoalIds(remaining, STRETCH)).mood)
    }

    @Test
    fun aManuallyCheckedGoalAndItsAutomaticCompletionCountOnce() {
        val checked = setOf(MICRO_GOAL_WALK_6000)
        val briefing = buildHomeDailyBriefing(RingUiState(todayActivitySteps = 6000L), today, checked)
        val garden = gardenState(briefing, checked)
        assertEquals(1, garden.earned)
        assertTrue(garden.goals.single { it.isCompleted }.isAutoCompleted)
    }

    @Test
    fun gentleAttentionTakesPriorityOverRewardAnimations() {
        val briefing = buildHomeDailyBriefing(RingUiState(todayActivitySteps = 1200L), today, emptySet())
        assertEquals(SpiritMood.CALM, gardenState(briefing, emptySet()).mood)
        val garden = gardenState(briefing.copy(tone = BriefingTone.GENTLE_ATTENTION), setOf(WATER))
        assertEquals(SpiritMood.REST, garden.mood)
        assertEquals(1, garden.earned)
    }
}
