package com.rehealth.genie

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.provider.WearableVendor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuestWatchConnectionTest {
    @Test
    fun connectNearbyMt116WithoutAccount() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("guestWatch") == "MT116")
        val app = ApplicationProvider.getApplicationContext<ReHealthApplication>()
        check(!app.sessionStore.isLoggedIn && app.sessionStore.userId.isNullOrBlank())
        val repo = app.ringRepository
        val before = app.activeWearableManager.activeBinding.value
        check(before.vendor == WearableVendor.HBAND && repo.connectedDevice.value == null)
        val watch = withTimeout(55_000) {
            var found = repo.scan().filter { it.name == "MT116" }
            repeat(2) {
                if (found.isEmpty()) found = repo.scan().filter { it.name == "MT116" }
            }
            found.single()
        }
        try {
            repo.connect(watch)
            withTimeout(5_000) { repo.connectionState.first { it == RingConnectionState.CONNECTED } }
            delay(5_000)
            assertEquals(RingConnectionState.CONNECTED, repo.connectionState.value)
            assertTrue(repo.connectedDevice.value?.address == watch.address)
            assertTrue(repo.supportedMetrics.isNotEmpty())
            assertEquals(before, app.activeWearableManager.activeBinding.value)
        } finally {
            repo.disconnect()
        }
    }
}
