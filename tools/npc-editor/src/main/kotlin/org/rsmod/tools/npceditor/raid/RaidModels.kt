package org.rsmod.tools.npceditor.raid

import java.io.File
import org.rsmod.tools.itemdesigner.ClassicModelEncoder
import org.rsmod.tools.itemdesigner.EditableModel

/**
 * Generates the Sanctum raid's own architecture models (walls, columns, doors, floor tiles) as
 * classic OSRS models, so the rooms are built from geometry made for them rather than reused kits.
 *
 * Conventions (from the game's own models): units are 128 per tile, y points down (negative y is
 * up), a straight wall lies along the tile's west edge (x -64..), a floor decal lies in the y = 0
 * plane over x/z -64..64, and a face is visible from the side its (b - a) x (c - a) points to.
 *
 * Usage: RaidModels <output dir>. Writes `<name>.dat` per model.
 */
fun main(args: Array<String>) {
    val out = File(args.getOrElse(0) { "content/bosses/dezion/pack/src/main/resources/pack/models" })
    out.mkdirs()
    val models = SanctumModels.all()
    for ((name, mesh) in models) {
        val model = mesh.build()
        File(out, "$name.dat").writeBytes(ClassicModelEncoder.encode(model))
        println("$name: ${model.vertexCount} vertices, ${model.faceCount} faces")
    }
}

/** Jagex HSL16: hue 0-63, saturation 0-7, lightness 0-127. */
fun hsl(h: Int, s: Int, l: Int): Int = (h shl 10) or (s shl 7) or l

data class V(val x: Double, val y: Double, val z: Double) {
    operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
    fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun dot(o: V) = x * o.x + y * o.y + z * o.z
}

/** A small mesh builder: every quad is turned to face [outward]. */
class Mesh {
    private val verts = ArrayList<V>()
    private val faces = ArrayList<IntArray>() // a, b, c, colour

    fun quad(a: V, b: V, c: V, d: V, color: Int, outward: V) {
        tri(a, b, c, color, outward)
        tri(a, c, d, color, outward)
    }

    fun tri(a: V, b: V, c: V, color: Int, outward: V) {
        val n = (b - a).cross(c - a)
        if (n.dot(outward) >= 0) add(a, b, c, color) else add(a, c, b, color)
    }

    private fun add(a: V, b: V, c: V, color: Int) {
        faces += intArrayOf(index(a), index(b), index(c), color)
    }

    private fun index(v: V): Int {
        val r = V(Math.round(v.x).toDouble(), Math.round(v.y).toDouble(), Math.round(v.z).toDouble())
        val i = verts.indexOf(r)
        if (i >= 0) return i
        verts += r
        return verts.size - 1
    }

    /** Axis-aligned box; [skip] names faces to leave out ("bottom", "west", ...). */
    fun box(x0: Number, x1: Number, y0: Number, y1: Number, z0: Number, z1: Number, color: Int, vararg skip: String, top: Int = color) {
        val ax = x0.toDouble(); val bx = x1.toDouble(); val ay = y0.toDouble(); val by = y1.toDouble(); val az = z0.toDouble(); val bz = z1.toDouble()
        val lowY = maxOf(ay, by); val highY = minOf(ay, by) // y down: the top is the smaller y
        fun p(x: Double, y: Double, z: Double) = V(x, y, z)
        if ("top" !in skip) quad(p(ax, highY, az), p(bx, highY, az), p(bx, highY, bz), p(ax, highY, bz), top, V(0.0, -1.0, 0.0))
        if ("bottom" !in skip) quad(p(ax, lowY, az), p(bx, lowY, az), p(bx, lowY, bz), p(ax, lowY, bz), color, V(0.0, 1.0, 0.0))
        if ("west" !in skip) quad(p(ax, lowY, az), p(ax, highY, az), p(ax, highY, bz), p(ax, lowY, bz), color, V(-1.0, 0.0, 0.0))
        if ("east" !in skip) quad(p(bx, lowY, az), p(bx, highY, az), p(bx, highY, bz), p(bx, lowY, bz), color, V(1.0, 0.0, 0.0))
        if ("south" !in skip) quad(p(ax, lowY, az), p(bx, lowY, az), p(bx, highY, az), p(ax, highY, az), color, V(0.0, 0.0, -1.0))
        if ("north" !in skip) quad(p(ax, lowY, bz), p(bx, lowY, bz), p(bx, highY, bz), p(ax, highY, bz), color, V(0.0, 0.0, 1.0))
    }

