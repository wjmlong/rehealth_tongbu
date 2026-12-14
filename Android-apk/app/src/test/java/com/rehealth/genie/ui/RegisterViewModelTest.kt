package com.rehealth.genie.ui

import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.LoginUserInfo
import com.rehealth.genie.network.dto.MobileLoginResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterViewModelTest {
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
    fun `isPhoneValid enforces mainland china mobile regex`() {
        val vm = RegisterViewModel(FakeAuthGateway())
        assertTrue(vm.isPhoneValid("13800138000"))
        assertTrue(vm.isPhoneValid("19912345678"))
        assertFalse(vm.isPhoneValid("10800138000"))
        assertFalse(vm.isPhoneValid("11800138000"))
        assertFalse(vm.isPhoneValid("12800138000"))
        assertFalse(vm.isPhoneValid("23800138000"))
        assertFalse(vm.isPhoneValid("1380013800"))
        assertFalse(vm.isPhoneValid("138001380001"))
        assertFalse(vm.isPhoneValid("1380013800a"))
    }

    @Test
    fun `register auto-login populates session phone fallback and onboarding`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway().apply {
            registerResult = ApiResult.Success(Unit)
            mobileLoginResult = ApiResult.Success(
                MobileLoginResponse(
                    token = "tok-new-user",
                    userInfo = LoginUserInfo(
                        id = "u-1",
                        username = "13800138000",
                        realname = "13800138000",
                        phone = null,
                    ),
                ),
            )
        }
        val vm = RegisterViewModel(gateway)

        vm.register("13800138000", "123456", "pass1234")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isRegistered)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(1, gateway.completedSessions.size)
        val completed = gateway.completedSessions.single()
        assertEquals("tok-new-user", completed.token)
        assertEquals("13800138000", completed.resolvedPhone)
        assertEquals("13800138000", completed.resolvedUsername)
        assertTrue(completed.markOnboardingRequired)
    }

    @Test
    fun `sendSmsCode starts 60s countdown and decrements cleanly`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway()
        val vm = RegisterViewModel(gateway)

        vm.sendSmsCode("13800138000")
        runCurrent()

        assertEquals(60, vm.codeCountdown.value)
        assertEquals("验证码已发送", vm.uiState.value.infoMessage)

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(59, vm.codeCountdown.value)
    }

    @Test
    fun `resetState clears registration flag messages and active countdown`() = runTest(dispatcher) {
        val gateway = FakeAuthGateway().apply {
            registerResult = ApiResult.Success(Unit)
            mobileLoginResult = ApiResult.Success(
                MobileLoginResponse(
                    token = "tok-reg",
                    userInfo = LoginUserInfo(id = "u-reg", username = "13800138000", phone = "13800138000"),
                ),
            )
        }
        val vm = RegisterViewModel(gateway)

        vm.sendSmsCode("13800138000")
        runCurrent()
        assertEquals(60, vm.codeCountdown.value)

        vm.register("13800138000", "123456", "pass1234")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isRegistered)

        vm.resetState()
        assertEquals(RegisterUiState(), vm.uiState.value)
        assertEquals(0, vm.codeCountdown.value)

        advanceTimeBy(2000)
        runCurrent()
        assertEquals(0, vm.codeCountdown.value)
    }
}
