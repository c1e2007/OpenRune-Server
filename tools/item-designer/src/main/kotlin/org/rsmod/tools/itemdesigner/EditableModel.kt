package org.rsmod.tools.itemdesigner

import dev.openrune.definition.type.model.ModelType

/**
 * A model in the plain shape the designer edits and the classic OSRS model format stores:
 * vertices, triangles, one colour per triangle (Jagex HSL16), and the per-vertex bone labels that
 * make worn models follow the player's animations.
 *
 * Coordinates are classic model units (versioned meshes are scaled down on load). OSRS models are
 * y-down: more negative y is higher up.
 */
data class EditableModel(
    val vx: IntArray,
    val vy: IntArray,
    val vz: IntArray,
    /** Bone label per vertex (0 when unlabelled). */
    val vskin: IntArray,
    val fa: IntArray,
    val fb: IntArray,
    val fc: IntArray,
    /** Jagex HSL16 colour per triangle. */
    val color: IntArray,
    /** 0 = opaque ... 255 = invisible. */
    val alpha: IntArray,
    /** Draw priority per triangle (0-10). */
    val priority: IntArray,
    /** True for flat shading, false for smooth. */
    val flat: BooleanArray,
) {
    val vertexCount: Int
        get() = vx.size

    val faceCount: Int
        get() = fa.size

    companion object {
        /** Colour used for faces that were textured; the designer paints over them as needed. */
        const val TEXTURED_FALLBACK_COLOR: Int = (0 shl 10) or (0 shl 7) or 70

        fun from(model: ModelType, recolor: Map<Int, Int> = emptyMap()): EditableModel {
            val faces = model.triangleCount
            val vertices = model.vertexCount
            val textures = model.triangleTextures
            val colors =
                IntArray(faces) { i ->
                    val textured = textures != null && textures[i] != -1
                    val base = if (textured) TEXTURED_FALLBACK_COLOR else model.triangleColors!![i].toInt() and 0xFFFF
                    recolor[base] ?: base
                }
            val modelPriority = model.renderPriority
            return EditableModel(
                vx = model.vertexPositionsX!!.copyOf(vertices),
                vy = model.vertexPositionsY!!.copyOf(vertices),
                vz = model.vertexPositionsZ!!.copyOf(vertices),
                vskin = model.vertexSkins?.copyOf(vertices) ?: IntArray(vertices),
                fa = model.triangleVertex1!!.copyOf(faces),
                fb = model.triangleVertex2!!.copyOf(faces),
                fc = model.triangleVertex3!!.copyOf(faces),
                color = colors,
                alpha = IntArray(faces) { i -> model.triangleAlphas?.get(i)?.and(0xFF) ?: 0 },
                priority = IntArray(faces) { i -> model.triangleRenderPriorities?.get(i) ?: modelPriority },
                flat = BooleanArray(faces) { i -> (model.triangleRenderTypes?.get(i) ?: 0) and 1 == 1 },
            )
        }
    }
}