    /** Regular prism around the y axis (centre cx, cz) from y0 down/up to y1. */
    fun prism(cx: Double, cz: Double, radius: Double, y0: Double, y1: Double, sides: Int, color: Int, caps: Boolean = true, topRadius: Double = radius) {
        val lowY = maxOf(y0, y1); val highY = minOf(y0, y1)
        val rLow = if (y0 >= y1) radius else topRadius
        val rHigh = if (y0 >= y1) topRadius else radius
        val off = Math.PI / sides
        for (i in 0 until sides) {
            val a0 = 2 * Math.PI * i / sides + off; val a1 = 2 * Math.PI * (i + 1) / sides + off
            val mid = (a0 + a1) / 2
            val out = V(Math.cos(mid), 0.0, Math.sin(mid))
            quad(
                V(cx + rLow * Math.cos(a0), lowY, cz + rLow * Math.sin(a0)),
                V(cx + rLow * Math.cos(a1), lowY, cz + rLow * Math.sin(a1)),
                V(cx + rHigh * Math.cos(a1), highY, cz + rHigh * Math.sin(a1)),
                V(cx + rHigh * Math.cos(a0), highY, cz + rHigh * Math.sin(a0)),
                color, out,
            )
            if (caps) {
                tri(V(cx, highY, cz), V(cx + rHigh * Math.cos(a0), highY, cz + rHigh * Math.sin(a0)), V(cx + rHigh * Math.cos(a1), highY, cz + rHigh * Math.sin(a1)), color, V(0.0, -1.0, 0.0))
            }
        }
    }

    /** A flat quad in the floor plane (slightly raised so it sits over the tile). */
    fun floorQuad(x0: Number, z0: Number, x1: Number, z1: Number, color: Int, y: Double = -1.0) {
        val ax = x0.toDouble(); val bx = x1.toDouble(); val az = z0.toDouble(); val bz = z1.toDouble()
        quad(V(ax, y, az), V(bx, y, az), V(bx, y, bz), V(ax, y, bz), color, V(0.0, -1.0, 0.0))
    }

    fun floorTri(a: Pair<Number, Number>, b: Pair<Number, Number>, c: Pair<Number, Number>, color: Int, y: Double = -1.0) {
        tri(V(a.first.toDouble(), y, a.second.toDouble()), V(b.first.toDouble(), y, b.second.toDouble()), V(c.first.toDouble(), y, c.second.toDouble()), color, V(0.0, -1.0, 0.0))
    }

    fun build(): EditableModel {
        val n = verts.size
        return EditableModel(
            vx = IntArray(n) { verts[it].x.toInt() },
            vy = IntArray(n) { verts[it].y.toInt() },
            vz = IntArray(n) { verts[it].z.toInt() },
            vskin = IntArray(n),
            fa = IntArray(faces.size) { faces[it][0] },
            fb = IntArray(faces.size) { faces[it][1] },
            fc = IntArray(faces.size) { faces[it][2] },
            color = IntArray(faces.size) { faces[it][3] },
            alpha = IntArray(faces.size),
            priority = IntArray(faces.size),
            flat = BooleanArray(faces.size) { true },
        )
    }
}

/** The Sanctum's architectural kit. */
object SanctumModels {
    // Palette
    val PLINTH = hsl(0, 0, 9)
    val WOOD = hsl(4, 3, 15)
    val WOOD_PANEL = hsl(4, 3, 20)
    val WOOD_DARK = hsl(4, 3, 10)
    val BRASS = hsl(7, 5, 46)
    val BRASS_DARK = hsl(7, 5, 32)
    val PLASTER = hsl(0, 5, 19)
    val PLASTER_SHADOW = hsl(0, 5, 14)
    val CORNICE = hsl(0, 0, 8)
    val MARBLE_A = hsl(42, 1, 11)
    val MARBLE_B = hsl(42, 1, 14)
    val MARBLE_VEIN = hsl(42, 1, 22)
    val GROUT = hsl(6, 2, 22)
    val RUNNER = hsl(0, 6, 17)
    val RUNNER_DARK = hsl(0, 6, 12)
    val GOLD = hsl(7, 6, 52)
    val BACK = hsl(0, 3, 9)

    const val WALL_TOP = -300.0

    fun all(): Map<String, Mesh> =
        mapOf(
            "sanctum_wall" to wall(panel = true),
            "sanctum_wall_end" to wall(panel = false),
            "sanctum_column" to column(),
            "sanctum_door" to door(),
            "sanctum_floor_a" to marble(MARBLE_A, veinSeed = 1),
            "sanctum_floor_b" to marble(MARBLE_B, veinSeed = 2),
            "sanctum_runner" to runner(edge = false),
            "sanctum_runner_edge" to runner(edge = true),
            "sanctum_medallion" to medallion(),
        ) + (0 until 4).flatMap { i -> (0 until 4).map { j -> "sanctum_sigil_${i}_$j" to sigilTile(i, j) } }

