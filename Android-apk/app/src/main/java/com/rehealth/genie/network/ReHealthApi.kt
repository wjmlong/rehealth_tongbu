package com.rehealth.genie.network

import com.rehealth.genie.network.dto.FeatureEvaluateRequest
import com.rehealth.genie.network.dto.HealthCheckResponse
import com.rehealth.genie.network.dto.HealthAgentMessageRequest
import com.rehealth.genie.network.dto.HealthAgentResponse
import com.rehealth.genie.network.dto.HealthAgentConversation
import com.rehealth.genie.network.dto.HealthInterviewSubmitRequestDto
import com.rehealth.genie.network.dto.InterventionFeedbackRequest
import com.rehealth.genie.network.dto.InterventionFeedbackResponse
import com.rehealth.genie.network.dto.InterventionPlanDto
import com.rehealth.genie.network.dto.IndividualAttributionRequestDto
import com.rehealth.genie.network.dto.IndividualAttributionResponseDto
import com.rehealth.genie.network.dto.MobileConfigResponse
import com.rehealth.genie.network.dto.MobileLoginRequest
import com.rehealth.genie.network.dto.MobileLoginResponse
import com.rehealth.genie.network.dto.WechatAppLoginRequest
import com.rehealth.genie.network.dto.BindPhoneSmsRequest
import com.rehealth.genie.network.dto.BindPhoneRequest
import com.rehealth.genie.network.dto.BindPhoneResponse
import com.rehealth.genie.network.dto.DeviceBindRequestDto
import com.rehealth.genie.network.dto.DeviceBindResponseDto
import com.rehealth.genie.network.dto.InterventionGenerateRequestDto
import com.rehealth.genie.network.dto.PatientProfileDto
import com.rehealth.genie.network.dto.RegisterRequest
import com.rehealth.genie.network.dto.RiskResultDto
import com.rehealth.genie.network.dto.RhiV2SeriesEvaluateRequestDto
import com.rehealth.genie.network.dto.RhiV2SeriesEvaluateResponseDto
import com.rehealth.genie.network.dto.SendSmsRequest
import com.rehealth.genie.network.dto.TelemetryBatchRequestDto
import com.rehealth.genie.network.dto.TelemetryBatchResponseDto
import com.rehealth.genie.network.dto.RhiDailySnapshotBatchDto
import com.rehealth.genie.network.dto.RhiDailySnapshotResponseDto
import com.rehealth.genie.network.dto.RdiDailySnapshotBatchDto
import com.rehealth.genie.network.dto.RdiDailySnapshotResponseDto
import com.rehealth.genie.network.dto.RhiManualHealthInputDto
import com.rehealth.genie.network.dto.RecentTelemetryResponseDto
import com.rehealth.genie.network.dto.ViomiBindRequestDto
import com.rehealth.genie.network.dto.ViomiBindResponseDto
import com.rehealth.genie.network.dto.ViomiSyncRequestDto
import com.rehealth.genie.network.dto.ViomiSyncResponseDto
import com.rehealth.genie.network.dto.ViomiMeasurementPlanRequestDto
import com.rehealth.genie.network.dto.ViomiMeasurementPlanResponseDto
import com.rehealth.genie.network.dto.BehaviorRecordDto
import com.rehealth.genie.network.dto.InsurancePlanBindRequestDto
import com.rehealth.genie.network.dto.InsuranceMobileBindablePolicyDto
import com.rehealth.genie.network.dto.InsurancePlanBindingDto
import com.rehealth.genie.network.dto.InsurancePlanFeedbackRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeResponseDto
import com.rehealth.genie.network.dto.InsuranceServiceContactDto
import com.rehealth.genie.network.dto.InsuranceScanRequestDto
import com.rehealth.genie.network.dto.InsuranceScanPreviewDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmRequestDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmResultDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemRequestDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemResponseDto
import com.rehealth.genie.network.dto.InstitutionCarePlanDto
import com.rehealth.genie.network.dto.InstitutionCarePlanFeedbackRequestDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.PUT
import retrofit2.http.Multipart
import retrofit2.http.Part

