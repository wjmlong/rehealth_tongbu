package com.rehealth.genie.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.InsuranceMobileBindablePolicyDto
import com.rehealth.genie.network.dto.InsurancePlanBindRequestDto
import com.rehealth.genie.network.dto.InsurancePlanBindingDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeResponseDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** 保险计划绑定卡片状态：零输入一键绑定与自主撤回授权。 */
data class InsurancePlanBindingUiState(
    val bindings: List<InsurancePlanBindingDto> = emptyList(),
    val candidates: List<InsuranceMobileBindablePolicyDto> = emptyList(),
    val loading: Boolean = false,
    val agreed: Boolean = false,
    val binding: Boolean = false,
    val revokingBindingId: String? = null,
    val message: String? = null,
    val isError: Boolean = false,
) {
    val isBusy: Boolean
        get() = binding || revokingBindingId != null
}

internal interface InsurancePlanBindingGateway {
    val isLoggedIn: Boolean
    val userId: String?

    suspend fun getActiveInsurancePlans(): ApiResult<List<InsurancePlanBindingDto>>

    suspend fun getBindableInsurancePolicies(): ApiResult<List<InsuranceMobileBindablePolicyDto>>

    suspend fun bindInsurancePlan(request: InsurancePlanBindRequestDto): ApiResult<InsurancePlanBindingDto>

    suspend fun revokeInsurancePlan(
        bindingId: String,
        request: InsurancePlanRevokeRequestDto,
    ): ApiResult<InsurancePlanRevokeResponseDto>

    suspend fun cancelPendingForRevokedBinding(
        bindingId: String,
        tenantId: Int,
        includeTenant: Boolean,
    ): Int
}

private class ReHealthInsurancePlanBindingGateway(context: Context) : InsurancePlanBindingGateway {
    private val app = context.applicationContext as ReHealthApplication

    override val isLoggedIn: Boolean
        get() = app.sessionStore.isLoggedIn

    override val userId: String?
        get() = app.sessionStore.userId

    override suspend fun getActiveInsurancePlans(): ApiResult<List<InsurancePlanBindingDto>> =
        app.authenticatedApiClient.getActiveInsurancePlans()

    override suspend fun getBindableInsurancePolicies(): ApiResult<List<InsuranceMobileBindablePolicyDto>> =
        app.authenticatedApiClient.getBindableInsurancePolicies()

    override suspend fun bindInsurancePlan(request: InsurancePlanBindRequestDto): ApiResult<InsurancePlanBindingDto> =
        app.authenticatedApiClient.bindInsurancePlan(request)

    override suspend fun revokeInsurancePlan(
        bindingId: String,
        request: InsurancePlanRevokeRequestDto,
    ): ApiResult<InsurancePlanRevokeResponseDto> =
        app.authenticatedApiClient.revokeInsurancePlan(bindingId, request)

    override suspend fun cancelPendingForRevokedBinding(
        bindingId: String,
        tenantId: Int,
        includeTenant: Boolean,
    ): Int = app.interventionFeedbackRepository.cancelPendingForRevokedBinding(
        bindingId = bindingId,
        tenantId = tenantId,
        includeTenant = includeTenant,
    )
}

