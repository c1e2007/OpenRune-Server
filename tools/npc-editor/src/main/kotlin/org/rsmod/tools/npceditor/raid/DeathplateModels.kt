package org.rsmod.tools.npceditor.raid

import dev.openrune.cache.filestore.definition.ModelDecoder
import dev.openrune.definition.type.model.MeshDecodingOption
import dev.openrune.filesystem.Cache
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import org.rsmod.tools.itemdesigner.ClassicModelEncoder
import org.rsmod.tools.itemdesigner.EditableModel

/**
 * Builds the Deathplate set and Weapon XX as worn/inventory models.
 *
 * Armour: the Torva worn models are the fitted base layer (they hug the player body and carry the
 * player skeleton's bone labels). They are repainted in the Deathplate palette, and the set's own
 * geometry is generated on top and bound to the right bones: the chest ribcage, the rib-clamped
 * domed pauldrons, the oxblood skirt, the thigh rib bands and knee spikes, the face cage, brow band
 * and three horns, and a blood-eye gem on every piece.
 *
 * Weapon XX is generated outright (stock, rib limbs, string, crescent throwing axe), laid along the
 * heavy ballista's grip axis so the ballista animations hold it correctly.
 *
 * Model space: y down (negative is up), the player's front is -z, the player's right is -x.
 *
 * Usage: DeathplateModels <cache dir> <output dir>
 */
fun main(args: Array<String>) {
    val cache = Cache.load(File(args.getOrElse(0) { ".data/cache/LIVE" }).toPath())
    val out = File(args.getOrElse(1) { "content/bosses/dezion/pack/src/main/resources/pack/models" })
    out.mkdirs()
    val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
    fun base(id: Int) = EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" })

    val models =
        linkedMapOf(
            "deathplate_helm_m" to Deathplate.helm(base(ANKOU_MASK_M)),
            "deathplate_helm_f" to Deathplate.helm(base(ANKOU_MASK_F)),
            "deathplate_body_m" to Deathplate.body(base(TORVA_BODY_M)),
            "deathplate_body_f" to Deathplate.body(base(TORVA_BODY_F)),
            "deathplate_legs_m" to Deathplate.legs(base(TORVA_LEGS_M)),
            "deathplate_legs_f" to Deathplate.legs(base(TORVA_LEGS_F)),
            // dual wield: the crossbow in the right hand, the axe in the left (as Dezion holds them)
            "weapon_xx" to Deathplate.dualWield(base(DHCB_WORN), base(DHAROK_AXE_WORN), axeInHand = true),
            "weapon_xx_axeless" to Deathplate.dualWield(base(DHCB_WORN), base(DHAROK_AXE_WORN), axeInHand = false),
        )
    // inventory models: the worn male pieces centred for the icon camera
    for (piece in listOf("helm", "body", "legs")) models["deathplate_${piece}_inv"] = Deathplate.inventory(models.getValue("deathplate_${piece}_m"))
    models["weapon_xx_inv"] = Deathplate.dualWieldInventory()
    // the admin joke sword, held like the colossal blade
    models["admin_sword"] = Deathplate.jokeSwordLike(base(COLOSSAL_BLADE_WORN))
    models["admin_sword_inv"] = Deathplate.jokeSwordInventory()
    // the flying boss: the same model without the handle, flying head first, on the ghost's body bone
    val bossModels = File("content/bosses/custom-bosses/pack/src/main/resources/pack/models")
    File(bossModels, "custom_npc_flying_willy.dat").writeBytes(ClassicModelEncoder.encode(Deathplate.flyingBoss()))
    for ((name, model) in models) {
        File(out, "$name.dat").writeBytes(ClassicModelEncoder.encode(model))
        println("$name: ${model.vertexCount} vertices, ${model.faceCount} faces")
    }
}

private const val ANKOU_MASK_M = 31747
private const val ANKOU_MASK_F = 31825
private const val TORVA_BODY_M = 49450
private const val TORVA_BODY_F = 49454
private const val TORVA_LEGS_M = 49448
private const val TORVA_LEGS_F = 49453
private const val BALLISTA_WORN = 31236
private const val DHCB_WORN = 42741
private const val DHAROK_AXE_WORN = 6702
private const val COLOSSAL_BLADE_WORN = 44795

object Deathplate {
    // The Deathplate palette (matches DEATHPLATE.md, in Jagex HSL). Steel is a neutral gunmetal:
    // any saturation at the blue hues reads purple in game.
    val STEEL_SH = hsl(38, 0, 16)
    val STEEL = hsl(38, 0, 30)
    val STEEL_HI = hsl(38, 0, 54)
    val BONE_SH = hsl(7, 2, 56)
    val BONE = hsl(7, 2, 80)
    val CLOTH_SH = hsl(0, 5, 18)
    val CLOTH = hsl(0, 5, 27)
    val BRASS_SH = hsl(7, 4, 30)
    val BRASS = hsl(7, 5, 44)
    val BRASS_HI = hsl(8, 6, 60)
    val EYE = hsl(0, 7, 44)

    // Player skeleton labels (from the Torva and ballista worn models).
    const val HEAD = 1
    const val TORSO = 8
    const val RIGHT_SHOULDER = 21
    const val LEFT_SHOULDER = 25
    const val PELVIS = 41
    const val RIGHT_UPPER_THIGH = 44
    const val LEFT_UPPER_THIGH = 43
    const val RIGHT_THIGH = 33
    const val LEFT_THIGH = 36
    const val RIGHT_KNEE = 31
    const val LEFT_KNEE = 37
    const val RIGHT_HAND = 50

    /**
     * Repaints a game model in the Deathplate palette: gold trims become brass, reds oxblood, the
     * rest gunmetal. Each face keeps its own lightness (compressed into the material's range), so
     * the base model's sculpted plate shading survives instead of collapsing into three flat tones.
     */
    fun repaint(m: EditableModel): EditableModel {
        fun span(l: Int, lo: Int, hi: Int) = lo + (hi - lo) * l / 127
        val colors =
            IntArray(m.faceCount) { f ->
                val c = m.color[f]
                val h = (c shr 10) and 63; val s = (c shr 7) and 7; val l = c and 127
                when {
                    s >= 3 && h in 5..12 -> hsl(7, 5, span(l, 22, 70))
                    s >= 3 && (h <= 2 || h >= 60) -> hsl(0, 5, span(l, 14, 34))
                    else -> hsl(38, 0, span(l, 10, 62))
                }
            }
        return m.copy(color = colors, alpha = IntArray(m.faceCount))
    }

    /**
     * The inventory model for a worn piece: the same mesh moved so it stands on the origin, centred
     * in x and z, as Jagex's inventory models do (the icon camera centres on half the model's height
     * above y=0; worn models sit at body height, which puts them off-frame). The front stays at -z:
     * the icon camera looks at that side, and the client lights icons from it.
     */
    fun inventory(worn: EditableModel): EditableModel {
        val cx = (worn.vx.min() + worn.vx.max()) / 2
        val bottom = worn.vy.max()
        val cz = (worn.vz.min() + worn.vz.max()) / 2
        return worn.copy(
            vx = IntArray(worn.vertexCount) { worn.vx[it] - cx },
            vy = IntArray(worn.vertexCount) { worn.vy[it] - bottom },
            vz = IntArray(worn.vertexCount) { worn.vz[it] - cz },
        )
    }