/**
 * E1 mobile API Retrofit interface. Only the D1-safe endpoints are declared.
 * Mobile endpoints are relative to the configured backend base URL (for example
 * `/jeecg-boot/`) so the deployment context is preserved.
 *
 * Telemetry upload targets the authenticated E2.1 durable hardware-ingest endpoint.
 */
interface ReHealthApi {
    @GET("rehealth/mobile/health")
    suspend fun getHealth(): Response<JeecgResult<HealthCheckResponse>>

    @GET("rehealth/mobile/config")
    suspend fun getConfig(): Response<JeecgResult<MobileConfigResponse>>

    @GET("rehealth/mobile/profile")
    suspend fun getProfile(): Response<JeecgResult<PatientProfileDto?>>

    @PUT("rehealth/mobile/profile")
    suspend fun updateProfile(
        @Body request: PatientProfileDto,
    ): Response<JeecgResult<PatientProfileDto>>

    @GET("rehealth/mobile/rhi/manual-inputs")
    suspend fun getRhiManualHealthInput(): Response<JeecgResult<RhiManualHealthInputDto?>>

    @PUT("rehealth/mobile/rhi/manual-inputs")
    suspend fun updateRhiManualHealthInput(
        @Body request: RhiManualHealthInputDto,
    ): Response<JeecgResult<RhiManualHealthInputDto>>

    @POST("rehealth/mobile/devices/bind")
    suspend fun bindDevice(
        @Body request: DeviceBindRequestDto,
    ): Response<JeecgResult<DeviceBindResponseDto>>

    @POST("rehealth/mobile/viomi/bind")
    suspend fun bindViomi(
        @Body request: ViomiBindRequestDto,
    ): Response<JeecgResult<ViomiBindResponseDto>>

    @POST("rehealth/mobile/viomi/sync")
    suspend fun syncViomi(
        @Body request: ViomiSyncRequestDto,
    ): Response<JeecgResult<ViomiSyncResponseDto>>

    @PUT("rehealth/mobile/viomi/measurement-plan")
    suspend fun saveViomiMeasurementPlan(
        @Body request: ViomiMeasurementPlanRequestDto,
    ): Response<JeecgResult<ViomiMeasurementPlanResponseDto>>

    @POST("rehealth/mobile/features/evaluate")
    suspend fun evaluateFeatures(@Body request: FeatureEvaluateRequest): Response<JeecgResult<RiskResultDto>>

@POST("rehealth/mobile/rhi/daily-snapshot")
    suspend fun uploadRhiSnapshot(
        @Body request: RhiDailySnapshotBatchDto,
    ): Response<JeecgResult<RhiDailySnapshotResponseDto>>

    @POST("rehealth/mobile/rdi/daily-snapshot")
    suspend fun uploadRdiSnapshot(
        @Body request: RdiDailySnapshotBatchDto,
    ): Response<JeecgResult<RdiDailySnapshotResponseDto>>

    @POST("rehealth/mobile/rhi/evaluate-series")
    suspend fun evaluateRhiSeries(
        @Body request: RhiV2SeriesEvaluateRequestDto,
    ): Response<JeecgResult<RhiV2SeriesEvaluateResponseDto>>

    @GET("rehealth/mobile/risk/latest")
    suspend fun getRiskLatest(): Response<JeecgResult<RiskResultDto?>>

    @GET("rehealth/mobile/interventions/today")
    suspend fun getInterventionsToday(): Response<JeecgResult<InterventionPlanDto?>>

    @POST("rehealth/mobile/interventions/generate")
    suspend fun generateIntervention(
        @Body request: InterventionGenerateRequestDto,
    ): Response<JeecgResult<InterventionPlanDto>>

    @POST("rehealth/mobile/interventions/{id}/feedback")
    suspend fun submitInterventionFeedback(
        @Path("id") interventionId: String,
        @Body request: InterventionFeedbackRequest,
    ): Response<JeecgResult<InterventionFeedbackResponse>>

