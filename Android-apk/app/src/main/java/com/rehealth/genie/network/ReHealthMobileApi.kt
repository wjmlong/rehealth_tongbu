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
import com.rehealth.genie.network.dto.InsurancePlanBindRequestDto
import com.rehealth.genie.network.dto.InsurancePlanBindingDto
import com.rehealth.genie.network.dto.InsuranceMobileBindablePolicyDto
import com.rehealth.genie.network.dto.InsuranceServiceContactDto
import com.rehealth.genie.network.dto.InsuranceScanRequestDto
import com.rehealth.genie.network.dto.InsuranceScanPreviewDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmRequestDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmResultDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemRequestDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemResponseDto
import com.rehealth.genie.network.dto.InsurancePlanFeedbackRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeResponseDto
import com.rehealth.genie.network.dto.InstitutionCarePlanDto
import com.rehealth.genie.network.dto.InstitutionCarePlanFeedbackRequestDto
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
import com.rehealth.genie.network.dto.BehaviorRecordDto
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
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Typed E1 mobile API client built on Retrofit/Moshi.
 *
 * Responsibilities:
 *  - Build the Retrofit instance with the configured [baseUrl], [httpClient], and auth token.
 *  - Unwrap the JeecgBoot `Result` envelope and surface typed payloads.
 *  - Translate HTTP/timeout/JSON errors into [RemotePhmError] for the PHM layer.
 *
 * Raw signal streaming remains outside this typed E2.1 measurement batch path.
 */
