package com.rehealth.genie.ring

import com.rehealth.genie.BuildConfig
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.provider.ActiveWearableBindingStore
import com.rehealth.genie.ring.provider.FULL_CHAIN_SIMULATION_MODEL
import com.rehealth.genie.ring.provider.WearableVendor

internal val previewSourcesEnabled: Boolean
    get() = BuildConfig.DEBUG && (BuildConfig.SEED_FAKE_HEALTH_DATA || BuildConfig.USE_FAKE_RING)

internal fun isDisplayableSource(source: String, allowPreview: Boolean = previewSourcesEnabled): Boolean =
    allowPreview ||
        !(source.equals("ring_sim", true) || source.contains("mock", true) || source.contains("synthetic", true))

internal fun ReHealthApplication.inWearablePreview(): Boolean =
    previewSourcesEnabled || (BuildConfig.DEBUG && activeWearableStore.activeBinding.value.vendor == WearableVendor.MOCK)

/** Only an explicitly provisioned, owner-bound Debug history can be replayed. */
internal fun ActiveWearableBindingStore.simulationDevice(): RingDevice? {
    if (!BuildConfig.DEBUG) return null
    val binding = activeBinding.value
    if (binding.vendor != WearableVendor.MOCK || binding.modelCode != FULL_CHAIN_SIMULATION_MODEL ||
        binding.boundByUserKey.isNullOrBlank() || !boundToCurrentUser()
    ) return null
    val address = binding.address?.takeIf(String::isNotBlank) ?: return null
    return RingDevice(address, binding.deviceName ?: "模拟穿戴设备", -42)
}
