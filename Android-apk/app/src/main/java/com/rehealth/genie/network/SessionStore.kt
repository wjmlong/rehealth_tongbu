package com.rehealth.genie.network

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Minimal token-session contract consumed by [AuthenticatedApiClient] for 401 clearing
 * and unit-test substitution without requiring Android keystore context.
 */
interface SessionTokenStore {
    var token: String?
    val isLoggedIn: Boolean
    fun clear()
}

/**
 * Encrypted, local-first store for the JeecgBoot APP token.
 * Token is never logged and only sent via [AuthInterceptor] as `X-Access-Token`.
 * On a 401 the caller must call [clear] and force re-login (no refresh token exists).
 */
class SessionStore(context: Context) : SessionTokenStore {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "rehealth_session",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override var token: String?
        get() = prefs.getString(KEY_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    var userId: String?
        get() = prefs.getString(KEY_USER_ID, null)
        set(value) = prefs.edit().putString(KEY_USER_ID, value).apply()

    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var realname: String?
        get() = prefs.getString(KEY_REALNAME, null)
        set(value) = prefs.edit().putString(KEY_REALNAME, value).apply()

    /** 当前账号手机号；微信新建账号在强制绑定完成前为空。 */
    var phone: String?
        get() = prefs.getString(KEY_PHONE, null)
        set(value) = prefs.edit().putString(KEY_PHONE, value).apply()

    override val isLoggedIn: Boolean
        get() = !token.isNullOrBlank()

    /**
     * Clears authentication state only. `first_use_at` is a device-local anchor
     * ("已陪伴 X 天") and must survive logout and 401-driven re-login.
     */
    override fun clear() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_REALNAME)
            .remove(KEY_PHONE)
            .apply()
    }

    /** First time the app was launched (real local anchor for "已陪伴 X 天"). Recorded once, never reset. */
    var firstUseAt: Long?
        get() = prefs.getLong(KEY_FIRST_USE, 0L).takeIf { it > 0L }
        set(value) = prefs.edit().putLong(KEY_FIRST_USE, value ?: 0L).apply()

    /** Days since first use, computed from [firstUseAt] (recorded on first call). Never a canned value. */
    fun firstUseDays(): Int {
        val now = System.currentTimeMillis()
        val first = firstUseAt ?: now.also { firstUseAt = it }
        return ((now - first) / DAY_MS).coerceAtLeast(0L).toInt()
    }

    companion object {
        private const val KEY_TOKEN = "token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USERNAME = "username"
        private const val KEY_REALNAME = "realname"
        private const val KEY_PHONE = "phone"
        private const val KEY_FIRST_USE = "first_use_at"
        private const val DAY_MS = 86_400_000L
    }
}
