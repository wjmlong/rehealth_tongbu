package com.rehealth.genie.ui.components

import com.rehealth.genie.data.sync.QueueState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QueueStatusBannerTest {
    @Test
    fun `active queue with no pending or failed items is hidden`() {
        val presentation = queueBannerPresentation(QueueState.Active, pendingCount = 0, failedCount = 0)
        assertEquals(QueueBannerKind.HIDDEN, presentation.kind)
    }

    @Test
    fun `active queue surfaces dead letter items even when pending count is zero`() {
        val presentation = queueBannerPresentation(QueueState.Active, pendingCount = 0, failedCount = 2)
        assertEquals(QueueBannerKind.FAILED, presentation.kind)
        assertTrue(presentation.title.contains("2"))
        assertTrue(presentation.title.contains("同步失败"))
    }

    @Test
    fun `active queue surfaces dead letter together with pending count`() {
        val presentation = queueBannerPresentation(QueueState.Active, pendingCount = 3, failedCount = 1)
        assertEquals(QueueBannerKind.FAILED, presentation.kind)
        assertTrue(presentation.title.contains("1"))
        assertTrue(presentation.title.contains("3"))
    }

    @Test
    fun `active queue shows syncing when only pending items exist`() {
        val presentation = queueBannerPresentation(QueueState.Active, pendingCount = 4, failedCount = 0)
        assertEquals(QueueBannerKind.SYNCING, presentation.kind)
        assertTrue(presentation.title.contains("4"))
    }

    @Test
    fun `paused queue avoids zero item wording and reports nonzero pending plus failed`() {
        val emptyPaused = queueBannerPresentation(QueueState.Paused, pendingCount = 0, failedCount = 0)
        assertEquals(QueueBannerKind.PAUSED, emptyPaused.kind)
        assertFalse(emptyPaused.subtitle.orEmpty().contains("0 条"))

        val withItemsPaused = queueBannerPresentation(QueueState.Paused, pendingCount = 2, failedCount = 1)
        assertEquals(QueueBannerKind.PAUSED, withItemsPaused.kind)
        assertTrue(withItemsPaused.subtitle.orEmpty().contains("3 条"))
        assertNull(
            queueBannerPresentation(QueueState.Active, pendingCount = 1, failedCount = 0).subtitle,
        )
    }

    @Test
    fun `guest mode hides banner even when queue is paused or has counts`() {
        val pausedGuest = queueBannerPresentation(
            queueState = QueueState.Paused,
            pendingCount = 2,
            failedCount = 1,
            isLoggedIn = false,
        )
        assertEquals(QueueBannerKind.HIDDEN, pausedGuest.kind)
        assertFalse(pausedGuest.title.contains("会话已过期"))

        val activeGuest = queueBannerPresentation(
            queueState = QueueState.Active,
            pendingCount = 3,
            failedCount = 2,
            isLoggedIn = false,
        )
        assertEquals(QueueBannerKind.HIDDEN, activeGuest.kind)
    }
}
