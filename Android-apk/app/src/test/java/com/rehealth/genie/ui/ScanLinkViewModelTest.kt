package com.rehealth.genie.ui

import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.InsuranceInviteRedeemRequestDto
import com.rehealth.genie.network.dto.InsuranceInviteRedeemResponseDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmRequestDto
import com.rehealth.genie.network.dto.InsuranceScanConfirmResultDto
import com.rehealth.genie.network.dto.InsuranceScanEmployeeDto
import com.rehealth.genie.network.dto.InsuranceScanPreviewDto
import com.rehealth.genie.network.dto.InsuranceScanRequestDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class ScanLinkViewModelTest {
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
    fun `blank invite code shows validation error without calling API`() = runTest(dispatcher) {
        val gateway = FakeScanLinkGateway()
        val vm = ScanLinkViewModel(gateway)

        vm.open(ScanLinkUiState.Mode.INVITE_CODE)
        vm.updateInviteCode("   ")
        vm.redeemInvite()

        assertEquals(ScanLinkUiState.Mode.INVITE_CODE, vm.uiState.value.mode)
        assertEquals(ScanLinkUiState.Phase.INPUT, vm.uiState.value.phase)
        assertEquals("请输入机构发放的邀请码", vm.uiState.value.message)
        assertTrue(gateway.redeemRequests.isEmpty())
    }

    @Test
    fun `invite redeem success completes directly when no confirmation required`() = runTest(dispatcher) {
        val gateway = FakeScanLinkGateway(
            redeemResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(
                        InsuranceInviteRedeemResponseDto(
                            created = true,
                            alreadyServed = false,
                            requiresConfirmation = false,
                            employeeName = "王专员",
                            projectName = "慢病守护计划",
                        ),
                    ),
                ),
            ),
        )
        val vm = ScanLinkViewModel(gateway)

        vm.open(ScanLinkUiState.Mode.INVITE_CODE)
        vm.updateInviteCode("  INV-2026-XYZ  ")
        vm.redeemInvite()
        advanceUntilIdle()

        assertEquals(
            listOf(InsuranceInviteRedeemRequestDto(inviteCode = "INV-2026-XYZ", replaceExisting = false)),
            gateway.redeemRequests,
        )
        assertEquals(ScanLinkUiState.Phase.DONE, vm.uiState.value.phase)
        assertTrue(vm.uiState.value.done)
        assertEquals("已关联服务专员：王专员（慢病守护计划）", vm.uiState.value.message)
    }

    @Test
    fun `invite redeem prompts replacement confirmation and submits replaceExisting true`() = runTest(dispatcher) {
        val gateway = FakeScanLinkGateway(
            redeemResponses = ArrayDeque(
                listOf(
                    ApiResult.Success(
                        InsuranceInviteRedeemResponseDto(
                            created = false,
                            alreadyServed = false,
                            requiresConfirmation = true,
                            employeeName = "李专员",
                            projectName = "银发健康项目",
                            existingEmployeeName = "张专员",
                        ),
                    ),
                    ApiResult.Success(
                        InsuranceInviteRedeemResponseDto(
                            created = true,
                            alreadyServed = false,
                            requiresConfirmation = false,
                            employeeName = "李专员",
                            projectName = "银发健康项目",
                        ),
                    ),
                ),
            ),
        )
        val vm = ScanLinkViewModel(gateway)

        vm.open(ScanLinkUiState.Mode.INVITE_CODE)
        vm.updateInviteCode("INV-REPLACE-01")
        vm.redeemInvite()
        advanceUntilIdle()

        assertEquals(ScanLinkUiState.Phase.CONFIRM_REPLACE, vm.uiState.value.phase)
        assertFalse(vm.uiState.value.done)
        assertEquals(
            "您当前已有服务专员 张专员，是否确认更换为 李专员？",
            inviteReplaceConfirmationText(
                existingEmployeeName = vm.uiState.value.invitePendingConfirmation?.existingEmployeeName,
                newEmployeeName = vm.uiState.value.invitePendingConfirmation?.employeeName,
            ),
        )

        vm.confirmReplaceInvite()
        advanceUntilIdle()

        assertEquals(
            listOf(
                InsuranceInviteRedeemRequestDto(inviteCode = "INV-REPLACE-01", replaceExisting = false),
                InsuranceInviteRedeemRequestDto(inviteCode = "INV-REPLACE-01", replaceExisting = true),
            ),
            gateway.redeemRequests,
        )
        assertEquals(ScanLinkUiState.Phase.DONE, vm.uiState.value.phase)
        assertTrue(vm.uiState.value.done)
        assertEquals("已关联服务专员：李专员（银发健康项目）", vm.uiState.value.message)
    }

    @Test
    fun `invite redeem surfaces backend business error and preserves input on backToInput`() = runTest(dispatcher) {
        val gateway = FakeScanLinkGateway(
            redeemResponses = ArrayDeque(
                listOf(
                    ApiResult.InvalidRequest("邀请码已失效或已被使用"),
                ),
            ),
        )
        val vm = ScanLinkViewModel(gateway)

        vm.open(ScanLinkUiState.Mode.INVITE_CODE)
        vm.updateInviteCode("INV-EXPIRED")
        vm.redeemInvite()
        advanceUntilIdle()

        assertEquals(ScanLinkUiState.Phase.INPUT, vm.uiState.value.phase)
        assertFalse(vm.uiState.value.busy)
        assertEquals("邀请码已失效或已被使用", vm.uiState.value.message)

        vm.backToInput()
        assertEquals("INV-EXPIRED", vm.uiState.value.inviteCodeInput)
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun `employee code scan and confirm flow remains intact`() = runTest(dispatcher) {
        val gateway = FakeScanLinkGateway(
            scanResult = ApiResult.Success(
                InsuranceScanPreviewDto(
                    sessionId = "sess-1",
                    employee = InsuranceScanEmployeeDto(name = "陈专员", orgName = "睿禾保险"),
                ),
            ),
            confirmResult = ApiResult.Success(
                InsuranceScanConfirmResultDto(created = true, employeeName = "陈专员"),
            ),
        )
        val vm = ScanLinkViewModel(gateway)

        vm.updateCode(" emp12345 ")
        vm.scan()
        advanceUntilIdle()

        assertEquals(ScanLinkUiState.Phase.PREVIEW, vm.uiState.value.phase)
        assertEquals("EMP12345", vm.uiState.value.codeInput)

        vm.confirm()
        advanceUntilIdle()

        assertEquals(ScanLinkUiState.Phase.DONE, vm.uiState.value.phase)
        assertTrue(vm.uiState.value.done)
        assertEquals("已建立服务关系：陈专员", vm.uiState.value.message)
    }
}

private class FakeScanLinkGateway(
    private val scanResult: ApiResult<InsuranceScanPreviewDto> = ApiResult.InvalidResponse("unused"),
    private val confirmResult: ApiResult<InsuranceScanConfirmResultDto> = ApiResult.InvalidResponse("unused"),
    private val redeemResponses: ArrayDeque<ApiResult<InsuranceInviteRedeemResponseDto>> = ArrayDeque(),
) : ScanLinkGateway {
    val redeemRequests = mutableListOf<InsuranceInviteRedeemRequestDto>()

    override suspend fun scanInsuranceAssignment(
        request: InsuranceScanRequestDto,
    ): ApiResult<InsuranceScanPreviewDto> = scanResult

    override suspend fun confirmInsuranceScan(
        sessionId: String,
        request: InsuranceScanConfirmRequestDto,
    ): ApiResult<InsuranceScanConfirmResultDto> = confirmResult

    override suspend fun redeemInsuranceInvite(
        request: InsuranceInviteRedeemRequestDto,
    ): ApiResult<InsuranceInviteRedeemResponseDto> {
        redeemRequests += request
        return redeemResponses.removeFirstOrNull() ?: ApiResult.InvalidResponse("missing mock response")
    }
}
