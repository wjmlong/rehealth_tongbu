package com.rehealth.genie.rhi

import com.rehealth.genie.ui.RhiManualInputDraft
import com.rehealth.genie.ui.buildQuickFillFeedback
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LabReportQuickFillParserTest {
    private val fixedToday = LocalDate.of(2026, 12, 16)

    @Test
    fun `parses messy hospital lab table with arrows and reference ranges without misreading bounds`() {
        val rawReport = """
            某某三甲医院检验科电子报告单
            姓名：李明   性别：男   出生日期：1978-05-06
            检验项目                  结果        异常    参考区间          单位
            空腹血糖(FPG)            6.45        ↑      3.90-6.10        mmol/L
            总胆固醇(TC)             5.68        ↑      3.10-5.20        mmol/L
            甘油三酯(TG)             2.15        H      0.56-1.70        mmol/L
            低密度脂蛋白胆固醇(LDL-C) 3.82        ↑      <3.37            mmol/L
            高密度脂蛋白胆固醇(HDL-C) 0.92        ↓      1.04-1.55        mmol/L
            糖化血红蛋白(HbA1c)       6.8         *      4.0-6.0          %
            估算肾小球滤过率(eGFR)    88.4               >90              mL/min/1.73m²
            报告日期：2026年11月2日
        """.trimIndent()

        val result = parseLabReportQuickFill(rawReport, blankDraft(), today = fixedToday)

        assertEquals("6.45", result.draft.fastingGlucoseMmolL)
        assertEquals("5.68", result.draft.totalCholesterolMmolL)
        assertEquals("2.15", result.draft.triglyceridesMmolL)
        assertEquals("3.82", result.draft.ldlMmolL)
        assertEquals("0.92", result.draft.hdlMmolL)
        assertEquals("6.8", result.draft.hba1cPercent)
        assertEquals("88.4", result.draft.egfrMlMin173m2)
        assertEquals("2026-11-02", result.draft.labRecordedDate)
        assertFalse(result.draft.labConfirmed)
        assertFalse(result.draft.cuffConfirmed)
        assertEquals(
            listOf("空腹血糖", "总胆固醇", "甘油三酯", "LDL-C", "HDL-C", "糖化血红蛋白", "eGFR", "报告日期"),
            result.filledFields,
        )
    }

    @Test
    fun `parses multiple blood pressure formats and fills valid days only when blank`() {
        val slashResult = parseLabReportQuickFill(
            "上臂袖带7天均值 血压 128/82 mmHg",
            blankDraft(),
            today = fixedToday,
        )
        assertEquals("128", slashResult.draft.cuffSbp7dMean)
        assertEquals("82", slashResult.draft.cuffDbp7dMean)
        assertEquals("7", slashResult.draft.cuffValidDays)
        assertFalse(slashResult.draft.cuffConfirmed)
        assertTrue("收缩压/舒张压" in slashResult.filledFields)
        assertTrue("有效测量天数" in slashResult.filledFields)

        val bpWithExistingDays = parseLabReportQuickFill(
            "BP: 132 / 84 (近7天均值，参考范围 90-139/60-89)",
            blankDraft().copy(cuffValidDays = "5"),
            today = fixedToday,
        )
        assertEquals("132", bpWithExistingDays.draft.cuffSbp7dMean)
        assertEquals("84", bpWithExistingDays.draft.cuffDbp7dMean)
        assertEquals("5", bpWithExistingDays.draft.cuffValidDays)
        assertFalse("有效测量天数" in bpWithExistingDays.filledFields)

        val separatedResult = parseLabReportQuickFill(
            "家庭自测：收缩压 126 mmHg，舒张压 78 mmHg",
            blankDraft(),
            today = fixedToday,
        )
        assertEquals("126", separatedResult.draft.cuffSbp7dMean)
        assertEquals("78", separatedResult.draft.cuffDbp7dMean)
        assertEquals("", separatedResult.draft.cuffValidDays)
    }

    @Test
    fun `standardizes date variants and ignores future dates`() {
        assertEquals(
            "2026-11-20",
            parseLabReportQuickFill("报告日期：2026-11-20", blankDraft(), fixedToday).draft.labRecordedDate,
        )
        assertEquals(
            "2026-11-20",
            parseLabReportQuickFill("检验日期: 2026/11/20", blankDraft(), fixedToday).draft.labRecordedDate,
        )
        assertEquals(
            "2026-11-20",
            parseLabReportQuickFill("采样日期 2026.11.20", blankDraft(), fixedToday).draft.labRecordedDate,
        )
        assertEquals(
            "2026-11-02",
            parseLabReportQuickFill("日期 2026年11月2日", blankDraft(), fixedToday).draft.labRecordedDate,
        )

        val futureResult = parseLabReportQuickFill(
            "报告日期：2026-12-30\n空腹血糖 5.4 mmol/L",
            blankDraft(),
            today = fixedToday,
        )
        assertEquals("5.4", futureResult.draft.fastingGlucoseMmolL)
        assertEquals("", futureResult.draft.labRecordedDate)
        assertFalse("报告日期" in futureResult.filledFields)
    }

    @Test
    fun `supports multiline ocr layout and english aliases without stealing next metric`() {
        val ocrText = """
            空腹血糖
            未检
            T-CHO
            5.12 ↑
            3.10-5.20 mmol/L
            GLU(空腹)
            5.75
            3.9-6.1 mmol/L
            腰围
            85.5 cm
            VO2max 41.2 mL/kg/min
            日均久坐 480 分钟
        """.trimIndent()

        val result = parseLabReportQuickFill(ocrText, blankDraft(), today = fixedToday)

        assertEquals("5.75", result.draft.fastingGlucoseMmolL)
        assertEquals("5.12", result.draft.totalCholesterolMmolL)
        assertEquals("85.5", result.draft.waistCircumferenceCm)
        assertEquals("41.2", result.draft.vo2MaxMlKgMin)
        assertEquals("8", result.draft.sedentaryHoursPerDay)
    }

    @Test
    fun `filters out non-fasting glucose, vldl, non-hdl, reminders, and out-of-range noise`() {
        val noisyText = """
            餐后2小时血糖 9.4 mmol/L
            尿葡萄糖(GLU) 阴性
            极低密度脂蛋白胆固醇(VLDL-C) 0.85 mmol/L
            非高密度脂蛋白胆固醇(non-HDL-C) 4.10 mmol/L
            久坐提醒：已开启 60 分钟
            总胆固醇(TC) 999 mmol/L
            甘油三酯(TG) 210 mg/dL
            糖化血红蛋白 48 mmol/mol
            血糖 0.2 mmol/L
            血压 80/130 mmHg
            腰围 320 cm
        """.trimIndent()

        val result = parseLabReportQuickFill(noisyText, blankDraft(), today = fixedToday)

        assertTrue(result.filledFields.isEmpty())
        assertEquals(blankDraft(), result.draft)
    }

    @Test
    fun `skips fasting duration inside label and handles fullwidth characters`() {
        val text = "空腹血糖（空腹８小时）：５．８４ mmol／L，总胆固醇(CHOL)：４．９５H，甘油三酯：1.88(H)，HDL-C(禁食8h)：0.95 L，LDL * 3.45"
        val result = parseLabReportQuickFill(text, blankDraft(), today = fixedToday)

        assertEquals("5.84", result.draft.fastingGlucoseMmolL)
        assertEquals("4.95", result.draft.totalCholesterolMmolL)
        assertEquals("1.88", result.draft.triglyceridesMmolL)
        assertEquals("0.95", result.draft.hdlMmolL)
        assertEquals("3.45", result.draft.ldlMmolL)
    }

    @Test
    fun `partial parse preserves existing manual draft and never auto-checks confirmation flags`() {
        val existing = RhiManualInputDraft(
            sedentaryHoursPerDay = "7.5",
            waistCircumferenceCm = "84",
            vo2MaxMlKgMin = "38",
            hba1cPercent = "5.5",
            egfrMlMin173m2 = "95",
            cuffSbp7dMean = "124",
            cuffDbp7dMean = "78",
            cuffValidDays = "6",
            cuffConfirmed = false,
            fastingGlucoseMmolL = "5.1",
            totalCholesterolMmolL = "4.6",
            ldlMmolL = "2.9",
            hdlMmolL = "1.3",
            triglyceridesMmolL = "1.2",
            labConfirmed = false,
            labRecordedDate = "2026-10-01",
        )

        val result = parseLabReportQuickFill(
            "最新复查：空腹血糖 5.82 ↑，LDL-C 3.15 mmol/L，报告日期 2026-11-20",
            existing,
            today = fixedToday,
        )

        assertEquals("7.5", result.draft.sedentaryHoursPerDay)
        assertEquals("84", result.draft.waistCircumferenceCm)
        assertEquals("38", result.draft.vo2MaxMlKgMin)
        assertEquals("5.5", result.draft.hba1cPercent)
        assertEquals("95", result.draft.egfrMlMin173m2)
        assertEquals("124", result.draft.cuffSbp7dMean)
        assertEquals("78", result.draft.cuffDbp7dMean)
        assertEquals("6", result.draft.cuffValidDays)
        assertEquals("4.6", result.draft.totalCholesterolMmolL)
        assertEquals("1.3", result.draft.hdlMmolL)
        assertEquals("1.2", result.draft.triglyceridesMmolL)

        assertEquals("5.82", result.draft.fastingGlucoseMmolL)
        assertEquals("3.15", result.draft.ldlMmolL)
        assertEquals("2026-11-20", result.draft.labRecordedDate)
        assertFalse(result.draft.cuffConfirmed)
        assertFalse(result.draft.labConfirmed)
        assertEquals(listOf("空腹血糖", "LDL-C", "报告日期"), result.filledFields)
    }

    @Test
    fun `empty or unrelated text returns empty updates and gentle feedback`() {
        val emptyResult = parseLabReportQuickFill("   \n  ", blankDraft(), today = fixedToday)
        assertFalse(emptyResult.hasUpdates)
        assertEquals(blankDraft(), emptyResult.draft)

        val unrelatedResult = parseLabReportQuickFill("今天天气晴朗，注意多喝水保持好心情。", blankDraft(), today = fixedToday)
        assertFalse(unrelatedResult.hasUpdates)

        val emptyFeedback = buildQuickFillFeedback(unrelatedResult.filledFields)
        assertFalse(emptyFeedback.isSuccess)
        assertEquals("未识别到匹配的血压或血检数值，请检查文本格式或直接手动填写", emptyFeedback.message)

        val successFeedback = buildQuickFillFeedback(listOf("收缩压/舒张压", "空腹血糖", "总胆固醇", "LDL-C"))
        assertTrue(successFeedback.isSuccess)
        assertEquals(
            "已智能填入 4 项（收缩压/舒张压、空腹血糖、总胆固醇、LDL-C），请核对数值并勾选下方确认框后保存",
            successFeedback.message,
        )
    }

    private fun blankDraft() = RhiManualInputDraft("", "", "", "", "")
}
