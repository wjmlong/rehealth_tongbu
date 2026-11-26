package com.rehealth.genie.ui

import androidx.lifecycle.ViewModelStore
import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.BindPhoneResponse
import com.rehealth.genie.network.dto.LoginUserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BindPhoneViewModelTest {
    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `isPhoneValid enforces mainland china mobile regex`() {
        Dispatchers.setMain(StandardTestDispatcher())
        val vm = BindPhoneViewModel(FakeAuthGateway())
        assertTrue(vm.isPhoneValid("13900139000"))
        assertFalse(vm.isPhoneValid("12900139000"))
        assertFalse(vm.isPhoneValid("10900139000"))
    }

    @Test
    fun `sendCode sets countdown to 60 without overwrite race under unconfined dispatcher`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vm = BindPhoneViewModel(FakeAuthGateway())

        vm.sendCode("13800138000")

        assertEquals(60, vm.uiState.value.countdown)
        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.errorMessage)

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(59, vm.uiState.value.countdown)
    }

    @Test
    fun `onCleared cancels countdown coroutine cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vm = BindPhoneViewModel(FakeAuthGateway())
        val store = ViewModelStore()
        store.put("bindPhone", vm)

        vm.sendCode("13800138000")
        runCurrent()
        assertEquals(60, vm.uiState.value.countdown)

        store.clear()
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(60, vm.uiState.value.countdown)
    }

    @Test
    fun `bind updates bound phone and logout clears session`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val gateway = FakeAuthGateway().apply {
            bindPhoneResult = ApiResult.Success(
                BindPhoneResponse(
                    userInfo = LoginUserInfo(id = "u-wx", username = "openid-1", phone = "13800138000"),
                ),
            )
        }
        val vm = BindPhoneViewModel(gateway)

        vm.bind("13800138000", "123456")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.bound)
        assertEquals(listOf("13800138000"), gateway.updatedBoundPhones)

        vm.logout()
        assertTrue(vm.uiState.value.loggedOut)
        assertEquals(1, gateway.logoutCount)

        vm.resetState()
        assertEquals(BindPhoneUiState(), vm.uiState.value)
    }

    @Test
    fun `resetState cancels active countdown and clears bound flag for next account`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vm = BindPhoneViewModel(FakeAuthGateway())

        vm.sendCode("13800138000")
        runCurrent()
        assertEquals(60, vm.uiState.value.countdown)

        vm.resetState()
        assertEquals(BindPhoneUiState(), vm.uiState.value)

        advanceTimeBy(3000)
        runCurrent()
        assertEquals(0, vm.uiState.value.countdown)
    }
}
