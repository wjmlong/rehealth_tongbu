package com.rehealth.genie.network

import android.content.Context
import android.content.SharedPreferences
import com.rehealth.genie.BuildConfig
import java.io.File

internal interface PrivacyConsentBackingStore {
    fun isAccepted(): Boolean
    fun policyVersion(): String?
    fun acceptedAtMillis(): Long?
    fun saveConsent(version: String, acceptedAtMillis: Long)
}

private class SharedPreferencesPrivacyConsentBackingStore(
    private val prefs: SharedPreferences,
) : PrivacyConsentBackingStore {
    override fun isAccepted(): Boolean = prefs.getBoolean(KEY_ACCEPTED, false)

    override fun policyVersion(): String? = prefs.getString(KEY_POLICY_VERSION, null)

    override fun acceptedAtMillis(): Long? = prefs.getLong(KEY_ACCEPTED_AT, 0L).takeIf { it > 0L }

    override fun saveConsent(version: String, acceptedAtMillis: Long) {
        prefs.edit()
            .putBoolean(KEY_ACCEPTED, true)
            .putString(KEY_POLICY_VERSION, version)
            .putLong(KEY_ACCEPTED_AT, acceptedAtMillis)
            .apply()
    }

    private companion object {
        const val KEY_ACCEPTED = "privacy_accepted"
        const val KEY_POLICY_VERSION = "privacy_policy_version"
        const val KEY_ACCEPTED_AT = "privacy_accepted_at"
    }
}

internal class PrivacyConsentEngine(
    private val backing: PrivacyConsentBackingStore,
    private val legacyUpgradeChecker: () -> Boolean,
    private val seedFakeHealthData: Boolean,
    private val currentPolicyVersion: String = PrivacyConsentStore.CURRENT_POLICY_VERSION,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun hasAccepted(): Boolean {
        if (backing.isAccepted()) {
            return true
        }
        if (seedFakeHealthData || legacyUpgradeChecker()) {
            // Backfill legacy upgrade / test fixture so subsequent launches hit prefs directly.
            backing.saveConsent(currentPolicyVersion, clock())
            return true
        }
        return false
    }

    fun accept(version: String = currentPolicyVersion) {
        backing.saveConsent(version, clock())
    }

    fun acceptedPolicyVersion(): String? = backing.policyVersion()

    fun acceptedAtMillis(): Long? = backing.acceptedAtMillis()
}

/**
 * Lightweight privacy-consent gate store backed strictly by plain [Context.getSharedPreferences]
 * (`rehealth_privacy_gate`). Never touches Keystore / EncryptedSharedPreferences or third-party SDKs.
 */
object PrivacyConsentStore {
    const val PREFERENCES_NAME = "rehealth_privacy_gate"
    const val CURRENT_POLICY_VERSION = "2026-12"

    fun hasAccepted(context: Context): Boolean = hasAcceptedPrivacyConsent(context)

    fun accept(context: Context, version: String = CURRENT_POLICY_VERSION) =
        acceptPrivacyConsent(context, version)

    fun hasAcceptedPrivacyConsent(context: Context): Boolean = engine(context).hasAccepted()

    fun acceptPrivacyConsent(context: Context, version: String = CURRENT_POLICY_VERSION) {
        engine(context).accept(version)
    }

    fun acceptedPolicyVersion(context: Context): String? = engine(context).acceptedPolicyVersion()

    fun acceptedAtMillis(context: Context): Long? = engine(context).acceptedAtMillis()

    private fun engine(context: Context): PrivacyConsentEngine {
        val appContext = context.applicationContext ?: context
        val prefs = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val dataDir = resolveAppDataDir(appContext)
        return PrivacyConsentEngine(
            backing = SharedPreferencesPrivacyConsentBackingStore(prefs),
            legacyUpgradeChecker = { hasLegacyEncryptedPrefsFiles(dataDir) },
            seedFakeHealthData = BuildConfig.SEED_FAKE_HEALTH_DATA,
            currentPolicyVersion = CURRENT_POLICY_VERSION,
        )
    }

    private fun resolveAppDataDir(context: Context): File? {
        val appInfoDir = context.applicationInfo?.dataDir?.takeIf(String::isNotBlank)?.let(::File)
        if (appInfoDir != null) return appInfoDir
        return runCatching { context.filesDir?.parentFile }.getOrNull()
    }
}

/**
 * Pure filename existence check for legacy encrypted preferences so upgrading users are not
 * forced through the first-install consent gate, without instantiating EncryptedSharedPreferences
 * or any third-party SDK prior to consent.
 */
internal fun hasLegacyEncryptedPrefsFiles(dataDir: File?): Boolean {
    if (dataDir == null) return false
    val sharedPrefsDir = File(dataDir, "shared_prefs")
    return File(sharedPrefsDir, "rehealth_session.xml").exists() ||
        File(sharedPrefsDir, "rehealth_active_wearable.xml").exists()
}