    /**
     * Straight wall on the west edge: black stone plinth, lacquered wainscot with a recessed panel,
     * brass chair rail, oxblood plaster, and a stepped black cornice with a brass line.
     */
    fun wall(panel: Boolean): Mesh =
        Mesh().apply {
            val z0 = -64; val z1 = 64
            box(-64, -40, 0, -24, z0, z1, PLINTH, "bottom", "west")                     // plinth
            box(-64, -46, -24, -112, z0, z1, WOOD, "bottom", "west", "top")              // wainscot
            if (panel) {
                box(-46, -44, -36, -100, -48, 48, WOOD_PANEL, "bottom", "west", "top")   // raised panel
                box(-44, -42, -44, -92, -40, 40, WOOD_DARK, "bottom", "west", "top")     // panel centre
            }
            box(-64, -41, -112, -120, z0, z1, BRASS, "west")                            // chair rail
            box(-64, -50, -120, -264, z0, z1, PLASTER, "bottom", "west", "top")          // plaster
            box(-50, -49, -150, -250, -60, -54, PLASTER_SHADOW, "bottom", "west", "top") // faint pilaster seams
            box(-50, -49, -150, -250, 54, 60, PLASTER_SHADOW, "bottom", "west", "top")
            box(-64, -45, -264, -270, z0, z1, BRASS_DARK, "west")                       // brass line
            box(-64, -40, -270, -286, z0, z1, CORNICE, "west")                          // cornice step 1
            box(-64, -34, -286, WALL_TOP.toInt(), z0, z1, CORNICE, "west")              // cornice step 2
            backFace()
        }

    /** The wall's outer side, seen when the camera looks at a wall from behind. */
    private fun Mesh.backFace() {
        quad(V(-64.0, 0.0, -64.0), V(-64.0, WALL_TOP, -64.0), V(-64.0, WALL_TOP, 64.0), V(-64.0, 0.0, 64.0), BACK, V(-1.0, 0.0, 0.0))
        quad(V(-65.0, -24.0, -64.0), V(-65.0, -30.0, -64.0), V(-65.0, -30.0, 64.0), V(-65.0, -24.0, 64.0), BRASS_DARK, V(-1.0, 0.0, 0.0))
    }

    /** Freestanding column: plinth, octagonal black-marble shaft with brass rings, flared capital. */
    fun column(): Mesh =
        Mesh().apply {
            box(-50, 50, 0, -22, -50, 50, PLINTH, "bottom")
            box(-42, 42, -22, -34, -42, 42, CORNICE, "bottom")
            prism(0.0, 0.0, 30.0, -34.0, -40.0, 8, BRASS, caps = false)
            prism(0.0, 0.0, 26.0, -40.0, -250.0, 8, MARBLE_B, caps = false)
            prism(0.0, 0.0, 30.0, -250.0, -256.0, 8, BRASS, caps = false)
            prism(0.0, 0.0, 28.0, -256.0, -280.0, 8, CORNICE, caps = false, topRadius = 38.0)
            box(-38, 38, -280, -288, -38, 38, BRASS_DARK, "bottom")
            box(-34, 34, -288, -296, -34, 34, CORNICE, "bottom")
        }

    /** One leaf of the double door: studded dark wood in a stone frame, as tall as the walls. */
    fun door(): Mesh =
        Mesh().apply {
            val z0 = -64; val z1 = 64
            box(-64, -44, 0, -6, z0, z1, PLINTH, "bottom", "west")                     // threshold
            box(-62, -50, -6, -226, -60, 60, WOOD, "bottom", "west")                   // leaf
            box(-50, -48, -20, -100, -48, 48, WOOD_DARK, "bottom", "west", "top")      // lower panel
            box(-50, -48, -126, -210, -48, 48, WOOD_DARK, "bottom", "west", "top")     // upper panel
            for (zz in listOf(-40, 40)) for (yy in listOf(-30, -90, -136, -200)) box(-48, -45, yy, yy - 8, zz - 4, zz + 4, BRASS, "bottom", "west")
            box(-50, -46, -108, -118, -60, 60, BRASS_DARK, "bottom", "west")          // brass band
            box(-50, -44, -100, -124, 44, 56, BRASS, "bottom", "west")                // handle plate
            box(-64, -40, -226, -264, z0, z1, CORNICE, "bottom", "west")               // lintel
            box(-64, -42, -264, -270, z0, z1, BRASS, "west")
            box(-64, -34, -270, WALL_TOP.toInt(), z0, z1, CORNICE, "west")
            backFace()
            box(-64, -44, -6, -226, -64, -60, BRASS_DARK, "bottom", "west")            // jambs
            box(-64, -44, -6, -226, 60, 64, BRASS_DARK, "bottom", "west")
        }

