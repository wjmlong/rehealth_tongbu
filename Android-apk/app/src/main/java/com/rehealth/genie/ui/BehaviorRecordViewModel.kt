package com.rehealth.genie.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.network.ApiResult
import com.rehealth.genie.network.dto.BehaviorRecordDto
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BehaviorRecordUiState(
    val date: LocalDate = LocalDate.now(),
    val confirmed: Boolean = false,
    val records: List<BehaviorRecordDto> = emptyList(),
    val isLoading: Boolean = false,
    val isUploading: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val requiresLogin: Boolean = false,
)

internal fun BehaviorRecordUiState.hasVisibleCard(today: LocalDate): Boolean =
    date == today && (records.isNotEmpty() || isUploading)

internal fun guestBehaviorPhotoState(current: BehaviorRecordUiState): BehaviorRecordUiState =
    current.copy(
        isUploading = false,
        message = GUEST_HOME_ASSISTANT_GUIDE,
        error = null,
        requiresLogin = true,
    )

internal fun behaviorPhotoFailureState(
    current: BehaviorRecordUiState,
    result: ApiResult<*>,
): BehaviorRecordUiState = when (result) {
    is ApiResult.Unauthorized -> current.copy(
        isUploading = false,
        message = null,
        error = "登录已失效，请重新登录",
        requiresLogin = true,
    )
    is ApiResult.Forbidden -> current.copy(
        isUploading = false,
        message = null,
        error = "当前账号无权保存这条记录",
        requiresLogin = false,
    )
    is ApiResult.InvalidRequest -> current.copy(
        isUploading = false,
        message = null,
        error = result.message.ifBlank { "照片分析失败，请稍后重试" },
        requiresLogin = false,
    )
    is ApiResult.InvalidResponse -> current.copy(
        isUploading = false,
        message = null,
        error = "照片分析失败，请稍后重试",
        requiresLogin = false,
    )
    is ApiResult.ServiceUnavailable -> current.copy(
        isUploading = false,
        message = CLOUD_ASSISTANT_OFFLINE_NOTICE,
        error = null,
        requiresLogin = false,
    )
    is ApiResult.NetworkError -> current.copy(
        isUploading = false,
        message = if (result.isTimeout) {
            "图片识别响应超时，可稍后重新拍摄；手表连接与本地记录均正常可用"
        } else {
            CLOUD_ASSISTANT_OFFLINE_NOTICE
        },
        error = null,
        requiresLogin = false,
    )
    is ApiResult.Success -> current.copy(isUploading = false)
}

internal fun behaviorRefreshFailureState(
    current: BehaviorRecordUiState,
    result: ApiResult<*>,
): BehaviorRecordUiState = when (result) {
    is ApiResult.Unauthorized -> current.copy(
        isLoading = false,
        message = null,
        error = "登录已失效",
        requiresLogin = true,
    )
    is ApiResult.Forbidden -> current.copy(
        isLoading = false,
        message = null,
        error = "当前账号无权读取今日行为",
        requiresLogin = false,
    )
    is ApiResult.ServiceUnavailable,
    is ApiResult.NetworkError,
    -> current.copy(
        isLoading = false,
        message = CLOUD_ASSISTANT_OFFLINE_NOTICE,
        error = null,
        requiresLogin = false,
    )
    is ApiResult.InvalidRequest,
    is ApiResult.InvalidResponse,
    -> current.copy(
        isLoading = false,
        message = null,
        error = "暂时无法读取今日行为记录",
        requiresLogin = false,
    )
    is ApiResult.Success -> current.copy(isLoading = false)
}

class BehaviorRecordViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ReHealthApplication
    private val owner = app.sessionStore.userId
    private var photoRevision = 0L
    private val repository = app.behaviorRecordRepository
    private val dietRepository = app.dietRecordRepository
    private val _state = MutableStateFlow(BehaviorRecordUiState())
    val state: StateFlow<BehaviorRecordUiState> = _state.asStateFlow()

    fun analyzePhoto(photoFile: File) {
        if (_state.value.isUploading) return
        if (!app.sessionStore.isLoggedIn) {
            _state.value = guestBehaviorPhotoState(_state.value)
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(
                isUploading = true,
                message = null,
                error = null,
                requiresLogin = false,
            )
            when (val result = repository.analyzeCameraPhoto(photoFile)) {
                is ApiResult.Success -> {
                    if (owner != app.sessionStore.userId) return@launch
                    photoRevision++
                    val records = listOf(result.data) + _state.value.records.filterNot { it.id == result.data.id }
                    if (result.data.category.equals("FOOD", ignoreCase = true)) {
                        runCatching { dietRepository.saveAnalyzedFood(result.data) }
                            .onSuccess { meal ->
                                _state.value = _state.value.copy(
                                    records = records,
                                    isUploading = false,
                                    message = if (meal != null) {
                                        "已识别并加入今日行为和餐食记录"
                                    } else {
                                        "已写入今日行为记录；营养信息不完整，请手动补录餐食"
                                    },
                                )
                            }
                            .onFailure {
                                _state.value = _state.value.copy(
                                    records = records,
                                    isUploading = false,
                                    error = "识别成功，但加入今日餐食记录失败，请手动补录",
                                )
                            }
                    } else {
                        _state.value = _state.value.copy(
                            records = records,
                            isUploading = false,
                            message = "已识别并写入今日行为记录",
                        )
                    }
                }
                else -> _state.value = behaviorPhotoFailureState(_state.value, result)
            }
        }
    }

    fun refreshToday() {
        if (!app.sessionStore.isLoggedIn) {
            _state.value = BehaviorRecordUiState()
            return
        }
        val today = LocalDate.now()
        if (owner != app.sessionStore.userId) return
        if (_state.value.date != today) _state.value = BehaviorRecordUiState(date = today)
        if (_state.value.isLoading) return
        val revision = photoRevision
        _state.value = _state.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val result = repository.today()
            if (_state.value.date != today) return@launch
            if (owner != app.sessionStore.userId) {
                _state.value = BehaviorRecordUiState()
                return@launch
            }
            when (result) {
                is ApiResult.Success -> {
                    val records = if (revision == photoRevision) result.data else
                        (_state.value.records + result.data).distinctBy { it.id }
                    _state.value = _state.value.copy(
                        records = records,
                        confirmed = true,
                        isLoading = false,
                        requiresLogin = false,
                    )
                    if (runCatching { dietRepository.restoreAnalyzedFoods(result.data, owner) }.isFailure) {
                        _state.value = _state.value.copy(error = "今日行为已加载，但餐食记录恢复失败，请稍后重试")
                    }
                }
                else -> _state.value = behaviorRefreshFailureState(_state.value, result)
            }
        }
    }

    fun clearNotice() {
        _state.value = _state.value.copy(message = null, error = null, requiresLogin = false)
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            BehaviorRecordViewModel(application) as T
    }
}