    @POST("rehealth/mobile/insurance/plans/bind")
    suspend fun bindInsurancePlan(
        @Body request: InsurancePlanBindRequestDto,
    ): Response<JeecgResult<InsurancePlanBindingDto>>

    @GET("rehealth/mobile/insurance/plans/bindable-policies")
    suspend fun getBindableInsurancePolicies(): Response<JeecgResult<List<InsuranceMobileBindablePolicyDto>>>

    @GET("rehealth/mobile/insurance/plans/current")
    suspend fun getCurrentInsurancePlan(): Response<JeecgResult<InsurancePlanBindingDto?>>

    @GET("rehealth/mobile/insurance/assignments/current")
    suspend fun getServiceContact(): Response<JeecgResult<InsuranceServiceContactDto?>>

    @POST("rehealth/mobile/insurance/assignments/scan")
    suspend fun scanInsuranceAssignment(
        @Body request: InsuranceScanRequestDto,
    ): Response<JeecgResult<InsuranceScanPreviewDto>>

    @POST("rehealth/mobile/insurance/assignments/scan/{sessionId}/confirm")
    suspend fun confirmInsuranceScan(
        @Path("sessionId") sessionId: String,
        @Body request: InsuranceScanConfirmRequestDto,
    ): Response<JeecgResult<InsuranceScanConfirmResultDto>>

    @POST("rehealth/mobile/insurance/assignments/scan/{sessionId}/cancel")
    suspend fun cancelInsuranceScan(
        @Path("sessionId") sessionId: String,
    ): Response<JeecgResult<Boolean>>

    @POST("rehealth/mobile/insurance/assignments/redeem")
    suspend fun redeemInsuranceInvite(
        @Body request: InsuranceInviteRedeemRequestDto,
    ): Response<JeecgResult<InsuranceInviteRedeemResponseDto>>

    @GET("rehealth/mobile/insurance/plans/active")
    suspend fun getActiveInsurancePlans(): Response<JeecgResult<List<InsurancePlanBindingDto>>>

    @POST("rehealth/mobile/insurance/plans/{bindingId}/feedback")
    suspend fun submitInsurancePlanFeedback(
        @Path("bindingId") bindingId: String,
        @Body request: InsurancePlanFeedbackRequestDto,
    ): Response<JeecgResult<Map<String, Any>>>

    @POST("rehealth/mobile/insurance/plans/{bindingId}/revoke")
    suspend fun revokeInsurancePlan(
        @Path("bindingId") bindingId: String,
        @Body request: InsurancePlanRevokeRequestDto = InsurancePlanRevokeRequestDto(),
    ): Response<JeecgResult<InsurancePlanRevokeResponseDto>>

    @GET("rehealth/mobile/insurance/care-plans/current")
    suspend fun getCurrentInstitutionCarePlans(): Response<JeecgResult<List<InstitutionCarePlanDto>>>

    @POST("rehealth/mobile/insurance/care-plan-occurrences/{occurrenceId}/feedback")
    suspend fun submitInstitutionCarePlanFeedback(
        @Path("occurrenceId") occurrenceId: String,
        @Body request: InstitutionCarePlanFeedbackRequestDto,
    ): Response<JeecgResult<Map<String, Any>>>

    @POST("rehealth/mobile/measurements/batch")
    suspend fun uploadMeasurements(
        @Body request: TelemetryBatchRequestDto,
    ): Response<JeecgResult<TelemetryBatchResponseDto>>

    @GET("rehealth/mobile/measurements/recent")
    suspend fun getRecentTelemetry(
        @Query("limit") limit: Int,
    ): Response<JeecgResult<RecentTelemetryResponseDto>>

    @POST("rehealth/mobile/interviews")
    suspend fun submitHealthInterview(
        @Body request: HealthInterviewSubmitRequestDto,
    ): Response<JeecgResult<HealthInterviewSubmitRequestDto>>

    @GET("rehealth/mobile/interviews/latest")
    suspend fun getLatestHealthInterview(): Response<JeecgResult<HealthInterviewSubmitRequestDto?>>

    @POST("rehealth/mobile/attribution/events")
    suspend fun attributeIndividual(
        @Body request: IndividualAttributionRequestDto,
    ): Response<JeecgResult<IndividualAttributionResponseDto>>

