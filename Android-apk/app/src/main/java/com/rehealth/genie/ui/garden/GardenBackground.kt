package com.rehealth.genie.ui.garden

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.R
import com.rehealth.genie.ui.SproutRibbon
import com.rehealth.genie.ui.mintBackdrop
import com.rehealth.genie.ui.theme.Mint

@Composable
internal fun GardenBackground(scene: GardenScene, modifier: Modifier, preview: Boolean = false) {
    if (scene == GardenScene.MINT) {
        BoxWithConstraints(modifier.background(mintBackdrop())) {
            val height = minOf(maxWidth * .86f, maxHeight * if (preview) .9f else .46f)
            val center = maxHeight * if (preview) .5f else .412f
            SproutRibbon(Modifier.fillMaxWidth().height(height).offset(y = center - height / 2))
        }
        return
    }

    val night = scene == GardenScene.NIGHT
    Box(modifier) {
        Image(
            painterResource(if (night) R.drawable.garden_night else R.drawable.garden_day),
            contentDescription = null,
            contentScale = if (preview) ContentScale.Crop else ContentScale.FillBounds,
            alignment = BiasAlignment(0f, -.5f),
            modifier = Modifier.fillMaxSize(),
        )
        if (!preview) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color(0xEDFFFDEB), .087f to Color.Transparent, .68f to Color.Transparent,
                1f to (if (night) Color(0x88484B76) else Color(0xB3FFFEF7)),
            )))
        }
    }
}

@Composable
internal fun WorldOptions(selected: GardenScene, onScene: (GardenScene) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (scene in GardenScene.entries) {
            val current = scene == selected
            Column(
                Modifier.weight(1f).clip(shape)
                    .background(if (current) Color(0xFFDCF7EB) else Color.White)
                    .border(if (current) 2.dp else 1.dp, if (current) Mint else Color(0xFFE0EAE4), shape)
                    .selectable(selected = current, role = Role.RadioButton) { onScene(scene) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(117.dp)) {
                    GardenBackground(scene, Modifier.fillMaxSize(), preview = true)
                    if (current) {
                        Icon(
                            Icons.Outlined.Check, contentDescription = null, tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                                .size(22.dp).background(jade, CircleShape).padding(3.dp),
                        )
                    }
                }
                Text(
                    scene.label, color = jade, fontSize = 14.sp,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.padding(vertical = 11.dp),
                )
            }
        }
    }
}
