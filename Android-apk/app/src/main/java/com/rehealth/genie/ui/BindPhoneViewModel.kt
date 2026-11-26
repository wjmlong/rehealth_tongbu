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

data class BindPhoneUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** 验证码 60s 冷却倒计时（0 表示可发送）。 */
    val countdown: Int = 0,
    val bound: Boolean = false,
    val loggedOut: Boolean = false,
)

/**
 * 微信新建账号的强制绑定手机页 ViewModel。
 *
 * 复用注册短信链路：发送走 /rehealth/mobile/account/bind-phone/sms（需登录），
 * 校验走 /rehealth/mobile/account/bind-phone，绑定成功后写 SessionStore.phone 并放行。
 */
class BindPhoneViewModel internal constructor(
    private val gateway: AuthGateway,
) : ViewModel() {
    constructor(context: Context) : this(ReHealthAuthGateway(context))

    private val _uiState = MutableStateFlow(BindPhoneUiState())
    val uiState: StateFlow<BindPhoneUiState> = _uiState.asStateFlow()
    private var countdownJob: Job? = null

    fun isPhoneValid(phone: String): Boolean = isValidChinaMobile(phone)

    fun sendCode(phone: String) {
        if (!isPhoneValid(phone) || _uiState.value.countdown > 0 || _uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            when (val result = gateway.bindPhoneSms(phone)) {
                is ApiResult.Success -> {
                    _uiState.value = BindPhoneUiState(countdown = 60)
                    startCountdown()
                }
                is ApiResult.InvalidRequest -> {
                    _uiState.value = BindPhoneUiState(errorMessage = result.message)
                }
                is ApiResult.Unauthorized -> {
                    _uiState.value = BindPhoneUiState(errorMessage = "登录已失效，请重新登录")
                }
                else -> {
                    _uiState.value = BindPhoneUiState(errorMessage = "网络错误，请稍后重试")
                }
            }
        }
    }

    fun bind(phone: String, smsCode: String) {
        if (!isPhoneValid(phone) || smsCode.length != 6 || _uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            when (val result = gateway.bindPhone(phone, smsCode)) {
                is ApiResult.Success -> {
                    val resolvedPhone = result.data.userInfo?.phone?.takeIf(String::isNotBlank) ?: phone
                    gateway.updateBoundPhone(resolvedPhone)
                    countdownJob?.cancel()
                    _uiState.value = BindPhoneUiState(bound = true)
                }
                is ApiResult.InvalidRequest -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.message)
                }
                is ApiResult.Unauthorized -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = "登录已失效，请重新登录")
                }
                else -> {
                    _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = "网络错误，请稍后重试")
                }
            }
        }
    }

    /** 退出登录：清理登录态，由页面回调导航回登录页。 */
    fun logout() {
        countdownJob?.cancel()
        gateway.logout()
        _uiState.value = BindPhoneUiState(loggedOut = true)
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (remaining in 59 downTo 0) {
                delay(1000)
                _uiState.value = _uiState.value.copy(countdown = remaining)
            }
        }
    }

    /** 消费一次性导航事件并重置倒计时/错误状态，避免同 Activity 下后续账号继承上一账号状态。 */
    fun resetState() {
        countdownJob?.cancel()
        countdownJob = null
        _uiState.value = BindPhoneUiState()
    }

    override fun onCleared() {
        super.onCleared()
        countdownJob?.cancel()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BindPhoneViewModel(context) as T
        }
    }
}