    /**
     * Appends [mesh] to [model], every new vertex bound to [label]. The new faces take the base
     * model's highest draw priority: the client paints faces in priority order, so at priority 0
     * they would be painted over by the plate they sit on (back faces are culled, so the far side
     * of each part never shows through).
     */
    fun EditableModel.plus(mesh: Mesh, label: Int): EditableModel {
        val add = mesh.build()
        val base = vertexCount
        return EditableModel(
            vx = vx + add.vx, vy = vy + add.vy, vz = vz + add.vz,
            vskin = vskin + IntArray(add.vertexCount) { label },
            fa = fa + add.fa.map { it + base }, fb = fb + add.fb.map { it + base }, fc = fc + add.fc.map { it + base },
            color = color + add.color, alpha = alpha + add.alpha,
            priority = priority + IntArray(add.faceCount) { priority.maxOrNull() ?: 0 }, flat = flat + add.flat,
        )
    }

    private data class Bounds(val minX: Int, val maxX: Int, val minY: Int, val maxY: Int, val minZ: Int, val maxZ: Int)

    private fun EditableModel.bounds(label: Int? = null): Bounds {
        val idx = (0 until vertexCount).filter { label == null || vskin[it] == label }
        require(idx.isNotEmpty()) { "No vertices with label $label" }
        return Bounds(idx.minOf { vx[it] }, idx.maxOf { vx[it] }, idx.minOf { vy[it] }, idx.maxOf { vy[it] }, idx.minOf { vz[it] }, idx.maxOf { vz[it] })
    }

    /**
     * A bar following [path], [h] tall (y) and pushed [t] outward from the body along each
     * point's horizontal direction from (cx, cz). Outer, top and bottom faces.
     */
    private fun Mesh.bar(path: List<V>, h: Double, t: Double, color: Int, cx: Double = 0.0, cz: Double = 0.0) {
        fun out(p: V): V { val dx = p.x - cx; val dz = p.z - cz; val len = Math.max(1e-6, Math.hypot(dx, dz)); return V(dx / len, 0.0, dz / len) }
        for (i in 0 until path.size - 1) {
            val a = path[i]; val b = path[i + 1]
            val na = out(a); val nb = out(b)
            val aO = V(a.x + na.x * t, a.y, a.z + na.z * t); val bO = V(b.x + nb.x * t, b.y, b.z + nb.z * t)
            val up = V(0.0, -h / 2, 0.0); val dn = V(0.0, h / 2, 0.0)
            val mid = V((na.x + nb.x) / 2, 0.0, (na.z + nb.z) / 2)
            quad(aO + up, bO + up, bO + dn, aO + dn, color, mid)                                // outer
            quad(a + up, b + up, bO + up, aO + up, color, V(0.0, -1.0, 0.0))                   // top
            quad(a + dn, b + dn, bO + dn, aO + dn, color, V(0.0, 1.0, 0.0))                    // bottom
        }
    }

    /** Tapered horn/spike from [a] (radius ra) to [b] (radius rb) with [sides] facets. */
    private fun Mesh.spike(a: V, b: V, ra: Double, rb: Double, color: Int, sides: Int = 5) {
        val d = b - a
        val len = Math.sqrt(d.dot(d))
        val axis = V(d.x / len, d.y / len, d.z / len)
        val ref = if (Math.abs(axis.y) < 0.9) V(0.0, -1.0, 0.0) else V(1.0, 0.0, 0.0)
        val u0 = axis.cross(ref); val ul = Math.sqrt(u0.dot(u0)); val u = V(u0.x / ul, u0.y / ul, u0.z / ul)
        val w = axis.cross(u)
        fun ring(c: V, r: Double, k: Int): V {
            val ang = 2 * Math.PI * k / sides
            return V(c.x + r * (cos(ang) * u.x + sin(ang) * w.x), c.y + r * (cos(ang) * u.y + sin(ang) * w.y), c.z + r * (cos(ang) * u.z + sin(ang) * w.z))
        }
        for (k in 0 until sides) {
            val a0 = ring(a, ra, k); val a1 = ring(a, ra, k + 1); val b0 = ring(b, rb, k); val b1 = ring(b, rb, k + 1)
            val ang = 2 * Math.PI * (k + 0.5) / sides
            val outward = V(cos(ang) * u.x + sin(ang) * w.x, cos(ang) * u.y + sin(ang) * w.y, cos(ang) * u.z + sin(ang) * w.z)
            if (rb < 0.5) tri(a0, a1, b, color, outward) else quad(a0, a1, b1, b0, color, outward)
        }
    }

    /** A curved horn: spikes chained along a quadratic curve, tapering to a point. */
    private fun Mesh.horn(p0: V, p1: V, p2: V, r0: Double, color: Int, segments: Int = 4) {
        fun at(t: Double) = V(
            (1 - t) * (1 - t) * p0.x + 2 * (1 - t) * t * p1.x + t * t * p2.x,
            (1 - t) * (1 - t) * p0.y + 2 * (1 - t) * t * p1.y + t * t * p2.y,
            (1 - t) * (1 - t) * p0.z + 2 * (1 - t) * t * p1.z + t * t * p2.z,
        )
        for (i in 0 until segments) {
            val t0 = i.toDouble() / segments; val t1 = (i + 1.0) / segments
            spike(at(t0), at(t1), r0 * (1 - t0), if (i == segments - 1) 0.0 else r0 * (1 - t1), color)
        }
    }

    private fun Mesh.gem(c: V, r: Double) {
        box(c.x - r, c.x + r, c.y - r, c.y + r, c.z - r, c.z + r, EYE)
    }

    // ------------------------------------------------------------------------------------- items
    //
    // The look (the user's concept art): a steel helm with a gold skull face, glowing red eyes and
    // ridged bronze ram horns; a body of black scale with a bone ribcage caging a molten core,
    // spiked gold-trimmed pauldrons with medallions, layered arm lames and strapped bracers with
    // blade fins; legs with angled hip tassets, a rune-marked tabard torn at the hem, and angular
    // gold-edged knee guards over greaves.

    val SCALE = hsl(38, 0, 12)
    val PLATE_SH = hsl(38, 0, 11)
    val PLATE = hsl(38, 0, 18)
    val PLATE_HI = hsl(38, 0, 27)
    val GOLD_SH = hsl(38, 0, 14)
    val GOLD = hsl(38, 0, 21)
    val GOLD_HI = hsl(38, 0, 30)
    val RIB = hsl(38, 0, 17)
    val RIB_SH = hsl(38, 0, 13)
    val LAVA_HOT = hsl(6, 7, 52)
    val LAVA = hsl(3, 7, 40)
    val LAVA_EDGE = hsl(0, 7, 27)
    val CRACK = hsl(0, 6, 24)
    val LEATHER = hsl(5, 3, 20)
    val SKULL = hsl(38, 0, 19)
    val SKULL_SH = hsl(38, 0, 13)
    val SOCKET = hsl(38, 0, 5)
    val EYE_GLOW = hsl(4, 7, 46)
    val HORN = hsl(6, 4, 46)
    val HORN_SH = hsl(6, 4, 32)
    val HELM_STEEL = hsl(38, 0, 52)
    val EYE_HOT = hsl(9, 7, 70)
    val RIVET = hsl(38, 0, 32)

