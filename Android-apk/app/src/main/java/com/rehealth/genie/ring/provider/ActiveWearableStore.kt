package com.rehealth.genie.ring.provider

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.rehealth.genie.features.BaselineHealthProfile
import com.rehealth.genie.ring.RingDevice
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val FULL_CHAIN_SIMULATION_MODEL = "RH-QA-50M"

data class ActiveWearableBinding(
    val productCode: String,
    val vendor: WearableVendor,
    val address: String?,
    val deviceName: String?,
    val modelCode: String?,
    val firmwareVersion: String?,
    val capabilityJson: String?,
    val boundAt: Long,
    val lastDeviceChangedAt: Long,
    /**
     * SHA-256-derived key of the authenticated user who bound this device.
     * Collection/reconnect paths must refuse the stored address when this key
     * does not match the current user, so account switching can never measure
     * or sync another account's device.
     */
    val boundByUserKey: String? = null,
)

interface ActiveWearableBindingStore {
    val activeBinding: StateFlow<ActiveWearableBinding>

    /** True when the stored binding address belongs to the currently signed-in user. */
    fun boundToCurrentUser(): Boolean

    fun activateProduct(profile: WearableProductProfile, changedAt: Long = System.currentTimeMillis())

    fun recordConnectedDevice(
        vendor: WearableVendor,
        device: RingDevice,
        modelCode: String? = null,
        firmwareVersion: String? = null,
        capabilityJson: String? = null,
        changedAt: Long = System.currentTimeMillis(),
    )
}

