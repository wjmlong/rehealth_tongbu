package com.rehealth.genie.work

import androidx.work.ListenableWorker
import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.provider.WearableVendor
import com.rehealth.genie.service.RingForegroundService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RingBackgroundRecoveryWorkerPolicyTest {
    @Test
    fun `retries when OS restricts foreground service start`() {
        assertEquals(
            ListenableWorker.Result.retry(),
            RingBackgroundRecoveryWorker.recoveryWorkerResult(
                RingForegroundService.Companion.StartAttemptOutcome.RESTRICTED_BY_OS,
            ),
        )
        assertEquals(
            ListenableWorker.Result.retry(),
            RingBackgroundRecoveryWorker.recoveryWorkerResult(
                RingForegroundService.Companion.StartAttemptOutcome.FAILED,
            ),
        )
    }

    @Test
    fun `completes without retry when started or skipped by non-BLE or missing permission`() {
        assertEquals(
            ListenableWorker.Result.success(),
            RingBackgroundRecoveryWorker.recoveryWorkerResult(
                RingForegroundService.Companion.StartAttemptOutcome.STARTED,
            ),
        )
        assertEquals(
            ListenableWorker.Result.success(),
            RingBackgroundRecoveryWorker.recoveryWorkerResult(
                RingForegroundService.Companion.StartAttemptOutcome.SKIPPED_NON_BLE,
            ),
        )
        assertEquals(
            ListenableWorker.Result.success(),
            RingBackgroundRecoveryWorker.recoveryWorkerResult(
                RingForegroundService.Companion.StartAttemptOutcome.SKIPPED_MISSING_PERMISSION,
            ),
        )
    }

    @Test
    fun `treats Viomi and cloud acquisition mode as non-BLE`() {
        assertTrue(RingForegroundService.isNonBleBinding(WearableVendor.VIOMI_CLOUD, RingAcquisitionMode.CLOUD))
        assertTrue(RingForegroundService.isNonBleBinding(WearableVendor.VIOMI_CLOUD, RingAcquisitionMode.BLUETOOTH))
        assertTrue(RingForegroundService.isNonBleBinding(WearableVendor.HBAND, RingAcquisitionMode.CLOUD))
        assertFalse(RingForegroundService.isNonBleBinding(WearableVendor.HBAND, RingAcquisitionMode.BLUETOOTH))
    }

    @Test
    fun `identifies background start restrictions`() {
        assertTrue(RingForegroundService.isBackgroundStartRestriction(IllegalStateException("bg restricted")))
        assertFalse(RingForegroundService.isBackgroundStartRestriction(SecurityException("missing bt")))
    }
}