    private const val RIGHT_UPPER_ARM = 18
    private const val LEFT_UPPER_ARM = 24
    private const val RIGHT_ELBOW = 20
    private const val LEFT_ELBOW = 26
    private const val RIGHT_FOREARM = 19
    private const val LEFT_FOREARM = 22
    private const val RIGHT_SHIN = 32
    private const val LEFT_SHIN = 38

    /** Repaints a Torva piece: its gold trim stays gold, its plates become [plate] (by lightness), a few faces crack red. */
    private fun repaintAs(m: EditableModel, plate: (Int) -> Int): EditableModel {
        val colors =
            IntArray(m.faceCount) { f ->
                val c = m.color[f]
                val h = (c shr 10) and 63; val s = (c shr 7) and 7; val l = c and 127
                when {
                    s >= 3 && h in 5..12 -> if (l > 60) GOLD_HI else if (l > 35) GOLD else GOLD_SH
                    else -> plate(l)
                }
            }
        return m.copy(color = colors, alpha = IntArray(m.faceCount))
    }

    private fun span(l: Int, lo: Int, hi: Int) = lo + (hi - lo) * l / 127

    /** A smooth path through [points] (Catmull-Rom), [perSegment] samples between each pair. */
    private fun smooth(points: List<V>, perSegment: Int = 3): List<V> {
        val out = ArrayList<V>()
        for (i in 0 until points.size - 1) {
            val p0 = points[maxOf(0, i - 1)]; val p1 = points[i]; val p2 = points[i + 1]; val p3 = points[minOf(points.size - 1, i + 2)]
            for (k in 0 until perSegment) {
                val t = k.toDouble() / perSegment; val t2 = t * t; val t3 = t2 * t
                fun c(a: Double, b: Double, cc: Double, d: Double) = 0.5 * (2 * b + (-a + cc) * t + (2 * a - 5 * b + 4 * cc - d) * t2 + (-a + 3 * b - 3 * cc + d) * t3)
                out += V(c(p0.x, p1.x, p2.x, p3.x), c(p0.y, p1.y, p2.y, p3.y), c(p0.z, p1.z, p2.z, p3.z))
            }
        }
        out += points.last()
        return out
    }

    /** A ridged horn along [path], tapering from [r0] to a point, banded in two colours. */
    private fun Mesh.ridgedHorn(path: List<V>, r0: Double, a: Int, b: Int) {
        val pts = smooth(path)
        for (i in 0 until pts.size - 1) {
            val t0 = i.toDouble() / (pts.size - 1); val t1 = (i + 1.0) / (pts.size - 1)
            val last = i == pts.size - 2
            spike(pts[i], pts[i + 1], r0 * (1 - t0 * 0.92), if (last) 0.0 else r0 * (1 - t1 * 0.92), if (i % 2 == 0) a else b, sides = 6)
        }
    }

    /** A grid of front-facing quads (-z) over [x0, x1] x [y0, y1]; [z] and [color] per cell centre, null colour = hole. */
    private fun Mesh.facePanel(x0: Double, x1: Double, y0: Double, y1: Double, cols: Int, rows: Int, z: (Double, Double) -> Double, color: (Double, Double) -> Int?) {
        val dx = (x1 - x0) / cols; val dy = (y1 - y0) / rows
        for (i in 0 until cols) for (j in 0 until rows) {
            val ax = x0 + i * dx; val bx = ax + dx; val ay = y0 + j * dy; val by = ay + dy
            val col = color((ax + bx) / 2, (ay + by) / 2) ?: continue
            quad(V(ax, ay, z(ax, ay)), V(bx, ay, z(bx, ay)), V(bx, by, z(bx, by)), V(ax, by, z(ax, by)), col, V(0.0, 0.0, -1.0))
        }
    }

    /** A flat four-cornered plate, visible from both sides ([out] picks which side is lit as the front). */
    private fun Mesh.plate(a: V, b: V, c: V, d: V, out: V, color: Int) {
        quad(a, b, c, d, color, out)
        quad(a, b, c, d, color, V(-out.x, -out.y, -out.z))
    }

    /**
     * The helm: the Ankou mask's skull, exactly its shape, made solid in the set's obsidian. Its
     * head shell goes deep black, the skull charcoal (keeping the mask's own shading so the form
     * reads), the eye holes glow orange and the nose cavity is blood red.
     */
    fun helm(ankou: EditableModel): EditableModel {
        val colors =
            IntArray(ankou.faceCount) { f ->
                val c = ankou.color[f]
                val l = c and 127
                val x = (ankou.vx[ankou.fa[f]] + ankou.vx[ankou.fb[f]] + ankou.vx[ankou.fc[f]]) / 3.0
                val y = (ankou.vy[ankou.fa[f]] + ankou.vy[ankou.fb[f]] + ankou.vy[ankou.fc[f]]) / 3.0
                when (c) {
                    ANKOU_SHELL -> SHELL
                    ANKOU_CAVITY -> if (Math.abs(x) <= 1.0) LAVA_EDGE else if (y < ANKOU_EYE_Y + 0.5) EYE_HOT else EYE_GLOW
                    else -> hsl(38, 0, (17 + (l - 68) * 15 / 37).coerceIn(12, 34))
                }
            }
        val keep = (0 until ankou.faceCount).filter { ankou.color[it] != ANKOU_SHELL }
        // a skull big enough to read as the set's centrepiece: scaled up from the neck, so the
        // jaw still sits on the shoulders and the face stays upright
        val used = keep.flatMap { listOf(ankou.fa[it], ankou.fb[it], ankou.fc[it]) }.toSet()
        val ax = used.map { ankou.vx[it] }.let { (it.min() + it.max()) / 2.0 }
        val ay = used.maxOf { ankou.vy[it] }.toDouble()
        val az = used.map { ankou.vz[it] }.let { (it.min() + it.max()) / 2.0 }
        fun scaled(v: Int, a: Double) = Math.round(a + (v - a) * SKULL_SCALE).toInt()
        return ankou.copy(
            vx = IntArray(ankou.vertexCount) { scaled(ankou.vx[it], ax) },
            vy = IntArray(ankou.vertexCount) { scaled(ankou.vy[it], ay) },
            vz = IntArray(ankou.vertexCount) { scaled(ankou.vz[it], az) },
            fa = IntArray(keep.size) { ankou.fa[keep[it]] },
            fb = IntArray(keep.size) { ankou.fb[keep[it]] },
            fc = IntArray(keep.size) { ankou.fc[keep[it]] },
            color = IntArray(keep.size) { colors[keep[it]] },
            alpha = IntArray(keep.size),
            priority = IntArray(keep.size) { ankou.priority[keep[it]] },
            flat = BooleanArray(keep.size) { ankou.flat[keep[it]] },
        )
    }

    /**
     * Ankou mask colours. The mask is a see-through ghost's (every face at alpha 150): a red
     * head-shaped shell under bone skull faces, with dark faces for the eye holes and nose.
     */
    private const val ANKOU_SHELL = 960
    private const val SKULL_SCALE = 1.35
    private val SHELL = hsl(38, 0, 9)
    private const val ANKOU_CAVITY = 10411
    private const val ANKOU_EYE_X = 4.5
    private const val ANKOU_EYE_Y = -181.0