class ActiveWearableStore(
    context: Context,
    defaultProductCode: String = DEFAULT_MRD_PRODUCT_CODE,
    defaultVendor: WearableVendor = WearableVendor.MRD,
    forceDefaultSelection: Boolean = false,
    allowedVendors: Set<WearableVendor>? = null,
    private val userIdProvider: () -> String? = { null },
) : ActiveWearableBindingStore {
    private val defaultBinding = ActiveWearableBinding(
        productCode = defaultProductCode,
        vendor = defaultVendor,
        address = null,
        deviceName = null,
        modelCode = null,
        firmwareVersion = null,
        capabilityJson = null,
        boundAt = 0L,
        lastDeviceChangedAt = 0L,
    )
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    private val preferences = EncryptedSharedPreferences.create(
        context,
        PREFERENCES_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    private val storedBinding = readBinding()
    private val initialBinding = resolveInitialWearableBinding(
        defaultBinding = defaultBinding,
        storedBinding = storedBinding,
        forceDefaultSelection = forceDefaultSelection,
        allowedVendors = allowedVendors,
        currentOwnerKey = userIdProvider()?.takeIf(String::isNotBlank)?.let(::userKey),
    )
    private val mutableActiveBinding = MutableStateFlow(initialBinding)

    init {
        if (initialBinding != storedBinding) persist(initialBinding)
    }

    override val activeBinding: StateFlow<ActiveWearableBinding> = mutableActiveBinding.asStateFlow()

    /**
     * Ownership gate for the stored binding. Legacy bindings (written before the
     * owner column existed) are claimed once by the first signed-in user so
     * existing single-user devices do not need to re-bind; from that point on
     * the address is only usable by the owner account.
     */
    override fun boundToCurrentUser(): Boolean {
        val owner = userIdProvider()?.takeIf(String::isNotBlank) ?: return false
        val current = mutableActiveBinding.value
        if (current.address.isNullOrBlank()) return false
        val expectedKey = userKey(owner)
        if (current.boundByUserKey == null) {
            update(current.copy(boundByUserKey = expectedKey))
            return true
        }
        return current.boundByUserKey == expectedKey
    }

    private fun userKey(userId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(userId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return digest.take(24)
    }

    override fun activateProduct(profile: WearableProductProfile, changedAt: Long) {
        val current = mutableActiveBinding.value
        if (current.productCode == profile.productCode && current.vendor == profile.vendor) return
        update(
            ActiveWearableBinding(
                productCode = profile.productCode,
                vendor = profile.vendor,
                address = null,
                deviceName = null,
                modelCode = null,
                firmwareVersion = null,
                capabilityJson = null,
                boundAt = 0L,
                lastDeviceChangedAt = changedAt,
            ),
        )
    }

    override fun recordConnectedDevice(
        vendor: WearableVendor,
        device: RingDevice,
        modelCode: String?,
        firmwareVersion: String?,
        capabilityJson: String?,
        changedAt: Long,
    ) {
        val current = mutableActiveBinding.value
        if (current.vendor != vendor) return
        val deviceChanged = !current.address.equals(device.address, ignoreCase = true)
        val ownerKey = userIdProvider()?.takeIf(String::isNotBlank)?.let(::userKey)
            ?: current.boundByUserKey
        update(
            current.copy(
                address = device.address,
                deviceName = device.name,
                modelCode = modelCode ?: current.modelCode,
                firmwareVersion = firmwareVersion ?: current.firmwareVersion,
                capabilityJson = capabilityJson ?: current.capabilityJson,
                boundAt = if (deviceChanged || current.boundAt <= 0L) changedAt else current.boundAt,
                lastDeviceChangedAt = if (deviceChanged) changedAt else current.lastDeviceChangedAt,
                boundByUserKey = ownerKey,
            ),
        )
    }

    fun readUserProfile(userId: String?): BaselineHealthProfile? {
        val prefix = profilePrefix(userId) ?: return null
        val age = preferences.getInt("${prefix}_age", -1).takeIf { it > 0 } ?: return null
        val gender = preferences.getString("${prefix}_gender", null)?.takeIf { it.isNotBlank() } ?: return null
        val height = preferences.getString("${prefix}_height_cm", null)?.toDoubleOrNull() ?: return null
        val weight = preferences.getString("${prefix}_weight_kg", null)?.toDoubleOrNull() ?: return null
        return BaselineHealthProfile(
            age = age,
            gender = gender,
            heightCm = height,
            weightKg = weight,
            bmi = preferences.getString("${prefix}_bmi", null)?.toDoubleOrNull(),
            smoking = preferences.optionalBoolean("${prefix}_smoking"),
            drinking = preferences.optionalBoolean("${prefix}_drinking"),
            diabetesHistory = preferences.optionalBoolean("${prefix}_diabetes_history"),
            hypertensionHistory = preferences.optionalBoolean("${prefix}_hypertension_history"),
            familyHistory = preferences.optionalBoolean("${prefix}_family_history"),
            updatedAt = preferences.getLong("${prefix}_updated_at", 0L).takeIf { it > 0L },
        )
    }

    fun saveUserProfile(userId: String?, profile: BaselineHealthProfile?) {
        val prefix = profilePrefix(userId) ?: return
        val editor = preferences.edit()
        if (profile?.age == null || profile.gender.isNullOrBlank() ||
            profile.heightCm == null || profile.weightKg == null
        ) {
            editor
                .remove("${prefix}_age")
                .remove("${prefix}_gender")
                .remove("${prefix}_height_cm")
                .remove("${prefix}_weight_kg")
                .remove("${prefix}_bmi")
                .remove("${prefix}_smoking")
                .remove("${prefix}_drinking")
                .remove("${prefix}_diabetes_history")
                .remove("${prefix}_hypertension_history")
                .remove("${prefix}_family_history")
                .remove("${prefix}_updated_at")
                .apply()
            return
        }
        editor
            .putInt("${prefix}_age", profile.age)
            .putString("${prefix}_gender", profile.gender)
            .putString("${prefix}_height_cm", profile.heightCm.toString())
            .putString("${prefix}_weight_kg", profile.weightKg.toString())
        editor.putOptionalString("${prefix}_bmi", profile.bmi?.toString())
        editor.putOptionalBoolean("${prefix}_smoking", profile.smoking)
        editor.putOptionalBoolean("${prefix}_drinking", profile.drinking)
        editor.putOptionalBoolean("${prefix}_diabetes_history", profile.diabetesHistory)
        editor.putOptionalBoolean("${prefix}_hypertension_history", profile.hypertensionHistory)
        editor.putOptionalBoolean("${prefix}_family_history", profile.familyHistory)
        if (profile.updatedAt != null) {
            editor.putLong("${prefix}_updated_at", profile.updatedAt)
        } else {
            editor.remove("${prefix}_updated_at")
        }
        editor.apply()
    }

    private fun profilePrefix(userId: String?): String? {
        val stableUserId = userId?.takeIf { it.isNotBlank() } ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(stableUserId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "profile_${digest.take(24)}"
    }

    private fun update(binding: ActiveWearableBinding) {
        persist(binding)
        mutableActiveBinding.value = binding
    }

    private fun persist(binding: ActiveWearableBinding) {
        preferences.edit()
            .putString(KEY_PRODUCT_CODE, binding.productCode)
            .putString(KEY_VENDOR, binding.vendor.name)
            .putString(KEY_ADDRESS, binding.address)
            .putString(KEY_DEVICE_NAME, binding.deviceName)
            .putString(KEY_MODEL_CODE, binding.modelCode)
            .putString(KEY_FIRMWARE_VERSION, binding.firmwareVersion)
            .putString(KEY_CAPABILITY_JSON, binding.capabilityJson)
            .putLong(KEY_BOUND_AT, binding.boundAt)
            .putLong(KEY_LAST_DEVICE_CHANGED_AT, binding.lastDeviceChangedAt)
            .putString(KEY_BOUND_BY_USER, binding.boundByUserKey)
            .apply()
    }

    private fun readBinding(): ActiveWearableBinding {
        val vendor = preferences.getString(KEY_VENDOR, null)
            ?.let { stored -> runCatching { WearableVendor.valueOf(stored) }.getOrNull() }
            ?: defaultBinding.vendor
        return ActiveWearableBinding(
            productCode = preferences.getString(KEY_PRODUCT_CODE, null) ?: defaultBinding.productCode,
            vendor = vendor,
            address = preferences.getString(KEY_ADDRESS, null),
            deviceName = preferences.getString(KEY_DEVICE_NAME, null),
            modelCode = preferences.getString(KEY_MODEL_CODE, null),
            firmwareVersion = preferences.getString(KEY_FIRMWARE_VERSION, null),
            capabilityJson = preferences.getString(KEY_CAPABILITY_JSON, null),
            boundAt = preferences.getLong(KEY_BOUND_AT, 0L),
            lastDeviceChangedAt = preferences.getLong(KEY_LAST_DEVICE_CHANGED_AT, 0L),
            boundByUserKey = preferences.getString(KEY_BOUND_BY_USER, null),
        )
    }

    private companion object {
        const val PREFERENCES_NAME = "rehealth_active_wearable"
        const val KEY_PRODUCT_CODE = "product_code"
        const val KEY_VENDOR = "vendor"
        const val KEY_ADDRESS = "address"
        const val KEY_DEVICE_NAME = "device_name"
        const val KEY_MODEL_CODE = "model_code"
        const val KEY_FIRMWARE_VERSION = "firmware_version"
        const val KEY_CAPABILITY_JSON = "capability_json"
        const val KEY_BOUND_AT = "bound_at"
        const val KEY_LAST_DEVICE_CHANGED_AT = "last_device_changed_at"
        const val KEY_BOUND_BY_USER = "bound_by_user_key"
    }
}

private fun android.content.SharedPreferences.optionalBoolean(key: String): Boolean? =
    if (contains(key)) getBoolean(key, false) else null

private fun android.content.SharedPreferences.Editor.putOptionalBoolean(
    key: String,
    value: Boolean?,
) {
    if (value == null) remove(key) else putBoolean(key, value)
}

private fun android.content.SharedPreferences.Editor.putOptionalString(
    key: String,
    value: String?,
) {
    if (value == null) remove(key) else putString(key, value)
}

internal fun resolveInitialWearableBinding(
    defaultBinding: ActiveWearableBinding,
    storedBinding: ActiveWearableBinding,
    forceDefaultSelection: Boolean,
    allowedVendors: Set<WearableVendor>? = null,
    currentOwnerKey: String? = null,
): ActiveWearableBinding {
    if (allowedVendors != null && storedBinding.vendor !in allowedVendors) return defaultBinding
    if (!forceDefaultSelection) return storedBinding
    // The Debug full-chain runner explicitly bound this fixture. Preserve that choice across process death.
    if (storedBinding.vendor == WearableVendor.MOCK && storedBinding.modelCode == FULL_CHAIN_SIMULATION_MODEL &&
        currentOwnerKey != null && storedBinding.boundByUserKey == currentOwnerKey
    ) return storedBinding
    return storedBinding.takeIf { stored ->
        stored.productCode == defaultBinding.productCode && stored.vendor == defaultBinding.vendor
    } ?: defaultBinding
}
