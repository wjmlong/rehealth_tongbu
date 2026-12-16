package com.rehealth.genie.ui

import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.InsuranceMobileBindablePolicyDto
import com.rehealth.genie.network.dto.InsurancePlanBindRequestDto
import com.rehealth.genie.network.dto.InsurancePlanBindingDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeRequestDto
import com.rehealth.genie.network.dto.InsurancePlanRevokeResponseDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
class InsurancePlanBindingViewModelTest {
    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `revokeSelected calls API cancels pending feedback refreshes plans and clears agreed`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val activeBinding = sampleBinding(bindingId = "binding-1", tenantId = 1001, policyNo = "POL-001")
        val candidate = sampleCandidate(tenantId = 1001, policyNo = "POL-001")
        val gateway = FakePlanBindingGateway(
            activePlansResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(listOf(activeBinding)),
                    ApiResult.Success(emptyList()),
                ),
            ),
            bindablePoliciesResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(listOf(candidate)),
                    ApiResult.Success(listOf(candidate)),
                ),
            ),
            revokeResult = ApiResult.Success(
                InsurancePlanRevokeResponseDto(
                    tenantId = 1001,
                    bindingId = "binding-1",
                    planId = "PLAN-1",
                    status = "unbound",
                    consentRevokedAt = "2026-12-16T10:00:00",
                    unboundAt = "2026-12-16T10:00:00",
                ),
            ),
        )
        val vm = InsurancePlanBindingViewModel(gateway)
        vm.loadForCurrentUser()
        advanceUntilIdle()
        vm.setAgreed(true)
        assertEquals(listOf(activeBinding), vm.uiState.value.bindings)

        vm.revokeSelected(activeBinding)
        advanceUntilIdle()

        assertEquals(listOf("binding-1"), gateway.revokedBindingIds)
        assertEquals(listOf(Triple("binding-1", 1001, true)), gateway.supersededCalls)
        assertTrue(vm.uiState.value.bindings.isEmpty())
        assertEquals(listOf(candidate), vm.uiState.value.candidates)
        assertFalse(vm.uiState.value.agreed)
        assertNull(vm.uiState.value.revokingBindingId)
        assertFalse(vm.uiState.value.isError)
        assertEquals("已撤回健康数据授权，已停止向该保险机构共享数据", vm.uiState.value.message)
    }

    @Test
    fun `revokeSelected prevents duplicate clicks while request is in flight`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val activeBinding = sampleBinding(bindingId = "binding-1", tenantId = 1001, policyNo = "POL-001")
        val gate = CompletableDeferred<ApiResult<InsurancePlanRevokeResponseDto>>()
        val gateway = FakePlanBindingGateway(
            activePlansResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(listOf(activeBinding)),
                    ApiResult.Success(emptyList()),
                ),
            ),
            bindablePoliciesResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(emptyList()),
                    ApiResult.Success(emptyList()),
                ),
            ),
            deferredRevoke = gate,
        )
        val vm = InsurancePlanBindingViewModel(gateway)
        vm.loadForCurrentUser()
        advanceUntilIdle()

        vm.revokeSelected(activeBinding)
        runCurrent()
        assertEquals("binding-1", vm.uiState.value.revokingBindingId)
        assertTrue(vm.uiState.value.isBusy)

        // Second click while in-flight is ignored.
        vm.revokeSelected(activeBinding)
        runCurrent()
        assertEquals(1, gateway.revokedBindingIds.size)

        gate.complete(
            ApiResult.Success(
                InsurancePlanRevokeResponseDto(
                    tenantId = 1001,
                    bindingId = "binding-1",
                    planId = "PLAN-1",
                    status = "unbound",
                    consentRevokedAt = "2026-12-16T10:00:00",
                    unboundAt = "2026-12-16T10:00:00",
                ),
            ),
        )
        advanceUntilIdle()
        assertNull(vm.uiState.value.revokingBindingId)
        assertTrue(vm.uiState.value.bindings.isEmpty())
    }

    @Test
    fun `revokeSelected preserves active binding and does not supersede feedback on network failure`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val activeBinding = sampleBinding(bindingId = "binding-1", tenantId = 1001, policyNo = "POL-001")
        val gateway = FakePlanBindingGateway(
            activePlansResponses = ArrayDeque(listOf(ApiResult.Success(listOf(activeBinding)))),
            bindablePoliciesResponses = ArrayDeque(listOf(ApiResult.Success(emptyList()))),
            revokeResult = ApiResult.NetworkError("timeout"),
        )
        val vm = InsurancePlanBindingViewModel(gateway)
        vm.loadForCurrentUser()
        advanceUntilIdle()

        vm.revokeSelected(activeBinding)
        advanceUntilIdle()

        assertEquals(listOf(activeBinding), vm.uiState.value.bindings)
        assertTrue(gateway.supersededCalls.isEmpty())
        assertNull(vm.uiState.value.revokingBindingId)
        assertTrue(vm.uiState.value.isError)
        assertEquals("网络异常，撤回授权未完成，请检查网络后重试", vm.uiState.value.message)
    }

    @Test
    fun `revokeSelected keeps tenant feedback alive when another binding in same tenant remains active`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val binding1 = sampleBinding(bindingId = "binding-1", tenantId = 1001, policyNo = "POL-001")
        val binding2 = sampleBinding(bindingId = "binding-2", tenantId = 1001, policyNo = "POL-002")
        val gateway = FakePlanBindingGateway(
            activePlansResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(listOf(binding1, binding2)),
                    ApiResult.Success(listOf(binding2)),
                ),
            ),
            bindablePoliciesResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(emptyList()),
                    ApiResult.Success(emptyList()),
                ),
            ),
            revokeResult = ApiResult.Success(
                InsurancePlanRevokeResponseDto(
                    tenantId = 1001,
                    bindingId = "binding-1",
                    planId = "PLAN-1",
                    status = "unbound",
                    consentRevokedAt = null,
                    unboundAt = "2026-12-16T10:00:00",
                ),
            ),
        )
        val vm = InsurancePlanBindingViewModel(gateway)
        vm.loadForCurrentUser()
        advanceUntilIdle()

        vm.revokeSelected(binding1)
        advanceUntilIdle()

        assertEquals(listOf(Triple("binding-1", 1001, false)), gateway.supersededCalls)
        assertEquals(listOf(binding2), vm.uiState.value.bindings)
    }

    private fun sampleBinding(bindingId: String, tenantId: Int, policyNo: String) = InsurancePlanBindingDto(
        tenantId = tenantId,
        bindingId = bindingId,
        subjectRef = "subject-1",
        policyId = "policy-$policyNo",
        policyNo = policyNo,
        planId = "PLAN-1",
        planName = "心血管风险改善计划",
        consentId = "consent-1",
        consentVersion = "v1.0",
        status = "active",
        boundAt = "2026-08-25T10:00:00",
    )

    private fun sampleCandidate(tenantId: Int, policyNo: String) = InsuranceMobileBindablePolicyDto(
        tenantId = tenantId,
        policyNo = policyNo,
        policyNoMasked = "尾号 0001",
        productName = "慢病健康险",
        defaultPlanId = "PLAN-1",
        planName = "心血管风险改善计划",
        hasPlan = true,
    )
}

