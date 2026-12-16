package com.rehealth.genie.ui

import com.rehealth.genie.network.ApiResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeAssistantDegradationTest {
    @Test
    fun `guest mode prompts use gentle guide with login action and no red error`() {
        val chatGuest = guestHealthChatState()
        assertNull(chatGuest.errorMessage)
        assertEquals(GUEST_HOME_ASSISTANT_GUIDE, chatGuest.noticeMessage)
        assertTrue(chatGuest.requiresLogin)

        val photoGuest = guestBehaviorPhotoState(BehaviorRecordUiState())
        assertNull(photoGuest.error)
        assertEquals(GUEST_HOME_ASSISTANT_GUIDE, photoGuest.message)
        assertTrue(photoGuest.requiresLogin)

        val notice = resolveHomeAssistantNotice(
            isLoggedIn = false,
            guestGuideVisible = true,
            chatState = HealthChatUiState(),
            behaviorState = BehaviorRecordUiState(),
            voiceMessage = null,
        )
        assertNotNull(notice)
        assertFalse(notice.isError)
        assertTrue(notice.showLoginAction)
        assertEquals(GUEST_HOME_ASSISTANT_GUIDE, notice.message)
    }

    @Test
    fun `network error and service unavailable map to gentle offline notice without error styling`() {
        val chatNetwork = healthChatSendOutcomeState(ApiResult.NetworkError("Connection refused"))
        assertNull(chatNetwork.errorMessage)
        assertEquals(CLOUD_ASSISTANT_OFFLINE_NOTICE, chatNetwork.noticeMessage)

        val chatUnavailable = healthChatSendOutcomeState(ApiResult.ServiceUnavailable("503"))
        assertNull(chatUnavailable.errorMessage)
        assertEquals(CLOUD_ASSISTANT_OFFLINE_NOTICE, chatUnavailable.noticeMessage)

        val refreshOffline = behaviorRefreshFailureState(
            BehaviorRecordUiState(isLoading = true),
            ApiResult.NetworkError("Connection refused"),
        )
        assertFalse(refreshOffline.isLoading)
        assertNull(refreshOffline.error)
        assertEquals(CLOUD_ASSISTANT_OFFLINE_NOTICE, refreshOffline.message)

        val photoOffline = behaviorPhotoFailureState(
            BehaviorRecordUiState(isUploading = true),
            ApiResult.ServiceUnavailable("503"),
        )
        assertFalse(photoOffline.isUploading)
        assertNull(photoOffline.error)
        assertEquals(CLOUD_ASSISTANT_OFFLINE_NOTICE, photoOffline.message)
    }

    @Test
    fun `true validation or auth errors keep warning state while duplicate offline notices collapse`() {
        val invalid = healthChatSendOutcomeState(ApiResult.InvalidRequest("问题过长"))
        assertEquals("问题过长", invalid.errorMessage)
        assertNull(invalid.noticeMessage)

        val mergedNotice = resolveHomeAssistantNotice(
            isLoggedIn = true,
            guestGuideVisible = false,
            chatState = invalid,
            behaviorState = BehaviorRecordUiState(message = CLOUD_ASSISTANT_OFFLINE_NOTICE),
            voiceMessage = null,
        )
        assertNotNull(mergedNotice)
        assertTrue(mergedNotice.isError)
        assertEquals("问题过长", mergedNotice.message)

        val singleOfflineNotice = resolveHomeAssistantNotice(
            isLoggedIn = true,
            guestGuideVisible = false,
            chatState = HealthChatUiState(noticeMessage = CLOUD_ASSISTANT_OFFLINE_NOTICE),
            behaviorState = BehaviorRecordUiState(message = CLOUD_ASSISTANT_OFFLINE_NOTICE),
            voiceMessage = null,
        )
        assertNotNull(singleOfflineNotice)
        assertFalse(singleOfflineNotice.isError)
        assertFalse(singleOfflineNotice.showLoginAction)
        assertEquals(CLOUD_ASSISTANT_OFFLINE_NOTICE, singleOfflineNotice.message)
    }
}
