package com.rehealth.genie.ui.garden

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun GardenDock(modifier: Modifier, open: (GardenPanel) -> Unit) {
    Row(modifier.padding(horizontal = 20.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        for (item in listOf(GardenPanel.OUTFIT, GardenPanel.GOALS, GardenPanel.WORLD)) {
            val center = item == GardenPanel.GOALS
            val shape = RoundedCornerShape(24.dp)
            val colors = if (center) listOf(Color(0xFFFFF5C8), Color(0xFFFFDC86))
                else listOf(Color(0xFCFFFFFE), Color(0xD8FFFCED))
            Column(
                Modifier.weight(if (center) 1.15f else 1f).fillMaxHeight(if (center) .91f else .8f)
                    .shadow(8.dp, shape, ambientColor = Color(0x55BE7C38), spotColor = Color(0x66AC7639))
                    .clip(shape).background(Brush.verticalGradient(colors))
                    .border(1.5.dp, Color.White.copy(alpha = .87f), shape)
                    .clickable { open(item) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                DockArt(item, Modifier.weight(1f).aspectRatio(1f, matchHeightConstraintsFirst = true))
                Text(when (item) {
                    GardenPanel.OUTFIT -> "装扮"
                    GardenPanel.WORLD -> "世界"
                    else -> item.title
                }, color = if (center) Color(0xFF844411) else Color(0xFF30493D),
                    fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun DockArt(item: GardenPanel, modifier: Modifier) {
    Canvas(modifier) {
        scale(size.minDimension / 100f, pivot = Offset.Zero) {
            val shine = Color.White.copy(.7f)
            when (item) {
                GardenPanel.OUTFIT -> rotate(-9f, Offset(50f, 50f)) {
                    val shirt = Path().apply {
                        moveTo(34f, 16f)
                        quadraticTo(50f, 32f, 66f, 16f)
                        lineTo(92f, 31f); lineTo(81f, 51f); lineTo(72f, 46f)
                        lineTo(72f, 83f); lineTo(28f, 83f); lineTo(28f, 46f)
                        lineTo(18f, 51f); lineTo(8f, 31f); close()
                    }
                    drawPath(shirt, Color(0xFFD95744), style = Stroke(8f, join = StrokeJoin.Round))
                    val fabric = Brush.radialGradient(listOf(Color(0xFFFFD48D),Color(0xFFFF9062),Color(0xFFEE5547)), Offset(35f,28f),62f)
                    drawPath(shirt, fabric, style = Stroke(6f, join = StrokeJoin.Round))
                    drawPath(shirt, fabric)
                    drawLine(shine, Offset(17f,32f), Offset(32f,23f), 4f)
                    for (i in 0..4) {
                        val a = i * 2 * PI / 5
                        drawCircle(Color.White, 4.6f, Offset(50f + 6f * cos(a).toFloat(), 52f + 6f * sin(a).toFloat()))
                    }
                    drawCircle(Color(0xFFFFBB36),4f,Offset(50f,52f))
                }
                GardenPanel.WORLD -> {
                    val planet = Brush.radialGradient(listOf(Color(0xFFB5FFE5), Color(0xFF42D8BE), Color(0xFF188EB2)), Offset(37f,31f),55f)
                    drawCircle(planet, 34f, Offset(50f,50f))
                    rotate(-27f, Offset(50f,50f)) {
                        drawOval(Color(0xFFF8AE39), Offset(4f,35f), androidx.compose.ui.geometry.Size(92f,31f), style = Stroke(7f))
                        drawCircle(planet, 32f, Offset(50f,48f))
                        drawArc(Color(0xFFFFD265), 0f, 180f, false, Offset(4f,34f), androidx.compose.ui.geometry.Size(92f,31f), style = Stroke(7f))
                    }
                    drawCircle(shine, 5.2f, Offset(34f,35f))
                    drawCircle(Color(0xFFFFBD29), 6f, Offset(82f,12f))
                }
                else -> {
                    val star = Path()
                    for (i in 0..9) {
                        val a = i * PI / 5 - PI / 2
                        val r = if (i % 2 == 0) 38f else 23f
                        val x = 50f + r * cos(a).toFloat()
                        val y = 51f + r * sin(a).toFloat()
                        if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
                    }
                    star.close()
                    val gold = Brush.radialGradient(listOf(Color(0xFFFFFA9E),Color(0xFFFFCB32),Color(0xFFFA8B0C)), Offset(38f,24f),57f)
                    drawPath(star, Color(0xFFF3901D), style = Stroke(10f,join = StrokeJoin.Round))
                    drawPath(star, gold, style = Stroke(8f,join = StrokeJoin.Round))
                    drawPath(star, gold)
                    drawLine(shine,Offset(43f,31f),Offset(49f,19f),4f)
                    for (x in listOf(40f,60f)) drawCircle(Color(0xFF76350D),3.5f,Offset(x,49f))
                    drawArc(Color(0xFF76350D), 12f, 156f, false, Offset(44f,51f), androidx.compose.ui.geometry.Size(12f,9f), style = Stroke(3f))
                }
            }
        }
    }
}
