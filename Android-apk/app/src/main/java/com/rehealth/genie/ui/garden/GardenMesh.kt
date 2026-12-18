package com.rehealth.genie.ui.garden

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.opengl.GLES20 as GL
import android.opengl.GLUtils
import android.opengl.Matrix
import androidx.annotation.RawRes
import com.rehealth.genie.R
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Uploaded once per EGL context. The character has UVs, the procedural props do not. */
internal class GardenMesh private constructor(
    private val count: Int, val textured: Boolean, private val skinned: Boolean = false,
) {
    private val buffers = IntArray(if (skinned) 3 else 2)

    constructor(part: SpiritPart) : this(part.indices.remaining() / 2, true, part.influences != null) {
        upload(part.vertices, part.vertices.remaining(), part.indices)
        part.influences?.let {
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffers[2])
            GL.glBufferData(GL.GL_ARRAY_BUFFER, it.remaining(), it, GL.GL_STATIC_DRAW)
        }
    }

    private constructor(rows: Int, columns: Int, point: (Double, Double) -> FloatArray) :
        this(rows * columns * 6, false) {
        val stride = columns + 1
        val vertices = ByteBuffer.allocateDirect((rows + 1) * stride * 24)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        val indices = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        for (r in 0..rows) for (c in 0..columns) {
            vertices.put(point(r.toDouble() / rows, c.toDouble() / columns))
            if (r < rows && c < columns) {
                val i = r * stride + c
                indices.put(i.toShort()).put((i + 1).toShort()).put((i + stride).toShort())
                indices.put((i + 1).toShort()).put((i + stride + 1).toShort()).put((i + stride).toShort())
            }
        }
        vertices.position(0)
        indices.position(0)
        upload(vertices, vertices.capacity() * 4, indices)
    }

    private fun upload(vertices: Buffer, size: Int, indices: Buffer) {
        GL.glGenBuffers(buffers.size, buffers, 0)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffers[0])
        GL.glBufferData(GL.GL_ARRAY_BUFFER, size, vertices, GL.GL_STATIC_DRAW)
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GL.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, count * 2, indices, GL.GL_STATIC_DRAW)
    }

    fun draw() {
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffers[0])
        GL.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        val stride = if (textured) 32 else 24
        GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, stride, 0)
        GL.glVertexAttribPointer(1, 3, GL.GL_FLOAT, false, stride, 12)
        if (textured) {
            GL.glEnableVertexAttribArray(2)
            GL.glVertexAttribPointer(2, 2, GL.GL_FLOAT, false, stride, 24)
        } else {
            GL.glDisableVertexAttribArray(2)
        }
        if (skinned) {
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, buffers[2])
            GL.glEnableVertexAttribArray(3)
            GL.glEnableVertexAttribArray(4)
            // JOINTS_0 / WEIGHTS_0 have a zero fourth slot in the packed GLB.
            GL.glVertexAttribPointer(3, 3, GL.GL_UNSIGNED_BYTE, false, 8, 0)
            GL.glVertexAttribPointer(4, 3, GL.GL_UNSIGNED_BYTE, true, 8, 4)
        }
        GL.glDrawElements(GL.GL_TRIANGLES, count, GL.GL_UNSIGNED_SHORT, 0)
        if (skinned) {
            GL.glDisableVertexAttribArray(3)
            GL.glDisableVertexAttribArray(4)
            GL.glVertexAttrib3f(4, 0f, 0f, 0f)
        }
    }

    companion object {
        /** Radius profile for cheeks, tapering leaves, and limbs. Differentiate it for smooth normals. */
        fun bud(taper: Double = 0.0, bend: Double = 0.0, detail: Int = 16) =
            GardenMesh(detail, detail * 2) { v, u ->
                val a = (v - .5) * PI
                val y = sin(a)
                val width = 1 - taper * y
                val radius = cos(a) * width
                val dx = sin(u * PI * 2)
                val dz = cos(u * PI * 2)
                val shift = bend * (1 + y) * (1 + y) / 4
                val slope = y * width + taper * cos(a) * cos(a) - dx * bend * (1 + y) * .5 * cos(a)
                val length = sqrt(cos(a) * cos(a) + slope * slope)
                floatArrayOf(
                    (dx * radius + shift).toFloat(), y.toFloat(), (dz * radius).toFloat(),
                    (dx * cos(a) / length).toFloat(), (slope / length).toFloat(), (dz * cos(a) / length).toFloat(),
                )
            }

        /** A single flared gold band with five peaks and a rounded lip, including the inside wall. */
        fun crown() = GardenMesh(12, 100) { v, u ->
            val a = 2 * PI * u
            val peak = .5 + .5 * cos(5 * a)
            val height = .125 + .182 * peak * peak
            val lip = ((v - .25) * 2).coerceIn(0.0, 1.0) * PI
            val y = height * (4 * minOf(v, 1 - v)).coerceAtMost(1.0) + .014 * sin(lip)
            val radius = .308 + .233 * y + .014 * cos(lip)
            val normalY = sin(lip) - .233 * cos(lip)
            val tangent = sin(lip) * .91 * peak * sin(5 * a) / radius
            floatArrayOf(
                (radius * sin(a)).toFloat(), y.toFloat(), (radius * cos(a)).toFloat(),
                (sin(a) * cos(lip) + cos(a) * tangent).toFloat(), normalY.toFloat(),
                (cos(a) * cos(lip) - sin(a) * tangent).toFloat(),
            )
        }

        /** The arms curve from the outside hinges to the ears along the cheeks. */
        fun temple() = GardenMesh(10, 28) { v, u ->
            val angle = 2 * PI * v
            val x = .46 + .218 * (2 * u - u * u)
            val z = .579 - .574 * u
            val slope = .436 * (1 - u) / .574
            val nx = cos(angle) / sqrt(1 + slope * slope)
            val nz = nx * slope
            floatArrayOf(
                (x + .014 * nx).toFloat(), (.016 * sin(angle)).toFloat(), (z + .014 * nz).toFloat(),
                nx.toFloat(), sin(angle).toFloat(), nz.toFloat(),
            )
        }

        /** Radii sampled every 15 degrees through the painted torso in the
         * oblique plane of the strap, starting at the hip and moving toward +Z. */
        fun shoulderStrap(): GardenMesh {
            val profile = doubleArrayOf(
                .450, .436, .409, .385, .365, .347, .332, .323, .311, .302, .313, .343,
                .349, .318, .297, .291, .288, .291, .301, .317, .341, .377, .410, .438,
            )
            return GardenMesh(10, 72) { v, u ->
                val a = u * 2 * PI
                val b = v * 2 * PI
                val index = u * profile.size
                val i = index.toInt()
                val t = index - i
                val radius = (1 - t) * profile[i % profile.size] + t * profile[(i + 1) % profile.size] +
                    .017 * cos(b)
                floatArrayOf(
                    (cos(a) * radius).toFloat(), (sin(a) * radius).toFloat(), (.021 * sin(b)).toFloat(),
                    (cos(a) * cos(b)).toFloat(), (sin(a) * cos(b)).toFloat(), sin(b).toFloat(),
                )
            }
        }

        fun loop(tube: Double, start: Double = 0.0, sweep: Double = 2 * PI) =
            GardenMesh(10, 48) { v, u ->
                val a = start + u * sweep
                val b = v * 2 * PI
                val radius = 1 + tube * cos(b)
                floatArrayOf(
                    (cos(a) * radius).toFloat(), (sin(a) * radius).toFloat(), (tube * sin(b)).toFloat(),
                    (cos(a) * cos(b)).toFloat(), (sin(a) * cos(b)).toFloat(), sin(b).toFloat(),
                )
            }
    }
}

