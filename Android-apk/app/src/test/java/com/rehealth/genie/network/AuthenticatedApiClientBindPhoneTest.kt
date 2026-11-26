package com.rehealth.genie.network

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

class AuthenticatedApiClientBindPhoneTest {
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
    fun `bindPhoneSms clears session and returns Unauthorized on HTTP 401`() = runTest {
        server.start()
        server.enqueue(MockResponse().setResponseCode(401))
        val session = FakeSessionTokenStore("stale-token")
        val client = AuthenticatedApiClient(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            sessionStore = session,
        )

        val result = client.bindPhoneSms("13800138000")

        assertIs<ApiResult.Unauthorized>(result)
        assertEquals(AuthState.Unauthorized, client.authState)
        assertTrue(client.sessionExpired.value)
        assertEquals(1, session.clearCalls)
        assertNull(session.token)
    }

    @Test
    fun `bindPhone clears session on 401 and maps business error to InvalidRequest`() = runTest {
        server.start()
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success":false,"code":500,"message":"手机验证码错误"}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(401))
        val session = FakeSessionTokenStore("active-token")
        val client = AuthenticatedApiClient(
            baseUrl = server.url("/jeecg-boot/").toString(),
            httpClient = OkHttpClient(),
            sessionStore = session,
        )

        val bizErr = assertIs<ApiResult.InvalidRequest>(client.bindPhone("13800138000", "000000"))
        assertEquals("手机验证码错误", bizErr.message)
        assertEquals(AuthState.Authorized, client.authState)
        assertFalse(client.sessionExpired.value)
        assertEquals(0, session.clearCalls)

        assertIs<ApiResult.Unauthorized>(client.bindPhone("13800138000", "123456"))
        assertEquals(AuthState.Unauthorized, client.authState)
        assertTrue(client.sessionExpired.value)
        assertEquals(1, session.clearCalls)
    }
}
