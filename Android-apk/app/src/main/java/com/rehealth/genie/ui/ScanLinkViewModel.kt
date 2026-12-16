package com.rehealth.genie.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.InsuranceInviteRedeemRequestDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemResponseDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmRequestDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmResultDto
import com.rehealth.genie.network.dto.InsuranceScanPreviewDto
import com.rehealth.genie.network.dto.InsuranceScanRequestDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 专员关联流程状态：员工码扫码/输码，或一次性邀请码核销（含已有专员更换二次确认）。 */
data class ScanLinkUiState(
    val mode: Mode = Mode.EMPLOYEE_CODE,
    val phase: Phase = Phase.INPUT,
    val codeInput: String = "",
    val inviteCodeInput: String = "",
    val preview: InsuranceScanPreviewDto? = null,
    val invitePendingConfirmation: InsuranceInviteRedeemResponseDto? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val done: Boolean = false,
) {
    enum class Mode { EMPLOYEE_CODE, INVITE_CODE }
    enum class Phase { INPUT, PREVIEW, CONFIRM_REPLACE, DONE }
}

internal fun inviteReplaceConfirmationText(
    existingEmployeeName: String?,
    newEmployeeName: String?,
): String {
    val existing = existingEmployeeName?.takeIf(String::isNotBlank) ?: "现有专员"
    val target = newEmployeeName?.takeIf(String::isNotBlank) ?: "新服务专员"
    return "您当前已有服务专员 $existing，是否确认更换为 $target？"
}

internal interface ScanLinkGateway {
    suspend fun scanInsuranceAssignment(request: InsuranceScanRequestDto): ApiResult<InsuranceScanPreviewDto>

    suspend fun confirmInsuranceScan(
        sessionId: String,
        request: InsuranceScanConfirmRequestDto,
    ): ApiResult<InsuranceScanConfirmResultDto>

    suspend fun redeemInsuranceInvite(
        request: InsuranceInviteRedeemRequestDto,
    ): ApiResult<InsuranceInviteRedeemResponseDto>
}

private class ReHealthScanLinkGateway(context: Context) : ScanLinkGateway {
    private val app = context.applicationContext as ReHealthApplication

    override suspend fun scanInsuranceAssignment(
        request: InsuranceScanRequestDto,
    ): ApiResult<InsuranceScanPreviewDto> = app.authenticatedApiClient.scanInsuranceAssignment(request)

    override suspend fun confirmInsuranceScan(
        sessionId: String,
        request: InsuranceScanConfirmRequestDto,
    ): ApiResult<InsuranceScanConfirmResultDto> =
        app.authenticatedApiClient.confirmInsuranceScan(sessionId, request)

    override suspend fun redeemInsuranceInvite(
        request: InsuranceInviteRedeemRequestDto,
    ): ApiResult<InsuranceInviteRedeemResponseDto> =
        app.authenticatedApiClient.redeemInsuranceInvite(request)
}