    /** Black marble tile with bronze grout and a pale vein. */
    fun marble(base: Int, veinSeed: Int): Mesh =
        Mesh().apply {
            floorQuad(-64, -64, 64, -60, GROUT); floorQuad(-64, 60, 64, 64, GROUT)
            floorQuad(-64, -60, -60, 60, GROUT); floorQuad(60, -60, 64, 60, GROUT)
            floorQuad(-60, -60, 60, 60, base)
            val v = if (veinSeed == 1) listOf(-50 to -20, 10 to 4, 52 to 30) else listOf(-40 to 48, -6 to 6, 46 to -44)
            for (i in 0 until v.size - 1) {
                val (ax, az) = v[i]; val (bx, bz) = v[i + 1]
                floorTri(ax to az, bx to bz, bx to bz + 3, MARBLE_VEIN, y = -1.5)
            }
        }

    /** Oxblood runner; the edge variant has a gold border along its west side (rotate per side). */
    fun runner(edge: Boolean): Mesh =
        Mesh().apply {
            if (edge) {
                floorQuad(-64, -64, -54, 64, GOLD)
                floorQuad(-54, -64, -48, 64, RUNNER_DARK)
                floorQuad(-48, -64, 64, 64, RUNNER)
            } else {
                floorQuad(-64, -64, 64, 64, RUNNER)
                floorTri(0 to -26, 26 to 0, 0 to 26, GOLD, y = -1.5)
                floorTri(0 to -26, 0 to 26, -26 to 0, GOLD, y = -1.5)
                floorTri(0 to -14, 14 to 0, 0 to 14, RUNNER_DARK, y = -2.0)
                floorTri(0 to -14, 0 to 14, -14 to 0, RUNNER_DARK, y = -2.0)
            }
        }

    /**
     * One tile of the 4x4 Sigil of the Sanctum inlaid in the lobby floor: a gold ring, a brass
     * inner ring, an oxblood field and a gold eight-pointed star around a blood-red eye. The sigil
     * is centred on the shared corner of the middle four tiles; each tile draws its own part,
     * rasterised into strips of a 32 x 32 grid.
     */
    fun sigilTile(i: Int, j: Int): Mesh =
        Mesh().apply {
            val cells = 32
            val step = 128.0 / cells
            val cx = (i - 1.5) * 128
            val cz = (j - 1.5) * 128
            fun colourAt(x: Double, z: Double): Int {
                val ex = x + cx; val ez = z + cz
                val r = Math.hypot(ex, ez)
                if (r > 240) return MARBLE_A
                if (r > 224) return GOLD
                if (r > 212) return RUNNER_DARK
                if (r > 204) return BRASS
                // eight-pointed star
                val a = Math.toDegrees(Math.atan2(ez, ex)).let { (it % 45 + 45) % 45 }
                val t = Math.abs(a - 22.5) / 22.5 // 1 at a point, 0 between points
                val edge = 70 + (165 - 70) * t
                if (r < 16) return GOLD
                if (r < 34) return RUNNER_DARK
                if (r < 42) return GOLD
                if (r < edge) return if (r < edge - 10) GOLD else BRASS_DARK
                return RUNNER
            }
            for (row in 0 until cells) {
                val z0 = -64 + row * step; val z1 = z0 + step
                var start = 0
                var colour = colourAt(-64 + step / 2, z0 + step / 2)
                for (col in 1..cells) {
                    val c = if (col < cells) colourAt(-64 + col * step + step / 2, z0 + step / 2) else -1
                    if (c != colour) {
                        floorQuad(-64 + start * step, z0, -64 + col * step, z1, colour)
                        start = col
                        colour = c
                    }
                }
            }
        }

    /** Alcove floor: marble with a brass-ringed oxblood medallion. */
    fun medallion(): Mesh =
        Mesh().apply {
            floorQuad(-64, -64, 64, 64, MARBLE_A)
            val sides = 12
            for (i in 0 until sides) {
                val a0 = 2 * Math.PI * i / sides; val a1 = 2 * Math.PI * (i + 1) / sides
                floorTri(0 to 0, (56 * Math.cos(a0)) to (56 * Math.sin(a0)), (56 * Math.cos(a1)) to (56 * Math.sin(a1)), BRASS, y = -1.5)
                floorTri(0 to 0, (48 * Math.cos(a0)) to (48 * Math.sin(a0)), (48 * Math.cos(a1)) to (48 * Math.sin(a1)), RUNNER, y = -2.0)
            }
        }
}
