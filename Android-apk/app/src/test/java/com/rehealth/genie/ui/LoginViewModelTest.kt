package com.rehealth.genie.ui

import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.LoginUserInfo
import com.rehealth.genie.network.dto.MobileLoginResponse
import com.rehealth.genie.wechat.WechatAuthState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `password login completes session with user phone`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway().apply {
            mobileLoginResult = ApiResult.Success(
                MobileLoginResponse(
                    token = "tok-1",
                    userInfo = LoginUserInfo(
                        id = "u-1",
                        username = "13800138000",
                        realname = "张三",
                        phone = "13800138000",
                    ),
                ),
            )
        }
        val vm = LoginViewModel(gateway)

        vm.login("13800138000", "secret123")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isLoggedIn)
        assertFalse(vm.uiState.value.requiresPhoneBinding)
        val completed = gateway.completedSessions.single()
        assertEquals("tok-1", completed.token)
        assertEquals("13800138000", completed.resolvedPhone)
        assertFalse(completed.markOnboardingRequired)
    }

    @Test
    fun `wechat login requires phone binding when user phone is blank`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway().apply {
            wechatLoginResult = ApiResult.Success(
                MobileLoginResponse(
                    token = "tok-wx",
                    userInfo = LoginUserInfo(
                        id = "u-wx",
                        username = "openid-1",
                        realname = "微信用户",
                        phone = "",
                    ),
                ),
            )
        }
        val vm = LoginViewModel(gateway)

        runCurrent()
        gateway.wechatFlow.tryEmit(WechatAuthState.Authorized("wx-code-1"))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isLoggedIn)
        assertTrue(vm.uiState.value.requiresPhoneBinding)
        assertEquals("tok-wx", gateway.completedSessions.single().token)
    }

    @Test
    fun `wechat login enters directly when phone is already bound`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway().apply {
            wechatLoginResult = ApiResult.Success(
                MobileLoginResponse(
                    token = "tok-wx-2",
                    userInfo = LoginUserInfo(
                        id = "u-wx-2",
                        username = "openid-2",
                        realname = "微信用户",
                        phone = "13900139000",
                    ),
                ),
            )
        }
        val vm = LoginViewModel(gateway)

        vm.wechatLogin("wx-code-2")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isLoggedIn)
        assertFalse(vm.uiState.value.requiresPhoneBinding)
        assertEquals("13900139000", gateway.completedSessions.single().resolvedPhone)
    }

    @Test
    fun `consumeNavigation and resetState clear login flags across logout and re-entry`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway().apply {
            wechatLoginResult = ApiResult.Success(
                MobileLoginResponse(
                    token = "tok-wx-3",
                    userInfo = LoginUserInfo(id = "u-wx-3", username = "openid-3", phone = null),
                ),
            )
        }
        val vm = LoginViewModel(gateway)

        vm.wechatLogin("wx-code-3")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isLoggedIn)
        assertTrue(vm.uiState.value.requiresPhoneBinding)

        vm.consumeNavigation()
        assertFalse(vm.uiState.value.isLoggedIn)
        assertFalse(vm.uiState.value.requiresPhoneBinding)

        gateway.wechatFlow.tryEmit(WechatAuthState.NotInstalled)
        runCurrent()
        assertEquals("未检测到微信客户端", vm.uiState.value.errorMessage)

        vm.resetState()
        assertEquals(LoginUiState(), vm.uiState.value)
    }
}
