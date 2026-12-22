package com.rehealth.genie.network

import com.rehealth.genie.network.dto.CvdFeatureVectorDto
import com.rehealth.genie.network.dto.DeviceBindRequestDto
import com.rehealth.genie.network.dto.FeatureEvaluateRequest
import com.rehealth.genie.network.dto.HealthAgentMessageRequest
import com.rehealth.genie.network.dto.InterventionFeedbackRequest
import com.rehealth.genie.network.dto.InterventionGenerateRequestDto
import com.rehealth.genie.network.dto.InsurancePlanBindRequestDto
import com.rehealth.genie.network.dto.InsurancePlanFeedbackRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeResponseDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemRequestDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemResponseDto
import com.rehealth.genie.network.dto.InstitutionCarePlanFeedbackRequestDto
import com.rehealth.genie.network.dto.HealthInterviewAnswerDto
import com.rehealth.genie.network.dto.HealthInterviewSubmitRequestDto
import com.rehealth.genie.network.dto.RhiManualHealthInputDto
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReHealthMobileApiRouteContractTest {
    private val server = MockWebServer()

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `registration SMS uses public Dypnsapi route without shared signing headers`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody(SUCCESS_ENVELOPE))
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
        )

        assertIs<RemotePhmOutcome.Success<*>>(api.sendSms("13800138000"))

        val request = server.takeRequest()
        assertEquals("/jeecg-boot/sys/registerSms", request.path)
        assertEquals("POST", request.method)
        assertEquals(null, request.getHeader("X-Sign"))
        assertEquals(null, request.getHeader("X-Timestamp"))
        assertTrue(request.body.readUtf8().contains("\"smsmode\":\"1\""))
    }

    @Test
    fun `reads authenticated recent telemetry for login restore`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"userId":"admin-user","limit":200,"measurements":[{"id":"m-1","deviceId":"ring-1","metricType":"HEART_RATE","measuredAt":1720000000000,"primaryValue":72.0,"unit":"bpm"}],"sleepSessions":[],"activities":[]}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val result = assertIs<RemotePhmOutcome.Success<*>>(api.getRecentTelemetry(200))
        val telemetry = result.data as com.rehealth.genie.network.dto.RecentTelemetryResponseDto

        assertEquals("admin-user", telemetry.userId)
        assertEquals("m-1", telemetry.measurements.single().id)
        assertRequest("/jeecg-boot/rehealth/mobile/measurements/recent?limit=200", "GET")
    }

    @Test
    fun `preserves Jeecg context for evaluate risk intervention and feedback`() = runTest {
        server.start()
        repeat(4) {
            server.enqueue(MockResponse().setResponseCode(200).setBody(SUCCESS_ENVELOPE))
        }
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        assertIs<RemotePhmOutcome.Success<*>>(
            api.evaluateFeatures(
                FeatureEvaluateRequest(
                    featureVector = CvdFeatureVectorDto(featureQuality = emptyMap()),
                ),
            ),
        )
        assertRequest("/jeecg-boot/rehealth/mobile/features/evaluate", "POST")

        assertIs<RemotePhmOutcome.Success<*>>(api.getRiskLatest())
        assertRequest("/jeecg-boot/rehealth/mobile/risk/latest", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(api.getInterventionsToday())
        assertRequest("/jeecg-boot/rehealth/mobile/interventions/today", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(
            api.submitInterventionFeedback(
                interventionId = "plan-7",
                request = InterventionFeedbackRequest(status = "completed"),
            ),
        )
        assertRequest("/jeecg-boot/rehealth/mobile/interventions/plan-7/feedback", "POST")
    }

    @Test
    fun `binds insurance plan and reports privacy safe plan feedback`() = runTest {
        server.start()
        val bindingEnvelope = """{"success":true,"code":200,"result":{"tenantId":1000,"bindingId":"binding-1","subjectRef":"subject-1","policyId":"policy-1","policyNo":"POL-001","planId":"plan-1","consentId":"consent-1","consentVersion":"v1","status":"ACTIVE","boundAt":"2026-08-12 10:00:00"}}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(bindingEnvelope))
        server.enqueue(MockResponse().setResponseCode(200).setBody(bindingEnvelope))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":[{"tenantId":1000,"bindingId":"binding-1","subjectRef":"subject-1","policyId":"policy-1","policyNo":"POL-001","planId":"plan-1","consentId":"consent-1","consentVersion":"v1","status":"ACTIVE","boundAt":"2026-08-12 10:00:00"}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"feedbackId":"feedback-1","duplicate":false}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        assertIs<RemotePhmOutcome.Success<*>>(
            api.bindInsurancePlan(
                InsurancePlanBindRequestDto(
                    tenantId = "1000",
                    policyNo = "POL-001",
                    planId = "plan-1",
                    consentVersion = "v1",
                    sourceRecordId = "bind-1",
                ),
            ),
        )
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/bind", "POST")

        assertIs<RemotePhmOutcome.Success<*>>(api.getCurrentInsurancePlan())
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/current", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(api.getActiveInsurancePlans())
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/active", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(
            api.submitInsurancePlanFeedback(
                bindingId = "binding-1",
                request = InsurancePlanFeedbackRequestDto(
                    feedbackType = "INTERVENTION_COMPLETED",
                    occurredAt = "2026-08-12 10:30:00",
                    completionRate = 1.0,
                    adherenceScore = 0.9,
                    sourceRecordId = "feedback-1",
                    planItemId = "plan-item-1",
                    outcomeSummary = mapOf("riskTrend" to "improving"),
                ),
            ),
        )
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/binding-1/feedback", "POST")
    }

    @Test
    fun `revokes insurance plan consent on binding revoke route`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"tenantId":1000,"bindingId":"binding-1","planId":"PLAN-1","status":"unbound","consentRevokedAt":"2026-12-16T10:00:00","unboundAt":"2026-12-16T10:00:00","idempotentReplay":false}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"tenantId":1000,"bindingId":"binding-1","planId":"PLAN-1","status":"unbound","consentRevokedAt":"2026-12-16T10:00:00","unboundAt":"2026-12-16T10:00:00","idempotentReplay":true}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val first = assertIs<RemotePhmOutcome.Success<*>>(
            api.revokeInsurancePlan("binding-1", InsurancePlanRevokeRequestDto(reason = "用户主动撤回")),
        ).data as InsurancePlanRevokeResponseDto
        assertEquals(1000, first.tenantId)
        assertEquals("binding-1", first.bindingId)
        assertEquals("unbound", first.status)
        assertEquals(false, first.idempotentReplay)
        val firstReq = assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/binding-1/revoke", "POST")
        assertTrue(firstReq.body.readUtf8().contains("用户主动撤回"))

        val replay = assertIs<RemotePhmOutcome.Success<*>>(
            api.revokeInsurancePlan("binding-1"),
        ).data as InsurancePlanRevokeResponseDto
        assertEquals(true, replay.idempotentReplay)
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/binding-1/revoke", "POST")
    }

    @Test
    fun `redeems insurance invite code and preserves replacement confirmation payload`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"created":false,"alreadyServed":false,"requiresConfirmation":true,"employeeName":"李四","projectName":"睿禾慢病计划","existingEmployeeName":"张三"}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"created":true,"alreadyServed":false,"requiresConfirmation":false,"employeeName":"李四","projectName":"睿禾慢病计划"}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val preview = assertIs<RemotePhmOutcome.Success<*>>(
            api.redeemInsuranceInvite(
                InsuranceInviteRedeemRequestDto(inviteCode = "INV-2026-01", replaceExisting = false),
            ),
        ).data as InsuranceInviteRedeemResponseDto
        assertTrue(preview.requiresConfirmation)
        assertEquals("张三", preview.existingEmployeeName)
        assertEquals("李四", preview.employeeName)
        assertEquals("睿禾慢病计划", preview.projectName)
        val firstReq = assertRequest("/jeecg-boot/rehealth/mobile/insurance/assignments/redeem", "POST")
        val firstBody = firstReq.body.readUtf8()
        assertTrue(firstBody.contains("\"inviteCode\":\"INV-2026-01\""))
        assertTrue(firstBody.contains("\"replaceExisting\":false"))

        val confirmed = assertIs<RemotePhmOutcome.Success<*>>(
            api.redeemInsuranceInvite(
                InsuranceInviteRedeemRequestDto(inviteCode = "INV-2026-01", replaceExisting = true),
            ),
        ).data as InsuranceInviteRedeemResponseDto
        assertTrue(confirmed.created)
        assertEquals("李四", confirmed.employeeName)
        val secondReq = assertRequest("/jeecg-boot/rehealth/mobile/insurance/assignments/redeem", "POST")
        assertTrue(secondReq.body.readUtf8().contains("\"replaceExisting\":true"))
    }

    @Test
    fun `reads versioned institution plans and scores a concrete occurrence`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":[{"tenantId":1000,"organizationName":"健康险机构","planId":"plan-1","revisionId":"revision-2","revisionNo":2,"title":"活力计划","effectiveFrom":"2026-08-19T00:00:00","adherence28d":{"windowDays":28,"scorePercent":75.0,"expectedCount":8,"scoredCount":7,"excludedCount":1,"calculationVersion":"care-plan-occurrence-adherence-28d-v1"},"items":[]}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"executionId":"execution-1","status":"accepted"}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val plans = assertIs<RemotePhmOutcome.Success<*>>(api.getCurrentInstitutionCarePlans()).data as List<*>
        assertEquals(1, plans.size)
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/care-plans/current", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(
            api.submitInstitutionCarePlanFeedback(
                "occurrence-1",
                InstitutionCarePlanFeedbackRequestDto(
                    feedbackType = "completed",
                    occurredAt = "2026-08-19 10:00:00",
                    sourceRecordId = "feedback-1",
                ),
            ),
        )
        assertRequest(
            "/jeecg-boot/rehealth/mobile/insurance/care-plan-occurrences/occurrence-1/feedback",
            "POST",
        )
    }

    @Test
    fun `submits health interview to authenticated Jeecg route`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody(INTERVIEW_ENVELOPE))
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )
        val payload = HealthInterviewSubmitRequestDto(
            answers = listOf(HealthInterviewAnswerDto("profile", "PROFILE", "32 岁")),
            generatedAt = 1_726_000_000_000L,
        )

        assertIs<RemotePhmOutcome.Success<*>>(api.submitHealthInterview(payload))

        val request = server.takeRequest()
        assertEquals("/jeecg-boot/rehealth/mobile/interviews", request.path)
        assertEquals("POST", request.method)
        assertEquals("synthetic-test-token", request.getHeader("X-Access-Token"))
        assertTrue(request.body.readUtf8().contains("\"questionId\":\"profile\""))
    }

    @Test
    fun `reads and writes manual RHI health archive through authenticated routes`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true,"code":200,"result":null}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"sedentaryHoursPerDay":8.5,"waistCircumferenceCm":92.0,"updatedAt":1720000000000}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        assertIs<RemotePhmOutcome.Success<*>>(api.getRhiManualHealthInput())
        assertRequest("/jeecg-boot/rehealth/mobile/rhi/manual-inputs", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(
            api.updateRhiManualHealthInput(
                RhiManualHealthInputDto(
                    sedentaryHoursPerDay = 8.5,
                    waistCircumferenceCm = 92.0,
                    updatedAt = 1_720_000_000_000L,
                ),
            ),
        )
        assertRequest("/jeecg-boot/rehealth/mobile/rhi/manual-inputs", "PUT")
    }

    @Test
    fun `reads latest health interview from authenticated Jeecg route`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody(INTERVIEW_ENVELOPE))
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        assertIs<RemotePhmOutcome.Success<*>>(api.getLatestHealthInterview())

        assertRequest("/jeecg-boot/rehealth/mobile/interviews/latest", "GET")
    }

    @Test
    fun `restores latest authenticated health chat conversation`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"conversationId":"conversation-1","messages":[]}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val result = assertIs<RemotePhmOutcome.Success<*>>(api.getLatestHealthAgentConversation(50))
        val conversation = result.data as com.rehealth.genie.network.dto.HealthAgentConversation
        assertEquals("conversation-1", conversation.conversationId)
        assertRequest("/jeecg-boot/rehealth/mobile/agent/conversations/latest?limit=50", "GET")
    }

    @Test
    fun `uploads camera photo and reads today behavior records`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"id":"behavior-1","category":"FOOD","title":"午餐","caloriesKcal":520}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":[{"id":"behavior-1","category":"FOOD","title":"午餐"}]}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val analyzed = assertIs<RemotePhmOutcome.Success<*>>(
            api.analyzeBehaviorPhoto(
                image = byteArrayOf(1, 2, 3),
                contentType = "image/jpeg",
                fileName = "meal.jpg",
                requestId = "behavior-request-1",
                occurredAt = 1_785_470_400_000L,
            ),
        )
        assertEquals("午餐", (analyzed.data as com.rehealth.genie.network.dto.BehaviorRecordDto).title)
        val upload = server.takeRequest()
        assertEquals("/jeecg-boot/rehealth/mobile/behavior-records/analyze-photo", upload.path)
        assertEquals("POST", upload.method)
        assertEquals("synthetic-test-token", upload.getHeader("X-Access-Token"))
        val multipart = upload.body.readUtf8()
        assertTrue(multipart.contains("behavior-request-1"))
        assertTrue(multipart.contains("meal.jpg"))

        val today = assertIs<RemotePhmOutcome.Success<*>>(
            api.getTodayBehaviorRecords("2026-07-31", 480),
        )
        assertEquals(1, (today.data as List<*>).size)
        assertRequest(
            "/jeecg-boot/rehealth/mobile/behavior-records/today?date=2026-07-31&zoneOffsetMinutes=480",
            "GET",
        )
    }

    @Test
    fun `photo analysis uses its dedicated long read timeout`() = runTest {
        server.start()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"success":true,"code":200,"result":{"id":"behavior-2","category":"FOOD","title":"晚餐"}}""",
                )
                .setBodyDelay(300, TimeUnit.MILLISECONDS),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient.Builder()
                .readTimeout(100, TimeUnit.MILLISECONDS)
                .build(),
            apiToken = "synthetic-test-token",
        )

        assertIs<RemotePhmOutcome.Success<*>>(
            api.analyzeBehaviorPhoto(
                image = byteArrayOf(1, 2, 3),
                contentType = "image/jpeg",
                fileName = "meal.jpg",
                requestId = "behavior-request-2",
                occurredAt = 1_785_470_400_000L,
            ),
        )
        assertRequest("/jeecg-boot/rehealth/mobile/behavior-records/analyze-photo", "POST")
    }

    @Test
    fun `health agent uses a dedicated long read timeout for tool-backed responses`() = runTest {
        server.start()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"success":true,"code":200,"result":{"request_id":"agent-timeout-1","status":"ok","answer":"已完成健康信息整理"}}""",
                )
                .setBodyDelay(300, TimeUnit.MILLISECONDS),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient.Builder()
                .readTimeout(100, TimeUnit.MILLISECONDS)
                .build(),
            apiToken = "synthetic-test-token",
        )

        val result = assertIs<RemotePhmOutcome.Success<*>>(
            api.sendHealthAgentMessage(
                HealthAgentMessageRequest(
                    requestId = "agent-timeout-1",
                    conversationId = "conversation-1",
                    clientMessageId = "message-timeout-1",
                    message = "整理我的健康数据",
                    timeZone = "Asia/Shanghai",
                ),
            ),
        ).data as com.rehealth.genie.network.dto.HealthAgentResponse

        assertEquals("已完成健康信息整理", result.answer)
        assertRequest("/jeecg-boot/rehealth/mobile/agent/messages", "POST")
    }

    @Test
    fun `personalized plan waits for model inference beyond the default API timeout`() = runTest {
        server.start()
        server.enqueue(
            MockResponse()
                .setBody("""{"success":true,"code":200,"result":{"planId":"plan-slow"}}""")
                .setBodyDelay(300, TimeUnit.MILLISECONDS),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient.Builder().readTimeout(100, TimeUnit.MILLISECONDS).build(),
            apiToken = "synthetic-test-token",
        )

        val plan = assertIs<RemotePhmOutcome.Success<*>>(
            api.generateIntervention(InterventionGenerateRequestDto()),
        ).data as com.rehealth.genie.network.dto.InterventionPlanDto
        assertEquals("plan-slow", plan.normalizedPlanId)
        assertRequest("/jeecg-boot/rehealth/mobile/interventions/generate", "POST")
    }

    @Test
    fun `uses authenticated software loop routes and parses persistence acknowledgements`() = runTest {
        server.start()
        listOf(
            """{"success":true,"code":200,"result":{"modelContract":"cvd-feature-vector-v1"}}""",
            """{"success":true,"code":200,"result":{"patientId":"patient-1","age":42}}""",
            """{"success":true,"code":200,"result":{"deviceId":"mrd-a1","status":"BOUND","persisted":true,"persistenceStage":"software_db"}}""",
            """{"success":true,"code":200,"result":{"planId":"plan-9","priorityIntervention":"步行"}}""",
            """{"success":true,"code":200,"result":{"interventionId":"plan-9","status":"completed","persisted":true,"persistenceStage":"software_db"}}""",
            """{"success":true,"code":200,"result":{"request_id":"agent-1","status":"ok","answer":"请保持规律作息","provider":"model-service"}}""",
        ).forEach { server.enqueue(MockResponse().setResponseCode(200).setBody(it)) }
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val config = assertIs<RemotePhmOutcome.Success<*>>(api.getConfig()).data
        assertEquals("cvd-feature-vector-v1", (config as com.rehealth.genie.network.dto.MobileConfigResponse).modelContract)
        assertRequest("/jeecg-boot/rehealth/mobile/config", "GET")

        assertIs<RemotePhmOutcome.Success<*>>(api.getProfile())
        assertRequest("/jeecg-boot/rehealth/mobile/profile", "GET")

        val bind = assertIs<RemotePhmOutcome.Success<*>>(
            api.bindDevice(DeviceBindRequestDto(deviceId = "mrd-a1", hardwareAddressHash = "hash")),
        ).data as com.rehealth.genie.network.dto.DeviceBindResponseDto
        assertTrue(bind.persisted)
        assertRequest("/jeecg-boot/rehealth/mobile/devices/bind", "POST")

        val intervention = assertIs<RemotePhmOutcome.Success<*>>(
            api.generateIntervention(InterventionGenerateRequestDto()),
        ).data as com.rehealth.genie.network.dto.InterventionPlanDto
        assertEquals("plan-9", intervention.normalizedPlanId)
        assertRequest("/jeecg-boot/rehealth/mobile/interventions/generate", "POST")

        val feedback = assertIs<RemotePhmOutcome.Success<*>>(
            api.submitInterventionFeedback("plan-9", InterventionFeedbackRequest("completed")),
        ).data as com.rehealth.genie.network.dto.InterventionFeedbackResponse
        assertTrue(feedback.persisted)
        assertRequest("/jeecg-boot/rehealth/mobile/interventions/plan-9/feedback", "POST")

        val agent = assertIs<RemotePhmOutcome.Success<*>>(
            api.sendHealthAgentMessage(
                HealthAgentMessageRequest(
                    requestId = "agent-1",
                    conversationId = "conversation-1",
                    clientMessageId = "message-1",
                    message = "如何改善睡眠？",
                    timeZone = "Asia/Shanghai",
                ),
            ),
        ).data as com.rehealth.genie.network.dto.HealthAgentResponse
        assertEquals("请保持规律作息", agent.answer)
        val agentRequest = assertRequest("/jeecg-boot/rehealth/mobile/agent/messages", "POST")
        assertTrue(agentRequest.body.readUtf8().contains("\"timeZone\":\"Asia/Shanghai\""))
    }

    @Test
    fun `reads the current insurance service contact or a null result`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"tenantId":1000,"projectName":"默认服务项目","employeeName":"李四","roleType":"PRIMARY","startTime":"2026-08-25T08:00:00"}}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val result = assertIs<RemotePhmOutcome.Success<*>>(api.getServiceContact())
        val contact = result.data as com.rehealth.genie.network.dto.InsuranceServiceContactDto

        assertEquals("李四", contact.employeeName)
        assertEquals("PRIMARY", contact.roleType)
        assertEquals("默认服务项目", contact.projectName)
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/assignments/current", "GET")
    }

    @Test
    fun `service contact tolerates a null result envelope without a service relationship`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true,"code":200,"result":null}"""))
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val result = assertIs<RemotePhmOutcome.Success<*>>(api.getServiceContact())

        assertEquals(null, result.data)
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/assignments/current", "GET")
    }

    @Test
    fun `lists bindable insurance policies for zero input binding`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":[{"tenantId":1000,"policyNo":"8850882026080003712","policyNoMasked":"尾号 3712","productName":"睿禾慢病管理医疗保险","defaultPlanId":"PLAN-CHRONIC-2026","hasPlan":true}]}""",
            ),
        )
        val api = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )

        val result = assertIs<RemotePhmOutcome.Success<*>>(api.getBindableInsurancePolicies())
        val policies = result.data as List<com.rehealth.genie.network.dto.InsuranceMobileBindablePolicyDto>

        assertEquals(1, policies.size)
        assertEquals("尾号 3712", policies[0].policyNoMasked)
        assertEquals("PLAN-CHRONIC-2026", policies[0].defaultPlanId)
        assertEquals(true, policies[0].hasPlan)
        assertRequest("/jeecg-boot/rehealth/mobile/insurance/plans/bindable-policies", "GET")
    }

    @Test
    fun `auth register wechat login and bind phone endpoints preserve routes`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(200).setBody(SUCCESS_ENVELOPE))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"token":"wx-tok","userInfo":{"id":"u-wx","username":"openid-1","phone":null}}}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(SUCCESS_ENVELOPE))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":true,"code":200,"result":{"userInfo":{"id":"u-wx","username":"openid-1","phone":"13800138000"}}}""",
            ),
        )
        val unauthApi = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
        )
        assertIs<RemotePhmOutcome.Success<*>>(
            unauthApi.register("13800138000", "123456", "13800138000", "pass1234"),
        )
        val regReq = server.takeRequest()
        assertEquals("/jeecg-boot/sys/user/register", regReq.path)
        assertEquals("POST", regReq.method)
        assertEquals(null, regReq.getHeader("X-Access-Token"))

        assertIs<RemotePhmOutcome.Success<*>>(
            unauthApi.wechatAppLogin(com.rehealth.genie.network.dto.WechatAppLoginRequest("wx-code")),
        )
        val wxReq = server.takeRequest()
        assertEquals("/jeecg-boot/rehealth/mobile/wechat/app-login", wxReq.path)
        assertEquals("POST", wxReq.method)

        val authApi = ReHealthMobileApi(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            apiToken = "synthetic-test-token",
        )
        assertIs<RemotePhmOutcome.Success<*>>(authApi.bindPhoneSms("13800138000"))
        assertRequest("/jeecg-boot/rehealth/mobile/account/bind-phone/sms", "POST")

        assertIs<RemotePhmOutcome.Success<*>>(authApi.bindPhone("13800138000", "123456"))
        assertRequest("/jeecg-boot/rehealth/mobile/account/bind-phone", "POST")
    }

    private fun assertRequest(expectedPath: String, expectedMethod: String): okhttp3.mockwebserver.RecordedRequest {
        val request = server.takeRequest()
        assertEquals(expectedPath, request.path)
        assertEquals(expectedMethod, request.method)
        assertEquals("synthetic-test-token", request.getHeader("X-Access-Token"))
        return request
    }

    private companion object {
        const val SUCCESS_ENVELOPE = """
            {"success":true,"code":200,"result":{}}
        """
        const val INTERVIEW_ENVELOPE = """
            {"success":true,"code":200,"result":{"answers":[],"generatedAt":1726000000000}}
        """
    }
}
