package com.rehealth.genie.ui

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rehealth.genie.MainActivity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AttributionRefreshLayoutTest {
    @Test
    fun originalLoadingBannerAndRetryArePreserved() {
        val phase = mutableStateOf(AttributionRefreshPhase.READY)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val period = AttributionPeriod.DAYS_7
                    AttributionContent(
                        state = AttributionUiMapper.map(
                            AttributionUiInput(
                                period = period,
                                today = LocalDate.now(),
                                evaluation = null,
                                remote = AttributionRemoteData(emptyList(), null),
                                refreshPhase = phase.value,
                                refreshError = "归因读取失败，请重试",
                            ),
                        ),
                        rhiImprovement = AttributionUiMapper.mapRhiImprovement(null, period, LocalDate.now()),
                        evaluation = null,
                        rhiError = null,
                        dietEntryState = DietEntryUiState(),
                        onSaveDietRecord = {}, onClearDietMessage = {},
                        isInterventionGenerating = false, interventionGenerationError = null,
                        onGenerateIntervention = {}, onPeriodSelected = {},
                        onRetry = { phase.value = AttributionRefreshPhase.READY },
                        rdiPeriodImpact = null, behaviorRecords = emptyList(), feedbackState = FeedbackUiState(),
                        onSubmitFeedback = { _, _, _, _ -> },
                        onSubmitInstitutionCarePlanFeedback = { _, _, _, _ -> },
                    )
                }
            }
            val top = cardTop()
            scenario.onActivity { phase.value = AttributionRefreshPhase.REFRESHING }
            node("正在刷新，当前显示上次成功结果")
            assertTrue(cardTop() > top)
            scenario.onActivity { phase.value = AttributionRefreshPhase.ERROR }
            node("归因读取失败，请重试")
            var retry: AccessibilityNodeInfo? = node("重试")
            while (retry != null && !retry.isClickable) retry = retry.parent
            assertTrue(retry?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
            node("RHI-100 需要至少 2 个有效日建立个人基准")
            assertEquals(AttributionRefreshPhase.READY, phase.value)
            val deadline = SystemClock.uptimeMillis() + 5_000
            while (cardTop() != top && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
            assertEquals(top, cardTop())
        }
    }

    private fun cardTop() = Rect().also { node("健康改善得分").getBoundsInScreen(it) }.top

    private fun find(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.text?.toString() == text) return node
        for (index in 0 until node.childCount) {
            node.getChild(index)?.let { find(it, text) }?.let { return it }
        }
        return null
    }

    private fun node(text: String): AccessibilityNodeInfo {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            instrumentation.uiAutomation.rootInActiveWindow?.let { root -> find(root, text) }?.let { return it }
            SystemClock.sleep(50)
        }
        error("界面未显示预期标签 $text")
    }
}