/** 读取当前用户的保险计划绑定状态与可绑定保单，支持一键授权绑定与自主撤回授权。 */
class InsurancePlanBindingViewModel internal constructor(
    private val gateway: InsurancePlanBindingGateway,
) : ViewModel() {
    constructor(context: Context) : this(ReHealthInsurancePlanBindingGateway(context))

    private val _uiState = MutableStateFlow(InsurancePlanBindingUiState())
    val uiState: StateFlow<InsurancePlanBindingUiState> = _uiState.asStateFlow()
    private var loadedUserId: String? = null

    fun loadForCurrentUser() {
        val userId = gateway.userId
        if (!gateway.isLoggedIn || userId.isNullOrBlank()) {
            loadedUserId = null
            refresh()
            return
        }
        if (userId == loadedUserId) return
        loadedUserId = userId
        refresh()
    }

    fun refresh() {
        if (!gateway.isLoggedIn || gateway.userId.isNullOrBlank()) {
            _uiState.value = InsurancePlanBindingUiState(
                message = "登录后可查看并绑定机构健康计划",
                isError = false,
            )
            return
        }
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            reloadPlans(retainedSuccessMessage = null)
        }
    }

    fun setAgreed(agreed: Boolean) {
        _uiState.value = _uiState.value.copy(agreed = agreed)
    }

    /** 一键绑定：授权版本固定 v1.0，勾选同意后点选候选保单即完成。 */
    fun bindSelected(candidate: InsuranceMobileBindablePolicyDto) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(binding = true, message = null, isError = false)
            val request = InsurancePlanBindRequestDto(
                tenantId = candidate.tenantId.toString(),
                policyNo = candidate.policyNo,
                planId = null,
                consentVersion = "v1.0",
                evidenceRef = "app_consent_checkbox",
                sourceRecordId = "app-" + UUID.randomUUID(),
            )
            when (val result = gateway.bindInsurancePlan(request)) {
                is ApiResult.Success -> {
                    val successMsg = "已同意并加入健康管理计划"
                    _uiState.value = _uiState.value.copy(
                        binding = false,
                        message = successMsg,
                        isError = false,
                    )
                    reloadPlans(retainedSuccessMessage = successMsg)
                }
                is ApiResult.Unauthorized -> _uiState.value = _uiState.value.copy(
                    binding = false,
                    message = "登录已失效，请重新登录后再绑定",
                    isError = true,
                )
                is ApiResult.InvalidRequest -> _uiState.value = _uiState.value.copy(
                    binding = false,
                    message = friendlyError(result.message, "绑定失败，请稍后重试"),
                    isError = true,
                )
                else -> _uiState.value = _uiState.value.copy(
                    binding = false,
                    message = "绑定失败，请稍后重试",
                    isError = true,
                )
            }
        }
    }

    /** 自主撤回授权：调用服务端撤回接口，成功后立即中止该绑定/租户下待上传反馈并刷新计划状态。 */
    fun revokeSelected(target: InsurancePlanBindingDto, reason: String? = null) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                revokingBindingId = target.bindingId,
                message = null,
                isError = false,
            )
            when (val result = gateway.revokeInsurancePlan(
                target.bindingId,
                InsurancePlanRevokeRequestDto(reason = reason),
            )) {
                is ApiResult.Success -> {
                    val hasOtherBindingInTenant = _uiState.value.bindings.any {
                        it.bindingId != target.bindingId && it.tenantId == target.tenantId
                    }
                    val includeTenant = result.data.consentRevokedAt != null || !hasOtherBindingInTenant
                    gateway.cancelPendingForRevokedBinding(
                        bindingId = target.bindingId,
                        tenantId = target.tenantId,
                        includeTenant = includeTenant,
                    )
                    val remaining = _uiState.value.bindings.filterNot { it.bindingId == target.bindingId }
                    val successMsg = "已撤回健康数据授权，已停止向该保险机构共享数据"
                    _uiState.value = _uiState.value.copy(
                        bindings = remaining,
                        agreed = false,
                        revokingBindingId = null,
                        message = successMsg,
                        isError = false,
                    )
                    reloadPlans(retainedSuccessMessage = successMsg)
                }
                is ApiResult.Unauthorized -> _uiState.value = _uiState.value.copy(
                    revokingBindingId = null,
                    message = "登录已失效，请重新登录后再撤回授权",
                    isError = true,
                )
                is ApiResult.Forbidden -> _uiState.value = _uiState.value.copy(
                    revokingBindingId = null,
                    message = friendlyError(result.message, "无权撤回该授权，请刷新后重试"),
                    isError = true,
                )
                is ApiResult.InvalidRequest -> _uiState.value = _uiState.value.copy(
                    revokingBindingId = null,
                    message = friendlyError(result.message, "撤回授权失败，请刷新后重试"),
                    isError = true,
                )
                is ApiResult.ServiceUnavailable,
                is ApiResult.NetworkError,
                -> _uiState.value = _uiState.value.copy(
                    revokingBindingId = null,
                    message = "网络异常，撤回授权未完成，请检查网络后重试",
                    isError = true,
                )
                is ApiResult.InvalidResponse -> _uiState.value = _uiState.value.copy(
                    revokingBindingId = null,
                    message = "撤回授权失败，请稍后重试",
                    isError = true,
                )
            }
        }
    }

    private suspend fun reloadPlans(retainedSuccessMessage: String?) {
        _uiState.value = _uiState.value.copy(
            loading = true,
            message = retainedSuccessMessage,
            isError = false,
        )
        val plansResult = gateway.getActiveInsurancePlans()
        val candidatesResult = gateway.getBindableInsurancePolicies()
        val plans = (plansResult as? ApiResult.Success)?.data ?: _uiState.value.bindings
        val candidates = (candidatesResult as? ApiResult.Success)?.data ?: _uiState.value.candidates
        val fetchFailed = plansResult !is ApiResult.Success || candidatesResult !is ApiResult.Success
        val unauthorized = plansResult is ApiResult.Unauthorized || candidatesResult is ApiResult.Unauthorized
        _uiState.value = _uiState.value.copy(
            loading = false,
            bindings = plans,
            candidates = candidates,
            message = when {
                retainedSuccessMessage != null -> retainedSuccessMessage
                unauthorized -> "登录已失效，请重新登录后查看保险计划"
                fetchFailed -> "保险计划暂时无法加载，请检查网络后刷新"
                plans.isEmpty() && candidates.isEmpty() -> "未发现可绑定的保单，请联系您的保险机构"
                else -> null
            },
            isError = retainedSuccessMessage == null && fetchFailed,
        )
    }

    private fun friendlyError(raw: String, fallback: String): String =
        raw.takeIf { it.isNotBlank() && !it.startsWith("HTTP ") } ?: fallback

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            InsurancePlanBindingViewModel(context) as T
    }
}