    /** Pulls the base body's arm plates in toward each arm bone, so the arms aren't bulky. */
    private fun slimArms(m: EditableModel): EditableModel {
        val arms = setOf(17, 18, 19, 20, 22, 23, 24, 26)
        val vx = m.vx.copyOf(); val vz = m.vz.copyOf()
        for (label in arms) {
            val idx = (0 until m.vertexCount).filter { m.vskin[it] == label }
            if (idx.isEmpty()) continue
            val cx = idx.map { m.vx[it] }.average(); val cz = idx.map { m.vz[it] }.average()
            for (i in idx) {
                vx[i] = Math.round(cx + (m.vx[i] - cx) * ARM_SLIM).toInt()
                vz[i] = Math.round(cz + (m.vz[i] - cz) * ARM_SLIM).toInt()
            }
        }
        return m.copy(vx = vx, vz = vz)
    }

    private const val ARM_SLIM = 0.8

    fun body(torva: EditableModel): EditableModel {
        var m = slimArms(repaintAs(torva) { l -> hsl(38, 0, span(l, 8, 24)) })
        val t = m.bounds(TORSO)
        val front = t.minZ.toDouble()
        val half = (t.maxX - t.minX) / 2.0
        val chest = Mesh().apply {
            // the molten core showing through the ribs: hot at the heart, cooling to red at the edges
            val coreTop = t.minY + 7.0; val coreBot = t.maxY - 1.0; val coreMid = (coreTop + coreBot) / 2 + 2
            val coreHalf = half - 4
            facePanel(
                -coreHalf, coreHalf, coreTop, coreBot, 12, 14,
                z = { x, _ -> front - 0.6 + 0.035 * x * x },
                color = { x, y ->
                    val r = Math.hypot(x / coreHalf, (y - coreMid) / ((coreBot - coreTop) / 2))
                    when {
                        r > 1.05 -> null
                        r < 0.38 -> LAVA_HOT
                        r < 0.72 -> LAVA
                        else -> LAVA_EDGE
                    }
                },
            )
            // the bone ribcage over it: a sternum and six ribs a side, sweeping out and down
            box(-2.2, 2.2, coreTop - 3, coreTop + 30, front - 3.8, front - 1.6, RIB)
            // spine: vertebrae down the belly below the ribs
            var vy = coreTop + 31
            while (vy < coreBot - 2) {
                box(-1.6, 1.6, vy, vy + 2.4, front - 3.0, front - 1.2, RIB_SH)
                vy += 3.6
            }
            for (k in 0 until 7) {
                val y = coreTop + 1 + k * 4.4
                val reach = half - 1.5 - k * 0.7
                for (side in listOf(-1, 1)) {
                    val path = (0..6).map { i ->
                        val a = Math.PI / 2 * i / 6.0
                        V(side * (1.5 + reach * sin(a)), y + 3.5 * sin(a) * (1 + k * 0.15), (front - 2.2) * cos(a) - 0.4)
                    }
                    bar(path, 2.4, 2.4, if (k % 2 == 0) RIB else RIB_SH)
                }
            }
        }
        m = m.plus(chest, TORSO)
        // pauldrons: a spiked dome with a gold rim and medallion, over three gold-edged lames
        for ((labels, side) in listOf(listOf(RIGHT_SHOULDER, RIGHT_UPPER_ARM) to -1, listOf(LEFT_SHOULDER, LEFT_UPPER_ARM) to 1)) {
            val (shoulder, upper) = labels
            val s = m.bounds(shoulder)
            val cx = (if (side < 0) s.minX else s.maxX) - side * 7.0
            val cy = s.minY.toDouble() + 3
            val dome = Mesh().apply {
                // a big angular plate (four-sided, sloping off the shoulder) with a stepped rim
                // a rounded shoulder plate hugging the shoulder, with a rolled lower edge
                prism(cx, 0.0, 13.5, cy + 9, cy + 2, 8, PLATE, caps = false, topRadius = 12.5)
                prism(cx, 0.0, 12.5, cy + 2, cy - 3, 8, PLATE_HI, caps = true, topRadius = 6.5)
                prism(cx, 0.0, 14.2, cy + 10, cy + 8.5, 8, PLATE_SH, caps = false)
                // a raked spike rising from the inner edge
                spike(V(cx - side * 3.0, cy - 2.0, 0.0), V(cx - side * 1.5, cy - 15.0, -1.0), 2.8, 0.0, PLATE_HI, sides = 5)
                // small spikes round the outer edge
                for (z in listOf(-7.0, 0.0, 7.0)) {
                    spike(V(cx + side * 10.5, cy + 5.0, z), V(cx + side * 15.5, cy + 3.5, z * 1.2), 1.7, 0.0, PLATE_HI, sides = 5)
                }
            }
            m = m.plus(dome, shoulder)
            val u = m.bounds(upper)
            val ux = (u.minX + u.maxX) / 2.0
            val lames = Mesh().apply {
                for (k in 0 until 3) {
                    val y0 = u.minY - 4.0 + k * 5.0
                    prism(ux, 0.0, 7.4 - k * 0.4, y0 + 5, y0, 8, if (k == 1) PLATE_SH else PLATE, caps = false, topRadius = 7.9 - k * 0.4)
                    box(ux - 0.7, ux + 0.7, y0 + 2.0, y0 + 3.4, -8.3 + k * 0.4, -7.3 + k * 0.4, RIVET)
                }
            }
            m = m.plus(lames, upper)
        }
        // bracers: steel with a gold rim, two leather straps and a blade fin on the outside
        for ((label, side) in listOf(RIGHT_FOREARM to -1, LEFT_FOREARM to 1)) {
            val f = m.bounds(label)
            val fx = (f.minX + f.maxX) / 2.0
            val y0 = f.minY - 12.0; val y1 = f.maxY.toDouble()
            val bracer = Mesh().apply {
                prism(fx, 0.0, 6.2, y1, y0, 8, PLATE, caps = false, topRadius = 7.2)
                prism(fx, 0.0, 6.7, y0 + (y1 - y0) * 0.7 + 1.2, y0 + (y1 - y0) * 0.7 - 1.2, 8, LEATHER, caps = false)
                spike(V(fx + side * 8.0, y0 + 3, 0.0), V(fx + side * 12.5, y0 - 1, 0.0), 1.8, 0.0, PLATE_HI, sides = 5)
                box(fx - 0.7, fx + 0.7, y0 + 3, y0 + 4.4, -7.9, -6.9, RIVET)
            }
            m = m.plus(bracer, label)
        }
        return m
    }

