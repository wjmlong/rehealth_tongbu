package com.rehealth.genie.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.data.guestWriteMutex
import kotlinx.coroutines.sync.withLock
import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.BindPhoneResponse
import com.rehealth.genie.network.dto.LoginUserInfo
import com.rehealth.genie.network.dto.MobileLoginResponse
import com.rehealth.genie.wechat.WechatAuthService
import com.rehealth.genie.wechat.WechatAuthState
import com.rehealth.genie.work.MeasurementSyncWorker
import com.rehealth.genie.work.TelemetryUploadWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val CHINA_MAINLAND_MOBILE_REGEX = Regex("^1[3-9]\\d{9}$")

internal fun isValidChinaMobile(phone: String): Boolean =
    CHINA_MAINLAND_MOBILE_REGEX.matches(phone)

internal interface AuthGateway {
    val wechatAuthState: Flow<WechatAuthState>
    fun startWechatAuth()
    suspend fun mobileLogin(username: String, password: String): ApiResult<MobileLoginResponse>
    suspend fun wechatLogin(code: String): ApiResult<MobileLoginResponse>
    suspend fun sendRegisterSms(phone: String): ApiResult<Unit>
    suspend fun register(phone: String, smscode: String, username: String, password: String): ApiResult<Unit>
    suspend fun bindPhoneSms(phone: String): ApiResult<Unit>
    suspend fun bindPhone(phone: String, smsCode: String): ApiResult<BindPhoneResponse>
    suspend fun completeLoginSession(
        token: String,
        userInfo: LoginUserInfo?,
        usernameFallback: String,
        phoneFallback: String? = null,
        markOnboardingRequired: Boolean = false,
    )
    fun updateBoundPhone(phone: String)
    fun logout()
}

internal class ReHealthAuthGateway(context: Context) : AuthGateway {
    private val appContext = context.applicationContext
    private val app = appContext as ReHealthApplication

    override val wechatAuthState: Flow<WechatAuthState>
        get() = WechatAuthService.authState

    override fun startWechatAuth() {
        WechatAuthService.startAuth(appContext)
    }

    override suspend fun mobileLogin(username: String, password: String): ApiResult<MobileLoginResponse> =
        app.authenticatedApiClient.mobileLogin(username, password)

    override suspend fun wechatLogin(code: String): ApiResult<MobileLoginResponse> =
        app.authenticatedApiClient.wechatLogin(code)

    override suspend fun sendRegisterSms(phone: String): ApiResult<Unit> =
        app.authenticatedApiClient.sendSms(phone)

    override suspend fun register(
        phone: String,
        smscode: String,
        username: String,
        password: String,
    ): ApiResult<Unit> = app.authenticatedApiClient.register(phone, smscode, username, password)

    override suspend fun bindPhoneSms(phone: String): ApiResult<Unit> =
        app.authenticatedApiClient.bindPhoneSms(phone)

    override suspend fun bindPhone(phone: String, smsCode: String): ApiResult<BindPhoneResponse> =
        app.authenticatedApiClient.bindPhone(phone, smsCode)

    override suspend fun completeLoginSession(
        token: String,
        userInfo: LoginUserInfo?,
        usernameFallback: String,
        phoneFallback: String?,
        markOnboardingRequired: Boolean,
    ) {
        val resolvedUsername = userInfo?.username?.takeIf(String::isNotBlank) ?: usernameFallback
        val resolvedPhone = userInfo?.phone?.takeIf(String::isNotBlank) ?: phoneFallback?.takeIf(String::isNotBlank)
        app.sessionStore.token = token
        app.sessionStore.userId = userInfo?.id
        app.sessionStore.username = resolvedUsername
        app.sessionStore.realname = userInfo?.realname
        app.sessionStore.phone = resolvedPhone
        app.authenticatedApiClient.onLoginSuccess(token)
        guestWriteMutex.withLock { app.database.guestTelemetryDao().prune(cutoff = null) }
        if (markOnboardingRequired) {
            app.onboardingStore.markRequired(app.sessionStore.userId, app.sessionStore.username)
        }
        // A fresh local conversation is created exactly once per successful login.
        // Remote history remains available and can be selected from the history UI.
        app.healthChatRepository.createConversation()
        app.syncRepository.resumeQueue()
        MeasurementSyncWorker.schedule(appContext)
        TelemetryUploadWorker.schedule(appContext, userInfo?.id)
        MeasurementSyncWorker.triggerImmediate(appContext)
    }

    override fun updateBoundPhone(phone: String) {
        app.sessionStore.phone = phone
    }

    override fun logout() {
        app.authenticatedApiClient.onLogout()
    }
}

data class LoginUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isLoggedIn: Boolean = false,
    /** 微信登录成功但账号未绑定手机号：导航到强制绑定手机页，不进入主页。 */
    val requiresPhoneBinding: Boolean = false,
    /** 微信授权状态机（拉起授权/取消/失败提示）。 */
    val wechatAuthState: WechatAuthState = WechatAuthState.Idle,
)

