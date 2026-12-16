package com.rehealth.genie.network

import com.rehealth.genie.network.dto.InsuranceInviteRedeemRequestDto
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthenticatedApiClientInviteRedeemTest {
    private val server = MockWebServer()

    private class FakeSessionTokenStore(initialToken: String?) : SessionTokenStore {
        override var token: String? = initialToken
        override val isLoggedIn: Boolean
            get() = !token.isNullOrBlank()
        var clearCalls = 0
        override fun clear() {
            clearCalls += 1
            token = null
        }
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `redeemInsuranceInvite maps business error to InvalidRequest and clears session on 401`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":false,"code":500,"message":"邀请码已被使用"}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401))
        val session = FakeSessionTokenStore("active-token")
        val client = AuthenticatedApiClient(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            sessionStore = session,
        )

        val bizErr = assertIs<ApiResult.InvalidRequest>(
            client.redeemInsuranceInvite(InsuranceInviteRedeemRequestDto("INV-USED")),
        )
        assertEquals("邀请码已被使用", bizErr.message)
        assertEquals(AuthState.Authorized, client.authState)
        assertFalse(client.sessionExpired.value)
        assertEquals(0, session.clearCalls)

        assertIs<ApiResult.Unauthorized>(
            client.redeemInsuranceInvite(InsuranceInviteRedeemRequestDto("INV-RETRY")),
        )
        assertEquals(AuthState.Unauthorized, client.authState)
        assertTrue(client.sessionExpired.value)
        assertEquals(1, session.clearCalls)
        assertNull(session.token)
    }
}
