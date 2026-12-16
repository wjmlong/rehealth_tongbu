package com.rehealth.genie.data.sync

import com.rehealth.genie.network.AuthenticatedApiClient
import com.rehealth.genie.network.SessionTokenStore
import com.rehealth.genie.ui.institutionFeedbackSyncMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals

class InterventionFeedbackSyncPolicyTest {
    private val feedback = InterventionFeedbackEntity(
        id = "feedback-1",
        ownerUserId = "user-1",
        interventionId = "plan-1",
        occurrenceId = "occurrence-1",
        status = "completed",
        checkedAt = 1L,
        createdAt = 1L,
    )

    @Test
    fun `transient failure enters bounded retry state`() {
        val retried = feedback.nextFeedbackRetry("network", now = 1_000L)

        assertEquals("retry", retried.uploadStatus)
        assertEquals(1, retried.uploadAttempts)
        assertEquals(31_000L, retried.nextRetryAt)
    }

    @Test
    fun `retry exhaustion becomes terminal instead of syncing forever`() {
        val exhausted = feedback.copy(uploadAttempts = MAX_FEEDBACK_UPLOAD_ATTEMPTS - 1)
            .nextFeedbackRetry("network", now = 1_000L)

        assertEquals("dead_letter", exhausted.uploadStatus)
        assertEquals(MAX_FEEDBACK_UPLOAD_ATTEMPTS, exhausted.uploadAttempts)
    }

    @Test
    fun `presentation distinguishes synced retrying and failed feedback`() {
        assertEquals(
            "保险机构：完成状态已记录，已同步",
            institutionFeedbackSyncMessage("保险机构", "completed", "done"),
        )
        assertEquals(
            "保险机构：完成状态已记录，网络恢复后将自动重试",
            institutionFeedbackSyncMessage("保险机构", "completed", "retry"),
        )
        assertEquals(
            "保险机构：反馈已保存在本机，但同步失败，请检查登录状态后重试",
            institutionFeedbackSyncMessage("保险机构", "completed", "dead_letter"),
        )
    }

    @Test
    fun `revoking binding supersedes pending binding and tenant feedback and stops upload`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val dao = InMemoryFeedbackDao().apply {
                rows += InterventionFeedbackEntity(
                    id = "legacy-ins-1",
                    ownerUserId = "user-1",
                    interventionId = "PLAN-1",
                    bindingId = "binding-1",
                    tenantId = 1001,
                    planItemId = "item-1",
                    status = "completed",
                    checkedAt = 10L,
                    createdAt = 10L,
                    uploadStatus = "pending",
                )
                rows += InterventionFeedbackEntity(
                    id = "care-plan-occ-1",
                    ownerUserId = "user-1",
                    interventionId = "care-plan-1",
                    bindingId = null,
                    tenantId = 1001,
                    planItemId = "item-2",
                    occurrenceId = "occ-1",
                    status = "completed",
                    checkedAt = 20L,
                    createdAt = 20L,
                    uploadStatus = "retry",
                )
                rows += InterventionFeedbackEntity(
                    id = "other-tenant-1",
                    ownerUserId = "user-1",
                    interventionId = "PLAN-2",
                    bindingId = "binding-2",
                    tenantId = 1002,
                    planItemId = "item-3",
                    status = "completed",
                    checkedAt = 30L,
                    createdAt = 30L,
                    uploadStatus = "pending",
                )
                rows += InterventionFeedbackEntity(
                    id = "personal-1",
                    ownerUserId = "user-1",
                    interventionId = "personal-plan",
                    status = "completed",
                    checkedAt = 40L,
                    createdAt = 40L,
                    uploadStatus = "pending",
                )
            }
            val tokenStore = object : SessionTokenStore {
                override var token: String? = "token-1"
                override val isLoggedIn: Boolean = true
                override fun clear() {
                    token = null
                }
            }
            val apiClient = AuthenticatedApiClient(
                baseUrl = server.url("/jeecg-boot/").toString(),
                httpClient = OkHttpClient(),
                sessionStore = tokenStore,
            )
            val repo = InterventionFeedbackRepository(
                dao = dao,
                apiClient = apiClient,
                userIdProvider = { "user-1" },
            )

            val supersededCount = repo.cancelPendingForRevokedBinding(
                bindingId = "binding-1",
                tenantId = 1001,
                includeTenant = true,
            )

