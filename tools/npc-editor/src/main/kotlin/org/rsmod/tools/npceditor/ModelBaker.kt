package org.rsmod.tools.npceditor

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.rsmod.tools.itemdesigner.EditableModel

/** One model part placed on the NPC, as the editor page sends it. */
data class PartEdit(
    val model: Int,
    val label: String = "",
    /** Colours this part's source (npc or item) recolours, applied before the user's own. */
    val sourceRecolour: Map<Int, Int> = emptyMap(),
    /** Colours the user changed on this part only. */
    val recolour: Map<Int, Int> = emptyMap(),
    val dx: Int = 0,
    val dy: Int = 0,
    val dz: Int = 0,
    /** Percent. */
    val scale: Int = 100,
    /** Degrees around the vertical axis. */
    val rotate: Int = 0,
    /**
     * True for models already rigged to the base's skeleton (the base's own parts, worn items):
     * their bone labels are kept. Otherwise each vertex takes the label of the nearest vertex of a
     * rigged part, so the addition moves with that part of the body.
     */
    val rigged: Boolean = true,
    val visible: Boolean = true,
    /** Flips the part left to right (a right-hand weapon becomes a left-hand one). */
    val mirror: Boolean = false,
    /** When set, every vertex gets this bone label, e.g. [RIGHT_HAND] or [LEFT_HAND]. */
    val bone: Int? = null,
    /** Freehand sculpting: vertex index to its [x, y, z] nudge, in the model's own units. */
    val moves: Map<Int, List<Double>> = emptyMap(),
    /** Freehand painting: face index to its final colour (beats every recolour). */
    val paint: Map<Int, Int> = emptyMap(),
    /** Faces rubbed out with the eraser. */
    val hidden: Set<Int> = emptySet(),
) {
    companion object {
        /** Player skeleton label of the main-hand weapon. */
        const val RIGHT_HAND = 50
        /** Player skeleton label of the off-hand weapon (dual-wield animations move it). */
        const val LEFT_HAND = 161
    }
}

/** Merges the edited parts into one model with every colour baked in. */
object ModelBaker {
    fun bake(parts: List<Pair<PartEdit, EditableModel>>, recolour: Map<Int, Int>): EditableModel {
        val placed = parts.filter { it.first.visible }.map { (edit, model) -> edit to place(edit, model, recolour) }
        require(placed.isNotEmpty()) { "The NPC has no visible parts" }

        val rigged = placed.filter { it.first.rigged && it.first.bone == null }.map { it.second }
        val merged =
            placed.map { (edit, model) ->
                when {
                    edit.bone != null -> model.copy(vskin = IntArray(model.vertexCount) { edit.bone })
                    edit.rigged || rigged.isEmpty() -> model
                    else -> rigTo(model, rigged)
                }
            }

        val vx = merged.flatMap { it.vx.asList() }.toIntArray()
        val vy = merged.flatMap { it.vy.asList() }.toIntArray()
        val vz = merged.flatMap { it.vz.asList() }.toIntArray()
        val vskin = merged.flatMap { it.vskin.asList() }.toIntArray()
        val fa = ArrayList<Int>()
        val fb = ArrayList<Int>()
        val fc = ArrayList<Int>()
        var base = 0
        for (m in merged) {
            m.fa.forEach { fa += it + base }
            m.fb.forEach { fb += it + base }
            m.fc.forEach { fc += it + base }
            base += m.vertexCount
        }
        return EditableModel(
            vx = vx,
            vy = vy,
            vz = vz,
            vskin = vskin,
            fa = fa.toIntArray(),
            fb = fb.toIntArray(),
            fc = fc.toIntArray(),
            color = merged.flatMap { it.color.asList() }.toIntArray(),
            alpha = merged.flatMap { it.alpha.asList() }.toIntArray(),
            priority = merged.flatMap { it.priority.asList() }.toIntArray(),
            flat = merged.flatMap { it.flat.asList() }.toBooleanArray(),
        )
    }

    private fun place(edit: PartEdit, source: EditableModel, recolour: Map<Int, Int>): EditableModel {
        val model = sculpted(edit, source)
        val rad = Math.toRadians(edit.rotate.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        val k = edit.scale / 100.0
        val n = model.vertexCount
        val vx = IntArray(n)
        val vz = IntArray(n)
        val flip = if (edit.mirror) -1 else 1
        for (i in 0 until n) {
            val x = model.vx[i] * k * flip
            val z = model.vz[i] * k
            vx[i] = (x * c - z * s).roundToInt() + edit.dx
            vz[i] = (x * s + z * c).roundToInt() + edit.dz
        }
        val vy = IntArray(n) { (model.vy[it] * k).roundToInt() + edit.dy }
        // Mirroring turns every triangle inside out; swapping two corners turns it back.
        val fb = if (edit.mirror) model.fc else model.fb
        val fc = if (edit.mirror) model.fb else model.fc
        val color =
            IntArray(model.faceCount) { f ->
                edit.paint[f]?.let { return@IntArray it }
                var col = model.color[f]
                col = edit.sourceRecolour[col] ?: col
                col = edit.recolour[col] ?: col
                recolour[col] ?: col
            }
        return dropHidden(edit, model.copy(vx = vx, vy = vy, vz = vz, fb = fb, fc = fc, color = color))
    }

    /** The model with its freehand vertex nudges applied. */
    private fun sculpted(edit: PartEdit, model: EditableModel): EditableModel {
        if (edit.moves.isEmpty()) return model
        val vx = model.vx.copyOf()
        val vy = model.vy.copyOf()
        val vz = model.vz.copyOf()
        for ((i, d) in edit.moves) {
            if (i !in 0 until model.vertexCount || d.size < 3) continue
            vx[i] = (vx[i] + d[0]).roundToInt()
            vy[i] = (vy[i] + d[1]).roundToInt()
            vz[i] = (vz[i] + d[2]).roundToInt()
        }
        return model.copy(vx = vx, vy = vy, vz = vz)
    }

    /** Leaves out the faces rubbed out with the eraser. */
    private fun dropHidden(edit: PartEdit, model: EditableModel): EditableModel {
        if (edit.hidden.isEmpty()) return model
        val keep = (0 until model.faceCount).filter { it !in edit.hidden }
        fun IntArray.kept() = IntArray(keep.size) { this[keep[it]] }
        return model.copy(
            fa = model.fa.kept(),
            fb = model.fb.kept(),
            fc = model.fc.kept(),
            color = model.color.kept(),
            alpha = model.alpha.kept(),
            priority = model.priority.kept(),
            flat = BooleanArray(keep.size) { model.flat[keep[it]] },
        )
    }

    private fun rigTo(model: EditableModel, rigged: List<EditableModel>): EditableModel {
        val skins = IntArray(model.vertexCount)
        for (i in 0 until model.vertexCount) {
            var best = Long.MAX_VALUE
            var label = 0
            for (r in rigged) {
                for (j in 0 until r.vertexCount) {
                    val dx = (r.vx[j] - model.vx[i]).toLong()
                    val dy = (r.vy[j] - model.vy[i]).toLong()
                    val dz = (r.vz[j] - model.vz[i]).toLong()
                    val d = dx * dx + dy * dy + dz * dz
                    if (d < best) {
                        best = d
                        label = r.vskin[j]
                    }
                }
            }
            skins[i] = label
        }
        return model.copy(vskin = skins)
    }
}