    fun legs(torva: EditableModel): EditableModel {
        var m = repaintAs(torva) { l -> hsl(38, 0, span(l, 8, 24)) }
        val pelvis = m.bounds(PELVIS)
        val beltY = pelvis.minY.toDouble()
        val near = (0 until m.vertexCount).filter { Math.abs(m.vy[it] - beltY) < 8 }
        val beltX = near.maxOf { Math.abs(m.vx[it]) } + 2.0
        val beltZ = -near.minOf { m.vz[it] } + 2.0
        val clothFront = (0 until m.vertexCount).filter { m.vy[it] in pelvis.minY..pelvis.minY + 50 && Math.abs(m.vx[it]) < 9 }.minOf { m.vz[it] } - 2.5
        val front = Mesh().apply {
            // dark belt with a gold edge
            bar((0..10).map { i -> val a = Math.PI * i / 10.0; V(-cos(a) * beltX, beltY, -sin(a) * beltZ) }, 5.0, 1.5, LEATHER)
            // the tabard: a black plate coming to a single point, a raised emblem down its middle
            val top = beltY + 2.0; val bottom = beltY + 50.0
            fun tz(y: Double) = -beltZ + (clothFront + beltZ) * ((y - top) / (bottom - top)).coerceIn(0.0, 1.0)
            fun tp(x: Double, y: Double, lift: Double = 0.0) = V(x, y, tz(y) - lift)
            val w = 7.0; val hem = bottom - 8.0
            quad(tp(-w, top), tp(w, top), tp(w, hem), tp(-w, hem), PLATE, V(0.0, 0.0, -1.0))
            tri(tp(-w, hem), tp(w, hem), tp(0.0, bottom), PLATE, V(0.0, 0.0, -1.0))
            // raised emblem: a long diamond with arms
            quad(tp(0.0, top + 5, 0.6), tp(3.0, top + 16, 0.6), tp(0.0, hem - 2, 0.6), tp(-3.0, top + 16, 0.6), PLATE_HI, V(0.0, 0.0, -1.0))
            quad(tp(-5.0, top + 12, 0.5), tp(5.0, top + 12, 0.5), tp(4.0, top + 14, 0.5), tp(-4.0, top + 14, 0.5), PLATE_HI, V(0.0, 0.0, -1.0))
            for (sd in listOf(-1.0, 1.0)) box(sd * 5.6 - 0.7, sd * 5.6 + 0.7, top + 2, top + 3.4, tz(top + 2) - 1.4, tz(top + 2) - 0.4, RIVET)
        }
        m = m.plus(front, PELVIS)
        for ((side, labels) in listOf(-1 to listOf(RIGHT_UPPER_THIGH, RIGHT_KNEE, RIGHT_SHIN), 1 to listOf(LEFT_UPPER_THIGH, LEFT_KNEE, LEFT_SHIN))) {
            val (hip, knee, shin) = labels
            // knee guards: an angular gold-rimmed cop peaked to a point in front
            val kb = m.bounds(knee)
            val kx = (kb.minX + kb.maxX) / 2.0; val ky = (kb.minY + kb.maxY) / 2.0
            val zf = kb.minZ - 3.0
            val cop = Mesh().apply {
                // a kite-shaped guard over the knee, peaked in front, rimmed in gold
                val zc = zf - 1.0
                val top = V(kx, ky - 10, zc + 2); val bottom = V(kx, ky + 9, zc + 2)
                val left = V(kx - 8.5, ky - 1, zc + 4); val right = V(kx + 8.5, ky - 1, zc + 4)
                val peak = V(kx, ky - 1, zc - 4)
                for ((a, b) in listOf(top to right, right to bottom, bottom to left, left to top)) {
                    tri(a, b, peak, PLATE_HI, V(0.0, 0.0, -1.0))
                    tri(b, a, peak, PLATE_SH, V(0.0, 0.0, 1.0))
                }
                for ((a, b) in listOf(top to right, right to bottom, bottom to left, left to top)) {
                    spike(a, b, 0.9, 0.9, GOLD, sides = 3)
                }
            }
            m = m.plus(cop, knee)
            // greaves: a plate shell over the shin with a front ridge and gold rim
            val sb = m.bounds(shin)
            val sx = (sb.minX + sb.maxX) / 2.0
            val greave = Mesh().apply {
                prism(sx, -1.0, 8.5, sb.maxY.toDouble(), sb.minY.toDouble() + 2, 4, PLATE, caps = false, topRadius = 10.0)
                for (k in 0 until 3) {
                    val yy = sb.minY + 6.0 + k * 7.0
                    spike(V(sx + side * 8.0, yy, 0.0), V(sx + side * 13.0, yy - 2, 0.0), 2.0, 0.0, PLATE_HI, sides = 4)
                }
                spike(V(sx, sb.minY + 3.0, sb.minZ - 2.0), V(sx, sb.maxY - 2.0, sb.minZ - 1.0), 1.6, 1.0, PLATE_HI, sides = 3)
            }
            m = m.plus(greave, shin)
        }
        return m
    }

    /** A frame to build the weapon in: centre, stock axis (toward the prod), side (limb) and up vectors. */
    private class Frame(val c: V, val axis: V, val side: V, val up: V, val half: Double) {
        fun along(t: Double) = V(c.x + axis.x * t, c.y + axis.y * t, c.z + axis.z * t)
        fun off(p: V, s: Double, u: Double) = V(p.x + side.x * s + up.x * u, p.y + side.y * s + up.y * u, p.z + side.z * s + up.z * u)
        fun at(t: Double, s: Double, u: Double) = off(along(t * half), s, u)
    }

    /**
     * Weapon XX held: built along the ballista's long axis, so the ballista animations hold it
     * correctly, and bound to the right hand. [axe] false leaves the clip empty (axe in flight).
     */
    fun weapon(ballista: EditableModel, axe: Boolean): EditableModel {
        // principal axis of the ballista mesh: the stock lies along it
        val n = ballista.vertexCount
        val cxB = ballista.vx.average(); val cyB = ballista.vy.average(); val czB = ballista.vz.average()
        var best = V(1.0, 0.0, 0.0); var bestSpread = -1.0
        for (i in 0 until 180) for (j in 0 until 90) {
            val th = Math.PI * i / 180; val ph = Math.PI * j / 90
            val d = V(sin(ph) * cos(th), cos(ph), sin(ph) * sin(th))
            var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
            for (k in 0 until n) { val p = (ballista.vx[k] - cxB) * d.x + (ballista.vy[k] - cyB) * d.y + (ballista.vz[k] - czB) * d.z; lo = minOf(lo, p); hi = maxOf(hi, p) }
            if (hi - lo > bestSpread) { bestSpread = hi - lo; best = d }
        }
        // the grip end is the one nearer the hand's attachment vertex (label 70 in the ballista)
        val handIdx = (0 until n).firstOrNull { ballista.vskin[it] == 70 }
        val c = V(cxB, cyB, czB)
        var axis = best
        if (handIdx != null) {
            val hand = V(ballista.vx[handIdx].toDouble(), ballista.vy[handIdx].toDouble(), ballista.vz[handIdx].toDouble())
            if ((hand - c).dot(axis) > 0) axis = V(-axis.x, -axis.y, -axis.z)
        }
        // the prod lies across the stock, roughly horizontal; "up" is then side x axis (y is down)
        val side0 = axis.cross(V(0.0, -1.0, 0.0)); val sl = Math.sqrt(side0.dot(side0))
        val side = V(side0.x / sl, side0.y / sl, side0.z / sl)
        val built = weaponMesh(Frame(c, axis, side, side.cross(axis), bestSpread / 2), axe).build()
        return built.copy(vskin = IntArray(built.vertexCount) { RIGHT_HAND })
    }

    /** Weapon XX for the inventory: the same weapon in a fixed frame centred on the origin (stock along x). */
    fun weaponInventory(axe: Boolean): EditableModel {
        val m = weaponMesh(Frame(V(0.0, 0.0, 0.0), V(1.0, 0.0, 0.0), V(0.0, 0.0, -1.0), V(0.0, -1.0, 0.0), WEAPON_HALF), axe).build()
        return inventory(m)
    }

    private const val WEAPON_HALF = 62.0

