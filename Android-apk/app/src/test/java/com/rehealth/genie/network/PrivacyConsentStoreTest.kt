package com.rehealth.genie.network

import com.rehealth.genie.ui.resolveAuthAgreementDefault
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PrivacyConsentStoreTest {
    @Test
    fun `fresh install without consent or legacy files stays unaccepted`() {
        val tempRoot = Files.createTempDirectory("privacy-fresh").toFile()
        try {
            val backing = InMemoryPrivacyConsentBackingStore()
            val engine = PrivacyConsentEngine(
                backing = backing,
                legacyUpgradeChecker = { hasLegacyEncryptedPrefsFiles(tempRoot) },
                seedFakeHealthData = false,
                clock = { 1_765_000_000_000L },
            )

            assertFalse(engine.hasAccepted())
            assertNull(engine.acceptedPolicyVersion())
            assertNull(engine.acceptedAtMillis())
            assertEquals(0, backing.saveCount)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `accept persists consent flag policy version and timestamp`() {
        val backing = InMemoryPrivacyConsentBackingStore()
        var now = 1_765_123_456_789L
        val engine = PrivacyConsentEngine(
            backing = backing,
            legacyUpgradeChecker = { false },
            seedFakeHealthData = false,
            clock = { now },
        )

        assertFalse(engine.hasAccepted())

        engine.accept()

        assertTrue(engine.hasAccepted())
        assertEquals(PrivacyConsentStore.CURRENT_POLICY_VERSION, engine.acceptedPolicyVersion())
        assertEquals(1_765_123_456_789L, engine.acceptedAtMillis())
        assertEquals(1, backing.saveCount)

        // Subsequent checks read persisted consent without re-saving.
        now += 10_000L
        assertTrue(engine.hasAccepted())
        assertEquals(1, backing.saveCount)
    }

    @Test
    fun `legacy upgrade with existing encrypted session file auto-backfills consent`() {
        val tempRoot = Files.createTempDirectory("privacy-legacy-session").toFile()
        try {
            val sharedPrefs = File(tempRoot, "shared_prefs").apply { mkdirs() }
            File(sharedPrefs, "rehealth_session.xml").writeText("<map />")

            val backing = InMemoryPrivacyConsentBackingStore()
            val engine = PrivacyConsentEngine(
                backing = backing,
                legacyUpgradeChecker = { hasLegacyEncryptedPrefsFiles(tempRoot) },
                seedFakeHealthData = false,
                clock = { 1_765_200_000_000L },
            )

            assertTrue(hasLegacyEncryptedPrefsFiles(tempRoot))
            assertTrue(engine.hasAccepted())
            assertEquals(PrivacyConsentStore.CURRENT_POLICY_VERSION, engine.acceptedPolicyVersion())
            assertEquals(1_765_200_000_000L, engine.acceptedAtMillis())
            assertEquals(1, backing.saveCount)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `legacy upgrade with existing active wearable file auto-backfills consent`() {
        val tempRoot = Files.createTempDirectory("privacy-legacy-wearable").toFile()
        try {
            val sharedPrefs = File(tempRoot, "shared_prefs").apply { mkdirs() }
            File(sharedPrefs, "rehealth_active_wearable.xml").writeText("<map />")

            val backing = InMemoryPrivacyConsentBackingStore()
            val engine = PrivacyConsentEngine(
                backing = backing,
                legacyUpgradeChecker = { hasLegacyEncryptedPrefsFiles(tempRoot) },
                seedFakeHealthData = false,
                clock = { 1_765_300_000_000L },
            )

            assertTrue(hasLegacyEncryptedPrefsFiles(tempRoot))
            assertTrue(engine.hasAccepted())
            assertEquals(PrivacyConsentStore.CURRENT_POLICY_VERSION, engine.acceptedPolicyVersion())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `unrelated shared prefs do not count as legacy upgrade`() {
        val tempRoot = Files.createTempDirectory("privacy-unrelated-prefs").toFile()
        try {
            val sharedPrefs = File(tempRoot, "shared_prefs").apply { mkdirs() }
            File(sharedPrefs, "other_prefs.xml").writeText("<map />")

            assertFalse(hasLegacyEncryptedPrefsFiles(tempRoot))
            assertFalse(hasLegacyEncryptedPrefsFiles(null))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `seed fake health data fixture mode skips consent gate and records version`() {
        val backing = InMemoryPrivacyConsentBackingStore()
        val engine = PrivacyConsentEngine(
            backing = backing,
            legacyUpgradeChecker = { false },
            seedFakeHealthData = true,
            clock = { 1_765_400_000_000L },
        )

        assertTrue(engine.hasAccepted())
        assertEquals(PrivacyConsentStore.CURRENT_POLICY_VERSION, engine.acceptedPolicyVersion())
        assertEquals(1_765_400_000_000L, engine.acceptedAtMillis())
    }

    @Test
    fun `auth legal agreement checkbox defaults to privacy gate acceptance`() {
        assertTrue(resolveAuthAgreementDefault(privacyConsentAccepted = true))
        assertFalse(resolveAuthAgreementDefault(privacyConsentAccepted = false))
    }
}

private class InMemoryPrivacyConsentBackingStore : PrivacyConsentBackingStore {
    private var accepted = false
    private var version: String? = null
    private var acceptedAt: Long? = null
    var saveCount = 0

    override fun isAccepted(): Boolean = accepted

    override fun policyVersion(): String? = version

    override fun acceptedAtMillis(): Long? = acceptedAt

    override fun saveConsent(version: String, acceptedAtMillis: Long) {
        this.accepted = true
        this.version = version
        this.acceptedAt = acceptedAtMillis
        this.saveCount += 1
    }
}
