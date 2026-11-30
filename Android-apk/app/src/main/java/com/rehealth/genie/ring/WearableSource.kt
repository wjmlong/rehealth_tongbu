package com.rehealth.genie.ring

import com.rehealth.genie.BuildConfig
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.ring.provider.WearableVendor

internal val previewSourcesEnabled: Boolean
    get() = BuildConfig.DEBUG && (BuildConfig.SEED_FAKE_HEALTH_DATA || BuildConfig.USE_FAKE_RING)

internal fun isDisplayableSource(source: String, allowPreview: Boolean = previewSourcesEnabled): Boolean =
    allowPreview ||
        !(source.equals("ring_sim", true) || source.contains("mock", true) || source.contains("synthetic", true))

internal fun ReHealthApplication.inWearablePreview(): Boolean =
    previewSourcesEnabled || (BuildConfig.DEBUG && activeWearableStore.activeBinding.value.vendor == WearableVendor.MOCK)
