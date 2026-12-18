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
        assertEquals(9, asset.parts.size)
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
