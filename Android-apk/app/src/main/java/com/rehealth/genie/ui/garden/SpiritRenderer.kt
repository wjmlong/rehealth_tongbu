package com.rehealth.genie.ui.garden

import android.content.res.Resources
import android.opengl.Matrix
import com.rehealth.genie.ui.garden.GardenPainter.Companion.FACE
import com.rehealth.genie.ui.garden.GardenPainter.Companion.IRIS
import com.rehealth.genie.ui.garden.GardenPainter.Companion.LIGHT
import com.rehealth.genie.ui.garden.GardenPainter.Companion.SHADOW
import com.rehealth.genie.ui.garden.GardenPainter.Companion.TORSO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Local axes: x right, y up, z toward the viewer. The origin is directly below the floating feet. */
internal class SpiritRenderer(resources: Resources) {
    private val gl = GardenPainter(resources)
    private val root = FloatArray(16)
    private val face = FloatArray(16)
    private val eyes = Array(2) { FloatArray(16) }
    private val signs = floatArrayOf(-1f, 1f)
    private var time = 0f
    private var previous = 0L
    private var turn = 0f
    private var lastTurn = 0f
    private var lastAction = 0
    private var reaction = 5f
    private var panel = 0f
    private var night = 0f

    fun draw(pose: GardenPose, width: Int, height: Int, now: Long, animate: Boolean) = with(gl) {
        val dt = ((now - previous) * .001f).coerceAtMost(.06f)
        previous = now
        if (animate) time += dt
        val easing = if (animate) 1f - exp(-dt * 11f) else 1f
        panel += ((if (pose.panel) 1f else 0f) - panel) * easing
        night += ((if (pose.night) 1f else 0f) - night) * easing
        if (pose.action != lastAction) {
            lastAction = pose.action
            reaction = 0f
        }
        reaction = if (animate) reaction + dt else 5f
        turn += pose.turn - lastTurn
        lastTurn = pose.turn
        if (!pose.dragging) {
            turn = if (animate) ((turn % 360f + 540f) % 360f - 180f) * (1f - easing * .42f) else 0f
        }
        val span = max(6.25f + panel * .81f + if (happyHalo(pose)) .22f else 0f, 3.36f * height / width)
        begin(width, height, span, .623f - panel * .125f, night)
        val side = .341f * span * width / height
        val quiet = pose.mood == SpiritMood.REST
        val happy = pose.mood == SpiritMood.BRIGHT
        val wave = sin(time * if (quiet) 1.45f else 2.12f)
        val hop = sin(PI.toFloat() * (reaction / .54f).coerceAtMost(1f))
        val lift = wave * (if (quiet) .032f else .054f) + .12f * hop
        val blink = ((time % 3.86f) - 3.53f) / .092f
        val openness = (abs(blink).coerceAtMost(1f) * if (quiet) .76f else 1f).coerceAtLeast(.05f)
        val smiling = reaction in .05f.. .68f
        val skin = if (quiet) 0x88CEC6 else 0x60D4AC
        val leaf = if (quiet) 0x8DE2C6 else 0x8BE5A6
        // Slow drifting pollen, with two little glints framing the head.
        for (i in 0..11) {
            val phase = i * 3.67f + time * .88f
            val radius = (.015f + .009f * cos(phase)) * if (i < 2) 1.23f else .76f
            val x = signs[i % 2] * (.89f + .15f * sin(phase * .54f) + if (i > 1) .34f else 0f)
            val y = if (i < 2) 1.78f - .57f * i + .056f * sin(phase) else .44f + (i * .477f % 2.24f) + .136f * sin(phase)
            val color = if (i % 2 == 0) 0xFFCF55 else 0xFFFFDA
            draw(world, x, y, -.83f, radius, radius, radius, color, finish = LIGHT)
            if (i < 2) {
                draw(world, x, y, -.82f, radius * 2.3f, radius * .43f, radius, color, finish = LIGHT)
                draw(world, x, y, -.82f, radius * .43f, radius * 3f, radius, color, finish = LIGHT)
            }
        }
        val shadowWidth = .86f - lift * .55f
        draw(world, .03f, 0f, -.7f, shadowWidth, .136f, .01f, 0x66381B,
            finish = SHADOW, strength = .35f - lift * .59f)
        draw(world, .03f, 0f, -.68f, .48f, .074f, .01f, 0x77381C,
            finish = SHADOW, strength = .23f - lift * .38f)

        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, 0f, .22f + lift, 0f)
        Matrix.rotateM(root, 0, turn - 7f + sin(time * .9f) * 5f, 0f, 1f, 0f)
        Matrix.rotateM(root, 0, 2f * wave, 0f, 0f, 1f)
        val stretch = 1f + .013f * wave - .04f * hop
        Matrix.scaleM(root, 0, 1f, stretch, 1f)
        draw(root, 0f, .45f, 0f, .352f, .412f, .327f, skin, body, finish = TORSO)
        for (s in signs) {
            draw(root, s * .181f, .111f + s * .028f * wave, .027f,
                .135f, .174f, .159f, skin, roll = s * (21f + hop * 16f), pitch = -18f)
            val swing = 55f + 9f * wave + 53f * hop + if (s == 1f && happy) 24f else 0f
            val radians = swing * PI.toFloat() / 180
            draw(root, s * (.25f + .17f * sin(radians)), .641f - .17f * cos(radians), .025f,
                .104f, .257f, .115f, skin, body, roll = s * swing)
        }
        for (s in signs) {
            draw(root, s * .066f, .679f, .247f, .052f, .106f, .029f, 0xA7E89B, sprout, roll = -s * 53f)
        }
        val pulse = .094f + .006f * wave
        draw(root, 0f, .454f, .329f, pulse, pulse, .201f, 0xFCFFEF, hoop, pitch = -9f, finish = LIGHT)
        when (pose.accessory) {
            Accessory.SCARF -> {
                draw(root, 0f, .708f, 0f, .353f, .344f, 1.12f, 0xFF7959, hoop, pitch = 85f)
                draw(root, .23f, .532f, .28f, .082f, .224f, .052f, 0xFF7959, roll = 26f)
                draw(root, .178f, .67f, .296f, .111f, .103f, .081f, 0xFFC254)
            }
            Accessory.SATCHEL -> {
                draw(root, 0f, .481f, 0f, .389f, .349f, .215f, 0x9E532E, hoop, roll = -34f, pitch = 90f)
                draw(root, .267f, .301f, .259f, .181f, .153f, .105f, 0xF6A23F)
                draw(root, .267f, .36f, .31f, .172f, .091f, .074f, 0xFFCF62)
                draw(root, .267f, .3f, .388f, .032f, .032f, .016f, 0xFFFADC)
            }
            Accessory.NONE -> Unit
        }
        Matrix.translateM(face, 0, root, 0, 0f, 1.298f, 0f)
        Matrix.rotateM(face, 0, 5f + 3f * sin(time * 1.38f) - hop * 11f, 0f, 0f, 1f)
        Matrix.rotateM(face, 0, (if (quiet) 9f else -2f) - hop * 9f, 1f, 0f, 0f)
        draw(face, 0f, 0f, 0f, .647f, .602f, .567f, 0x8EE2B5, head, finish = FACE)
        // Tuck the leaves under the crown so they never cut through its rim.
        if (pose.hat != Headwear.CROWN) {
            draw(face, -.225f, .472f, -.116f, .16f, .286f, .175f, 0x6DC985, sprout, roll = 31f)
            draw(face, .232f, .427f, -.09f, .154f, .251f, .173f, 0x69CA87, sprout, roll = -21f)
            draw(face, -.033f, .498f, .034f, .246f, .394f, .234f, leaf, sprout, roll = -6f + 3f * wave)
        }
        for (s in signs) {
            draw(face, .598f * s, -.213f, .014f, .123f, .193f, .108f, 0xA4EBAB, sprout, roll = -s * (39 + 6 * wave))
        }
        drawEyes(pose.glasses, smiling, openness)
        headwear(pose.hat)
        if (happyHalo(pose)) {
            draw(face, .04f, .951f, 0f, .31f, .285f, .195f, 0xFFCC56, hoop, pitch = 77f)
        }
        if (panel < .99f) {
            props(side, pose.petals, -panel * 1.4f)
        }
        if (reaction < .78f) {
            val fraction = reaction / .78f
            for (i in 0..9) {
                val a = i * .62832f
                val distance = .54f + .73f * fraction
                val radius = .053f * (1f - fraction)
                draw(world, cos(a) * distance, 1.12f + sin(a) * distance + fraction * .44f, .904f,
                    radius, radius, radius, if (i % 2 == 0) 0xFFCB40 else 0xFFFBC8)
            }
            if (pose.drinking) {
                val k = (fraction * 2f).coerceAtMost(1f)
                if (k < 1f) draw(world, (1f - k) * side, k + sin(k * PI.toFloat()) * .51f, .86f,
                    .081f, .099f, .078f, 0x64DFFE, sprout)
            }
        }
    }

    private fun happyHalo(pose: GardenPose) = pose.mood == SpiritMood.BRIGHT && pose.hat != Headwear.CROWN

    private fun drawEyes(glasses: Eyewear, smiling: Boolean, open: Float) = with(gl) {
        for (i in signs.indices) {
            val s = signs[i]
            val eye = eyes[i]
            Matrix.translateM(eye, 0, face, 0, s * .237f, -.105f, .532f)
            Matrix.rotateM(eye, 0, s * 19f, 0f, 1f, 0f)
            Matrix.rotateM(eye, 0, 6f, 1f, 0f, 0f)
            draw(eye, 0f, .227f, .009f, .062f, .022f, .071f, 0x237C5F, arc, roll = -s * 9f)
            if (smiling || open < .16f) {
                draw(eye, 0f, -.011f, .028f, .102f, .062f, .09f, 0x113834, arc)
            } else {
                draw(eye, 0f, .008f, -.003f, .136f, .166f * open, .054f, 0x12443C)
                draw(eye, 0f, -.007f, .004f, .131f, .16f * open, .061f, 0xFEFFFF)
                draw(eye, -.011f * s, -.009f, .033f, .112f, .138f * open, .069f, 0, finish = IRIS)
            }
            if (glasses != Eyewear.NONE) {
                val frame = if (glasses == Eyewear.ROUND) 0xA46431 else 0x243548
                draw(eye, 0f, -.01f, .141f, .206f, .202f, .192f, frame, hoop)
                if (glasses == Eyewear.SHADE) {
                    draw(eye, 0f, -.01f, .141f, .206f, .199f, .022f, 0x24425C)
                    draw(eye, -.069f, .065f, .162f, .058f, .013f, .005f, 0xBCD6E8, roll = 46f)
                }
                draw(face, 0f, -.13f, 0f, s, 1f, 1f, frame, temple)
                draw(face, s * .478f, -.13f, .598f, .024f, .024f, .024f, 0xFFD07D)
            }
        }
        if (glasses != Eyewear.NONE) {
            draw(face, 0f, -.129f, .73f, .102f, .016f, .018f,
                if (glasses == Eyewear.ROUND) 0x8B572D else 0x243548)
        }
    }

    private fun headwear(hat: Headwear) = with(gl) {
        when (hat) {
            Headwear.BLOOM -> flower(face, .435f, .306f, .341f, .16f)
            Headwear.CROWN -> {
                draw(face, 0f, .51f, 0f, 1f, 1f, 1f, 0xFFBB32, crown)
                draw(face, 0f, .536f, 0f, .331f, .329f, .417f, 0xFFD972, hoop, pitch = 90f)
                for (i in 0..4) {
                    val a = i * 2f * PI.toFloat() / 5f
                    draw(face, .38f * sin(a), .834f, .38f * cos(a), .042f, .043f, .042f, 0xFFF0A1)
                }
                draw(face, 0f, .632f, .351f, .081f, .091f, .032f, 0xFFE9A0)
                draw(face, 0f, .633f, .371f, .058f, .069f, .034f, 0xF94C63)
                draw(face, -.022f, .658f, .399f, .013f, .014f, .008f, 0xFFE9DD)
            }
            Headwear.NONE -> Unit
        }
    }

    private fun flower(parent: FloatArray, x: Float, y: Float, z: Float, r: Float) = with(gl) {
        for (i in 0..5) {
            val angle = i * 1.0472f
            draw(parent, x + cos(angle) * r * .62f, y + sin(angle) * r * .62f, z,
                r * .57f, r * .33f, r * .27f, 0xFFFDF2, roll = i * 60f)
        }
        draw(parent, x, y, z + r * .21f, r * .435f, r * .435f, r * .34f, 0xFFBD34)
    }

    private fun props(side: Float, petals: Int, y: Float) = with(gl) {
        for (s in signs) draw(world, s * side, y - .064f, -.4f, .49f, .102f, .01f, 0x573728, finish = SHADOW, strength = .38f)
        draw(world, -side, y + .05f, 0f, .192f, .15f, .19f, 0xE99254, body, roll = 180f)
        draw(world, -side, y + .126f, 0f, .2f, .197f, .41f, 0xFFC079, hoop, pitch = 73f)
        draw(world, -side, y + .128f, 0f, .195f, .043f, .065f, 0x965C37)
        val height = .315f + petals * .024f
        val sway = sin(time * 1.8f) * .034f
        draw(world, -side + sway / 2, y + height - .092f, 0f, .018f, .164f, .02f, 0x358357, roll = -sway * 210f)
        for (s in signs) draw(world, -side + sway + s * .081f, y + height, .01f, .078f, .148f, .057f,
            if (s > 0) 0x63B95F else 0x9ED953, sprout, roll = -s * 55f)
        if (petals > 0) flower(world, -side + sway, y + height + .084f, .069f, .099f)
        draw(world, side, y + .009f, 0f, .29f, .116f, .229f, 0x88D0D3, body, roll = 180f)
        draw(world, side, y + .092f, .038f, .292f, .088f, .217f, 0x89EAFC)
        draw(world, side, y + .101f, .04f, .311f, .254f, .35f, 0xFCFFF7, hoop, pitch = 71f)
        val ripple = .128f + .042f * sin(3f * time)
        draw(world, side, y + .164f, .152f, ripple, ripple, .054f, 0xEDFFFF, hoop, pitch = 77f)
        draw(world, side, y + .334f + .025f * sin(time * 2.5f), .0f, .074f, .107f, .077f, 0x40C6FD, sprout, roll = 11f)
    }
}
