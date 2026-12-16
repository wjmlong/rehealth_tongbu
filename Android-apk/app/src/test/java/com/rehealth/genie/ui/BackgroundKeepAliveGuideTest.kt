package com.rehealth.genie.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackgroundKeepAliveGuideTest {
    @Test
    fun resolvesColorOsForOnePlusOppoAndRealme() {
        val onePlus = resolveRomKeepAliveGuide("OnePlus", "OnePlus", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.COLOR_OS, onePlus.romFamily)
        assertTrue(onePlus.pathInstruction.contains("允许完全后台行为"))
        assertTrue(onePlus.pathInstruction.contains("允许应用自启动"))
        assertEquals("锁屏不断连 · 后台运行保护", onePlus.statusText)
        assertFalse(onePlus.isIgnoringBatteryOptimizations)

        val oppo = resolveRomKeepAliveGuide("OPPO", "CPH2415", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.COLOR_OS, oppo.romFamily)

        val realme = resolveRomKeepAliveGuide("realme", "RMX3700", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.COLOR_OS, realme.romFamily)
    }

    @Test
    fun resolvesMiuiHyperOsForXiaomiRedmiAndPoco() {
        val xiaomi = resolveRomKeepAliveGuide("Xiaomi", "Xiaomi", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.MIUI_HYPER_OS, xiaomi.romFamily)
        assertTrue(xiaomi.pathInstruction.contains("省电策略"))
        assertTrue(xiaomi.pathInstruction.contains("无限制"))

        val redmi = resolveRomKeepAliveGuide("Xiaomi", "Redmi", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.MIUI_HYPER_OS, redmi.romFamily)

        val poco = resolveRomKeepAliveGuide("POCO", "POCO", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.MIUI_HYPER_OS, poco.romFamily)
    }

    @Test
    fun resolvesHarmonyMagicOsForHuaweiAndHonor() {
        val huawei = resolveRomKeepAliveGuide("HUAWEI", "HUAWEI", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.HARMONY_MAGIC_OS, huawei.romFamily)
        assertTrue(huawei.pathInstruction.contains("应用启动管理"))
        assertTrue(huawei.pathInstruction.contains("允许后台活动"))

        val honor = resolveRomKeepAliveGuide("HONOR", "HONOR", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.HARMONY_MAGIC_OS, honor.romFamily)
    }

    @Test
    fun resolvesOriginOsForVivoAndIqoo() {
        val vivo = resolveRomKeepAliveGuide("vivo", "vivo", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.ORIGIN_OS, vivo.romFamily)
        assertTrue(vivo.pathInstruction.contains("后台耗电管理"))
        assertTrue(vivo.pathInstruction.contains("允许后台高耗电"))

        val iqoo = resolveRomKeepAliveGuide("vivo", "iQOO", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.ORIGIN_OS, iqoo.romFamily)
    }

    @Test
    fun resolvesGenericAndroidForSamsungPixelAndUnknown() {
        val samsung = resolveRomKeepAliveGuide("samsung", "samsung", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.GENERIC_ANDROID, samsung.romFamily)
        assertTrue(samsung.pathInstruction.contains("不受限制"))

        val pixel = resolveRomKeepAliveGuide("Google", "Pixel 9", isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.GENERIC_ANDROID, pixel.romFamily)

        val unknown = resolveRomKeepAliveGuide(null, null, isIgnoringBatteryOptimizations = false)
        assertEquals(KeepAliveRomFamily.GENERIC_ANDROID, unknown.romFamily)
    }

    @Test
    fun batteryOptimizationExemptionUpdatesStatusTextWhilePreservingRomPath() {
        val protectedGuide = resolveRomKeepAliveGuide("OnePlus", "OnePlus", isIgnoringBatteryOptimizations = true)

        assertTrue(protectedGuide.isIgnoringBatteryOptimizations)
        assertEquals(KeepAliveRomFamily.COLOR_OS, protectedGuide.romFamily)
        assertEquals("系统后台运行保护已开启", protectedGuide.statusText)
        assertTrue(protectedGuide.autoStartTip.contains("自启动"))
        assertTrue(protectedGuide.autoStartTip.contains(protectedGuide.pathInstruction))
    }
}
