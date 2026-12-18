package com.rehealth.genie.ui.garden

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal data class SpiritPart(
    val x: Float,
    val y: Float,
    val z: Float,
    val vertices: ByteBuffer,
    val indices: ByteBuffer,
)

/**
 * The fixed GLB layout emitted by tools/spirit/build.py. Only used on the packaged
 * resource. Motion comes from the live garden, not the viewer's animation clips.
 */
internal class SpiritModel(bytes: ByteArray) {
    val parts: Map<String, SpiritPart>
    val atlas: ByteArray

    init {
        val file = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(file.int == 0x46546C67 && file.int == 2 && file.int == bytes.size)
        val jsonSize = file.int
        require(file.int == 0x4E4F534A && jsonSize in 1..file.remaining())
        val doc = JSONObject(String(bytes, file.position(), jsonSize, Charsets.UTF_8))
        file.position(file.position() + jsonSize)
        val binSize = file.int
        require(file.int == 0x004E4942 && binSize == file.remaining())
        val base = file.position()
        val views = doc.getJSONArray("bufferViews")
        val accessors = doc.getJSONArray("accessors")

        fun block(index: Int): ByteBuffer {
            val view = views.getJSONObject(index)
            val offset = view.optInt("byteOffset", 0)
            val size = view.getInt("byteLength")
            require(view.getInt("buffer") == 0 && size > 0 && offset in 0..(binSize - size))
            return ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(bytes, base + offset, size)
                flip()
            }
        }

        val nodes = doc.getJSONArray("nodes")
        val meshes = doc.getJSONArray("meshes")
        parts = buildMap {
            for (i in 0 until nodes.length()) {
                val node = nodes.getJSONObject(i)
                if (!node.has("mesh")) continue
                val name = node.getString("name")
                val pos = node.getJSONArray("translation")
                val primitive = meshes.getJSONObject(node.getInt("mesh"))
                    .getJSONArray("primitives").getJSONObject(0)
                val attributes = primitive.getJSONObject("attributes")
                fun attribute(key: String) = accessors.getJSONObject(attributes.getInt(key))
                val position = attribute("POSITION")
                val vertexView = position.getInt("bufferView")
                val count = position.getInt("count")
                require(views.getJSONObject(vertexView).getInt("byteStride") == 32 && count in 1..65535)
                fun checkLayout(field: JSONObject, type: String, offset: Int) {
                    require(field.getInt("bufferView") == vertexView && field.getInt("count") == count)
                    require(field.getInt("componentType") == 5126 && field.getString("type") == type)
                    require(field.optInt("byteOffset", 0) == offset)
                }
                checkLayout(position, "VEC3", 0)
                checkLayout(attribute("NORMAL"), "VEC3", 12)
                checkLayout(attribute("TEXCOORD_0"), "VEC2", 24)
                val indices = accessors.getJSONObject(primitive.getInt("indices"))
                require(indices.getInt("componentType") == 5123 && indices.optInt("byteOffset", 0) == 0)
                val vertices = block(vertexView)
                val triangles = block(indices.getInt("bufferView"))
                require(vertices.remaining() == count * 32 && triangles.remaining() % 6 == 0)
                require(triangles.remaining() / 2 == indices.getInt("count"))
                put(name, SpiritPart(
                    pos.getDouble(0).toFloat(), pos.getDouble(1).toFloat(), pos.getDouble(2).toFloat(),
                    vertices, triangles,
                ))
            }
        }
        require(parts.keys == setOf("Body", "Head", "Leaves", "ArmL", "ArmR", "FootL", "FootR", "EyeL", "EyeR"))
        val png = block(doc.getJSONArray("images").getJSONObject(0).getInt("bufferView"))
        atlas = ByteArray(png.remaining()).also { png.get(it) }
    }
}
