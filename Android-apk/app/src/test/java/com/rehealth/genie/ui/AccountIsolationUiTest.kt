package com.rehealth.genie.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class AccountIsolationUiTest {
    @Test
    fun `accountOwnerKey isolates distinct accounts and handles blank identities`() {
        val alice = accountOwnerKey("user-alice", "alice")
        val bob = accountOwnerKey("user-bob", "bob")
        val signedOut = accountOwnerKey(null, "")
        val blankUserIdFallsBackToUsername = accountOwnerKey("  ", "bob")

        assertNotEquals(alice, bob)
        assertNotEquals(alice, signedOut)
        assertEquals(signedOut, accountOwnerKey(null, null))
        assertEquals(accountOwnerKey("bob", null), blankUserIdFallsBackToUsername)
    }

    @Test
    fun `scopedViewModelKey produces distinct keys across accounts for the same screen`() {
        val userA = accountOwnerKey("1001", "userA")
        val userB = accountOwnerKey("1002", "userB")

        val scopes = listOf(
            "rhi",
            "rdi",
            "diet-entry",
            "behavior-records",
            "insurance-feedback",
            "health-chat",
            "health-interview",
            "profile-avatar",
            "profile-edit",
            "rhi-manual-input",
            "service-contact",
            "scan-link",
            "insurance-plan-binding",
        )

        scopes.forEach { scope ->
            assertNotEquals(
                scopedViewModelKey(scope, userA),
                scopedViewModelKey(scope, userB),
                "Expected distinct ViewModel keys for scope=$scope",
            )
        }
    }
}
