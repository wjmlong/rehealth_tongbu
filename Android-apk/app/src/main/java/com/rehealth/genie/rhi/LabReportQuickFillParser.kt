package com.rehealth.genie.rhi

import com.rehealth.genie.ui.RhiManualInputDraft
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.math.round

data class LabReportQuickFillResult(
    val draft: RhiManualInputDraft,
    val filledFields: List<String>,
) {
    val filledCount: Int
        get() = filledFields.size

    val hasUpdates: Boolean
        get() = filledFields.isNotEmpty()
}

private enum class QuickFillAnchor {
    BP_COMBINED,
    SBP,
    DBP,
    FASTING_GLUCOSE_STRICT,
    FASTING_GLUCOSE_GENERAL,
    TOTAL_CHOLESTEROL,
    TRIGLYCERIDES,
    LDL,
    HDL,
    HBA1C,
    EGFR,
    WAIST,
    VO2_MAX,
    SEDENTARY,
    BOUNDARY_ONLY,
}

private data class AnchorSpec(
    val anchor: QuickFillAnchor,
    val regex: Regex,
    val excludedBefore: Regex? = null,
    val excludedAfter: Regex? = null,
)

private data class AnchorHit(
    val anchor: QuickFillAnchor,
    val start: Int,
    val end: Int,
)

private data class NumberToken(
    val value: Double,
    val unitAfter: String,
)

private val DATE_VALUE_REGEX = Regex(
    """(?<!\d)((?:19|20)\d{2})\s*(?:[-/.]|年)\s*(\d{1,2})\s*(?:[-/.]|月)\s*(\d{1,2})\s*日?(?!\d)""",
)

private val TIME_VALUE_REGEX = Regex("""(?<!\d)\d{1,2}:\d{2}(?::\d{2})?(?!\d)""")

private val BIRTH_OR_PRINT_DATE_CLAUSE_REGEX = Regex(
    """(?:出生(?:日期|年月)?|生日|DOB|Birth(?:day)?|打印(?:日期|时间)?)\s*[:：]?\s*(?:19|20)\d{2}\s*(?:[-/.]|年)\s*\d{1,2}\s*(?:[-/.]|月)\s*\d{1,2}\s*日?""",
    RegexOption.IGNORE_CASE,
)

private val REPORT_DATE_LABEL_GROUPS: List<Regex> = listOf(
    Regex("""(?:报告|出报告|发布|报告生成)(?:日期|时间)"""),
    Regex("""(?:检验|检查|检测|化验|审核|核收|测定)(?:日期|时间)"""),
    Regex("""(?:采样|采集|送检|标本接收|收样)(?:日期|时间)"""),
    Regex("""(?:体检|就诊|测量|记录|核对)(?:日期|时间)"""),
    Regex("""(?<![出生印打])(?:日期|(?<![A-Za-z0-9])Date(?![A-Za-z0-9])|Report\s*Date)""", RegexOption.IGNORE_CASE),
)

private val EGFR_BSA_UNIT_REGEX = Regex("""1\.73\s*(?:m2|m²|㎡)""", RegexOption.IGNORE_CASE)

private val REFERENCE_CLAUSE_REGEX = Regex(
    """(?:参考(?:值|区间|范围|标准)|正常(?:值|区间|范围|参考)|医学决定水平|危急值|Ref(?:erence)?\s*Range)\s*[:：]?\s*(?:[<≤>≥]|<=|>=|小于|大于|不超过)?\s*\d+(?:\.\d+)?(?:\s*(?:-|~|～|—|–|至|/|／|\bto\b)\s*\d+(?:\.\d+)?)*""",
    RegexOption.IGNORE_CASE,
)

private val COMPARISON_BOUND_REGEX = Regex(
    """(?:[<≤>≥]=?|<=|>=)\s*\d+(?:\.\d+)?(?:\s*[/／]\s*\d+(?:\.\d+)?)?""",
)

private val RANGE_PAIR_REGEX = Regex(
    """(?<![A-Za-z0-9.])\d+(?:\.\d+)?\s*(?:-|~|～|—|–|至|\bto\b)\s*\d+(?:\.\d+)?(?![A-Za-z0-9.])""",
    RegexOption.IGNORE_CASE,
)

