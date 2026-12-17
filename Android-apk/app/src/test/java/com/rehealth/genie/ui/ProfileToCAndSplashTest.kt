package com.rehealth.genie.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileToCAndSplashTest {
    @Test
    fun `splash screen shortens startup delay and removes inaccurate upload claim`() {
        assertTrue(SPLASH_DURATION_MILLIS in 1L..600L)
        assertEquals("本地优先保存 · 敏感凭证加密保护", SPLASH_PRIVACY_SUBTITLE)
        assertFalse(SPLASH_PRIVACY_SUBTITLE.contains("不会自动上传"))
    }

    @Test
    fun `insurance section collapses by default for guests and ordinary ToC users`() {
        assertFalse(
            shouldExpandInsuranceSectionByDefault(
                isLoggedIn = false,
                hasServiceContact = false,
                activePlanCount = 0,
                bindablePolicyCount = 0,
            ),
        )
        assertFalse(
            shouldExpandInsuranceSectionByDefault(
                isLoggedIn = false,
                hasServiceContact = true,
                activePlanCount = 1,
                bindablePolicyCount = 1,
            ),
        )
        assertFalse(
            shouldExpandInsuranceSectionByDefault(
                isLoggedIn = true,
                hasServiceContact = false,
                activePlanCount = 0,
                bindablePolicyCount = 0,
            ),
        )
    }

    @Test
    fun `insurance section expands by default when signed-in user has contact or policy`() {
        assertTrue(
            shouldExpandInsuranceSectionByDefault(
                isLoggedIn = true,
                hasServiceContact = true,
                activePlanCount = 0,
                bindablePolicyCount = 0,
            ),
        )
        assertTrue(
            shouldExpandInsuranceSectionByDefault(
                isLoggedIn = true,
                hasServiceContact = false,
                activePlanCount = 1,
                bindablePolicyCount = 0,
            ),
        )
        assertTrue(
            shouldExpandInsuranceSectionByDefault(
                isLoggedIn = true,
                hasServiceContact = false,
                activePlanCount = 0,
                bindablePolicyCount = 2,
            ),
        )
    }

    @Test
    fun `collapsed insurance subtitle matches login posture`() {
        assertEquals(
            "登录后可扫码关联机构服务专员或保单计划",
            insuranceCollapsedSubtitle(isLoggedIn = false),
        )
        assertEquals(
            "如有保险机构邀请码或保单权益，点击展开关联",
            insuranceCollapsedSubtitle(isLoggedIn = true),
        )
    }
}
