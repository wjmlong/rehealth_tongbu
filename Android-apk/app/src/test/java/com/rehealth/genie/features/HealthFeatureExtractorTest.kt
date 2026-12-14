package com.rehealth.genie.features

import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.ring.data.RingMeasurementEntity
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HealthFeatureExtractorTest {
    private val now = 1_720_000_000_000L
    private val extractor = HealthFeatureExtractor(nowProvider = { now })

    @Test
    fun noDataReturnsMissingQualityForAllContractFields() {
        val vector = extractor.extract(HealthMemorySnapshot())

        assertTrue(vector.asModelInput().values.all { it == null })
        assertEquals(CvdFeatureFields.ALL.toSet(), vector.featureQuality.keys)
        assertTrue(vector.featureQuality.values.all { it.status == FeatureQualityStatus.MISSING })
    }

    @Test
    fun partialProfileDataProducesUserReportedAndDerivedFields() {
        val snapshot = HealthMemorySnapshot(
            profile = BaselineHealthProfile(
                age = 45,
                gender = "male",
                heightCm = 180.0,
                weightKg = 81.0,
                smoking = false,
                drinking = true,
                diabetesHistory = false,
                hypertensionHistory = true,
                familyHistory = false,
                updatedAt = now - 1_000,
            ),
        )

        val vector = extractor.extract(snapshot)

        assertEquals(45, vector.age)
        assertEquals(1, vector.gender)
        assertEquals(25.0, vector.bmi!!, 0.01)
        assertEquals(0, vector.smoking)
        assertEquals(1, vector.drinking)
        assertEquals(0, vector.diabetesHistory)
        assertEquals(1, vector.hypertensionHistory)
        assertEquals(0, vector.familyHistory)
        assertEquals(FeatureSource.DERIVED, vector.featureQuality.getValue(CvdFeatureFields.BMI).source)
        assertEquals(FeatureQualityStatus.MISSING, vector.featureQuality.getValue(CvdFeatureFields.SBP).status)
    }

    @Test
    fun cufflessWearableBloodPressureIsExcludedFromFactorVector() {
        val snapshot = HealthMemorySnapshot(
            ringMeasurements = listOf(
                bp("older", now - 20_000, 122.0, 80.0),
                bp("latest", now - 10_000, 118.0, 76.0),
            ),
        )

        val vector = extractor.extract(snapshot)

        assertNull(vector.sbp)
        assertNull(vector.dbp)
        assertEquals(FeatureSource.REAL_DEVICE, vector.featureQuality.getValue(CvdFeatureFields.SBP).source)
        assertEquals(FeatureQualityStatus.LOW_CONFIDENCE, vector.featureQuality.getValue(CvdFeatureFields.DBP).status)
    }

    @Test
    fun activityPresentUsesThirtyMinuteModerateOrFifteenMinuteVigorousRule() {
        val dayMs = 86_400_000L
        val snapshot = HealthMemorySnapshot(
            ringActivities = listOf(
                activity("walk", now - dayMs, steps = 4_000, durationMinutes = 30),
                activity(
                    "run",
                    now - (dayMs * 2),
                    steps = 2_000,
                    durationMinutes = 15,
                    activityType = "running",
                ),
                activity("short", now - (dayMs * 3), steps = 2_000, durationMinutes = 10),
            ),
            ringMeasurements = listOf(
                steps("steps", now - (dayMs * 3), 8_200.0),
            ),
        )

        val vector = extractor.extract(snapshot)

        assertEquals(2, vector.exerciseDays)
        assertEquals(FeatureQualityStatus.VALID, vector.featureQuality.getValue(CvdFeatureFields.EXERCISE_DAYS).status)
    }

    @Test
    fun abnormalOutlierValuesAreRejectedWithLowConfidenceQuality() {
        val snapshot = HealthMemorySnapshot(
            profile = BaselineHealthProfile(age = 145, bmi = 120.0, gender = "not-known"),
            labs = ClinicalLabValues(fastingGlucose = -1.0),
            ringMeasurements = listOf(
                bp("invalid-bp", now - 1_000, 320.0, 40.0),
                steps("invalid-steps", now - 1_000, -500.0),
            ),
            ringActivities = listOf(activity("invalid-activity", now - 1_000, steps = -1, durationMinutes = 30)),
        )

        val vector = extractor.extract(snapshot)

        assertNull(vector.age)
        assertNull(vector.gender)
        assertNull(vector.bmi)
        assertNull(vector.sbp)
        assertNull(vector.exerciseDays)
        assertNull(vector.fastingGlucose)
        assertEquals(FeatureQualityStatus.LOW_CONFIDENCE, vector.featureQuality.getValue(CvdFeatureFields.AGE).status)
        assertEquals(FeatureQualityStatus.LOW_CONFIDENCE, vector.featureQuality.getValue(CvdFeatureFields.SBP).status)
        assertEquals(FeatureQualityStatus.LOW_CONFIDENCE, vector.featureQuality.getValue(CvdFeatureFields.EXERCISE_DAYS).status)
        assertEquals(FeatureQualityStatus.LOW_CONFIDENCE, vector.featureQuality.getValue(CvdFeatureFields.FASTING_GLUCOSE).status)
    }

    @Test
    fun validatedUpperArmCuffMeanIsUsedInsteadOfWearableDuplicates() {
        val duplicateA = bp("dup-a", now - 5_000, 128.0, 82.0)
        val duplicateB = duplicateA.copy(id = "dup-b")
        val snapshot = HealthMemorySnapshot(
            clinicalBloodPressure = ClinicalBloodPressureValues(
                sbp7dMean = 126.0,
                dbp7dMean = 79.0,
                validDays = 5,
                confirmedUpperArmCuff = true,
                recordedAt = now,
            ),
            ringMeasurements = listOf(
                bp("older", now - 50_000, 130.0, 84.0),
                duplicateA,
                duplicateB,
            ),
        )

        val vector = extractor.extract(snapshot)

        assertEquals(126.0, vector.sbp!!, 0.0)
        assertEquals(79.0, vector.dbp!!, 0.0)
        assertEquals(FeatureSource.CLINICAL_REPORT, vector.featureQuality.getValue(CvdFeatureFields.SBP).source)
        assertEquals(FeatureQualityStatus.VALID, vector.featureQuality.getValue(CvdFeatureFields.SBP).status)
    }

    @Test
    fun missingLabValuesRemainMissingAndAreNotInvented() {
        val snapshot = HealthMemorySnapshot(
            profile = BaselineHealthProfile(age = 50),
            labs = ClinicalLabValues(recordedAt = now),
        )

        val vector = extractor.extract(snapshot)

        assertNull(vector.fastingGlucose)
        assertNull(vector.totalCholesterol)
        assertNull(vector.ldl)
        assertNull(vector.hdl)
        assertNull(vector.triglycerides)
        assertEquals(FeatureQualityStatus.MISSING, vector.featureQuality.getValue(CvdFeatureFields.FASTING_GLUCOSE).status)
        assertEquals(FeatureQualityStatus.MISSING, vector.featureQuality.getValue(CvdFeatureFields.TOTAL_CHOLESTEROL).status)
        assertEquals(FeatureQualityStatus.MISSING, vector.featureQuality.getValue(CvdFeatureFields.LDL).status)
        assertEquals(FeatureQualityStatus.MISSING, vector.featureQuality.getValue(CvdFeatureFields.HDL).status)
        assertEquals(FeatureQualityStatus.MISSING, vector.featureQuality.getValue(CvdFeatureFields.TRIGLYCERIDES).status)
    }

    @Test
    fun earlyMorningBeijingActivityUsesLocalCalendarDayInsteadOfUtcPreviousDay() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 8, 10)
        // 07:30 Beijing time on Aug 10 == 23:30 UTC on Aug 9
        val nowMs = today.atTime(7, 30).atZone(shanghai).toInstant().toEpochMilli()
        val sixDaysAgoMorningMs = today.minusDays(6).atTime(6, 0).atZone(shanghai).toInstant().toEpochMilli()
        // 7 days ago 06:00 Beijing == 8 days ago 22:00 UTC; outside [today-6..today] in local time
        val sevenDaysAgoMorningMs = today.minusDays(7).atTime(6, 0).atZone(shanghai).toInstant().toEpochMilli()
        // 00:30 Beijing on Aug 10 == 16:30 UTC on Aug 9
        val todayEarlyMorningMs = today.atTime(0, 30).atZone(shanghai).toInstant().toEpochMilli()

        val shanghaiExtractor = HealthFeatureExtractor(
            nowProvider = { nowMs },
            zoneId = shanghai,
        )
        val vector = shanghaiExtractor.extract(
            HealthMemorySnapshot(
                ringActivities = listOf(
                    activity("day-0-early", todayEarlyMorningMs, steps = 4_000, durationMinutes = 35),
                    activity("day-6-early", sixDaysAgoMorningMs, steps = 4_000, durationMinutes = 35),
                    activity("day-7-out", sevenDaysAgoMorningMs, steps = 4_000, durationMinutes = 35),
                ),
            ),
        )

        assertEquals(2, vector.exerciseDays)
    }

    @Test
    fun hbandDailyStepsAggregateQualifiesAt6000StepsEvenWithZeroDuration() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 8, 10)
        val nowMs = today.atTime(21, 0).atZone(shanghai).toInstant().toEpochMilli()
        val shanghaiExtractor = HealthFeatureExtractor(nowProvider = { nowMs }, zoneId = shanghai)

        val vector = shanghaiExtractor.extract(
            HealthMemorySnapshot(
                ringActivities = listOf(
                    // Day 0: HBand daily_steps >= 6000 with durationMinutes = 0 -> qualifies
                    activity("hband-0", today.atStartOfDay(shanghai).toInstant().toEpochMilli(), steps = 6_000, durationMinutes = 0, activityType = "daily_steps"),
                    // Day 1: two HBand cumulative snapshots on the same day, max is 5999 -> does NOT qualify (must not sum 3500+5999)
                    activity("hband-1a", today.minusDays(1).atTime(12, 0).atZone(shanghai).toInstant().toEpochMilli(), steps = 3_500, durationMinutes = 0, activityType = "daily_steps"),
                    activity("hband-1b", today.minusDays(1).atTime(20, 0).atZone(shanghai).toInstant().toEpochMilli(), steps = 5_999, durationMinutes = 0, activityType = "daily_steps"),
                    // Day 2: two short walking sessions summing to 30 min -> qualifies
                    activity("walk-2a", today.minusDays(2).atTime(8, 0).atZone(shanghai).toInstant().toEpochMilli(), steps = 1_500, durationMinutes = 15, activityType = "walking"),
                    activity("walk-2b", today.minusDays(2).atTime(18, 0).atZone(shanghai).toInstant().toEpochMilli(), steps = 1_500, durationMinutes = 15, activityType = "walking"),
                    // Day 3: two sessions summing to 6200 steps even with short duration -> qualifies
                    activity("walk-3a", today.minusDays(3).atTime(9, 0).atZone(shanghai).toInstant().toEpochMilli(), steps = 3_200, durationMinutes = 10, activityType = "walking"),
                    activity("walk-3b", today.minusDays(3).atTime(19, 0).atZone(shanghai).toInstant().toEpochMilli(), steps = 3_000, durationMinutes = 10, activityType = "walking"),
                ),
            ),
        )

        assertEquals(3, vector.exerciseDays)
        assertEquals(FeatureQualityStatus.VALID, vector.featureQuality.getValue(CvdFeatureFields.EXERCISE_DAYS).status)
    }

    private fun bp(id: String, measuredAt: Long, sbp: Double, dbp: Double) =
        RingMeasurementEntity(
            id = id,
            metricType = RingMetricType.BLOOD_PRESSURE.name,
            measuredAt = measuredAt,
            primaryValue = sbp,
            secondaryValue = dbp,
            unit = "mmHg",
            source = "ring",
        )

    private fun steps(id: String, measuredAt: Long, value: Double) =
        RingMeasurementEntity(
            id = id,
            metricType = RingMetricType.STEPS.name,
            measuredAt = measuredAt,
            primaryValue = value,
            unit = "steps",
            source = "ring",
        )

    private fun activity(
        id: String,
        startedAt: Long,
        steps: Int,
        durationMinutes: Int,
        activityType: String = "walking",
    ) =
        RingActivityEntity(
            id = id,
            startedAt = startedAt,
            endedAt = startedAt + durationMinutes * 60_000L,
            activityType = activityType,
            steps = steps,
            distanceMeters = steps * 0.7,
            caloriesKcal = 100.0,
            durationMinutes = durationMinutes,
            averageHeartRate = 95.0,
            source = "ring",
        )
}
