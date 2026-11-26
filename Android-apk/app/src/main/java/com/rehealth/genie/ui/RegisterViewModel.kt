package com.rehealth.genie.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.network.ApiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RegisterUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isRegistered: Boolean = false,
)

/**
 * D3 registration ViewModel.
 *
 * Flow:
 *  1. [sendSmsCode] -> calls `/sys/registerSms` to deliver a 6-digit code.
 *     Starts a 60s resend countdown on success.
 *  2. [register] -> calls `/sys/user/register` with phone + smscode + password, then
 *     auto-logs-in via `/sys/mLogin` (username = phone, password) and reuses the
 *     unified login session lifecycle so the new user lands in onboarding with
 *     `sessionStore.phone` populated.
 */
class RegisterViewModel internal constructor(
    private val gateway: AuthGateway,
) : ViewModel() {
    constructor(context: Context) : this(ReHealthAuthGateway(context))

    private val _uiState = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    private val _codeCountdown = MutableStateFlow(0)
    val codeCountdown: StateFlow<Int> = _codeCountdown.asStateFlow()

    private var countdownJob: Job? = null

    fun isPhoneValid(phone: String): Boolean = isValidChinaMobile(phone)

    fun sendSmsCode(phone: String) {
        if (!isPhoneValid(phone) || _codeCountdown.value > 0 || _uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                errorMessage = null,
                infoMessage = null,
            )
            when (val result = gateway.sendRegisterSms(phone)) {
                is ApiResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        infoMessage = "验证码已发送",
                    )
                    startCountdown()
                }
                is ApiResult.InvalidRequest -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.message)
                }
                else -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = "获取验证码失败，请重试")
                }
            }
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        _codeCountdown.value = 60
        countdownJob = viewModelScope.launch {
            while (_codeCountdown.value > 0) {
                delay(1000)
                _codeCountdown.value -= 1
            }
        }
    }

    fun register(phone: String, smscode: String, password: String) {
        if (!isPhoneValid(phone) || smscode.length != 6 || password.length < 6 || _uiState.value.isLoading) {
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            when (val reg = gateway.register(phone, smscode, phone, password)) {
                is ApiResult.Success -> {
                    autoLoginAfterRegister(phone, password)
                }
                is ApiResult.InvalidRequest -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = "注册失败: ${reg.message}")
                }
                else -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = "注册失败，请重试")
                }
            }
        }
    }

    private suspend fun autoLoginAfterRegister(phone: String, password: String) {
        when (val login = gateway.mobileLogin(phone, password)) {
            is ApiResult.Success -> {
                val resp = login.data
                val token = resp.token
                if (token.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = "注册成功，但登录未返回 token，请手动登录",
                    )
                    return
                }
                gateway.completeLoginSession(
                    token = token,
                    userInfo = resp.userInfo,
                    usernameFallback = phone,
                    phoneFallback = phone,
                    markOnboardingRequired = true,
                )
                countdownJob?.cancel()
                _uiState.value = RegisterUiState(isRegistered = true)
            }
            is ApiResult.InvalidRequest -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "注册成功，但自动登录失败: ${login.message}，请手动登录",
                )
            }
            else -> {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = "注册成功，但自动登录失败，请手动登录",
                )
            }
        }
    }

    /** 消费注册成功事件并重置页面状态与倒计时，避免 Activity 作用域 ViewModel 在退出重进后残留状态。 */
    fun resetState() {
        countdownJob?.cancel()
        countdownJob = null
        _codeCountdown.value = 0
        _uiState.value = RegisterUiState()
    }

    override fun onCleared() {
        super.onCleared()
        countdownJob?.cancel()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RegisterViewModel(context) as T
        }
    }
}