private val DAY_COUNT_DURATION_REGEX = Regex(
    """(?<![A-Za-z0-9.])\d{1,2}\s*[天日]\s*(?:平均|均值|均)?""",
)

private val BP_SLASH_REGEX = Regex(
    """(?<![A-Za-z0-9.])(\d{2,3}(?:\.\d)?)\s*[/／]\s*(\d{2,3}(?:\.\d)?)(?![0-9.])""",
)

private val BP_SLASH_WITH_UNIT_REGEX = Regex(
    """(?<![A-Za-z0-9.])(\d{2,3}(?:\.\d)?)\s*[/／]\s*(\d{2,3}(?:\.\d)?)\s*mmHg(?![A-Za-z0-9])""",
    RegexOption.IGNORE_CASE,
)

private val CUFF_DAYS_REGEXES: List<Regex> = listOf(
    Regex("""(?:有效(?:测量)?天数|测量天数|有效天数|有效日)\s*[:：=]?\s*([3-7])\s*[天日d]?(?![\d.])""", RegexOption.IGNORE_CASE),
    Regex("""(?:近|连续|共|最近)?\s*([3-7])\s*[天日]\s*(?:上臂|袖带)?(?:血压)?(?:平均|均值|均|测量|监测)"""),
    Regex("""(?:上臂|袖带|家用|血压)[^\n]{0,16}?([3-7])\s*[天日]\s*(?:平均|均值|测量)"""),
    Regex("""(?<![A-Za-z0-9])([3-7])\s*-?\s*days?\s*(?:mean|avg|average|bp|blood\s*pressure)(?![A-Za-z0-9])""", RegexOption.IGNORE_CASE),
)

private val NUMBER_TOKEN_REGEX = Regex(
    """(?<![A-Za-z0-9.-])(\d+(?:\.\d+)?)[ \t]*([A-Za-z%²³/]+|[\u4e00-\u9fa5]{1,4})?""",
)

private val INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX = Regex(
    """^(?:小时|钟头|hrs?|分钟|分|mins?|minutes?|天|日|周|个月|月|年|岁|号|楼|室|床|科|管|次|人|份|例|页|条|项|步|mg/dL|ug/dL|μg/dL|umol/L|μmol/L|mmol/mol|g/L|U/L|IU/L)$""",
    RegexOption.IGNORE_CASE,
)

private val LOWERCASE_HOUR_UNIT_REGEX = Regex("""^h$""")

private val INCOMPATIBLE_HBA1C_UNIT_REGEX = Regex(
    """^(?:mmol/mol)$""",
    RegexOption.IGNORE_CASE,
)

private val SEDENTARY_MINUTES_UNIT_REGEX = Regex(
    """^(?:分钟|分|mins?|minutes?)$""",
    RegexOption.IGNORE_CASE,
)

private val SEDENTARY_INCOMPATIBLE_UNIT_REGEX = Regex(
    """^(?:天|日|周|月|年|岁|号|次|步|mmHg|mmol/L|%|cm)$""",
    RegexOption.IGNORE_CASE,
)