    /**
     * Weapon XX: a blackened, tapering stock with a wrapped grip and brass ferrules; rib-shaped bone
     * limbs swept back toward the grip with steel tips and a taut string; a bone bolt nocked on the
     * rail, its head a blood eye; a rib trigger guard; and (when [axe]) a crescent throwing axe
     * clipped beyond the prod on a brass haft, its blade standing in the stock's plane with a honed
     * bone edge and a back spike.
     */
    private fun weaponMesh(f: Frame, axe: Boolean): Mesh = Mesh().apply {
        // stock, butt plate, grip wrap and brass ferrules
        spike(f.at(-1.0, 0.0, -1.5), f.at(0.78, 0.0, 0.0), 7.5, 5.0, STEEL, sides = 4)
        spike(f.at(-1.04, 0.0, -2.5), f.at(-0.96, 0.0, -2.0), 9.5, 9.0, STEEL_SH, sides = 4)
        spike(f.at(-0.93, 0.0, -1.2), f.at(-0.5, 0.0, -0.8), 6.0, 6.0, CLOTH, sides = 6)
        for (t in listOf(-0.55, -0.48)) spike(f.at(t, 0.0, -0.8), f.at(t + 0.04, 0.0, -0.8), 7.2, 7.2, if (t < -0.5) BRASS else BRASS_SH, sides = 6)
        spike(f.at(0.5, 0.0, 0.0), f.at(0.6, 0.0, 0.0), 9.5, 9.5, BRASS, sides = 6)
        // rail along the top of the stock, and the nocked bone bolt with a blood-eye head
        spike(f.at(-0.3, 0.0, 6.0), f.at(0.72, 0.0, 6.0), 2.0, 2.0, STEEL_HI, sides = 4)
        spike(f.at(-0.05, 0.0, 9.0), f.at(0.66, 0.0, 9.0), 1.6, 1.6, BONE, sides = 4)
        spike(f.at(0.66, 0.0, 9.0), f.at(0.78, 0.0, 9.0), 3.2, 0.0, EYE, sides = 4)
        // rib limbs: each a curved horn from the prod mount out to the side, swept back, steel-tipped
        val mount = f.at(0.6, 0.0, 2.0)
        for (s in listOf(-1.0, 1.0)) {
            val tip = f.at(0.22, s * 52, 2.0)
            horn(mount, f.at(0.7, s * 28, 6.0), tip, 6.0, BONE)
            horn(f.at(0.6, s * 9, 2.0), f.at(0.64, s * 22, -1.0), f.at(0.4, s * 34, 0.0), 2.5, BONE_SH, segments = 3)
            spike(tip, f.at(0.17, s * 57, 2.0), 3.5, 0.0, STEEL_HI, sides = 4)
            // string from the limb tip back to the latch
            spike(tip, f.at(-0.02, 0.0, 9.0), 0.9, 0.9, BONE_SH, sides = 3)
        }
        // rib trigger guard below the stock, and the blood eye set in the stock's flank
        horn(f.at(-0.3, 0.0, -4.0), f.at(-0.15, 0.0, -18.0), f.at(0.0, 0.0, -4.0), 2.2, BONE)
        gem(f.off(f.along(-0.2 * f.half), 7.0, 0.0), 2.4)
        gem(f.off(f.along(-0.2 * f.half), -7.0, 0.0), 2.4)
        if (axe) {
            // brass haft out past the prod, then the crescent
            spike(f.at(0.72, 0.0, 0.0), f.at(1.08, 0.0, 0.0), 3.5, 3.0, BRASS, sides = 4)
            crescent(f, f.along(f.half))
        }
    }

    /**
     * The crescent axe head at [head]: arcs fanning upward and forward from the haft's end, two
     * steel faces 3 apart that thicken in the middle and taper to points, a bone-white honed edge,
     * a rim between the faces, a brass socket, a back spike and a blood eye.
     */
    private fun Mesh.crescent(f: Frame, head: V) {
        fun arc(r: Double, a: Double, s: Double) = V(
            head.x + f.axis.x * r * sin(a) + f.up.x * r * cos(a) + f.side.x * s,
            head.y + f.axis.y * r * sin(a) + f.up.y * r * cos(a) + f.side.y * s,
            head.z + f.axis.z * r * sin(a) + f.up.z * r * cos(a) + f.side.z * s,
        )
        fun from(p: V, d: V, k: Double) = V(p.x + d.x * k, p.y + d.y * k, p.z + d.z * k)
        val steps = 10
        for (i in 0 until steps) {
            val u0 = i.toDouble() / steps; val u1 = (i + 1.0) / steps
            val a0 = Math.PI * (-0.2 + 0.95 * u0); val a1 = Math.PI * (-0.2 + 0.95 * u1)
            fun inner(u: Double) = 30.0 - (3.0 + 19.0 * sin(Math.PI * u))
            fun edge(u: Double) = 31.0 + 4.0 * sin(Math.PI * u)
            for (s in listOf(1.5, -1.5)) {
                val n = V(f.side.x * s, f.side.y * s, f.side.z * s)
                quad(arc(inner(u0), a0, s), arc(inner(u1), a1, s), arc(30.0, a1, s), arc(30.0, a0, s), STEEL, n)
                quad(arc(30.0, a0, s), arc(30.0, a1, s), arc(edge(u1), a1, 0.0), arc(edge(u0), a0, 0.0), if (s > 0) BONE else BONE_SH, n)
            }
            val mid = (a0 + a1) / 2
            val inward = V(-(f.axis.x * sin(mid) + f.up.x * cos(mid)), -(f.axis.y * sin(mid) + f.up.y * cos(mid)), -(f.axis.z * sin(mid) + f.up.z * cos(mid)))
            quad(arc(inner(u0), a0, 1.5), arc(inner(u1), a1, 1.5), arc(inner(u1), a1, -1.5), arc(inner(u0), a0, -1.5), STEEL_SH, inward)
        }
        spike(from(head, f.axis, -2.0), from(head, f.up, 9.0), 4.5, 3.5, BRASS, sides = 4)
        spike(head, from(head, f.up, -16.0), 3.0, 0.0, STEEL_HI, sides = 4)
        gem(from(head, f.up, 12.0), 2.8)
    }

    /** The thrown axe on its own: a wrapped, bone-banded haft with the crescent at its end. */
    private fun axeMesh(f: Frame): Mesh = Mesh().apply {
        spike(f.at(-1.0, 0.0, 0.0), f.at(0.95, 0.0, 0.0), 3.2, 2.6, STEEL_SH, sides = 5)
        spike(f.at(-0.95, 0.0, 0.0), f.at(-0.45, 0.0, 0.0), 4.0, 4.0, CLOTH, sides = 6)
        spike(f.at(-1.06, 0.0, 0.0), f.at(-0.97, 0.0, 0.0), 5.0, 2.0, BRASS, sides = 6)
        spike(f.at(-0.45, 0.0, 0.0), f.at(-0.4, 0.0, 0.0), 4.8, 4.8, BRASS, sides = 6)
        for (t in listOf(0.0, 0.2, 0.4)) spike(f.at(t, 0.0, 0.0), f.at(t + 0.06, 0.0, 0.0), 4.0, 4.0, BONE, sides = 5)
        crescent(f, f.along(0.9 * f.half))
    }

