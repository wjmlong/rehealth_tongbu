package com.rehealth.genie.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.data.HealthChatConversationEntity
import com.rehealth.genie.data.HealthChatMessageEntity
import com.rehealth.genie.network.ApiResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi

internal const val GUEST_HOME_ASSISTANT_GUIDE =
    "当前为游客本地模式，手表连接与体征记录可正常使用；登录后即可开启小禾灵问答与拍照记录"
internal const val CLOUD_ASSISTANT_OFFLINE_NOTICE =
    "云端健康助手暂时离线，手表连接、体征测量与本地健康数据均正常可用"

data class HealthChatUiState(
    val isLoading: Boolean = false,
    val noticeMessage: String? = null,
    val errorMessage: String? = null,
    val requiresLogin: Boolean = false,
)

internal fun guestHealthChatState(): HealthChatUiState = HealthChatUiState(
    noticeMessage = GUEST_HOME_ASSISTANT_GUIDE,
    requiresLogin = true,
)

internal fun healthChatSendOutcomeState(result: ApiResult<*>): HealthChatUiState = when (result) {
    is ApiResult.Success -> HealthChatUiState()
    is ApiResult.Unauthorized -> HealthChatUiState(errorMessage = result.message, requiresLogin = true)
    is ApiResult.Forbidden -> HealthChatUiState(errorMessage = result.message)
    is ApiResult.InvalidRequest -> HealthChatUiState(errorMessage = result.message)
    is ApiResult.InvalidResponse -> HealthChatUiState(errorMessage = "健康问答响应异常，请稍后重试")
    is ApiResult.ServiceUnavailable,
    is ApiResult.NetworkError,
    -> HealthChatUiState(noticeMessage = CLOUD_ASSISTANT_OFFLINE_NOTICE)
}

@OptIn(ExperimentalCoroutinesApi::class)
class HealthChatViewModel(
    private val application: ReHealthApplication,
) : ViewModel() {
    private val userId = MutableStateFlow(application.sessionStore.userId)
    private val mutableUiState = MutableStateFlow(HealthChatUiState())
    val uiState: StateFlow<HealthChatUiState> = mutableUiState.asStateFlow()
    val messages: StateFlow<List<HealthChatMessageEntity>> = userId
        .flatMapLatest { currentUser ->
            if (currentUser.isNullOrBlank()) flowOf(emptyList())
            else application.healthChatRepository.observeActiveConversation(currentUser)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val conversations: StateFlow<List<HealthChatConversationEntity>> = userId
        .flatMapLatest { currentUser ->
            if (currentUser.isNullOrBlank()) flowOf(emptyList())
            else application.healthChatRepository.observeConversations(currentUser)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val activeConversationId: StateFlow<String?> = userId
        .flatMapLatest { currentUser ->
            if (currentUser.isNullOrBlank()) flowOf(null)
            else application.healthChatRepository.observeActiveConversationId(currentUser)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        refresh()
    }

    fun refresh() {
        userId.value = application.sessionStore.userId
        if (!application.sessionStore.isLoggedIn || userId.value.isNullOrBlank()) {
            mutableUiState.value = HealthChatUiState(errorMessage = null)
            return
        }
        viewModelScope.launch {
            when (val result = application.healthChatRepository.refreshLatest()) {
                is ApiResult.Success -> Unit
                is ApiResult.Unauthorized -> mutableUiState.value = HealthChatUiState(errorMessage = result.message)
                else -> Unit // Local Room history remains available while offline.
            }
        }
    }

    fun send(text: String) {
        if (text.isBlank() || mutableUiState.value.isLoading) return
        if (!application.sessionStore.isLoggedIn) {
            mutableUiState.value = guestHealthChatState()
            return
        }
        viewModelScope.launch {
            mutableUiState.value = HealthChatUiState(isLoading = true)
            val result = application.healthChatRepository.send(text)
            mutableUiState.value = healthChatSendOutcomeState(result)
        }
    }

    fun clearError() {
        mutableUiState.value = mutableUiState.value.copy(
            noticeMessage = null,
            errorMessage = null,
            requiresLogin = false,
        )
    }

    fun newConversation() {
        viewModelScope.launch {
            application.healthChatRepository.createConversation()
        }
    }

    fun selectConversation(conversationId: String) {
        viewModelScope.launch {
            application.healthChatRepository.selectConversation(conversationId)
        }
    }

    fun deleteLocalConversation(conversationId: String) {
        viewModelScope.launch {
            application.healthChatRepository.deleteLocalConversation(conversationId)
        }
    }

    fun clearLocalConversations() {
        viewModelScope.launch {
            application.healthChatRepository.clearLocalConversations()
        }
    }

    class Factory(
        private val application: ReHealthApplication,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HealthChatViewModel(application) as T
    }
}
