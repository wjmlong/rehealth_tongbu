package com.rehealth.genie.ui.garden

import android.content.res.Resources
import android.opengl.Matrix
import com.rehealth.genie.ui.garden.GardenPainter.Companion.IRIS
import com.rehealth.genie.ui.garden.GardenPainter.Companion.LIGHT
import com.rehealth.genie.ui.garden.GardenPainter.Companion.SHADOW
import com.rehealth.genie.ui.garden.GardenPainter.Companion.SKIN
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Local axes: x right, y up, z toward the viewer. The origin is directly below the floating feet. */
internal class SpiritRenderer(resources: Resources) {
    private val gl = GardenPainter(resources)
    private val head = gl.character.getValue("Head")
    private val leaves = gl.character.getValue("Leaves")
    private val torso = gl.character.getValue("Body")
    // Spine, head, then left/right arms and left/right feet, in GLB skin order.
    private val joints = FloatArray(6 * 16)
    private val eyeParts = listOf("EyeL", "EyeR").map(gl.character::getValue)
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
        night += ((if (pose.scene == GardenScene.NIGHT) 1f else 0f) - night) * easing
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
        val tint = if (quiet) 0xDDEFFF else 0xFFFFFF
        val mint = pose.scene == GardenScene.MINT
        if (!mint) drawPollen()
        val shadowWidth = .86f - lift * .55f
        draw(world, .03f, 0f, -.7f, shadowWidth, .136f, .01f, if (mint) 0x419A82 else 0x66381B,
            finish = SHADOW, strength = (if (mint) .19f else .35f) - lift * .59f)
        draw(world, .03f, 0f, -.68f, .48f, .074f, .01f, if (mint) 0x35816E else 0x77381C,
            finish = SHADOW, strength = (if (mint) .14f else .23f) - lift * .38f)

        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, 0f, .22f + lift, 0f)
        Matrix.rotateM(root, 0, turn - 12f + sin(time * .9f) * 4f, 0f, 1f, 0f)
        Matrix.rotateM(root, 0, 2f * wave, 0f, 0f, 1f)
        val stretch = 1f + .013f * wave - .04f * hop
        Matrix.scaleM(root, 0, 1f, stretch, 1f)
        animateBody(wave, hop, quiet, happy)
        part(root, torso, color = tint)
        when (pose.accessory) {
            Accessory.SCARF -> {
                draw(root, .028f, .708f, .09f, .353f, .344f, 1.12f, 0xFF7959, hoop, pitch = 85f)
                draw(root, .26f, .532f, .362f, .082f, .224f, .052f, 0xFF7959, roll = 26f)
                draw(root, .208f, .67f, .377f, .111f, .103f, .081f, 0xFFC254)
            }
            Accessory.SATCHEL -> {
                draw(root, .04f, .52f, .079f, 1f, 1f, 1f, 0x9E532E, strap, roll = -31f, pitch = 90f)
                draw(root, .297f, .301f, .341f, .181f, .153f, .105f, 0xF6A23F)
                draw(root, .297f, .36f, .392f, .172f, .091f, .074f, 0xFFCF62)
                draw(root, .297f, .3f, .47f, .032f, .032f, .016f, 0xFFFADC)
            }
            Accessory.NONE -> Unit
        }
        draw(face, 0f, 0f, 0f, 1f, 1f, 1f, tint, head.mesh, finish = SKIN)
        if (pose.hat != Headwear.CROWN) part(face, leaves, color = tint)
        drawEyes(pose.glasses, smiling, openness)
        headwear(pose.hat)
        if (happyHalo(pose)) {
            draw(face, .04f, .951f, 0f, .31f, .285f, .195f, 0xFFCC56, hoop, pitch = 77f)
        }
        if (panel < .99f) {
            props(side, pose.petals, -panel * 1.4f, mint)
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

    private fun drawPollen() = with(gl) {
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
    }

    private fun animateBody(wave: Float, hop: Float, quiet: Boolean, happy: Boolean) {
        Matrix.setIdentityM(joints, 0)
        Matrix.translateM(joints, 0, head.x, head.y, head.z)
        Matrix.rotateM(joints, 0, 9f, 0f, 0f, 1f)

        // Pivot at the base of the skull. Both halves of the neck boundary
        // share this exact transform, including during a quick tap reaction.
        Matrix.translateM(joints, 16, joints, 0, 0f, -.48f, 0f)
        Matrix.rotateM(joints, 16, 2.5f * sin(time * 1.38f) - hop * 11f, 0f, 0f, 1f)
        Matrix.rotateM(joints, 16, (if (quiet) 9f else -1f) - hop * 9f, 1f, 0f, 0f)
        Matrix.translateM(joints, 16, 0f, .48f, 0f)
        Matrix.multiplyMM(face, 0, root, 0, joints, 16)

        for (i in gl.limbPivots.indices) {
            val pivot = gl.limbPivots[i]
            val offset = (i + 2) * 16
            val sign = signs[i % 2]
            Matrix.translateM(joints, offset, joints, 0, pivot[0], pivot[1], pivot[2])
            if (i < 2) {
                val swing = 5f * wave + 19f * hop + if (i == 1 && happy) 8f else 0f
                Matrix.rotateM(joints, offset, sign * swing, 0f, 0f, 1f)
            } else {
                Matrix.rotateM(joints, offset, 3f * wave + sign * 7f * hop, 0f, 0f, 1f)
                Matrix.rotateM(joints, offset, sign * 6f * wave, 1f, 0f, 0f)
            }
            Matrix.translateM(joints, offset, -pivot[0], -pivot[1], -pivot[2])
        }
        gl.poseBody(joints)
    }

    private fun happyHalo(pose: GardenPose) = pose.mood == SpiritMood.BRIGHT && pose.hat != Headwear.CROWN

    private fun drawEyes(glasses: Eyewear, smiling: Boolean, open: Float) = with(gl) {
        for (i in signs.indices) {
            val s = signs[i]
            val eye = eyes[i]
            Matrix.translateM(eye, 0, face, 0, s * .237f, -.105f, .565f)
            Matrix.rotateM(eye, 0, s * 19f, 0f, 1f, 0f)
            Matrix.rotateM(eye, 0, 2f, 1f, 0f, 0f)
            if (smiling || open < .20f) {
                draw(eye, .04f * s, -.031f, .007f, .093f, .052f, .09f, 0x113834, arc)
            } else {
                part(face, eyeParts[i], yScale = open, finish = IRIS)
            }
            if (glasses != Eyewear.NONE) {
                val frame = if (glasses == Eyewear.ROUND) 0xA46431 else 0x243548
                draw(eye, 0f, -.01f, .086f, .206f, .202f, .192f, frame, hoop)
                if (glasses == Eyewear.SHADE) {
                    draw(eye, 0f, -.01f, .086f, .206f, .199f, .022f, 0x24425C)
                    draw(eye, -.069f, .065f, .107f, .058f, .013f, .005f, 0xBCD6E8, roll = 46f)
                }
                draw(face, 0f, -.124f, 0f, s, 1f, 1f, frame, temple)
                draw(face, s * .46f, -.124f, .578f, .024f, .024f, .024f, 0xFFD07D)
            }
        }
        if (glasses != Eyewear.NONE) {
            draw(face, 0f, -.124f, .711f, .102f, .016f, .018f,
                if (glasses == Eyewear.ROUND) 0x8B572D else 0x243548)
        }
    }

    private fun headwear(hat: Headwear) = with(gl) {
        when (hat) {
            Headwear.BLOOM -> flower(face, .442f, .356f, .376f, .16f)
            Headwear.CROWN -> {
                draw(face, 0f, .465f, -.082f, 1.53f, 1f, 1.53f, 0xFFBB32, crown)
                draw(face, 0f, .491f, -.082f, .51f, .51f, .48f, 0xFFD972, hoop, pitch = 90f)
                for (i in 0..4) {
                    val a = i * 2f * PI.toFloat() / 5f
                    draw(face, .58f * sin(a), .789f, .58f * cos(a) - .082f, .042f, .043f, .042f, 0xFFF0A1)
                }
                draw(face, 0f, .587f, .457f, .081f, .091f, .032f, 0xFFE9A0)
                draw(face, 0f, .588f, .477f, .058f, .069f, .034f, 0xF94C63)
                draw(face, -.022f, .613f, .505f, .013f, .014f, .008f, 0xFFE9DD)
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

    private fun props(side: Float, petals: Int, y: Float, mint: Boolean) = with(gl) {
        for (s in signs) draw(world, s * side, y - .064f, -.4f, .49f, .102f, .01f,
            if (mint) 0x35816E else 0x573728, finish = SHADOW, strength = if (mint) .22f else .38f)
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