/** 扫码关联（相机/手动员工码）与机构一次性邀请码核销。 */
class ScanLinkViewModel internal constructor(
    private val gateway: ScanLinkGateway,
) : ViewModel() {
    constructor(context: Context) : this(ReHealthScanLinkGateway(context))

    private val _uiState = MutableStateFlow(ScanLinkUiState())
    val uiState: StateFlow<ScanLinkUiState> = _uiState.asStateFlow()

    fun open(mode: ScanLinkUiState.Mode = ScanLinkUiState.Mode.EMPLOYEE_CODE) {
        _uiState.value = ScanLinkUiState(mode = mode)
    }

    fun selectMode(mode: ScanLinkUiState.Mode) {
        val current = _uiState.value
        if (current.busy || current.mode == mode) return
        _uiState.value = current.copy(
            mode = mode,
            phase = ScanLinkUiState.Phase.INPUT,
            preview = null,
            invitePendingConfirmation = null,
            message = null,
            done = false,
        )
    }

    fun updateCode(value: String) {
        val normalized = value.trim().uppercase().take(16)
        _uiState.value = _uiState.value.copy(codeInput = normalized, message = null)
    }

    fun updateInviteCode(value: String) {
        val normalized = value.trim().take(64)
        _uiState.value = _uiState.value.copy(inviteCodeInput = normalized, message = null)
    }

    fun scan() {
        val current = _uiState.value
        if (current.busy) return
        val code = current.codeInput
        if (code.length < 4) {
            _uiState.value = current.copy(message = "请输入 8 位员工码")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busy = true, message = null)
            when (val result = gateway.scanInsuranceAssignment(
                InsuranceScanRequestDto(employeeCode = code),
            )) {
                is ApiResult.Success -> _uiState.value = _uiState.value.copy(
                    busy = false,
                    phase = ScanLinkUiState.Phase.PREVIEW,
                    preview = result.data,
                )
                else -> _uiState.value = _uiState.value.copy(
                    busy = false,
                    message = failMessage(result, "扫码失败，请检查员工码是否有效"),
                )
            }
        }
    }

    fun confirm() {
        val current = _uiState.value
        if (current.busy) return
        val preview = current.preview ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busy = true, message = null)
            when (val result = gateway.confirmInsuranceScan(
                preview.sessionId,
                InsuranceScanConfirmRequestDto(replaceExisting = true),
            )) {
                is ApiResult.Success -> _uiState.value = ScanLinkUiState(
                    mode = ScanLinkUiState.Mode.EMPLOYEE_CODE,
                    phase = ScanLinkUiState.Phase.DONE,
                    done = true,
                    message = if (result.data.created) "已建立服务关系：${result.data.employeeName ?: "服务专员"}"
                    else if (result.data.alreadyServed) "该服务专员已在为您服务"
                    else "服务关系已更新",
                )
                else -> _uiState.value = _uiState.value.copy(
                    busy = false,
                    message = failMessage(result, "确认失败，请重试"),
                )
            }
        }
    }

    fun redeemInvite(replaceExisting: Boolean = false) {
        val current = _uiState.value
        if (current.busy) return
        val inviteCode = current.inviteCodeInput.trim()
        if (inviteCode.isBlank()) {
            _uiState.value = current.copy(message = "请输入机构发放的邀请码")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                mode = ScanLinkUiState.Mode.INVITE_CODE,
                busy = true,
                message = null,
            )
            when (
                val result = gateway.redeemInsuranceInvite(
                    InsuranceInviteRedeemRequestDto(
                        inviteCode = inviteCode,
                        replaceExisting = replaceExisting,
                    ),
                )
            ) {
                is ApiResult.Success -> {
                    val data = result.data
                    if (data.requiresConfirmation) {
                        _uiState.value = _uiState.value.copy(
                            mode = ScanLinkUiState.Mode.INVITE_CODE,
                            phase = ScanLinkUiState.Phase.CONFIRM_REPLACE,
                            invitePendingConfirmation = data,
                            busy = false,
                            message = null,
                            done = false,
                        )
                    } else {
                        val empName = data.employeeName?.takeIf(String::isNotBlank) ?: "服务专员"
                        val projectSuffix = data.projectName?.takeIf(String::isNotBlank)?.let { "（$it）" } ?: ""
                        _uiState.value = ScanLinkUiState(
                            mode = ScanLinkUiState.Mode.INVITE_CODE,
                            phase = ScanLinkUiState.Phase.DONE,
                            done = true,
                            message = when {
                                data.created -> "已关联服务专员：$empName$projectSuffix"
                                data.alreadyServed -> "该服务专员已在为您服务：$empName$projectSuffix"
                                else -> "服务关系已更新：$empName$projectSuffix"
                            },
                        )
                    }
                }
                else -> _uiState.value = _uiState.value.copy(
                    busy = false,
                    message = friendlyInviteFailMessage(result),
                )
            }
        }
    }

    fun confirmReplaceInvite() {
        redeemInvite(replaceExisting = true)
    }

    fun backToInput() {
        val current = _uiState.value
        _uiState.value = ScanLinkUiState(
            mode = current.mode,
            phase = ScanLinkUiState.Phase.INPUT,
            codeInput = current.codeInput,
            inviteCodeInput = current.inviteCodeInput,
        )
    }

    fun reset() {
        _uiState.value = ScanLinkUiState()
    }

    private fun messageOf(result: ApiResult<*>): String? = when (result) {
        is ApiResult.Unauthorized -> result.message
        is ApiResult.Forbidden -> result.message
        is ApiResult.InvalidRequest -> result.message
        is ApiResult.InvalidResponse -> result.message
        is ApiResult.ServiceUnavailable -> result.message
        is ApiResult.NetworkError -> result.message
        else -> null
    }

    private fun failMessage(result: ApiResult<*>, fallback: String): String =
        messageOf(result)?.takeIf { it.isNotBlank() && !it.startsWith("HTTP ") } ?: fallback

    private fun friendlyInviteFailMessage(result: ApiResult<*>): String = when (result) {
        is ApiResult.Unauthorized -> "登录已失效，请重新登录后再试"
        is ApiResult.Forbidden ->
            result.message.takeIf { it.isNotBlank() && !it.startsWith("HTTP ") }
                ?: "当前账号无权核销该邀请码"
        is ApiResult.InvalidRequest ->
            result.message.takeIf { it.isNotBlank() && !it.startsWith("HTTP ") }
                ?: "邀请码无效或已过期，请核对后重试"
        is ApiResult.ServiceUnavailable,
        is ApiResult.NetworkError,
        -> "网络异常，邀请码核销未完成，请检查网络后重试"
        else -> "邀请码核销失败，请稍后重试"
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ScanLinkViewModel(context) as T
    }
}
