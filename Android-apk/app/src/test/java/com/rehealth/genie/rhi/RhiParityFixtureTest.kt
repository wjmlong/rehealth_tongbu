package com.rehealth.genie.rhi

import com.google.gson.Gson
import com.rehealth.genie.ring.data.RingActivityEntity
import com.rehealth.genie.network.dto.RhiV2EvaluateRequestDto
import com.squareup.moshi.Moshi
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class RhiParityFixtureTest {
    @Test
    fun exportActualDailyCalculationForCloudComparison() {
        val day = LocalDate.of(2026, 7, 31)
        val now = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val cases = mutableListOf(RhiContextInput())
        for (bmi in listOf(23.999, 24.0, 24.001)) {
            cases += RhiContextInput(profileBmi = bmi, profileObservedAt = now, age = 44, biologicalSex = "male")
        }
        for (glucose in listOf(5.59, 5.6, 5.61)) {
            cases += RhiContextInput(manual = RhiManualHealthInputEntity(
                userId = "fixture", hba1cPercent = glucose, labConfirmed = true, labRecordedAt = now, updatedAt = now))
        }
        val adapter = Moshi.Builder().add(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory()).build().adapter(RhiV2EvaluateRequestDto::class.java)
        val activityHistory = (0L..34L).map { offset ->
            RingActivityEntity(id = "local-$offset", startedAt = now - offset * 86_400_000L,
                endedAt = null, activityType = "daily_summary", steps = if (offset < 7) 8_000 else 3_000,
                distanceMeters = 0.0, caloriesKcal = 0.0, durationMinutes = 0,
                averageHeartRate = null, source = "TEST_DEVICE")
        }
        val rows = listOf(emptyList(), activityHistory).flatMap { activities -> cases.flatMap { context ->
            listOf(null, 0.9).map { previous ->
                val input = RhiLiteCalculationInput(day, ZoneOffset.UTC, activities, emptyList(), emptyList(),
                    45.0, previous, context)
                val result = RhiLiteEngine.calculate(input)
                val request = input.toRemoteRequest(result)
                assertEquals(result.productTier.name.lowercase(), request.productTier)
                mapOf("request" to adapter.toJson(request), "tier" to request.productTier,
                    "raw" to result.rawScore, "score" to result.displayScore, "confidence" to result.confidence,
                    "grade" to rhiConfidenceGrade(result.confidence), "domains" to result.domains, "missing" to result.missingFields, "low" to result.lowConfidenceFields)
            }
        } }
        System.getenv("REHEALTH_RHI_FIXTURE_OUTPUT")?.let { path ->
            val gson = Gson().newBuilder().serializeNulls().create()
            File(path).writeText(gson.toJson(rows))
            val confidence = listOf(0.5, 0.7, 0.85).flatMap { listOf(it - 0.001, it, it + 0.001) }
            val days = listOf(7, 14, 28).flatMap { listOf(it - 1, it, it + 1) }
            File("$path.boundaries").writeText(gson.toJson(mapOf(
                "grades" to confidence.associateWith(::rhiConfidenceGrade),
                "history" to days.associateWith(::rhiColdStartStatus),
            )))
        }
    }
}
