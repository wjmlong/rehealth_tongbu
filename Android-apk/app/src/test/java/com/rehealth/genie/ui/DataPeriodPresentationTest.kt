package com.rehealth.genie.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class DataPeriodPresentationTest {
    @Test
    fun `data screen defaults to today and exposes updated sync and lab panel copy`() {
        val defaultPeriod = DATA_PERIOD_OPTIONS[DEFAULT_DATA_PERIOD_INDEX]

        assertEquals("今日", defaultPeriod.first)
        assertEquals(0, defaultPeriod.second)
        assertEquals(1, dataRhiPeriodDays(defaultPeriod.second))
        assertEquals(7, dataRhiPeriodDays(DATA_PERIOD_OPTIONS[1].second))
        assertEquals("同步全部穿戴健康数据", DATA_SYNC_ALL_BUTTON_LABEL)
        assertEquals("实验室估算指标（设备估算 · 仅供参考）", LAB_ESTIMATE_PANEL_TITLE)
        assertEquals("含无创血糖趋势、血液成分与身体成分估算，点击展开", LAB_ESTIMATE_PANEL_SUBTITLE)
    }
}