    /**
     * The frame of a game weapon's model: its long axis, pointing at the end that spreads widest
     * (a crossbow's prod, an axe's head); the widest direction across that end, signed toward the
     * bulk of it (a crossbow's limbs, an axe's blade); and the centre and half length along the axis.
     */
    private class RefFrame(val c: V, val axis: V, val across: V, val half: Double)

    private fun refFrame(ref: EditableModel): RefFrame {
        val n = ref.vertexCount
        val pts = (0 until n).map { V(ref.vx[it].toDouble(), ref.vy[it].toDouble(), ref.vz[it].toDouble()) }
        val mean = V(pts.sumOf { it.x } / n, pts.sumOf { it.y } / n, pts.sumOf { it.z } / n)
        fun spread(d: V, among: List<V>): Double { val ps = among.map { (it - mean).dot(d) }; return ps.max() - ps.min() }
        var axis = V(1.0, 0.0, 0.0); var best = -1.0
        for (i in 0 until 180) for (j in 0 until 90) {
            val th = Math.PI * i / 180; val ph = Math.PI * j / 90
            val d = V(sin(ph) * cos(th), cos(ph), sin(ph) * sin(th))
            val sp = spread(d, pts); if (sp > best) { best = sp; axis = d }
        }
        val proj = pts.map { (it - mean).dot(axis) }
        val lo = proj.min(); val hi = proj.max()
        fun perp(p: V): Double { val q = p - mean; val t = q.dot(axis); val r = q - V(axis.x * t, axis.y * t, axis.z * t); return Math.sqrt(r.dot(r)) }
        val nearHi = pts.filterIndexed { k, _ -> proj[k] > hi - (hi - lo) * 0.35 }
        val nearLo = pts.filterIndexed { k, _ -> proj[k] < lo + (hi - lo) * 0.35 }
        val headHi = nearHi.maxOf { perp(it) } >= nearLo.maxOf { perp(it) }
        if (!headHi) axis = V(-axis.x, -axis.y, -axis.z)
        val head = if (headHi) nearHi else nearLo
        val e1 = axis.cross(if (Math.abs(axis.y) < 0.9) V(0.0, 1.0, 0.0) else V(1.0, 0.0, 0.0)).let { val l = Math.sqrt(it.dot(it)); V(it.x / l, it.y / l, it.z / l) }
        val e2 = axis.cross(e1)
        var across = e1; var wide = -1.0
        for (i in 0 until 180) {
            val a = Math.PI * i / 180
            val d = V(e1.x * cos(a) + e2.x * sin(a), e1.y * cos(a) + e2.y * sin(a), e1.z * cos(a) + e2.z * sin(a))
            val sp = spread(d, head); if (sp > wide) { wide = sp; across = d }
        }
        if (head.sumOf { (it - mean).dot(across) } < 0) across = V(-across.x, -across.y, -across.z)
        val mid = if (headHi) (lo + hi) / 2 else -(lo + hi) / 2
        return RefFrame(V(mean.x + axis.x * mid, mean.y + axis.y * mid, mean.z + axis.z * mid), axis, across, (hi - lo) / 2)
    }

    /** Builds [mesh] in the canonical frame (stock along +x, side -z, up -y) and moves it into [r], scaled to its length. */
    private fun place(mesh: Mesh, r: RefFrame, side: V, up: V): EditableModel {
        val m = mesh.build()
        val k = r.half / WEAPON_HALF
        fun at(i: Int): V {
            val t = m.vx[i] * k; val s = -m.vz[i] * k; val u = -m.vy[i] * k
            return V(r.c.x + r.axis.x * t + side.x * s + up.x * u, r.c.y + r.axis.y * t + side.y * s + up.y * u, r.c.z + r.axis.z * t + side.z * s + up.z * u)
        }
        val p = (0 until m.vertexCount).map { at(it) }
        return m.copy(
            vx = IntArray(m.vertexCount) { Math.round(p[it].x).toInt() },
            vy = IntArray(m.vertexCount) { Math.round(p[it].y).toInt() },
            vz = IntArray(m.vertexCount) { Math.round(p[it].z).toInt() },
        )
    }

    private val CANON = Frame(V(0.0, 0.0, 0.0), V(1.0, 0.0, 0.0), V(0.0, 0.0, -1.0), V(0.0, -1.0, 0.0), WEAPON_HALF)

    /**
     * Weapon XX's crossbow with the axe unclipped, fitted to a game crossbow's worn model [ref] so
     * it sits in the hand wherever that crossbow does: limbs along its limbs, rail facing up.
     */
    fun crossbowLike(ref: EditableModel): EditableModel {
        val r = refFrame(ref)
        var side = r.across
        var up = side.cross(r.axis)
        if (up.y > 0) { side = V(-side.x, -side.y, -side.z); up = V(-up.x, -up.y, -up.z) }
        return place(weaponMesh(CANON, axe = false), r, side, up)
    }

    /** Weapon XX's thrown axe fitted to a game axe's worn model [ref]: haft along its haft, blade toward its blade. */
    fun axeLike(ref: EditableModel): EditableModel {
        val r = refFrame(ref)
        val up = r.across
        return place(axeMesh(CANON), r, r.axis.cross(up), up)
    }

    // ------------------------------------------------------------------------- admin joke sword

    private val SKIN = hsl(3, 3, 74)
    private val SKIN_SH = hsl(2, 3, 62)
    private val VEIN = hsl(0, 3, 56)
    private val TIP = hsl(0, 4, 62)
    private val TIP_HI = hsl(1, 4, 70)
    private val SLIT = hsl(0, 4, 30)
    private val GRIP = hsl(5, 3, 20)
    private val GRIP_HI = hsl(5, 3, 30)

    /** A rough ball from overlapping cones along [axis] at [c]. */
    private fun Mesh.ball(c: V, axis: V, r: Double, color: Int) {
        fun at(k: Double) = V(c.x + axis.x * r * k, c.y + axis.y * r * k, c.z + axis.z * r * k)
        spike(at(-1.0), at(-0.55), 0.01, r * 0.83, color, sides = 8)
        spike(at(-0.55), at(0.55), r * 0.83, r * 0.83, color, sides = 8)
        spike(at(0.55), at(1.0), r * 0.83, 0.0, color, sides = 8)
    }

