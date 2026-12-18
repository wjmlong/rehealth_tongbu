package com.rehealth.genie.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.R

internal const val SPLASH_DURATION_MILLIS = 520L
internal const val SPLASH_PRIVACY_SUBTITLE = "本地优先保存 · 敏感凭证加密保护"

@Composable
internal fun SplashScreen(onStart: () -> Unit) {
    var started by remember { mutableStateOf(false) }
    val latestOnStart by rememberUpdatedState(onStart)
    val interactionSource = remember { MutableInteractionSource() }

    fun triggerStart() {
        if (!started) {
            started = true
            latestOnStart()
        }
    }

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Honor Android's animation duration scale, including instant navigation at zero.
        entrance.animateTo(1f, tween(SPLASH_DURATION_MILLIS.toInt()))
        triggerStart()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(mintBackdrop())
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = ::triggerStart,
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxHeight < 500.dp * LocalDensity.current.fontScale
        val heroSize = minOf(maxWidth * 0.74f, maxHeight * 0.41f, 332.dp)
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.fillMaxWidth().height(heroSize),
                contentAlignment = Alignment.Center,
            ) {
                val lift by rememberMascotLift(390)
                SproutTrail(Modifier.fillMaxSize()) { lift }
                Image(
                    painter = painterResource(R.drawable.xiaohelin),
                    contentDescription = null,
                    modifier = Modifier.size(heroSize).graphicsLayer {
                        val progress = entrance.value
                        scaleX = 0.88f + 0.12f * progress
                        scaleY = scaleX
                        translationX = size.width * 0.025f
                        translationY = ((1f - progress) * 8.dp.toPx()) - lift * 10.dp.toPx()
                    },
                )
            }
            Spacer(Modifier.height(if (compact) 6.dp else 24.dp))
            Text(
                "睿禾精灵",
                color = Color(0xFF103F38),
                fontSize = if (compact) 24.sp else 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                textAlign = TextAlign.Center,
            )
            if (!compact) {
                Text(
                    "你的端侧 AI 健康伙伴",
                    color = Color(0xFF47766C),
                    fontSize = 15.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.weight(1.15f))
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Shield, null, tint = Color(0xFF35816E), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(SPLASH_PRIVACY_SUBTITLE, color = Color(0xFF496E66), fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun rememberMascotLift(halfCycleMillis: Int) =
    rememberInfiniteTransition(label = "mascot").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(halfCycleMillis, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "lift",
    )

@Composable
private fun SproutTrail(modifier: Modifier, lift: () -> Float) {
    SproutRibbon(modifier)
    Canvas(modifier) {
        val h = size.height
        val shadow = Offset(center.x, h * 0.96f)
        scale(1f - 0.18f * lift(), 0.12f, shadow) {
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFF40AC8C), Color.Transparent),
                    shadow,
                    h * 0.23f,
                ),
                h * 0.23f,
                shadow,
                alpha = 0.22f - 0.08f * lift(),
            )
        }
    }
}