/**
 * D3 login ViewModel. Performs a real JeecgBoot login via [com.rehealth.genie.network.AuthenticatedApiClient]
 * (password via `mobileLogin`, WeChat via `wechatLogin`) and, on success, drives the D3 auth lifecycle:
 *  - persists the token + user info to [com.rehealth.genie.network.SessionStore]
 *  - notifies [com.rehealth.genie.network.AuthenticatedApiClient] so its auth interceptor
 *    picks up the new token
 *  - resumes the upload queue and schedules/triggers [MeasurementSyncWorker]
 *
 * 微信登录成功后若 `userInfo.phone` 为空，置 [LoginUiState.requiresPhoneBinding]，由登录页
 * 导航到强制绑定手机页；账号密码登录保持原有行为不变。
 */
class LoginViewModel internal constructor(
    private val gateway: AuthGateway,
) : ViewModel() {
    constructor(context: Context) : this(ReHealthAuthGateway(context))

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        // 微信授权回调驱动：Authorized(code) 直接发起 code 登录；取消静默、失败提示。
        viewModelScope.launch {
            gateway.wechatAuthState.collect { state ->
                when (state) {
                    is WechatAuthState.Authorized -> wechatLogin(state.code)
                    is WechatAuthState.NotInstalled ->
                        _uiState.value = _uiState.value.copy(
                            wechatAuthState = state,
                            errorMessage = "未检测到微信客户端",
                        )
                    is WechatAuthState.Failed ->
                        _uiState.value = _uiState.value.copy(
                            wechatAuthState = state,
                            errorMessage = "微信授权失败，请重试",
                        )
                    else -> _uiState.value = _uiState.value.copy(wechatAuthState = state)
                }
            }
        }
    }

    fun login(username: String, password: String) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = LoginUiState(isLoading = true)
            when (val result = gateway.mobileLogin(username, password)) {
                is ApiResult.Success -> {
                    val response = result.data
                    val token = response.token
                    if (token.isNullOrBlank()) {
                        _uiState.value = LoginUiState(errorMessage = "登录成功但未返回 token，请重试")
                        return@launch
                    }
                    gateway.completeLoginSession(
                        token = token,
                        userInfo = response.userInfo,
                        usernameFallback = username,
                    )
                    _uiState.value = LoginUiState(isLoggedIn = true)
                }
                is ApiResult.NetworkError -> {
                    _uiState.value = LoginUiState(errorMessage = "网络错误: ${result.message}")
                }
                is ApiResult.InvalidRequest -> {
                    _uiState.value = LoginUiState(errorMessage = "登录失败: ${result.message}")
                }
                is ApiResult.InvalidResponse -> {
                    _uiState.value = LoginUiState(errorMessage = "响应格式错误，请重试")
                }
                else -> {
                    _uiState.value = LoginUiState(errorMessage = "登录失败，请重试")
                }
            }
        }
    }

    /** 拉起微信授权（需微信客户端已安装、BuildConfig.WECHAT_APP_ID 已配置）。 */
    fun startWechatAuth() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
        gateway.startWechatAuth()
    }

    /** 用微信 SDK 返回的一次性 code 登录。成功后与账号密码登录共用同一登录后生命周期。 */
    fun wechatLogin(code: String) {
        if (code.isBlank() || _uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            when (val result = gateway.wechatLogin(code)) {
                is ApiResult.Success -> {
                    val response = result.data
                    val token = response.token
                    if (token.isNullOrBlank()) {
                        _uiState.value = LoginUiState(errorMessage = "登录成功但未返回 token，请重试")
                        return@launch
                    }
                    gateway.completeLoginSession(
                        token = token,
                        userInfo = response.userInfo,
                        usernameFallback = "",
                    )
                    if (response.userInfo?.phone.isNullOrBlank()) {
                        // 微信新建账号：强制绑定手机号后才进入主页
                        _uiState.value = LoginUiState(isLoggedIn = true, requiresPhoneBinding = true)
                    } else {
                        _uiState.value = LoginUiState(isLoggedIn = true)
                    }
                }
                is ApiResult.NetworkError -> {
                    _uiState.value = LoginUiState(errorMessage = "网络错误: ${result.message}")
                }
                is ApiResult.InvalidRequest -> {
                    _uiState.value = LoginUiState(errorMessage = "微信登录失败: ${result.message}")
                }
                is ApiResult.InvalidResponse -> {
                    _uiState.value = LoginUiState(errorMessage = "响应格式错误，请重试")
                }
                else -> {
                    _uiState.value = LoginUiState(errorMessage = "微信登录失败，请重试")
                }
            }
        }
    }

    /** 消费一次性的登录/绑定导航事件，避免 Activity 作用域 ViewModel 在退出重进后重复触发导航。 */
    fun consumeNavigation() {
        _uiState.value = _uiState.value.copy(
            isLoggedIn = false,
            requiresPhoneBinding = false,
        )
    }

    /** 页面离开或重新进入时重置页面瞬时状态。 */
    fun resetState() {
        _uiState.value = LoginUiState()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LoginViewModel(context) as T
        }
    }
}
