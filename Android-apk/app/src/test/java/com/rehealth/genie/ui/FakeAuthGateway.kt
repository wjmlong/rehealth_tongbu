package com.rehealth.genie.ui

import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.BindPhoneResponse
import com.rehealth.genie.network.dto.LoginUserInfo
import com.rehealth.genie.network.dto.MobileLoginResponse
import com.rehealth.genie.wechat.WechatAuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

internal class FakeAuthGateway : AuthGateway {
    val wechatFlow = MutableSharedFlow<WechatAuthState>(extraBufferCapacity = 4)
    override val wechatAuthState: Flow<WechatAuthState> = wechatFlow

    var startWechatAuthCount = 0
    var logoutCount = 0

    var mobileLoginResult: ApiResult<MobileLoginResponse> =
        ApiResult.InvalidRequest("not stubbed")
    var wechatLoginResult: ApiResult<MobileLoginResponse> =
        ApiResult.InvalidRequest("not stubbed")
    var sendRegisterSmsResult: ApiResult<Unit> = ApiResult.Success(Unit)
    var registerResult: ApiResult<Unit> = ApiResult.Success(Unit)
    var bindPhoneSmsResult: ApiResult<Unit> = ApiResult.Success(Unit)
    var bindPhoneResult: ApiResult<BindPhoneResponse> = ApiResult.Success(BindPhoneResponse())

    data class CompletedSessionCall(
        val token: String,
        val userInfo: LoginUserInfo?,
        val usernameFallback: String,
        val phoneFallback: String?,
        val markOnboardingRequired: Boolean,
        val resolvedPhone: String?,
        val resolvedUsername: String,
    )

    val completedSessions = mutableListOf<CompletedSessionCall>()
    val updatedBoundPhones = mutableListOf<String>()

    override fun startWechatAuth() {
        startWechatAuthCount += 1
    }

    override suspend fun mobileLogin(username: String, password: String): ApiResult<MobileLoginResponse> =
        mobileLoginResult

    override suspend fun wechatLogin(code: String): ApiResult<MobileLoginResponse> =
        wechatLoginResult

    override suspend fun sendRegisterSms(phone: String): ApiResult<Unit> =
        sendRegisterSmsResult

    override suspend fun register(
        phone: String,
        smscode: String,
        username: String,
        password: String,
    ): ApiResult<Unit> = registerResult

    override suspend fun bindPhoneSms(phone: String): ApiResult<Unit> =
        bindPhoneSmsResult

    override suspend fun bindPhone(phone: String, smsCode: String): ApiResult<BindPhoneResponse> =
        bindPhoneResult

    override suspend fun completeLoginSession(
        token: String,
        userInfo: LoginUserInfo?,
        usernameFallback: String,
        phoneFallback: String?,
        markOnboardingRequired: Boolean,
    ) {
        val resolvedUsername = userInfo?.username?.takeIf(String::isNotBlank) ?: usernameFallback
        val resolvedPhone = userInfo?.phone?.takeIf(String::isNotBlank) ?: phoneFallback?.takeIf(String::isNotBlank)
        completedSessions += CompletedSessionCall(
            token = token,
            userInfo = userInfo,
            usernameFallback = usernameFallback,
            phoneFallback = phoneFallback,
            markOnboardingRequired = markOnboardingRequired,
            resolvedPhone = resolvedPhone,
            resolvedUsername = resolvedUsername,
        )
    }

    override fun updateBoundPhone(phone: String) {
        updatedBoundPhones += phone
    }

    override fun logout() {
        logoutCount += 1
    }
}
