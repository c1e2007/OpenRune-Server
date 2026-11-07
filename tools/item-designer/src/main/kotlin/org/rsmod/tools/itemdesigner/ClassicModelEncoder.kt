package org.rsmod.tools.itemdesigner

import java.io.ByteArrayOutputStream

/**
 * Writes an [EditableModel] in the classic (unversioned) OSRS model format, the same format as the
 * server's existing custom models and one the client still loads directly.
 *
 * Layout: data blocks in decode order, then an 18-byte header at the end of the file.
 * Triangles are always written with compression type 1 (three explicit indices), every vertex
 * writes all three axes, and per-face priorities, alphas, face types and vertex labels are
 * always included. Textures are not written (textured faces were turned into colours on load).
 */
object ClassicModelEncoder {
    fun encode(model: EditableModel): ByteArray {
        require(model.vertexCount in 1..65535) { "Vertex count out of range: ${model.vertexCount}" }
        require(model.faceCount in 1..65535) { "Face count out of range: ${model.faceCount}" }

        val vertexFlags = ByteArrayOutputStream()
        val xs = ByteArrayOutputStream()
        val ys = ByteArrayOutputStream()
        val zs = ByteArrayOutputStream()
        var lastX = 0
        var lastY = 0
        var lastZ = 0
        for (v in 0 until model.vertexCount) {
            var flags = 0
            val dx = model.vx[v] - lastX
            val dy = model.vy[v] - lastY
            val dz = model.vz[v] - lastZ
            if (dx != 0) {
                flags = flags or 1
                writeSmart(xs, dx)
            }
            if (dy != 0) {
                flags = flags or 2
                writeSmart(ys, dy)
            }
            if (dz != 0) {
                flags = flags or 4
                writeSmart(zs, dz)
            }
            vertexFlags.write(flags)
            lastX = model.vx[v]
            lastY = model.vy[v]
            lastZ = model.vz[v]
        }

        val compressTypes = ByteArrayOutputStream()
        val indices = ByteArrayOutputStream()
        var last = 0
        for (f in 0 until model.faceCount) {
            compressTypes.write(1)
            for (vertex in intArrayOf(model.fa[f], model.fb[f], model.fc[f])) {
                require(vertex in 0 until model.vertexCount) { "Face $f uses missing vertex $vertex" }
                writeSmart(indices, vertex - last)
                last = vertex
            }
        }

        val out = ByteArrayOutputStream()
        out.write(vertexFlags.toByteArray())
        out.write(compressTypes.toByteArray())
        for (f in 0 until model.faceCount) out.write(model.priority[f].coerceIn(0, 255))
        // (no triangle skins)
        for (f in 0 until model.faceCount) out.write(if (model.flat[f]) 1 else 0)
        for (v in 0 until model.vertexCount) out.write(model.vskin[v].coerceIn(0, 255))
        for (f in 0 until model.faceCount) out.write(model.alpha[f].coerceIn(0, 255))
        val indexBytes = indices.toByteArray()
        out.write(indexBytes)
        for (f in 0 until model.faceCount) writeShort(out, model.color[f] and 0xFFFF)
        // (no texture triangles)
        val xBytes = xs.toByteArray()
        val yBytes = ys.toByteArray()
        val zBytes = zs.toByteArray()
        out.write(xBytes)
        out.write(yBytes)
        out.write(zBytes)

        // 18-byte header.
        writeShort(out, model.vertexCount)
        writeShort(out, model.faceCount)
        out.write(0) // texture triangle count
        out.write(1) // has face types
        out.write(255) // per-face priorities
        out.write(1) // has alphas
        out.write(0) // has triangle skins
        out.write(1) // has vertex skins
        writeShort(out, checkedLength(xBytes.size))
        writeShort(out, checkedLength(yBytes.size))
        writeShort(out, checkedLength(zBytes.size))
        writeShort(out, checkedLength(indexBytes.size))
        return out.toByteArray()
    }

    /** Jagex signed "short smart": one byte for -64..63, otherwise two bytes for -16384..16383. */
    private fun writeSmart(out: ByteArrayOutputStream, value: Int) {
        if (value in -64..63) {
            out.write(value + 64)
        } else {
            require(value in -16384..16383) { "Value out of smart range: $value" }
            writeShort(out, value + 49152)
        }
    }

    private fun writeShort(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun checkedLength(length: Int): Int {
        require(length <= 65535) { "Model data block too large: $length bytes" }
        return length
    }
}
