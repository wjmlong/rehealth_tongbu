package com.rehealth.genie.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rehealth.genie.BuildConfig
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.simulationDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class AttributionHistoryRevision(
    val syncAt: Long?,
    val profileUpdatedAt: Long?,
    val risk: Double?,
    val confirmed: Boolean?,
)

/** Owned by the signed-in account and local day, across bottom-tab navigation. */
internal class AttributionHistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ReHealthApplication
    private val owner = app.sessionStore.userId
    private val mutableState = MutableStateFlow(AttributionRefreshState())
    val state = mutableState.asStateFlow()
    private var revision: AttributionHistoryRevision? = null
    private var request: Job? = null

    fun refresh(next: AttributionHistoryRevision) {
        if (next == revision) return
        revision = next
        load(manual = false)
    }

    fun retry() = load(manual = true)

    private fun load(manual: Boolean) {
        request?.cancel()
        request = viewModelScope.launch {
            val previous = mutableState.value.data
            val data = async(Dispatchers.IO) {
                runCatching {
                    val history = app.riskHistoryRepository.attributionHistory(limit = 90)
                    if (app.sessionStore.userId != owner) return@runCatching AttributionRemoteData(emptyList(), null)
                    val pias = when {
                        !app.sessionStore.isLoggedIn -> null
                        app.activeWearableStore.simulationDevice() != null ->
                            app.remotePhmService.attributeIndividual(history)
                        BuildConfig.DEBUG && BuildConfig.SEED_FAKE_HEALTH_DATA ->
                            runtimeAttributionPiasResult(app.piasAttributionCacheRepository, history.size)
                        else -> app.remotePhmService.attributeIndividual(emptyList())
                    }
                    AttributionRemoteData(history, pias)
                }
            }
            var shownAt: Long? = null
            val indicator = launch {
                delay(450)
                if (!data.isCompleted && (previous == null || manual)) {
                    shownAt = SystemClock.elapsedRealtime()
                    mutableState.value = AttributionRefreshState(
                        phase = if (previous == null) AttributionRefreshPhase.LOADING else AttributionRefreshPhase.REFRESHING,
                        data = previous,
                    )
                }
            }
            try {
                val result = data.await()
                indicator.cancel()
                // A completion queued immediately after the timer must not paint a one-frame banner.
                shownAt?.let { delay((450 - (SystemClock.elapsedRealtime() - it)).coerceAtLeast(0)) }
                val confirmed = result.getOrThrow()
                if (owner == app.sessionStore.userId) {
                    mutableState.value = AttributionRefreshState(phase = AttributionRefreshPhase.READY, data = confirmed)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (owner == app.sessionStore.userId) {
                    mutableState.value = AttributionRefreshState(
                        phase = AttributionRefreshPhase.ERROR, data = previous, errorMessage = e.message,
                    )
                }
            } finally {
                indicator.cancel()
            }
        }
    }
}