internal class GardenPainter(private val resources: Resources) {
    val sphere = GardenMesh.bud()
    val body = GardenMesh.bud(.19, detail = 26)
    val sprout = GardenMesh.bud(.53, .48, 28)
    val hoop = GardenMesh.loop(.075)
    val crown = GardenMesh.crown()
    val temple = GardenMesh.temple()
    val strap = GardenMesh.shoulderStrap()
    val arc = GardenMesh.loop(.16, .12 * PI, .76 * PI)

    private fun shader(type: Int, @RawRes resource: Int): Int {
        val shader = GL.glCreateShader(type)
        val source = resources.openRawResource(resource).bufferedReader().use { it.readText() }
        GL.glShaderSource(shader, source)
        GL.glCompileShader(shader)
        val result = IntArray(1)
        GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, result, 0)
        check(result[0] != 0) { GL.glGetShaderInfoLog(shader) }
        return shader
    }

    private val program = GL.glCreateProgram().also {
        GL.glAttachShader(it, shader(GL.GL_VERTEX_SHADER, R.raw.garden_vertex))
        GL.glAttachShader(it, shader(GL.GL_FRAGMENT_SHADER, R.raw.garden_fragment))
        GL.glBindAttribLocation(it, 0, "position")
        GL.glBindAttribLocation(it, 1, "normal")
        GL.glBindAttribLocation(it, 2, "texcoord")
        GL.glBindAttribLocation(it, 3, "joints")
        GL.glBindAttribLocation(it, 4, "weights")
        GL.glLinkProgram(it)
        val result = IntArray(1)
        GL.glGetProgramiv(it, GL.GL_LINK_STATUS, result, 0)
        check(result[0] != 0) { GL.glGetProgramInfoLog(it) }
        GL.glUseProgram(it)
        GL.glEnableVertexAttribArray(0)
        GL.glEnableVertexAttribArray(1)
        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glEnable(GL.GL_BLEND)
        GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA)
    }
    class Part(part: SpiritPart) {
        val x = part.x
        val y = part.y
        val z = part.z
        val mesh = GardenMesh(part)
    }

    // This context only binds one texture. EGL teardown frees it and the model buffers.
    val character: Map<String, Part>
    val limbPivots: List<FloatArray>

    init {
        val asset = SpiritModel(resources.openRawResource(R.raw.xiaohelin).use { it.readBytes() })
        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(asset.atlas, 0, asset.atlas.size))
        try {
            val texture = IntArray(1)
            GL.glGenTextures(1, texture, 0)
            GL.glActiveTexture(GL.GL_TEXTURE0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, texture[0])
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bitmap, 0)
            GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
            GL.glUniform1i(GL.glGetUniformLocation(program, "atlas"), 0)
            check(GL.glGetError() == GL.GL_NO_ERROR)
        } finally {
            bitmap.recycle()
        }
        character = asset.parts.mapValues { Part(it.value) }
        limbPivots = asset.limbPivots
    }

    private val bones = GL.glGetUniformLocation(program, "bones[0]")
    private val projection = GL.glGetUniformLocation(program, "projection")
    private val model = GL.glGetUniformLocation(program, "model")
    private val tint = GL.glGetUniformLocation(program, "tint")
    private val size = GL.glGetUniformLocation(program, "radii")
    private val material = GL.glGetUniformLocation(program, "material")
    private val night = GL.glGetUniformLocation(program, "night")
    private val glow = GL.glGetUniformLocation(program, "glow")
    private val matrix = FloatArray(16)
    val world = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    fun begin(w: Int, h: Int, span: Float, ground: Float, dusk: Float) {
        GL.glViewport(0, 0, w, h)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        Matrix.orthoM(matrix, 0, -span * w / h / 2, span * w / h / 2, -span * (1 - ground), span * ground, -8f, 8f)
        GL.glUniformMatrix4fv(projection, 1, false, matrix, 0)
        GL.glUniform1f(night, dusk)
    }

    fun poseBody(matrices: FloatArray) {
        GL.glUniformMatrix4fv(bones, matrices.size / 16, false, matrices, 0)
    }

    fun part(
        parent: FloatArray, part: Part, roll: Float = 0f, pitch: Float = 0f,
        yScale: Float = 1f, finish: Int = SKIN, color: Int = 0xFFFFFF,
    ) {
        draw(parent, part.x, part.y, part.z, 1f, yScale, 1f, color, part.mesh,
            roll = roll, pitch = pitch, finish = finish)
    }

    fun draw(
        parent: FloatArray, x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float, rgb: Int,
        mesh: GardenMesh = sphere, roll: Float = 0f, yaw: Float = 0f, pitch: Float = 0f,
        finish: Int = SATIN, strength: Float = 1f,
    ) {
        Matrix.translateM(matrix, 0, parent, 0, x, y, z)
        if (yaw != 0f) Matrix.rotateM(matrix, 0, yaw, 0f, 1f, 0f)
        if (roll != 0f) Matrix.rotateM(matrix, 0, roll, 0f, 0f, 1f)
        if (pitch != 0f) Matrix.rotateM(matrix, 0, pitch, 1f, 0f, 0f)
        GL.glUniformMatrix4fv(model, 1, false, matrix, 0)
        GL.glUniform3f(size, sx, sy, sz)
        GL.glUniform3f(tint, (rgb shr 16) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)
        GL.glUniform1i(material, finish)
        GL.glUniform1f(glow, strength)
        mesh.draw()
    }

    companion object {
        const val SATIN = 0
        const val SKIN = 1
        const val IRIS = 2
        const val LIGHT = 4
        const val SHADOW = 5
    }
}