            assertEquals(2, supersededCount)
            assertEquals("superseded", dao.rows.first { it.id == "legacy-ins-1" }.uploadStatus)
            assertEquals("superseded", dao.rows.first { it.id == "care-plan-occ-1" }.uploadStatus)
            assertEquals("pending", dao.rows.first { it.id == "other-tenant-1" }.uploadStatus)
            assertEquals("pending", dao.rows.first { it.id == "personal-1" }.uploadStatus)
            assertEquals(listOf("other-tenant-1", "personal-1"), repo.getPendingUploads().map { it.id })

            val staleRow = dao.rows.first { it.id == "care-plan-occ-1" }.copy(uploadStatus = "retry")
            val uploaded = repo.uploadFeedback(staleRow)
            assertEquals("superseded", uploaded?.uploadStatus)
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}

private class InMemoryFeedbackDao : InterventionFeedbackDao {
    val rows = mutableListOf<InterventionFeedbackEntity>()

    override suspend fun insert(feedback: InterventionFeedbackEntity) {
        rows.removeAll { it.id == feedback.id }
        rows += feedback
    }

    override suspend fun update(feedback: InterventionFeedbackEntity) {
        val index = rows.indexOfFirst { it.id == feedback.id }
        if (index >= 0) rows[index] = feedback
    }

    override suspend fun pendingUploads(ownerUserId: String, now: Long): List<InterventionFeedbackEntity> =
        rows.filter {
            it.ownerUserId == ownerUserId &&
                it.uploadStatus in setOf("pending", "retry", "failed") &&
                it.nextRetryAt <= now
        }.sortedBy { it.createdAt }

    override fun observeFeedback(ownerUserId: String, feedbackId: String): Flow<InterventionFeedbackEntity?> =
        flowOf(rows.find { it.ownerUserId == ownerUserId && it.id == feedbackId })

    override suspend fun findById(ownerUserId: String, feedbackId: String): InterventionFeedbackEntity? =
        rows.find { it.ownerUserId == ownerUserId && it.id == feedbackId }

    override suspend fun getLatestForIntervention(ownerUserId: String, interventionId: String): InterventionFeedbackEntity? =
        rows.filter { it.ownerUserId == ownerUserId && it.interventionId == interventionId }
            .maxByOrNull { it.createdAt }

    override fun observePendingFeedback(ownerUserId: String): Flow<List<InterventionFeedbackEntity>> =
        flowOf(rows.filter { it.ownerUserId == ownerUserId && it.uploadStatus in setOf("pending", "retry", "failed", "dead_letter") })

    override suspend fun supersedeForOccurrence(ownerUserId: String, occurrenceId: String) {
        rows.replaceAll {
            if (it.ownerUserId == ownerUserId && it.occurrenceId == occurrenceId &&
                it.uploadStatus in setOf("pending", "retry", "failed", "dead_letter")
            ) {
                it.copy(uploadStatus = "superseded")
            } else {
                it
            }
        }
    }

    override suspend fun supersedeForBinding(ownerUserId: String, bindingId: String): Int {
        var count = 0
        rows.replaceAll {
            if (it.ownerUserId == ownerUserId && it.bindingId == bindingId &&
                it.uploadStatus in setOf("pending", "retry", "failed", "dead_letter")
            ) {
                count++
                it.copy(uploadStatus = "superseded")
            } else {
                it
            }
        }
        return count
    }

    override suspend fun supersedeForBindingOrTenant(ownerUserId: String, bindingId: String, tenantId: Int): Int {
        var count = 0
        rows.replaceAll {
            if (it.ownerUserId == ownerUserId && (it.bindingId == bindingId || it.tenantId == tenantId) &&
                it.uploadStatus in setOf("pending", "retry", "failed", "dead_letter")
            ) {
                count++
                it.copy(uploadStatus = "superseded")
            } else {
                it
            }
        }
        return count
    }

    override suspend fun supersedeDeadLettersForIntervention(ownerUserId: String, interventionId: String) = Unit

    override suspend fun completedFeedbackSince(ownerUserId: String, since: Long): List<InterventionFeedbackEntity> =
        rows.filter { it.ownerUserId == ownerUserId && it.checkedAt >= since }

    override suspend fun pruneDone(cutoffTimestamp: Long) = Unit

    override suspend fun pruneDeadLetters(cutoffTimestamp: Long) = Unit

    override suspend fun countPending(ownerUserId: String): Int =
        rows.count { it.ownerUserId == ownerUserId && it.uploadStatus in setOf("pending", "retry", "failed") }
}
