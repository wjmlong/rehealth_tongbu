package com.rehealth.genie.ui.garden

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SpiritModelTest {
    private val raw = File("src/main/res/raw/xiaohelin.glb").readBytes()

    @Test
    fun shippedCharacterHasValidGeometryAndAtlas() {
        val asset = SpiritModel(raw)
        assertEquals(5, asset.parts.size)
        assertEquals("PNG", String(asset.atlas, 1, 3, Charsets.US_ASCII))
        for ((name, part) in asset.parts) {
            val vertices = part.vertices.asFloatBuffer()
            val count = vertices.remaining() / 8
            assertTrue(count > 0, name)
            repeat(count) {
                repeat(3) { assertTrue(vertices.get().isFinite(), name) }
                val x = vertices.get()
                val y = vertices.get()
                val z = vertices.get()
                assertEquals(1f, x * x + y * y + z * z, .001f, name)
                repeat(2) { assertTrue(vertices.get() in 0f..1f, name) }
            }
            val indices = part.indices.asShortBuffer()
            while (indices.hasRemaining()) {
                assertTrue((indices.get().toInt() and 65535) < count, name)
            }
        }
    }

    @Test
    fun paintedBodyFollowsAllSixBonesAndJoinsHeadWithoutGaps() {
        val asset = SpiritModel(raw)
        val body = asset.parts.getValue("Body")
        val influences = checkNotNull(body.influences)
        val vertices = body.vertices.asFloatBuffer()
        val head = asset.parts.getValue("Head").vertices.asFloatBuffer()
        fun point(v: java.nio.FloatBuffer, i: Int) = Triple(v[i], v[i + 1], v[i + 2])
        val headPositions = (0 until head.limit() step 8)
            .filter { head[it + 1] < -.5f }.associateBy { point(head, it) }
        val used = BooleanArray(6)
        var boundary = 0
        for (i in 0 until vertices.limit() step 8) {
            fun byte(offset: Int) = influences[i + offset].toInt() and 255
            assertEquals(0, byte(7))
            assertEquals(255, byte(4) + byte(5) + byte(6))
            for (slot in 0..2) {
                val joint = byte(slot)
                assertTrue(joint in used.indices)
                if (byte(4 + slot) > 0) used[joint] = true
            }
            val other = headPositions[point(vertices, i)] ?: continue
            boundary++
            assertEquals(1, byte(1))
            assertEquals(255, byte(5))
            for (k in 3..5) assertEquals(head[other + k], vertices[i + k])
        }
        assertTrue(boundary > 60, "Missing neck seam")
        assertTrue(used.all { it })
    }

    @Test
    fun backOfHeadCurvesOutwardBetweenEarsAndBelowSprouts() {
        val head = SpiritModel(raw).parts.getValue("Head")
        val v = head.vertices.asFloatBuffer()
        val indices = head.indices.asShortBuffer()
        fun inShell(i: Int) = abs(v[i]) < .43f && abs(v[i + 1]) < .225f && v[i + 2] < -.30f
        var edges = 0
        for (triangle in 0 until indices.limit() step 3) {
            for (corner in 0..2) {
                val a = (indices[triangle + corner].toInt() and 65535) * 8
                val b = (indices[triangle + (corner + 1) % 3].toInt() and 65535) * 8
                if (!inShell(a) || !inShell(b)) continue
                // On a convex surface adjacent outward normals diverge
                // along the edge. A dent reverses the sign of this dot product.
                var divergence = 0f
                for (k in 0..2) divergence += (v[a + k] - v[b + k]) * (v[a + k + 3] - v[b + k + 3])
                assertTrue(divergence > 0f, "Inward crease at triangle ${triangle / 3}")
                edges++
            }
        }
        assertTrue(edges > 4000, "Missing back of head")
    }

    @Test
    fun profileCurvesOutBelowBothEyesAndReturnsAtTheChin() {
        val vertices = SpiritModel(raw).parts.getValue("Head").vertices.asFloatBuffer()
        fun front(x: Float, y: Float): Float {
            var depth = 0f
            for (i in 0 until vertices.limit() step 8) {
                if (abs(vertices[i] - x) < .038f && abs(vertices[i + 1] - y) < .035f) {
                    depth = maxOf(depth, vertices[i + 2])
                }
            }
            assertTrue(depth > .2f, "Missing face surface near ($x, $y)")
            return depth
        }
        for (x in listOf(-.275f, .275f)) {
            val cheek = front(x, -.285f)
            assertTrue(cheek > front(x, -.106f) + .03f)
            assertTrue(cheek > front(x, -.50f) + .09f)
        }
    }

    @Test
    fun rejectsIncompleteOrUnrecognizedAssets() {
        assertFailsWith<IllegalArgumentException> { SpiritModel(raw.copyOf(36)) }
        assertFailsWith<IllegalArgumentException> { SpiritModel(raw.clone().apply { this[0] = 0 }) }
    }
}
