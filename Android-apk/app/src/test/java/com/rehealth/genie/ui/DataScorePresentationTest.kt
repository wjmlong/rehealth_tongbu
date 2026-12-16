package com.rehealth.genie.ui

import com.rehealth.genie.rhi.RHI_LITE_ALGORITHM_VERSION
import com.rehealth.genie.rhi.RhiPeriodAggregation
import com.rehealth.genie.rhi.RhiPeriodSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DataScorePresentationTest {
    @Test
    fun `real RDI sixteen feature risk is displayed`() {
        val presentation = dataRiskPresentation(
            RemoteFeatureEvaluateStatus(
                reachable = true,
                modelVersion = "cvd-core16-v1",
                isMock = false,
                riskLevel = "low",
                riskScore = 0.028,
                summary = "评估完成",
            ),
        )

        assertEquals("2.8%", presentation.scoreText)
        assertEquals("云端风险概率（CVD-16）", presentation.sourceText)
        assertEquals("低", presentation.riskLevelText)
    }

    @Test
    fun `mock risk is not displayed as a real score`() {
        val presentation = dataRiskPresentation(
            RemoteFeatureEvaluateStatus(
                reachable = true,
                modelVersion = "cvd-mock-rules-v1",
                isMock = true,
                riskLevel = "low",
                riskScore = 0.12,
                missingFields = listOf("sbp", "dbp", "ldl"),
                summary = "模拟评估",
            ),
        )

        assertEquals("--", presentation.scoreText)
        assertEquals("结果不可用", presentation.sourceText)
        assertTrue(presentation.summary.contains("模拟") || presentation.summary.contains("真实性校验"))
        assertTrue(presentation.summary.contains("袖带血压") && presentation.summary.contains("血检"))
    }

    @Test
    fun `riskScoreLabel formats probability as percentage and never points`() {
        assertEquals("2.8%", 0.028.riskScoreLabel())
        assertEquals("0.0%", 0.0.riskScoreLabel())
        assertEquals("100.0%", 1.0.riskScoreLabel())
        assertEquals("--", (null as Double?).riskScoreLabel())
        assertEquals("--", Double.NaN.riskScoreLabel())
        assertEquals("--", (-0.1).riskScoreLabel())
        assertEquals("--", 1.2.riskScoreLabel())
        assertTrue(!0.42.riskScoreLabel().contains("分"))
    }

    @Test
    fun `confirmed risk with missing cuff BP carries conservative hint`() {
        val presentation = dataRiskPresentation(
            RemoteFeatureEvaluateStatus(
                reachable = true,
                modelVersion = "cvd-core16-v1",
                isMock = false,
                riskLevel = "moderate",
                riskScore = 0.035,
                missingFields = listOf("sbp", "dbp"),
                summary = "云端评估完成",
            ),
        )

        assertEquals("3.5%", presentation.scoreText)
        assertTrue(presentation.summary.contains("袖带血压"))
    }

    @Test
    fun `invalid RDI risk value is not displayed`() {
        val presentation = dataRiskPresentation(
            RemoteFeatureEvaluateStatus(
                reachable = true,
                modelVersion = "cvd-core16-v1",
                isMock = false,
                riskLevel = "low",
                riskScore = Double.NaN,
                summary = "异常结果",
            ),
        )

        assertEquals("--", presentation.scoreText)
        assertEquals("待评估", presentation.riskLevelText)
    }

    @Test
    fun `health index displays today's RHI with one decimal`() {
        val presentation = dataHealthIndexPresentation(
            summary = summary(
                periodDays = 1,
                score = 72.4,
                aggregation = RhiPeriodAggregation.CURRENT_DAY,
            ),
            error = null,
        )

        assertEquals("72.4", presentation.scoreText)
        assertEquals("良好", presentation.statusText)
        assertEquals("今日有效数据（RHI-100）", presentation.supportingText)
        assertEquals(260.64f, presentation.sweepAngle, absoluteTolerance = 0.01f)
    }

    @Test
    fun `missing RHI remains in accumulating state`() {
        val presentation = dataHealthIndexPresentation(
            summary = summary(
                periodDays = 30,
                score = null,
                aggregation = RhiPeriodAggregation.ROBUST_MEDIAN,
                validDays = 4,
                requiredDays = 7,
            ),
            error = null,
        )

        assertEquals("--", presentation.scoreText)
        assertEquals("积累中", presentation.statusText)
        assertTrue(presentation.supportingText.contains("4/7"))
    }

    @Test
    fun `remote error reason translates internal error codes cleanly`() {
        assertEquals(
            "登录已失效",
            remoteFeatureErrorReason(
                com.rehealth.genie.network.RemotePhmError.HttpStatusError(401, "Unauthorized"),
            ),
        )
        assertEquals(
            "服务异常 502",
            remoteFeatureErrorReason(
                com.rehealth.genie.network.RemotePhmError.HttpStatusError(502, "Bad Gateway"),
            ),
        )
        assertEquals(
            "服务暂不可达",
            remoteFeatureErrorReason(
                com.rehealth.genie.network.RemotePhmError.BackendUnavailable("offline"),
            ),
        )
    }

    @Test
    fun `guest mode status presents login prompt across data and attribution cards`() {
        val guestStatus = RemoteFeatureEvaluateStatus(
            reachable = false,
            isGuest = true,
            modelVersion = null,
            isMock = null,
            riskLevel = null,
            riskScore = null,
            fallbackReason = "guest_mode",
            summary = "当前为游客本地模式，登录并完善健康档案后可获取云端心血管风险评估",
        )

        assertEquals("需登录", guestStatus.modeLabel)
        assertEquals("--", guestStatus.riskPercentageLabel)

        val dataCard = dataRiskPresentation(guestStatus)
        assertEquals("--", dataCard.scoreText)
        assertEquals("需登录", dataCard.riskLevelText)
        assertEquals("游客浏览", dataCard.sourceText)
        assertTrue(dataCard.summary.contains("游客本地模式"))

        val attributionEval = guestStatus.toAttributionRiskEvaluation()
        assertTrue(attributionEval.isGuest)
        val attributionCard = attributionCloudRiskPresentation(attributionEval)
        assertEquals("--", attributionCard.riskText)
        assertEquals("需登录", attributionCard.levelText)
        assertEquals(false, attributionCard.confirmed)
        assertTrue(attributionCard.statusHint.contains("游客本地模式"))
    }

    @Test
    fun `offline cloud status presents non-alarming disconnected state on data card`() {
        val offlineStatus = RemoteFeatureEvaluateStatus(
            reachable = false,
            isGuest = false,
            modelVersion = null,
            isMock = null,
            riskLevel = null,
            riskScore = null,
            fallbackReason = "backend_unavailable",
            summary = "云端评估服务暂未连接，当前展示本机健康数据（服务暂不可达）",
        )

        val dataCard = dataRiskPresentation(offlineStatus)
        assertEquals("--", dataCard.scoreText)
        assertEquals("待评估", dataCard.riskLevelText)
        assertEquals("暂未连接", dataCard.sourceText)
        assertTrue(dataCard.summary.contains("暂未连接"))
    }

    private fun summary(
        periodDays: Int,
        score: Double?,
        aggregation: RhiPeriodAggregation,
        validDays: Int = 7,
        requiredDays: Int = 1,
    ): RhiPeriodSummary =
        RhiPeriodSummary(
            periodDays = periodDays,
            score = score,
            confidence = 0.8,
            validDays = validDays,
            requiredValidDays = requiredDays,
            aggregation = aggregation,
            history = emptyList(),
            algorithmVersion = RHI_LITE_ALGORITHM_VERSION,
        )
}
