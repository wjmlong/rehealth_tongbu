package com.rehealth.genie.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.rehealth.genie.R

@Composable
internal fun mintBackdrop(): Brush {
    val mint = colorResource(R.color.launch_mint)
    return remember(mint) {
        Brush.verticalGradient(listOf(mint, Color(0xFFFFFEF8), Color(0xFFE2F8F1)))
    }
}

// The splash and the interactive home each supply their own moving shadow.
@Composable
internal fun SproutRibbon(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val x = center.x
        // The two ends extend beyond the viewport, independent of the mascot bitmap.
        val ribbon = Path().apply {
            moveTo(0f, h * 0.58f)
            cubicTo(w * 0.32f, h * 1.04f, w * 0.71f, h * 0.12f, w, h * 0.32f)
            lineTo(w, h * 0.36f)
            cubicTo(w * 0.73f, h * 0.26f, w * 0.35f, h * 1.15f, 0f, h * 0.62f)
            close()
        }
        drawPath(ribbon, Brush.horizontalGradient(listOf(Color(0x1069DDB1), Color(0x6055D8B0), Color(0x1879DCD2))))
        val orbit = Path().apply {
            moveTo(0f, h * 0.71f)
            cubicTo(w * 0.32f, h * 1.02f, w * 0.67f, h * 0.28f, w, h * 0.25f)
        }
        drawPath(orbit, Color(0x6651BD9A), style = Stroke(1.dp.toPx()))
        drawCircle(Color(0xFF7BD6B2), h * 0.018f, Offset(x - h * 0.43f, h * 0.33f))
        drawCircle(Color(0xFFF4CB72), h * 0.014f, Offset(x + h * 0.36f, h * 0.21f))
        drawCircle(Color(0xFF43BAA1), h * 0.011f, Offset(x + h * 0.42f, h * 0.68f))
    }
}