private class FakePlanBindingGateway(
    private val activePlansResponses: ArrayDeque<ApiResult<List<InsurancePlanBindingDto>>>,
    private val bindablePoliciesResponses: ArrayDeque<ApiResult<List<InsuranceMobileBindablePolicyDto>>>,
    private val revokeResult: ApiResult<InsurancePlanRevokeResponseDto> = ApiResult.InvalidResponse("unset"),
    private val deferredRevoke: CompletableDeferred<ApiResult<InsurancePlanRevokeResponseDto>>? = null,
) : InsurancePlanBindingGateway {
    override var isLoggedIn: Boolean = true
    override var userId: String? = "app-user-1"

    val revokedBindingIds = mutableListOf<String>()
    val supersededCalls = mutableListOf<Triple<String, Int, Boolean>>()

    override suspend fun getActiveInsurancePlans(): ApiResult<List<InsurancePlanBindingDto>> =
        activePlansResponses.removeFirstOrNull() ?: ApiResult.Success(emptyList())

    override suspend fun getBindableInsurancePolicies(): ApiResult<List<InsuranceMobileBindablePolicyDto>> =
        bindablePoliciesResponses.removeFirstOrNull() ?: ApiResult.Success(emptyList())

    override suspend fun bindInsurancePlan(request: InsurancePlanBindRequestDto): ApiResult<InsurancePlanBindingDto> =
        ApiResult.InvalidResponse("unused")

    override suspend fun revokeInsurancePlan(
        bindingId: String,
        request: InsurancePlanRevokeRequestDto,
    ): ApiResult<InsurancePlanRevokeResponseDto> {
        revokedBindingIds += bindingId
        return deferredRevoke?.await() ?: revokeResult
    }

    override suspend fun cancelPendingForRevokedBinding(
        bindingId: String,
        tenantId: Int,
        includeTenant: Boolean,
    ): Int {
        supersededCalls += Triple(bindingId, tenantId, includeTenant)
        return 1
    }
}