class ReHealthMobileApi(
    baseUrl: String,
    private val httpClient: OkHttpClient,
    private val apiToken: String? = null,
) {
    private val normalizedBaseUrl = BackendConfig.normalizeBaseUrl(baseUrl) + "/"

    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val authInterceptor = Interceptor { chain ->
        val request = chain.request()
        val token = apiToken?.takeIf { it.isNotBlank() }
        if (token != null && request.header("X-Access-Token") == null) {
            chain.proceed(request.newBuilder().header("X-Access-Token", token).build())
        } else {
            chain.proceed(request)
        }
    }

    private val authenticatedClient = httpClient.newBuilder().addInterceptor(authInterceptor).build()

    private val photoAnalysisClient = authenticatedClient.newBuilder()
        .writeTimeout(PHOTO_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(PHOTO_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(PHOTO_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    // Health chats and personalized plans both wait for model inference. Keep the longer
    // timeout scoped to those calls, separate from telemetry and other mobile APIs.
    private val healthAgentClient = authenticatedClient.newBuilder()
        .readTimeout(HEALTH_AGENT_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(HEALTH_AGENT_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val api: ReHealthApi = createApi(authenticatedClient)
    private val photoAnalysisApi: ReHealthApi = createApi(photoAnalysisClient)
    private val healthAgentApi: ReHealthApi = createApi(healthAgentClient)

    private fun createApi(client: OkHttpClient): ReHealthApi = Retrofit.Builder()
        .baseUrl(normalizedBaseUrl)
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi).asLenient())
        .build()
        .create(ReHealthApi::class.java)

    suspend fun getHealth(): RemotePhmOutcome<HealthCheckResponse> =
        unwrap { api.getHealth() }

    suspend fun getConfig(): RemotePhmOutcome<MobileConfigResponse> =
        unwrap { api.getConfig() }

    suspend fun getProfile(): RemotePhmOutcome<PatientProfileDto?> =
        unwrapNullable { api.getProfile() }

    suspend fun updateProfile(request: PatientProfileDto): RemotePhmOutcome<PatientProfileDto> =
        unwrap { api.updateProfile(request) }

    suspend fun getRhiManualHealthInput(): RemotePhmOutcome<RhiManualHealthInputDto?> =
        unwrapNullable { api.getRhiManualHealthInput() }

    suspend fun updateRhiManualHealthInput(
        request: RhiManualHealthInputDto,
    ): RemotePhmOutcome<RhiManualHealthInputDto> =
        unwrap { api.updateRhiManualHealthInput(request) }

    suspend fun bindDevice(request: DeviceBindRequestDto): RemotePhmOutcome<DeviceBindResponseDto> =
        unwrap { api.bindDevice(request) }

    suspend fun bindViomi(request: ViomiBindRequestDto): RemotePhmOutcome<ViomiBindResponseDto> =
        unwrap { api.bindViomi(request) }

    suspend fun syncViomi(request: ViomiSyncRequestDto): RemotePhmOutcome<ViomiSyncResponseDto> =
        unwrap { api.syncViomi(request) }

    suspend fun saveViomiMeasurementPlan(
        request: ViomiMeasurementPlanRequestDto,
    ): RemotePhmOutcome<ViomiMeasurementPlanResponseDto> = unwrap { api.saveViomiMeasurementPlan(request) }

    suspend fun evaluateFeatures(
        request: FeatureEvaluateRequest,
    ): RemotePhmOutcome<RiskResultDto> =
        unwrap { api.evaluateFeatures(request) }

suspend fun uploadRhiSnapshot(
        request: RhiDailySnapshotBatchDto,
    ): RemotePhmOutcome<RhiDailySnapshotResponseDto> =
        unwrap { api.uploadRhiSnapshot(request) }

    suspend fun uploadRdiSnapshot(
        request: RdiDailySnapshotBatchDto,
    ): RemotePhmOutcome<RdiDailySnapshotResponseDto> =
        unwrap { api.uploadRdiSnapshot(request) }

    suspend fun evaluateRhiSeries(
        request: RhiV2SeriesEvaluateRequestDto,
    ): RemotePhmOutcome<RhiV2SeriesEvaluateResponseDto> =
        unwrap { api.evaluateRhiSeries(request) }

    suspend fun getRiskLatest(): RemotePhmOutcome<RiskResultDto?> =
        unwrapNullable { api.getRiskLatest() }

    suspend fun getInterventionsToday(): RemotePhmOutcome<InterventionPlanDto?> =
        unwrapNullable { api.getInterventionsToday() }

    suspend fun generateIntervention(
        request: InterventionGenerateRequestDto,
    ): RemotePhmOutcome<InterventionPlanDto> =
        unwrap { healthAgentApi.generateIntervention(request) }

    suspend fun submitInterventionFeedback(
        interventionId: String,
        request: InterventionFeedbackRequest,
    ): RemotePhmOutcome<InterventionFeedbackResponse> =
        unwrap { api.submitInterventionFeedback(interventionId, request) }

    suspend fun bindInsurancePlan(
        request: InsurancePlanBindRequestDto,
    ): RemotePhmOutcome<InsurancePlanBindingDto> =
        unwrap { api.bindInsurancePlan(request) }

    suspend fun getBindableInsurancePolicies(): RemotePhmOutcome<List<InsuranceMobileBindablePolicyDto>> =
        unwrap { api.getBindableInsurancePolicies() }

    suspend fun getCurrentInsurancePlan(): RemotePhmOutcome<InsurancePlanBindingDto?> =
        unwrapNullable { api.getCurrentInsurancePlan() }

    suspend fun getServiceContact(): RemotePhmOutcome<InsuranceServiceContactDto?> =
        unwrapNullable { api.getServiceContact() }

    suspend fun scanInsuranceAssignment(
        request: InsuranceScanRequestDto,
    ): RemotePhmOutcome<InsuranceScanPreviewDto> =
        unwrap { api.scanInsuranceAssignment(request) }

    suspend fun confirmInsuranceScan(
        sessionId: String,
        request: InsuranceScanConfirmRequestDto,
    ): RemotePhmOutcome<InsuranceScanConfirmResultDto> =
        unwrap { api.confirmInsuranceScan(sessionId, request) }

    suspend fun cancelInsuranceScan(sessionId: String): RemotePhmOutcome<Boolean> =
        unwrap { api.cancelInsuranceScan(sessionId) }

    suspend fun redeemInsuranceInvite(
        request: InsuranceInviteRedeemRequestDto,
    ): RemotePhmOutcome<InsuranceInviteRedeemResponseDto> =
        unwrap { api.redeemInsuranceInvite(request) }

    suspend fun getActiveInsurancePlans(): RemotePhmOutcome<List<InsurancePlanBindingDto>> =
        unwrap { api.getActiveInsurancePlans() }

    suspend fun submitInsurancePlanFeedback(
        bindingId: String,
        request: InsurancePlanFeedbackRequestDto,
    ): RemotePhmOutcome<Map<String, Any>> =
        unwrap { api.submitInsurancePlanFeedback(bindingId, request) }

    suspend fun revokeInsurancePlan(
        bindingId: String,
        request: InsurancePlanRevokeRequestDto = InsurancePlanRevokeRequestDto(),
    ): RemotePhmOutcome<InsurancePlanRevokeResponseDto> =
        unwrap { api.revokeInsurancePlan(bindingId, request) }

    suspend fun getCurrentInstitutionCarePlans(): RemotePhmOutcome<List<InstitutionCarePlanDto>> =
        unwrap { api.getCurrentInstitutionCarePlans() }

    suspend fun submitInstitutionCarePlanFeedback(
        occurrenceId: String,
        request: InstitutionCarePlanFeedbackRequestDto,
    ): RemotePhmOutcome<Map<String, Any>> =
        unwrap { api.submitInstitutionCarePlanFeedback(occurrenceId, request) }

    suspend fun uploadMeasurements(
        request: TelemetryBatchRequestDto,
    ): RemotePhmOutcome<TelemetryBatchResponseDto> =
        unwrap { api.uploadMeasurements(request) }

    suspend fun getRecentTelemetry(
        limit: Int,
    ): RemotePhmOutcome<RecentTelemetryResponseDto> =
        unwrap { api.getRecentTelemetry(limit) }

    suspend fun submitHealthInterview(
        request: HealthInterviewSubmitRequestDto,
    ): RemotePhmOutcome<HealthInterviewSubmitRequestDto> =
        unwrap { api.submitHealthInterview(request) }

    suspend fun getLatestHealthInterview(): RemotePhmOutcome<HealthInterviewSubmitRequestDto?> =
        unwrapNullable { api.getLatestHealthInterview() }

    suspend fun attributeIndividual(
        request: IndividualAttributionRequestDto,
    ): RemotePhmOutcome<IndividualAttributionResponseDto> =
        unwrap { api.attributeIndividual(request) }

    suspend fun sendHealthAgentMessage(
        request: HealthAgentMessageRequest,
    ): RemotePhmOutcome<HealthAgentResponse> =
        unwrap { healthAgentApi.sendHealthAgentMessage(request) }

    suspend fun getLatestHealthAgentConversation(
        limit: Int = 100,
    ): RemotePhmOutcome<HealthAgentConversation?> =
        unwrapNullable { healthAgentApi.getLatestHealthAgentConversation(limit) }

    suspend fun analyzeBehaviorPhoto(
        image: ByteArray,
        contentType: String,
        fileName: String,
        requestId: String,
        occurredAt: Long,
    ): RemotePhmOutcome<BehaviorRecordDto> {
        val imagePart = MultipartBody.Part.createFormData(
            "image",
            fileName,
            image.toRequestBody(contentType.toMediaType()),
        )
        return unwrap {
            photoAnalysisApi.analyzeBehaviorPhoto(
                image = imagePart,
                requestId = requestId.toRequestBody("text/plain".toMediaType()),
                occurredAt = occurredAt.toString().toRequestBody("text/plain".toMediaType()),
            )
        }
    }

    suspend fun getTodayBehaviorRecords(
        date: String,
        zoneOffsetMinutes: Int,
    ): RemotePhmOutcome<List<BehaviorRecordDto>> =
        unwrap { api.getTodayBehaviorRecords(date, zoneOffsetMinutes) }

    /**
     * JeecgBoot system login. No auth token is attached (the auth interceptor only adds
     * `X-Access-Token` when a non-blank token is present). Maps the `JeecgResult`
     * envelope into [RemotePhmOutcome].
     */
    suspend fun mobileLogin(request: MobileLoginRequest): RemotePhmOutcome<MobileLoginResponse> =
        unwrap { api.mobileLogin(request) }

    /** WeChat Open Platform mobile-app login (pre-auth, same response shape as [mobileLogin]). */
    suspend fun wechatAppLogin(request: WechatAppLoginRequest): RemotePhmOutcome<MobileLoginResponse> =
        unwrap { api.wechatAppLogin(request) }

    /** Send a bind-phone SMS (authenticated). */
    suspend fun bindPhoneSms(phone: String): RemotePhmOutcome<Unit> =
        unwrapUnit { api.bindPhoneSms(BindPhoneSmsRequest(phone)) }

    /** Verify the SMS code and bind the phone to the current account (authenticated). */
    suspend fun bindPhone(phone: String, smsCode: String): RemotePhmOutcome<BindPhoneResponse> =
        unwrap { api.bindPhone(BindPhoneRequest(phone, smsCode)) }

    /** Send a registration SMS through the public, server-rate-limited Dypnsapi route. */
    suspend fun sendSms(mobile: String): RemotePhmOutcome<Unit> =
        unwrapUnit { api.sendSms(SendSmsRequest(mobile = mobile, smsmode = "1")) }

    /**
     * Register a new account. Public endpoint (no sign, no token). After this succeeds the
     * caller typically auto-logs-in via [mobileLogin].
     */
    suspend fun register(
        phone: String,
        smscode: String,
        username: String,
        password: String,
    ): RemotePhmOutcome<Unit> =
        unwrapUnit { api.register(RegisterRequest(phone, smscode, username, password)) }

    private companion object {
        const val PHOTO_WRITE_TIMEOUT_SECONDS = 45L
        const val PHOTO_READ_TIMEOUT_SECONDS = 100L
        const val PHOTO_CALL_TIMEOUT_SECONDS = 155L
        const val HEALTH_AGENT_READ_TIMEOUT_SECONDS = 90L
        const val HEALTH_AGENT_CALL_TIMEOUT_SECONDS = 100L
    }
}

/**
 * Either a typed payload or a typed error. The PHM layer pattern-matches on this to
 * decide retry/fallback behavior without leaking Retrofit/OkHttp exception types upward.
 */
sealed class RemotePhmOutcome<out T> {
    data class Success<T>(val data: T) : RemotePhmOutcome<T>()
    data class Failure(val error: RemotePhmError) : RemotePhmOutcome<Nothing>()
}

private suspend fun <T> unwrap(call: suspend () -> retrofit2.Response<JeecgResult<T>>): RemotePhmOutcome<T> =
    withContext(Dispatchers.IO) {
        val response = try {
            call()
        } catch (t: Throwable) {
            return@withContext RemotePhmOutcome.Failure(t.toRemotePhmError())
        }

        if (!response.isSuccessful) {
            return@withContext RemotePhmOutcome.Failure(
                RemotePhmError.HttpStatusError(
                    response.code(),
                    "HTTP ${response.code()} from backend.",
                ),
            )
        }

        val rawBody = response.raw().body
        if (rawBody == null || rawBody.contentLength() == 0L) {
            return@withContext RemotePhmOutcome.Failure(
                RemotePhmError.InvalidDto("Empty response body from backend."),
            )
        }

        val envelope = response.body() ?: return@withContext RemotePhmOutcome.Failure(
            RemotePhmError.InvalidDto("Empty response body from backend."),
        )

        if (envelope.success != true) {
            return@withContext RemotePhmOutcome.Failure(envelope.toRemotePhmError())
        }

        val payload = envelope.result
            ?: return@withContext RemotePhmOutcome.Failure(
                RemotePhmError.InvalidDto("Backend returned success but no result payload."),
            )
        RemotePhmOutcome.Success(payload)
    }

private suspend fun <T> unwrapNullable(call: suspend () -> retrofit2.Response<JeecgResult<T?>>): RemotePhmOutcome<T?> =
    withContext(Dispatchers.IO) {
        val response = try {
            call()
        } catch (t: Throwable) {
            return@withContext RemotePhmOutcome.Failure(t.toRemotePhmError())
        }

        if (!response.isSuccessful) {
            return@withContext RemotePhmOutcome.Failure(
                RemotePhmError.HttpStatusError(
                    response.code(),
                    "HTTP ${response.code()} from backend.",
                ),
            )
        }

        val rawBody = response.raw().body
        if (rawBody == null || rawBody.contentLength() == 0L) {
            return@withContext RemotePhmOutcome.Failure(
                RemotePhmError.InvalidDto("Empty response body from backend."),
            )
        }

        val envelope = response.body() ?: return@withContext RemotePhmOutcome.Failure(
            RemotePhmError.InvalidDto("Empty response body from backend."),
        )

        if (envelope.success != true) {
            return@withContext RemotePhmOutcome.Failure(envelope.toRemotePhmError())
        }

        // E1 returns null for risk/latest and interventions/today while persistence is pending.
        RemotePhmOutcome.Success(envelope.result)
    }

private suspend fun unwrapUnit(call: suspend () -> retrofit2.Response<JeecgResult<*>>): RemotePhmOutcome<Unit> =
    withContext(Dispatchers.IO) {
        val response = try {
            call()
        } catch (t: Throwable) {
            return@withContext RemotePhmOutcome.Failure(t.toRemotePhmError())
        }

        if (!response.isSuccessful) {
            return@withContext RemotePhmOutcome.Failure(
                RemotePhmError.HttpStatusError(response.code(), "HTTP ${response.code()} from backend."),
            )
        }

        val envelope = response.body() ?: return@withContext RemotePhmOutcome.Failure(
            RemotePhmError.InvalidDto("Empty response body from backend."),
        )

        if (envelope.success != true) {
            return@withContext RemotePhmOutcome.Failure(envelope.toRemotePhmError())
        }
        RemotePhmOutcome.Success(Unit)
    }

private fun JeecgResult<*>.toRemotePhmError(): RemotePhmError {
    val code = code
    val msg = message ?: "Backend returned an unsuccessful response."
    return when (code) {
        ReHealthErrorCodes.MODEL_SERVICE_UNAVAILABLE,
        ReHealthErrorCodes.MODEL_SERVICE_CONFIG_INVALID ->
            RemotePhmError.ModelServiceUnavailable(msg)
        ReHealthErrorCodes.MODEL_SERVICE_INVALID_RESPONSE ->
            RemotePhmError.InvalidDto("Backend received an invalid model-service response: $msg")
        ReHealthErrorCodes.MODEL_CONTRACT_VIOLATION ->
            RemotePhmError.MissingFeatureFields(emptyList(), "Model contract violation: $msg")
        else -> RemotePhmError.HttpStatusError(code ?: 0, msg)
    }
}
