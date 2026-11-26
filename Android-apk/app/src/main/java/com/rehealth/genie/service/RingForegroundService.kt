package com.rehealth.genie.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.notification.RingNotificationChannels
import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.RingBackgroundCollectionPolicy
import com.rehealth.genie.ring.RingBackgroundCollectionSettings
import com.rehealth.genie.ring.RingBleGuards
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingRepository
import com.rehealth.genie.ring.provider.WearableVendor
import com.rehealth.genie.work.RingBackgroundRecoveryWorker
import com.rehealth.genie.work.TelemetryUploadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RingForegroundService : Service() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private var collectionJob: Job? = null
    private lateinit var repository: RingRepository

    override fun onCreate() {
        super.onCreate()
        repository = (application as ReHealthApplication).ringRepository
        RingNotificationChannels.ensure(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_STOP -> {
                stopCollection()
                return START_NOT_STICKY
            }
            ACTION_START -> startCollection(
                runImmediately = intent?.getBooleanExtra(EXTRA_RUN_IMMEDIATELY, true) ?: true,
            )
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        collectionJob?.cancel()
        serviceJob.cancel()
        super.onDestroy()
    }

    private fun currentUserId(): String? =
        (application as? ReHealthApplication)?.sessionStore?.userId

    private fun isNonBleBinding(): Boolean {
        val app = application as? ReHealthApplication ?: return false
        return isNonBleBinding(
            vendor = app.activeWearableStore.activeBinding.value.vendor,
            acquisitionMode = app.ringRepository.acquisitionMode,
        )
    }

    private fun startCollection(runImmediately: Boolean) {
        // startForeground() must run first: startForegroundService() arms a 5-second
        // system watchdog that kills the process if the service is stopped before it
        // enters the foreground state ("Bringing down service while still waiting
        // for start foreground").
        if (!moveToForeground("Preparing local ring collection")) {
            return
        }
        if (isNonBleBinding()) {
            Log.i(TAG, "stopping foreground service: active binding is non-BLE")
            stopForegroundAndSelf()
            return
        }
        RingBackgroundCollectionSettings.setActive(this, currentUserId(), true)
        RingBackgroundRecoveryWorker.schedule(this)
        TelemetryUploadWorker.schedule(this, currentUserId())
        if (collectionJob?.isActive == true) {
            return
        }
        collectionJob = serviceScope.launch {
            runCollectionLoop(runImmediately)
        }
    }

    private suspend fun runCollectionLoop(runImmediately: Boolean) {
        if (runImmediately) {
            RingBackgroundCollectionSettings.markAttempt(this, currentUserId(), 0L)
        }
        var lastCycleElapsedRealtime: Long? = null
        while (currentCoroutineContext().isActive &&
            RingBackgroundCollectionSettings.isActive(this, currentUserId())
        ) {
            if (isNonBleBinding()) {
                Log.i(TAG, "exiting collection loop: active binding is non-BLE")
                break
            }
            val now = System.currentTimeMillis()
            val nowElapsed = SystemClock.elapsedRealtime()
            val lastAttempt = RingBackgroundCollectionSettings.lastAttemptAt(this, currentUserId())
            val intervalMs = RingBackgroundCollectionSettings.measurementIntervalMinutes(
                this,
                currentUserId(),
            ) * 60_000L
            val decision = RingBackgroundCollectionPolicy.evaluateLoopDelay(
                nowMillis = now,
                lastAttemptAtMillis = lastAttempt,
                intervalMillis = intervalMs,
                lastCycleElapsedRealtimeMillis = lastCycleElapsedRealtime,
                nowElapsedRealtimeMillis = nowElapsed,
            )
            decision.resetAttemptToMillis?.let { resetAt ->
                RingBackgroundCollectionSettings.markAttempt(this, currentUserId(), resetAt)
            }
            if (decision.delayMillis > 0L) {
                updateNotification("Next local ring collection is scheduled")
                delay(decision.delayMillis)
                continue
            }
            updateNotification("Collecting ring data locally")
            val message = runLocalCollectionCycle()
            lastCycleElapsedRealtime = SystemClock.elapsedRealtime()
            val recordedNow = System.currentTimeMillis()
            if (recordedNow > 0L) {
                RingBackgroundCollectionSettings.markAttempt(this, currentUserId(), recordedNow)
            }
            updateNotification(message)
        }
        if (currentCoroutineContext().isActive) {
            stopForegroundAndSelf()
        }
    }

    private suspend fun runLocalCollectionCycle(): String {
        val app = application as ReHealthApplication
        val binding = app.activeWearableStore.activeBinding.value
        if (binding.vendor != WearableVendor.HBAND) {
            return "Active measurement paused: HBand binding required"
        }
        // The bound device must belong to the signed-in user; never collect from
        // another account's binding or without a signed-in owner.
        if (app.sessionStore.userId.isNullOrBlank() || !app.activeWearableStore.boundToCurrentUser()) {
            return "Ring collection paused: bound device is not owned by the active user"
        }
        if (!RingBleGuards.hasCollectionPermission(this)) {
            return "Ring collection paused: Bluetooth permission required"
        }
        if (!RingBleGuards.isBluetoothAvailable(this)) {
            return "Ring collection paused: Bluetooth is unsupported"
        }
        if (!RingBleGuards.isBluetoothEnabled(this)) {
            return "Ring collection paused: Bluetooth is off"
        }
        if (repository.connectionState.value == RingConnectionState.SYNCING) {
            return "Ring collection skipped: foreground collection in progress"
        }
        if (repository.connectionState.value != RingConnectionState.CONNECTED && !repository.autoConnect()) {
            return "Ring collection paused: bound device is unavailable"
        }
        val now = System.currentTimeMillis()
        val userId = currentUserId()
        val lastSpo2At = RingBackgroundCollectionSettings.lastBloodOxygenAt(this, userId)
            ?.takeUnless { now > 0L && now < it }
        val lastBpAt = RingBackgroundCollectionSettings.lastBloodPressureAt(this, userId)
            ?.takeUnless { now > 0L && now < it }
        val scheduledMetrics = buildList {
            add(RingMetricType.HEART_RATE)
            if (RingBackgroundCollectionPolicy.shouldMeasureBloodOxygen(now, lastSpo2At)) {
                add(RingMetricType.BLOOD_OXYGEN)
            }
            if (RingBackgroundCollectionPolicy.shouldMeasureBloodPressure(now, lastBpAt)) {
                add(RingMetricType.BLOOD_PRESSURE)
            }
        }.filter { it in repository.manuallyMeasurableMetrics }
        return runCatching {
            val failures = mutableListOf<Throwable>()
            val results = scheduledMetrics.mapNotNull { metric ->
                runCatching { repository.measure(metric) }
                    .fold(
                        onSuccess = { metric to it },
                        onFailure = { error ->
                            if (error is CancellationException && error !is TimeoutCancellationException) {
                                throw error
                            }
                            failures += error
                            Log.w(TAG, "scheduled metric failed: ${metric.name}", error)
                            null
                        },
                    )
            }
            if (results.isEmpty() && failures.isNotEmpty()) throw failures.first()
            val recordsWritten = results.sumOf { it.second.recordsWritten }
            val completedAt = results.maxOfOrNull { it.second.completedAt } ?: System.currentTimeMillis()
            if (results.any { (metric, result) ->
                    metric == RingMetricType.BLOOD_PRESSURE && result.recordsWritten > 0
                }
            ) {
                RingBackgroundCollectionSettings.markBloodPressureSuccess(this, currentUserId(), completedAt)
            }
            if (results.any { (metric, result) ->
                    metric == RingMetricType.BLOOD_OXYGEN && result.recordsWritten > 0
                }
            ) {
                RingBackgroundCollectionSettings.markBloodOxygenSuccess(this, currentUserId(), completedAt)
            }
            ScheduledCollectionOutcome(recordsWritten, completedAt, scheduledMetrics.size, failures.size)
        }
            .fold(
                onSuccess = { outcome ->
                    val recordsWritten = outcome.recordsWritten
                    val completedAt = outcome.completedAt
                    if (recordsWritten > 0) {
                        RingBackgroundCollectionSettings.markSuccess(this, currentUserId(), completedAt)
                        val device = repository.connectedDevice.value
                            ?: binding.address?.let { address ->
                                com.rehealth.genie.ring.RingDevice(address, binding.deviceName, null)
                            }
                        if (device != null) {
                            app.ringCloudRepository.enqueueLatestTelemetry(
                                device = device,
                                collectedAt = completedAt,
                                trigger = "scheduled_active_measurement",
                                triggerUpload = false,
                            ).onFailure { error ->
                                Log.w(TAG, "unable to enqueue scheduled telemetry", error)
                            }
                        }
                        "Saved $recordsWritten records (${outcome.attemptedMetrics - outcome.failedMetrics}/${outcome.attemptedMetrics} measurements)"
                    } else {
                        "Active measurement finished: no new local records"
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException && error !is TimeoutCancellationException) {
                        throw error
                    }
                    Log.w(TAG, "background ring collection failed", error)
                    "Ring collection will retry later"
                },
            )
    }

    private fun stopCollection() {
        RingBackgroundCollectionSettings.setActive(this, currentUserId(), false)
        RingBackgroundRecoveryWorker.cancel(this)
        collectionJob?.cancel()
        collectionJob = null
        stopForegroundAndSelf()
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun moveToForeground(contentText: String): Boolean {
        val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        return runCatching {
            ServiceCompat.startForeground(
                this,
                RingNotificationChannels.COLLECTION_NOTIFICATION_ID,
                RingNotificationChannels.collectionNotification(this, contentText),
                foregroundServiceType,
            )
        }.fold(
            onSuccess = { true },
            onFailure = { error ->
                // Android 12-15 can deny foreground transition (e.g. ForegroundServiceStartNotAllowedException
                // or SecurityException when BT permissions were revoked). Keep the user's active preference
                // intact so the next foreground opportunity or recovery check can resume.
                Log.w(TAG, "unable to start ring foreground service", error)
                stopSelf()
                false
            },
        )
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(
            RingNotificationChannels.COLLECTION_NOTIFICATION_ID,
            RingNotificationChannels.collectionNotification(this, contentText),
        )
    }

    companion object {
        const val ACTION_START = "com.rehealth.genie.ring.action.START_COLLECTION"
        const val ACTION_STOP = "com.rehealth.genie.ring.action.STOP_COLLECTION"
        private const val EXTRA_RUN_IMMEDIATELY = "run_immediately"
        private const val TAG = "RingForegroundService"

        internal enum class StartAttemptOutcome {
            STARTED,
            SKIPPED_NON_BLE,
            SKIPPED_MISSING_PERMISSION,
            RESTRICTED_BY_OS,
            FAILED,
        }

        internal fun isNonBleBinding(
            vendor: WearableVendor?,
            acquisitionMode: RingAcquisitionMode?,
        ): Boolean = vendor == WearableVendor.VIOMI_CLOUD || acquisitionMode == RingAcquisitionMode.CLOUD

        internal fun canAttemptForegroundStart(
            context: Context,
            vendor: WearableVendor?,
            acquisitionMode: RingAcquisitionMode?,
        ): StartAttemptOutcome? = when {
            isNonBleBinding(vendor, acquisitionMode) -> StartAttemptOutcome.SKIPPED_NON_BLE
            !RingBleGuards.hasCollectionPermission(context) -> StartAttemptOutcome.SKIPPED_MISSING_PERMISSION
            else -> null
        }

        internal fun isBackgroundStartRestriction(error: Throwable): Boolean =
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                error is ForegroundServiceStartNotAllowedException) ||
                error is IllegalStateException

        fun intent(context: Context, action: String, runImmediately: Boolean = true): Intent =
            Intent(context, RingForegroundService::class.java)
                .setAction(action)
                .putExtra(EXTRA_RUN_IMMEDIATELY, runImmediately)

        fun start(context: Context) {
            startInternal(context, runImmediately = true)
        }

        internal fun recover(context: Context): StartAttemptOutcome =
            startInternal(context, runImmediately = false)

        private fun startInternal(context: Context, runImmediately: Boolean): StartAttemptOutcome {
            val app = context.applicationContext as? ReHealthApplication
            val preflight = canAttemptForegroundStart(
                context = context,
                vendor = app?.activeWearableStore?.activeBinding?.value?.vendor,
                acquisitionMode = app?.ringRepository?.acquisitionMode,
            )
            if (preflight != null) {
                if (preflight == StartAttemptOutcome.SKIPPED_NON_BLE) {
                    runCatching {
                        context.stopService(Intent(context, RingForegroundService::class.java))
                    }
                }
                Log.i(TAG, "skipping foreground service start: $preflight")
                return preflight
            }
            return runCatching {
                ContextCompat.startForegroundService(
                    context,
                    intent(context, ACTION_START, runImmediately = runImmediately),
                )
            }.fold(
                onSuccess = { StartAttemptOutcome.STARTED },
                onFailure = { error ->
                    // Android 12+ can reject the start (e.g. ForegroundServiceStartNotAllowedException);
                    // keep the plan enabled and wait for the next foreground opportunity instead of crashing.
                    Log.w(TAG, "unable to request ring foreground service start", error)
                    if (isBackgroundStartRestriction(error)) {
                        StartAttemptOutcome.RESTRICTED_BY_OS
                    } else {
                        StartAttemptOutcome.FAILED
                    }
                },
            )
        }

        fun stop(context: Context) {
            val userId = (context.applicationContext as? ReHealthApplication)?.sessionStore?.userId
            RingBackgroundCollectionSettings.setActive(context, userId, false)
            RingBackgroundRecoveryWorker.cancel(context)
            runCatching {
                context.stopService(Intent(context, RingForegroundService::class.java))
            }.onFailure { error ->
                Log.w(TAG, "unable to stop ring foreground service", error)
            }
        }
    }
}

private data class ScheduledCollectionOutcome(
    val recordsWritten: Int,
    val completedAt: Long,
    val attemptedMetrics: Int,
    val failedMetrics: Int,
)