    /**
     * The joke sword, in the canonical frame (blade along +x, up -y): a wrapped grip and pommel,
     * two balls (slightly uneven, with a seam) for a crossguard, a shaft that curves gently upward
     * with raised veins, a flared ridge under the head, and a head with a slit at the tip.
     */
    private fun jokeSwordMesh(handle: Boolean = true): Mesh = Mesh().apply {
        val h = WEAPON_HALF
        val x = V(1.0, 0.0, 0.0)
        // grip: leather wrap in bands, and a round pommel
        if (handle) for (k in 0 until 5) {
            val x0 = -h * (1.0 - k * 0.1); val x1 = x0 + h * 0.1
            spike(V(x0, 0.0, 0.0), V(x1, 0.0, 0.0), 3.3, 3.3, if (k % 2 == 0) GRIP else GRIP_HI, sides = 6)
        }
        if (handle) ball(V(-h * 1.04, 0.0, 0.0), x, 4.0, SKIN_SH)
        // balls with a seam between them
        ball(V(-h * 0.44, 1.6, 6.4), x, 7.4, SKIN_SH)
        ball(V(-h * 0.45, 2.2, -6.2), x, 7.0, SKIN_SH)
        spike(V(-h * 0.56, 2.0, 0.0), V(-h * 0.33, 1.2, 0.0), 0.9, 0.9, VEIN, sides = 4)
        // the shaft: a gentle upward curve, slightly narrowing toward the head
        val start = -h * 0.48; val end = h * 0.7
        fun lift(t: Double) = -4.0 * sin(Math.PI * t * 0.8)
        fun shaft(t: Double) = V(start + (end - start) * t, lift(t), 0.0)
        val segs = 8
        for (i in 0 until segs) {
            val t0 = i.toDouble() / segs; val t1 = (i + 1.0) / segs
            spike(shaft(t0), shaft(t1), 6.4 - 0.8 * t0, 6.4 - 0.8 * t1, if (i % 3 == 1) SKIN_SH else SKIN, sides = 10)
        }
        // raised veins winding along the top and side
        for ((a0, a1, r) in listOf(Triple(-1.6, -1.0, 0.9), Triple(1.9, 1.3, 0.75))) {
            val pts = (0..6).map { k ->
                val t = 0.08 + 0.75 * k / 6.0
                val a = a0 + (a1 - a0) * k / 6.0 + 0.25 * sin(k * 1.7)
                val c = shaft(t); val rr = 6.3 - 0.8 * t
                V(c.x, c.y - rr * cos(a), c.z + rr * sin(a))
            }
            for (k in 0 until pts.size - 1) spike(pts[k], pts[k + 1], r, r, VEIN, sides = 4)
        }
        // the head: a flared ridge, then the dome tapering to a slit tip
        val e = shaft(1.0)
        fun along(dx: Double) = V(e.x + dx, e.y + lift(1.0) * 0.0, 0.0)
        spike(along(0.0), along(h * 0.03), 5.6, 7.4, TIP, sides = 10)
        spike(along(h * 0.03), along(h * 0.12), 7.4, 6.4, TIP, sides = 10)
        spike(along(h * 0.12), along(h * 0.22), 6.4, 3.6, TIP_HI, sides = 10)
        spike(along(h * 0.22), along(h * 0.26), 3.6, 0.0, TIP_HI, sides = 10)
        quad(V(along(h * 0.245).x, e.y - 1.4, 0.4), V(along(h * 0.245).x, e.y + 1.4, 0.4), V(along(h * 0.262).x, e.y + 1.0, 0.0), V(along(h * 0.262).x, e.y - 1.0, 0.0), SLIT, V(1.0, 0.0, -0.3))
    }

    /**
     * Every face drawn from both sides and at weapon draw priority (the colossal blade's own is 10):
     * the client paints a player's merged model in priority order, so at priority 0 the body
     * painted over the sword at some camera angles.
     */
    private fun doubleSided(m: EditableModel): EditableModel =
        m.copy(
            fa = m.fa + m.fa,
            fb = m.fb + m.fc,
            fc = m.fc + m.fb,
            color = m.color + m.color,
            alpha = m.alpha + m.alpha,
            priority = IntArray(m.faceCount * 2) { WEAPON_PRIORITY },
            flat = m.flat + m.flat,
        )

    private const val WEAPON_PRIORITY = 10

    /** The joke sword fitted to a sword's worn model [ref] (its blade along the sword's blade), in the right hand. */
    fun jokeSwordLike(ref: EditableModel): EditableModel {
        // the frame's axis points at the sword's widest end: the colossal blade's blade
        val toTip = refFrame(ref)
        var side = toTip.across
        var up = side.cross(toTip.axis)
        if (up.y > 0) { side = V(-side.x, -side.y, -side.z); up = V(-up.x, -up.y, -up.z) }
        val m = place(jokeSwordMesh(), toTip, side, up)
        return doubleSided(m.copy(vskin = IntArray(m.vertexCount) { RIGHT_HAND }))
    }

    fun jokeSwordInventory(): EditableModel = doubleSided(inventory(jokeSwordMesh().build()))

    // ---------------------------------------------------------------- Weapon XX, dual wielded

    /** Joins two models into one (each keeps its own bone labels). */
    private fun join(a: EditableModel, b: EditableModel): EditableModel {
        val n = a.vertexCount
        return EditableModel(
            vx = a.vx + b.vx, vy = a.vy + b.vy, vz = a.vz + b.vz,
            vskin = a.vskin + b.vskin,
            fa = a.fa + b.fa.map { it + n }, fb = a.fb + b.fb.map { it + n }, fc = a.fc + b.fc.map { it + n },
            color = a.color + b.color, alpha = a.alpha + b.alpha,
            priority = a.priority + b.priority, flat = a.flat + b.flat,
        )
    }

    /**
     * Weapon XX worn as two weapons: the crossbow fitted to the dragon hunter crossbow in the right
     * hand, and the throwing axe fitted to Dharok's greataxe, mirrored into the left hand, scaled
     * and offset exactly as in Dezion's look (scale 77%, 6 out, 23 up), on the off-hand bone that
     * the dual-wield animations move. [axeInHand] false leaves the left hand empty (axe thrown).
     */
    fun dualWield(crossbowRef: EditableModel, axeRef: EditableModel, axeInHand: Boolean): EditableModel {
        val bow = crossbowLike(crossbowRef).let { it.copy(vskin = IntArray(it.vertexCount) { RIGHT_HAND }) }
        if (!axeInHand) return bow
        val axe = axeLike(axeRef)
        val k = 0.77
        val left =
            axe.copy(
                vx = IntArray(axe.vertexCount) { Math.round(-axe.vx[it] * k).toInt() + 6 },
                vy = IntArray(axe.vertexCount) { Math.round(axe.vy[it] * k).toInt() - 23 },
                vz = IntArray(axe.vertexCount) { Math.round(axe.vz[it] * k).toInt() },
                vskin = IntArray(axe.vertexCount) { LEFT_HAND },
                // mirroring turns each triangle inside out; swapping two corners turns it back
                fb = axe.fc, fc = axe.fb,
            )
        return join(bow, left)
    }

    private const val LEFT_HAND = 161

    /** The inventory icon: the crossbow with the axe lying beside it. */
    fun dualWieldInventory(): EditableModel {
        val bow = weaponMesh(CANON, axe = false).build()
        val axe = axeMesh(Frame(V(-6.0, 0.0, 46.0), V(1.0, 0.0, 0.0), V(0.0, 0.0, -1.0), V(0.0, -1.0, 0.0), WEAPON_HALF * 0.8)).build()
        return inventory(join(bow, axe))
    }

    // ------------------------------------------------------------------------- flying boss

    /** The ghost's body bone: its hover and drift animations move it, so the whole boss bobs. */
    private const val GHOST_BODY = 166

    /**
     * The flying boss: the admin sword without its handle, lying level and flying head first
     * (toward -z, the npc's front) at the ghost's hovering height, every vertex on its body bone.
     */
    fun flyingBoss(): EditableModel {
        val frame = RefFrame(V(0.0, -120.0, 6.0), V(0.0, 0.0, -1.0), V(1.0, 0.0, 0.0), 70.0)
        // side x axis must give up (-y) for a proper rotation, or every face turns inside out
        val side = V(-1.0, 0.0, 0.0)
        val m = place(jokeSwordMesh(handle = false), frame, side, side.cross(frame.axis))
        return m.copy(vskin = IntArray(m.vertexCount) { GHOST_BODY })
    }
}