private val ANCHOR_SPECS: List<AnchorSpec> = listOf(
    AnchorSpec(
        anchor = QuickFillAnchor.BP_COMBINED,
        regex = Regex(
            """(?:上臂(?:袖带)?(?:7[天日])?(?:平均)?血压|诊室血压|家庭血压|静息血压|平均血压|(?:收缩压|SBP|高压)\s*[/／]\s*(?:舒张压|DBP|低压)|(?<!高|低)血压|(?<![A-Za-z0-9])BP(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.SBP,
        regex = Regex(
            """(?:收缩压|(?<![A-Za-z0-9])SBP(?![A-Za-z0-9])|(?<![A-Za-z0-9])SYS(?:TOLIC)?(?![A-Za-z0-9])|高压(?!氧))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.DBP,
        regex = Regex(
            """(?:舒张压|(?<![A-Za-z0-9])DBP(?![A-Za-z0-9])|(?<![A-Za-z0-9])DIA(?:STOLIC)?(?![A-Za-z0-9])|低压)""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.FASTING_GLUCOSE_STRICT,
        regex = Regex(
            """(?:空腹(?:静脉)?血[浆清]?葡萄糖|空腹血糖|空腹葡萄糖|(?<![A-Za-z0-9-])F[PB]G(?![A-Za-z0-9])|(?:葡萄糖|GLU)\s*[(（]\s*空腹\s*[)）])""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.FASTING_GLUCOSE_GENERAL,
        regex = Regex(
            """(?:静脉血浆葡萄糖|血清葡萄糖|血浆葡萄糖|血糖|葡萄糖|(?<![A-Za-z0-9-])GLU(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
        excludedBefore = Regex("""(?:尿|餐后|饭后|随机|糖耐量|OGTT|2h|1h|脑脊液|胸水|腹水)\s*[\d小半时A-Za-z]*\s*$""", RegexOption.IGNORE_CASE),
        excludedAfter = Regex("""^\s*(?:\([^)\n]*?(?:餐后|饭后|随机|尿|2h|1h)[^)\n]*\)|餐后|饭后|随机)""", RegexOption.IGNORE_CASE),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.TOTAL_CHOLESTEROL,
        regex = Regex(
            """(?:(?:血清|血浆)?总胆固醇|total\s*cholesterol|(?<![A-Za-z0-9-])T-?CHOL?(?![A-Za-z0-9])|(?<![A-Za-z0-9-])TC(?![A-Za-z0-9])|(?<![A-Za-z0-9-])CHOL(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
        excludedBefore = Regex("""(?:LDL|HDL|VLDL|NHDL|NON[-_\s]?HDL|非|极低|低密度|高密度)[\s\-_]*$""", RegexOption.IGNORE_CASE),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.TRIGLYCERIDES,
        regex = Regex(
            """(?:(?:血清)?甘油三酯|三酰甘油|triglycerides?|(?<![A-Za-z0-9-])TRIG(?![A-Za-z0-9])|(?<![A-Za-z0-9-])TG(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.LDL,
        regex = Regex(
            """(?:低密度脂蛋白胆固醇|低密度脂蛋白|LDL\s*cholesterol|(?<![A-Za-z0-9-])LDL-?C(?![A-Za-z0-9])|(?<![A-Za-z0-9-])LDL(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
        excludedBefore = Regex("""(?:极|V|sd|ox|氧化|小而密)[\s\-_]*$""", RegexOption.IGNORE_CASE),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.HDL,
        regex = Regex(
            """(?:高密度脂蛋白胆固醇|高密度脂蛋白|HDL\s*cholesterol|(?<![A-Za-z0-9-])HDL-?C(?![A-Za-z0-9])|(?<![A-Za-z0-9-])HDL(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
        excludedBefore = Regex("""(?:非|non[-_\s]?|N)[\s\-_]*$""", RegexOption.IGNORE_CASE),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.HBA1C,
        regex = Regex(
            """(?:糖化血红蛋白(?:\s*A1c)?|(?<![A-Za-z0-9-])G?HbA1c(?![A-Za-z0-9])|(?<![A-Za-z0-9-])A1c(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.EGFR,
        regex = Regex(
            """(?:估算肾小球滤过率|肾小球滤过率(?:估算值)?|(?<![A-Za-z0-9-])e?GFR(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.WAIST,
        regex = Regex(
            """(?:腰围|(?<![A-Za-z0-9])waist(?:\s*circumference)?(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
        excludedAfter = Regex("""^\s*(?:身高比|臀比|指数)"""),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.VO2_MAX,
        regex = Regex(
            """(?:最大[摄耗]氧量|(?<![A-Za-z0-9])VO2\s*max(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.SEDENTARY,
        regex = Regex(
            """(?:(?:日均|每日|平均)?久坐(?:时间|时长)?(?!提醒)|sedentary(?:\s*(?:time|hours?))?)""",
            RegexOption.IGNORE_CASE,
        ),
    ),
    AnchorSpec(
        anchor = QuickFillAnchor.BOUNDARY_ONLY,
        regex = Regex(
            """(?:餐后(?:\d+小时)?血糖|饭后血糖|随机血糖|尿葡萄糖|尿糖|糖化血清白蛋白|极低密度脂蛋白(?:胆固醇)?|非高密度脂蛋白(?:胆固醇)?|高血压|低血压|心率|脉搏|脉率|臀围|腰臀比|身高|体重|体质指数|报告(?:日期|时间)|检验(?:日期|时间)|采样(?:日期|时间)|出生(?:日期|年月)|既往史|家族史|病史|样本号|标本号|条码号|门诊号|住院号|病历号|审核人|检验者|备注|(?<![A-Za-z0-9-])(?:VLDL|non-HDL|HR|BMI|ALT|AST|UA|CR|BUN|TBIL)(?![A-Za-z0-9]))""",
            RegexOption.IGNORE_CASE,
        ),
    ),
)

/**
 * Pure on-device parser that extracts blood pressure, blood lab metrics, RHI manual indicators,
 * and standardized report date from unstructured hospital/clinic/home-monitor text without any
 * network calls or external dependencies.
 *
 * Existing fields not matched in [rawText] are preserved untouched, and `cuffConfirmed` /
 * `labConfirmed` are never auto-checked so the user explicitly reviews and confirms values.
 */
fun parseLabReportQuickFill(
    rawText: String,
    existing: RhiManualInputDraft,
    today: LocalDate = LocalDate.now(),
): LabReportQuickFillResult {
    if (rawText.isBlank()) {
        return LabReportQuickFillResult(draft = existing, filledFields = emptyList())
    }

    val normalized = normalizeReportText(rawText)
    val extractedDate = extractReportDate(normalized, today)
    val maskedText = maskNoiseForMetrics(normalized)

    val bp = extractBloodPressure(normalized, maskedText)
    val cuffDays = if (existing.cuffValidDays.isBlank()) {
        extractCuffValidDays(normalized, hasBloodPressure = bp.sbp != null || bp.dbp != null)
    } else {
        null
    }

    val fastingGlucose = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.FASTING_GLUCOSE_STRICT, QuickFillAnchor.FASTING_GLUCOSE_GENERAL),
        preferAnchor = QuickFillAnchor.FASTING_GLUCOSE_STRICT,
        range = 1.0..40.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val totalCholesterol = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.TOTAL_CHOLESTEROL),
        range = 0.5..30.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val triglycerides = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.TRIGLYCERIDES),
        range = 0.1..50.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val ldl = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.LDL),
        range = 0.1..20.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val hdl = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.HDL),
        range = 0.1..10.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val hba1c = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.HBA1C),
        range = 3.0..20.0,
        rejectUnit = Regex(
            "${INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX.pattern}|${INCOMPATIBLE_HBA1C_UNIT_REGEX.pattern}",
            RegexOption.IGNORE_CASE,
        ),
    )
    val egfr = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.EGFR),
        range = 1.0..250.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val waist = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.WAIST),
        range = 40.0..200.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val vo2Max = extractScalarMetric(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.VO2_MAX),
        range = 5.0..100.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val sedentary = extractSedentaryHours(maskedText)

    val filledFields = buildList {
        when {
            bp.sbp != null && bp.dbp != null -> add("收缩压/舒张压")
            bp.sbp != null -> add("收缩压")
            bp.dbp != null -> add("舒张压")
        }
        if (cuffDays != null) add("有效测量天数")
        if (fastingGlucose != null) add("空腹血糖")
        if (totalCholesterol != null) add("总胆固醇")
        if (triglycerides != null) add("甘油三酯")
        if (ldl != null) add("LDL-C")
        if (hdl != null) add("HDL-C")
        if (hba1c != null) add("糖化血红蛋白")
        if (egfr != null) add("eGFR")
        if (waist != null) add("腰围")
        if (vo2Max != null) add("最大摄氧量")
        if (sedentary != null) add("日均久坐")
        if (extractedDate != null) add("报告日期")
    }

    val updatedDraft = existing.copy(
        sedentaryHoursPerDay = sedentary ?: existing.sedentaryHoursPerDay,
        waistCircumferenceCm = waist ?: existing.waistCircumferenceCm,
        vo2MaxMlKgMin = vo2Max ?: existing.vo2MaxMlKgMin,
        hba1cPercent = hba1c ?: existing.hba1cPercent,
        egfrMlMin173m2 = egfr ?: existing.egfrMlMin173m2,
        cuffSbp7dMean = bp.sbp ?: existing.cuffSbp7dMean,
        cuffDbp7dMean = bp.dbp ?: existing.cuffDbp7dMean,
        cuffValidDays = cuffDays ?: existing.cuffValidDays,
        cuffConfirmed = existing.cuffConfirmed,
        fastingGlucoseMmolL = fastingGlucose ?: existing.fastingGlucoseMmolL,
        totalCholesterolMmolL = totalCholesterol ?: existing.totalCholesterolMmolL,
        ldlMmolL = ldl ?: existing.ldlMmolL,
        hdlMmolL = hdl ?: existing.hdlMmolL,
        triglyceridesMmolL = triglycerides ?: existing.triglyceridesMmolL,
        labConfirmed = existing.labConfirmed,
        labRecordedDate = extractedDate ?: existing.labRecordedDate,
    )

    return LabReportQuickFillResult(
        draft = updatedDraft,
        filledFields = filledFields,
    )
}

private data class ExtractedBloodPressure(
    val sbp: String? = null,
    val dbp: String? = null,
)

private fun normalizeReportText(rawText: String): String {
    val sb = StringBuilder(rawText.length)
    for (ch in rawText) {
        val mapped = when (ch) {
            in '０'..'９' -> ('0'.code + (ch.code - '０'.code)).toChar()
            in 'Ａ'..'Ｚ' -> ('A'.code + (ch.code - 'Ａ'.code)).toChar()
            in 'ａ'..'ｚ' -> ('a'.code + (ch.code - 'ａ'.code)).toChar()
            '：' -> ':'
            '／' -> '/'
            '（' -> '('
            '）' -> ')'
            '［' -> '['
            '］' -> ']'
            '．' -> '.'
            '％' -> '%'
            '＜' -> '<'
            '＞' -> '>'
            '＋' -> '+'
            '－' -> '-'
            '₂', '²' -> '2'
            '³' -> '3'
            '\r' -> '\n'
            '\u00A0', '\u3000', '\t' -> ' '
            '\u200B', '\u200C', '\u200D', '\uFEFF' -> continue
            else -> ch
        }
        sb.append(mapped)
    }
    return sb.toString()
        .replace("㎡", "m2")
        .replace(Regex("\n+"), "\n")
        .lines()
        .joinToString("\n") { line -> line.replace(Regex(" {2,}"), " ").trim() }
}

private fun extractReportDate(normalized: String, today: LocalDate): String? {
    for (labelRegex in REPORT_DATE_LABEL_GROUPS) {
        for (labelMatch in labelRegex.findAll(normalized)) {
            val tailEnd = (labelMatch.range.last + 1 + 48).coerceAtMost(normalized.length)
            val tail = normalized.substring(labelMatch.range.last + 1, tailEnd)
            val lineTail = tail.substringBefore('\n')
            val sameLineMatch = DATE_VALUE_REGEX.find(lineTail)
            if (sameLineMatch != null) {
                val parsed = parseValidPastOrTodayDate(sameLineMatch, today, minYear = 2000)
                if (parsed != null) return parsed.toString()
                continue
            }
            // Support wrapped OCR cells where the label is on its own line and the date follows on the next line.
            if (lineTail.trim().trimStart('/', ':', '-', ' ').isEmpty()) {
                val nextLine = tail.substringAfter('\n', "").substringBefore('\n')
                val nextLineMatch = DATE_VALUE_REGEX.find(nextLine)
                if (nextLineMatch != null) {
                    val parsed = parseValidPastOrTodayDate(nextLineMatch, today, minYear = 2000)
                    if (parsed != null) return parsed.toString()
                }
            }
        }
    }

    val withoutBirthOrPrint = BIRTH_OR_PRINT_DATE_CLAUSE_REGEX.replace(normalized, " ")
    for (dateMatch in DATE_VALUE_REGEX.findAll(withoutBirthOrPrint)) {
        val parsed = parseValidPastOrTodayDate(dateMatch, today, minYear = 2010)
        if (parsed != null) return parsed.toString()
    }
    return null
}

private fun parseValidPastOrTodayDate(
    match: MatchResult,
    today: LocalDate,
    minYear: Int,
): LocalDate? {
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    val day = match.groupValues[3].toIntOrNull() ?: return null
    if (year < minYear) return null
    val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return null
    if (date.isAfter(today)) return null
    return date
}

private fun maskNoiseForMetrics(normalized: String): String {
    var result = normalized
    result = maskMatchesWithSpaces(result, DATE_VALUE_REGEX)
    result = maskMatchesWithSpaces(result, TIME_VALUE_REGEX)
    result = maskMatchesWithSpaces(result, EGFR_BSA_UNIT_REGEX)
    result = maskMatchesWithSpaces(result, REFERENCE_CLAUSE_REGEX)
    result = maskMatchesWithSpaces(result, COMPARISON_BOUND_REGEX)
    result = maskMatchesWithSpaces(result, RANGE_PAIR_REGEX)
    result = maskMatchesWithSpaces(result, DAY_COUNT_DURATION_REGEX)
    return result
}

private fun maskMatchesWithSpaces(input: String, regex: Regex): String =
    regex.replace(input) { match ->
        match.value.map { ch -> if (ch == '\n') '\n' else ' ' }.joinToString("")
    }

private fun extractBloodPressure(normalized: String, maskedText: String): ExtractedBloodPressure {
    val combinedFromAnchor = extractCombinedBpFromAnchors(maskedText)
    if (combinedFromAnchor != null) {
        return combinedFromAnchor
    }

    val combinedFromUnit = extractCombinedBpWithUnit(maskedText)
    if (combinedFromUnit != null) {
        return combinedFromUnit
    }

    val sbpRaw = extractScalarNumber(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.SBP),
        range = 70.0..250.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    val dbpRaw = extractScalarNumber(
        text = maskedText,
        targetAnchors = setOf(QuickFillAnchor.DBP),
        range = 40.0..150.0,
        rejectUnit = INCOMPATIBLE_NON_SEDENTARY_UNIT_REGEX,
    )
    if (sbpRaw != null && dbpRaw != null && sbpRaw <= dbpRaw) {
        return ExtractedBloodPressure()
    }
    return ExtractedBloodPressure(
        sbp = sbpRaw?.let(::formatParsedNumber),
        dbp = dbpRaw?.let(::formatParsedNumber),
    )
}

private fun extractCombinedBpFromAnchors(maskedText: String): ExtractedBloodPressure? {
    val lines = maskedText.lines()
    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        val hits = findAnchorHitsOnLine(line)
        for (hitIdx in hits.indices) {
            val hit = hits[hitIdx]
            if (hit.anchor != QuickFillAnchor.BP_COMBINED) continue
            val sameLineEnd = nextBoundaryStart(hits, hitIdx, hit.anchor, line.length)
            val sameLineSlice = line.substring(hit.end, sameLineEnd)
            val direct = findValidBpSlash(sameLineSlice)
            if (direct != null) return direct

            if (sameLineEnd == line.length) {
                val lookaheadText = collectLookaheadLines(lines, lineIdx, hit.anchor)
                val fromLookahead = findValidBpSlash(lookaheadText)
                if (fromLookahead != null) return fromLookahead
            }
        }
    }
    return null
}

private fun extractCombinedBpWithUnit(maskedText: String): ExtractedBloodPressure? {
    for (match in BP_SLASH_WITH_UNIT_REGEX.findAll(maskedText)) {
        val sbp = match.groupValues[1].toDoubleOrNull() ?: continue
        val dbp = match.groupValues[2].toDoubleOrNull() ?: continue
        if (sbp in 70.0..250.0 && dbp in 40.0..150.0 && sbp > dbp) {
            return ExtractedBloodPressure(
                sbp = formatParsedNumber(sbp),
                dbp = formatParsedNumber(dbp),
            )
        }
    }
    return null
}

private fun findValidBpSlash(slice: String): ExtractedBloodPressure? {
    for (match in BP_SLASH_REGEX.findAll(slice)) {
        val sbp = match.groupValues[1].toDoubleOrNull() ?: continue
        val dbp = match.groupValues[2].toDoubleOrNull() ?: continue
        if (sbp in 70.0..250.0 && dbp in 40.0..150.0 && sbp > dbp) {
            return ExtractedBloodPressure(
                sbp = formatParsedNumber(sbp),
                dbp = formatParsedNumber(dbp),
            )
        }
    }
    return null
}

private fun extractCuffValidDays(normalized: String, hasBloodPressure: Boolean): String? {
    CUFF_DAYS_REGEXES.forEachIndexed { idx, regex ->
        val match = regex.find(normalized)
        if (match != null) {
            val days = match.groupValues[1].toIntOrNull()
            if (days != null && days in 3..7) {
                if (idx == 0 || hasBloodPressure) {
                    return days.toString()
                }
            }
        }
    }
    return null
}

private fun extractScalarMetric(
    text: String,
    targetAnchors: Set<QuickFillAnchor>,
    range: ClosedFloatingPointRange<Double>,
    rejectUnit: Regex,
    preferAnchor: QuickFillAnchor? = null,
): String? =
    extractScalarNumber(
        text = text,
        targetAnchors = targetAnchors,
        range = range,
        rejectUnit = rejectUnit,
        preferAnchor = preferAnchor,
    )?.let(::formatParsedNumber)

private fun extractScalarNumber(
    text: String,
    targetAnchors: Set<QuickFillAnchor>,
    range: ClosedFloatingPointRange<Double>,
    rejectUnit: Regex,
    preferAnchor: QuickFillAnchor? = null,
): Double? {
    val lines = text.lines()
    var fallback: Double? = null
    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        val hits = findAnchorHitsOnLine(line)
        for (hitIdx in hits.indices) {
            val hit = hits[hitIdx]
            if (hit.anchor !in targetAnchors) continue
            val sameLineEnd = nextBoundaryStart(hits, hitIdx, hit.anchor, line.length)
            val sameLineSlice = line.substring(hit.end, sameLineEnd)
            var found = findFirstValidToken(sameLineSlice, range, rejectUnit)?.value
            if (found == null && sameLineEnd == line.length) {
                val lookahead = collectLookaheadLines(lines, lineIdx, hit.anchor)
                found = findFirstValidToken(lookahead, range, rejectUnit)?.value
            }
            if (found != null) {
                if (preferAnchor == null || hit.anchor == preferAnchor) {
                    return found
                }
                if (fallback == null) {
                    fallback = found
                }
            }
        }
    }
    return fallback
}

private fun extractSedentaryHours(text: String): String? {
    val lines = text.lines()
    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        val hits = findAnchorHitsOnLine(line)
        for (hitIdx in hits.indices) {
            val hit = hits[hitIdx]
            if (hit.anchor != QuickFillAnchor.SEDENTARY) continue
            val sameLineEnd = nextBoundaryStart(hits, hitIdx, hit.anchor, line.length)
            val sameLineSlice = line.substring(hit.end, sameLineEnd)
            val token = findSedentaryToken(sameLineSlice) ?: run {
                if (sameLineEnd == line.length) {
                    val lookahead = collectLookaheadLines(lines, lineIdx, hit.anchor)
                    findSedentaryToken(lookahead)
                } else {
                    null
                }
            }
            if (token != null) {
                val hours = if (SEDENTARY_MINUTES_UNIT_REGEX.matches(token.unitAfter)) {
                    token.value / 60.0
                } else {
                    token.value
                }
                if (hours in 0.0..24.0) {
                    return formatParsedNumber(hours)
                }
            }
        }
    }
    return null
}

private fun findSedentaryToken(slice: String): NumberToken? {
    for (match in NUMBER_TOKEN_REGEX.findAll(slice)) {
        val value = match.groupValues[1].toDoubleOrNull() ?: continue
        val unit = match.groupValues[2].trim()
        if (unit.isNotEmpty() && SEDENTARY_INCOMPATIBLE_UNIT_REGEX.matches(unit)) {
            continue
        }
        val hours = if (SEDENTARY_MINUTES_UNIT_REGEX.matches(unit)) value / 60.0 else value
        if (hours in 0.0..24.0) {
            return NumberToken(value = value, unitAfter = unit)
        }
    }
    return null
}

private fun findFirstValidToken(
    slice: String,
    range: ClosedFloatingPointRange<Double>,
    rejectUnit: Regex,
): NumberToken? {
    for (match in NUMBER_TOKEN_REGEX.findAll(slice)) {
        val value = match.groupValues[1].toDoubleOrNull() ?: continue
        val unit = match.groupValues[2].trim()
        if (unit.isNotEmpty() && (rejectUnit.matches(unit) || LOWERCASE_HOUR_UNIT_REGEX.matches(unit))) {
            continue
        }
        if (value in range) {
            return NumberToken(value = value, unitAfter = unit)
        }
    }
    return null
}

private fun findAnchorHitsOnLine(line: String): List<AnchorHit> {
    if (line.isBlank()) return emptyList()
    val rawHits = mutableListOf<AnchorHit>()
    for (spec in ANCHOR_SPECS) {
        for (match in spec.regex.findAll(line)) {
            val start = match.range.first
            val end = match.range.last + 1
            val before = line.substring(0, start)
            val after = line.substring(end)
            if (spec.excludedBefore != null && spec.excludedBefore.containsMatchIn(before)) {
                continue
            }
            if (spec.excludedAfter != null && spec.excludedAfter.containsMatchIn(after)) {
                continue
            }
            rawHits += AnchorHit(spec.anchor, start, end)
        }
    }
    if (rawHits.isEmpty()) return emptyList()

    // Prefer earlier starts, and longer matches when starting at the same index.
    val sorted = rawHits.sortedWith(compareBy<AnchorHit> { it.start }.thenByDescending { it.end - it.start })
    val deduped = mutableListOf<AnchorHit>()
    for (hit in sorted) {
        val last = deduped.lastOrNull()
        if (last == null || hit.start >= last.end) {
            deduped += hit
        }
    }
    return deduped
}

private fun nextBoundaryStart(
    hits: List<AnchorHit>,
    currentIndex: Int,
    currentAnchor: QuickFillAnchor,
    lineLength: Int,
): Int {
    for (idx in (currentIndex + 1) until hits.size) {
        val next = hits[idx]
        if (!isSameMetricGroup(currentAnchor, next.anchor)) {
            return next.start
        }
    }
    return lineLength
}

private fun isSameMetricGroup(a: QuickFillAnchor, b: QuickFillAnchor): Boolean =
    a == b ||
        (isGlucoseAnchor(a) && isGlucoseAnchor(b)) ||
        (a == QuickFillAnchor.BP_COMBINED && (b == QuickFillAnchor.SBP || b == QuickFillAnchor.DBP))

private fun isGlucoseAnchor(anchor: QuickFillAnchor): Boolean =
    anchor == QuickFillAnchor.FASTING_GLUCOSE_STRICT || anchor == QuickFillAnchor.FASTING_GLUCOSE_GENERAL

private fun collectLookaheadLines(
    lines: List<String>,
    currentLineIdx: Int,
    currentAnchor: QuickFillAnchor,
    maxNonBlankLines: Int = 3,
): String {
    val collected = StringBuilder()
    var seenNonBlank = 0
    for (idx in (currentLineIdx + 1) until lines.size) {
        val nextLine = lines[idx]
        if (nextLine.isBlank()) continue
        val nextHits = findAnchorHitsOnLine(nextLine)
        val firstForeignHit = nextHits.firstOrNull { !isSameMetricGroup(currentAnchor, it.anchor) }
        if (firstForeignHit != null) {
            if (firstForeignHit.start > 0) {
                collected.append(' ').append(nextLine.substring(0, firstForeignHit.start))
            }
            break
        }
        collected.append(' ').append(nextLine)
        seenNonBlank++
        if (seenNonBlank >= maxNonBlankLines) break
    }
    return collected.toString()
}

private fun formatParsedNumber(value: Double): String {
    if (value == 0.0) return "0"
    val rounded = round(value * 1000.0) / 1000.0
    return if (rounded % 1.0 == 0.0) {
        rounded.toLong().toString()
    } else {
        BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString()
    }
}
