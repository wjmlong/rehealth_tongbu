package com.rehealth.genie.ui

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.rehealth.genie.R
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashMascotTest {
    @Test
    fun mascotHasVisibleCenterAndTransparentEdges() {
        val image = BitmapFactory.decodeResource(
            InstrumentationRegistry.getInstrumentation().targetContext.resources,
            R.drawable.xiaohelin,
        )
        fun alpha(x: Int, y: Int) = image.getPixel(x, y) ushr 24

        assertTrue(alpha(image.width / 2, image.height / 2) > 240)
        // Allow negligible alpha noise at the boundary of an exported illustration.
        for (x in 0 until image.width) {
            assertTrue(alpha(x, 0) < 8 && alpha(x, image.height - 1) < 8)
        }
        for (y in 0 until image.height) {
            assertTrue(alpha(0, y) < 8 && alpha(image.width - 1, y) < 8)
        }
    }
}
