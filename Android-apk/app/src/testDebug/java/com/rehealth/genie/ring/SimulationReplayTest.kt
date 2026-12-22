package com.rehealth.genie.ring

import com.rehealth.genie.ring.data.RingDataDao
import com.rehealth.genie.ring.provider.ActiveWearableBinding
import com.rehealth.genie.ring.provider.ActiveWearableBindingStore
import com.rehealth.genie.ring.provider.FULL_CHAIN_SIMULATION_MODEL
import com.rehealth.genie.ring.provider.WearableProductProfile
import com.rehealth.genie.ring.provider.WearableVendor
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class SimulationReplayTest {
    private val binding = ActiveWearableBinding(
        "fixture", WearableVendor.MOCK, "QA:DEMO", "演示穿戴", FULL_CHAIN_SIMULATION_MODEL,
        null, null, 10L, 10L, "owner",
    )
    private var sameUser = true
    private val store = object : ActiveWearableBindingStore {
        override val activeBinding = MutableStateFlow(binding)
        override fun boundToCurrentUser() = sameUser
        override fun activateProduct(profile: WearableProductProfile, changedAt: Long) = error("unexpected")
        override fun recordConnectedDevice(
            vendor: WearableVendor, device: RingDevice, modelCode: String?, firmwareVersion: String?,
            capabilityJson: String?, changedAt: Long,
        ) = error("unexpected")
    }

    @Test fun replayRequiresExplicitBindingAndSameOwner() {
        assertEquals(binding.address, store.simulationDevice()?.address)
        sameUser = false
        assertNull(store.simulationDevice())
        sameUser = true
        listOf(
            binding.copy(modelCode = null), binding.copy(boundByUserKey = null),
            binding.copy(vendor = WearableVendor.HBAND), binding.copy(address = null),
        ).forEach {
            store.activeBinding.value = it
            assertNull(store.simulationDevice())
        }
    }

    @Test fun reconnectAndSyncDoNotReseedOrUploadAnotherTimeline() = runTest {
        val dao = Proxy.newProxyInstance(
            RingDataDao::class.java.classLoader, arrayOf(RingDataDao::class.java),
        ) { _, method, _ -> error("Unexpected DAO call: ${method.name}") } as RingDataDao
        val repo = MockRingRepository(dao, { "owner" }, store::simulationDevice)
        repeat(2) {
            assertTrue(repo.autoConnect())
            assertEquals(binding.address, repo.connectedDevice.value?.address)
            val result = repo.syncAll()
            assertEquals(0, result.recordsWritten)
            assertFalse(result.requiresUpload)
            repo.disconnect()
        }
    }
}