    @POST("rehealth/mobile/agent/messages")
    suspend fun sendHealthAgentMessage(
        @Body request: HealthAgentMessageRequest,
    ): Response<JeecgResult<HealthAgentResponse>>

    @GET("rehealth/mobile/agent/conversations/latest")
    suspend fun getLatestHealthAgentConversation(
        @Query("limit") limit: Int = 100,
    ): Response<JeecgResult<HealthAgentConversation?>>

    @Multipart
    @POST("rehealth/mobile/behavior-records/analyze-photo")
    suspend fun analyzeBehaviorPhoto(
        @Part image: MultipartBody.Part,
        @Part("requestId") requestId: RequestBody,
        @Part("occurredAt") occurredAt: RequestBody,
    ): Response<JeecgResult<BehaviorRecordDto>>

    @GET("rehealth/mobile/behavior-records/today")
    suspend fun getTodayBehaviorRecords(
        @Query("date") date: String,
        @Query("zoneOffsetMinutes") zoneOffsetMinutes: Int,
    ): Response<JeecgResult<List<BehaviorRecordDto>>>

    /**
     * JeecgBoot system login. Lives under `/jeecg-boot` (not the `/rehealth/mobile`
     * prefix). The leading slash makes Retrofit resolve against the host root, so with
     * base `…/jeecg-boot/` this becomes `…/jeecg-boot/sys/mLogin`.
     */
    @POST("/jeecg-boot/sys/mLogin")
    suspend fun mobileLogin(
        @Body request: MobileLoginRequest,
    ): Response<JeecgResult<MobileLoginResponse>>

    /**
     * WeChat Open Platform mobile-app login. Public pre-auth route (`@IgnoreAuth`,
     * Shiro anon); the server exchanges the one-time SDK code via
     * `sns/oauth2/access_token` with its server-only AppSecret. Response shape is
     * identical to [mobileLogin].
     */
    @POST("/jeecg-boot/rehealth/mobile/wechat/app-login")
    suspend fun wechatAppLogin(
        @Body request: WechatAppLoginRequest,
    ): Response<JeecgResult<MobileLoginResponse>>

    /**
     * Send a bind-phone SMS through the authenticated registration-SMS infrastructure
     * (Redis cooldown/quota, dev-mode fixed code, production Dypnsapi).
     */
    @POST("rehealth/mobile/account/bind-phone/sms")
    suspend fun bindPhoneSms(
        @Body request: BindPhoneSmsRequest,
    ): Response<JeecgResult<*>>

    /**
     * Verify the SMS code and write `sys_user.phone` for the current account.
     * Rejects phones already owned by another account.
     */
    @POST("rehealth/mobile/account/bind-phone")
    suspend fun bindPhone(
        @Body request: BindPhoneRequest,
    ): Response<JeecgResult<BindPhoneResponse>>

    /**
     * Send a registration SMS through the public, rate-limited mobile route. Production code
     * generation/verification stays in Aliyun Dypnsapi; Redis holds only opaque session,
     * cooldown, quota, and lock state. No server-side shared secret is embedded in the APK.
     */
    @POST("/jeecg-boot/sys/registerSms")
    suspend fun sendSms(
        @Body request: SendSmsRequest,
    ): Response<JeecgResult<*>>

    /**
     * Public registration (no signature, no auth token). The backend validates the SMS code
     * with Aliyun Dypnsapi and creates the user only on `VerifyResult=PASS`. On success the app
     * auto-logs-in via `/sys/mLogin`.
     */
    @POST("/jeecg-boot/sys/user/register")
    suspend fun register(
        @Body request: RegisterRequest,
    ): Response<JeecgResult<*>>
}

/**
 * JeecgBoot envelope. `result` carries the typed payload. E1 dev returns `result: null`
 * for read endpoints that are still persistence-pending (risk/latest, interventions/today).
 */
data class JeecgResult<T>(
    val success: Boolean? = null,
    val code: Int? = null,
    val message: String? = null,
    val result: T? = null,
)
