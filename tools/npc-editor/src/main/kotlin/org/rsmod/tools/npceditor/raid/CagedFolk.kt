package org.rsmod.tools.npceditor.raid

import dev.openrune.cache.filestore.definition.ModelDecoder
import dev.openrune.definition.type.model.MeshDecodingOption
import dev.openrune.filesystem.Cache
import java.io.File
import org.rsmod.tools.itemdesigner.ClassicModelEncoder
import org.rsmod.tools.itemdesigner.EditableModel

/**
 * Bakes the home city's caged man and woman. Each body is sculpted from scratch (torso, arms,
 * hands, legs, feet, and the anatomy nobody else in Gielinor shows), with only the head and hair
 * taken from the Man and Woman npcs.
 *
 * Every limb is one continuous tube through its joints, and the torso one loft through its
 * cross-sections, so the body reads as one smooth figure rather than pieces. The npcs' own clothed
 * bodies serve as the rig: a sculpted vertex takes the bone label of the nearest clothed vertex
 * *of the same body part* (an arm only looks at arm bones, a leg at leg bones), so the player
 * animations (stand, walk, the cry emote) bend each part at its own joints.
 * Usage: CagedFolk <cache dir>
 */
fun main(args: Array<String>) {
    val cache = Cache.load(File(args.getOrElse(0) { ".data/cache/LIVE" }).toPath())
    val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
    fun model(id: Int) = EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" })
    fun raised(m: EditableModel, dy: Int) = m.copy(vy = IntArray(m.vertexCount) { m.vy[it] - dy })

    val manRig = bake(listOf(MAN_TORSO, MAN_ARMS, MAN_UPPER_ARMS, MAN_HANDS, MAN_LEGS, MAN_FEET).map(::model))
    val womanRig =
        bake(
            listOf(WOMAN_TORSO, WOMAN_ARMS, WOMAN_HANDS).map(::model) +
                listOf(raised(model(MAN_LEGS), WAIST_GAP), raised(model(MAN_FEET), WAIST_GAP))
        )
    val man = bake(listOf(model(MAN_HEAD), model(MAN_JAW)) + figure(MAN, manRig))
    val woman = bake(listOf(model(WOMAN_HEAD), model(WOMAN_JAW)) + figure(WOMAN, womanRig))
    val out = File("content/areas/home-city/pack/src/main/resources/pack/models")
    File(out, "home_caged_man.dat").writeBytes(ClassicModelEncoder.encode(man))
    File(out, "home_caged_woman.dat").writeBytes(ClassicModelEncoder.encode(woman))
    println("caged man: ${man.faceCount} faces, caged woman: ${woman.faceCount} faces")
}

/** Joins the parts into one model. */
private fun bake(parts: List<EditableModel>): EditableModel {
    var vx = IntArray(0); var vy = IntArray(0); var vz = IntArray(0); var vskin = IntArray(0)
    var fa = IntArray(0); var fb = IntArray(0); var fc = IntArray(0)
    var color = IntArray(0); var alpha = IntArray(0); var priority = IntArray(0); var flat = BooleanArray(0)
    for (p in parts) {
        val n = vx.size
        vx += p.vx; vy += p.vy; vz += p.vz; vskin += p.vskin
        fa += p.fa.map { it + n }; fb += p.fb.map { it + n }; fc += p.fc.map { it + n }
        color += p.color; alpha += p.alpha; priority += p.priority; flat += p.flat
    }
    return EditableModel(vx, vy, vz, vskin, fa, fb, fc, color, alpha, priority, flat)
}

// ------------------------------------------------------------------------------- bodies
// Npc space: y is down (the feet stand at 0, the head tops out near -196), the front faces -z,
// x is side to side. Joints sit where the Man and Woman npcs' bones are; each body is described
// for its -x side and mirrored.

/** One cross-section of the torso: an ellipse [rx] wide and [rz] deep at height [y], centred on (0, [cz]). */
private data class Ring(val y: Double, val rx: Double, val rz: Double, val cz: Double = 0.0)

/** A point a limb tube passes through, with the tube's radius there. */
private data class Joint(val p: V, val r: Double)

private fun j(x: Double, y: Double, z: Double, r: Double) = Joint(V(x, y, z), r)

private class Body(
    val torso: List<Ring>,
    val arm: List<Joint>,
    val leg: List<Joint>,
    val foot: List<Joint>,
    val extras: Mesh.() -> Unit,
)

private val MAN =
    Body(
        torso =
            listOf(
                Ring(-99.0, 6.0, 5.0), Ring(-102.0, 11.0, 7.5), Ring(-108.0, 13.5, 8.5), Ring(-116.0, 13.5, 8.5),
                Ring(-124.0, 13.0, 8.2, -0.3), Ring(-133.0, 14.2, 8.8, -0.8), Ring(-142.0, 16.2, 9.6, -1.4),
                Ring(-150.0, 17.6, 9.2, -0.8), Ring(-156.0, 17.0, 8.0), Ring(-160.0, 13.0, 6.6), Ring(-163.0, 7.0, 5.4),
                Ring(-166.0, 5.2, 4.6, -0.5), Ring(-172.0, 4.9, 4.4, -1.0),
            ),
        arm =
            listOf(
                j(-14.0, -157.0, 0.0, 5.6), j(-19.5, -156.0, 0.0, 6.3), j(-23.0, -144.0, 0.3, 5.3),
                j(-25.8, -131.0, 0.5, 4.3), j(-27.3, -121.0, 0.7, 4.6), j(-28.8, -108.0, 1.0, 3.2),
                j(-29.5, -104.0, 0.5, 3.5), j(-30.4, -97.0, -0.3, 3.4), j(-31.0, -91.0, -0.8, 2.2), j(-31.2, -88.5, -1.0, 0.8),
            ),
        leg =
            listOf(
                j(-6.5, -112.0, 0.0, 8.0), j(-8.0, -101.0, 0.0, 9.0), j(-8.6, -82.0, -0.5, 7.8), j(-9.0, -60.0, -1.0, 5.6),
                j(-9.1, -46.0, 0.6, 6.3), j(-9.3, -26.0, 0.6, 4.6), j(-9.5, -10.0, 1.0, 3.7), j(-9.5, -4.0, 1.5, 3.4),
            ),
        foot = listOf(j(-9.5, -3.4, 4.5, 2.8), j(-9.5, -3.4, 2.0, 3.6), j(-9.8, -3.0, -6.0, 3.5), j(-10.2, -2.4, -13.0, 2.4), j(-10.3, -2.2, -15.5, 0.8)),
        extras = { willy() },
    )

private val WOMAN =
    Body(
        torso =
            listOf(
                Ring(-104.0, 6.0, 5.0), Ring(-107.0, 12.5, 8.0), Ring(-112.0, 15.5, 9.5, 0.3), Ring(-119.0, 15.0, 9.3, 0.4),
                Ring(-126.0, 11.8, 7.6), Ring(-132.0, 10.6, 7.0), Ring(-139.0, 12.0, 7.4, -0.4), Ring(-146.0, 13.4, 7.8, -0.6),
                Ring(-152.0, 14.4, 7.2), Ring(-156.0, 13.0, 6.2), Ring(-159.0, 6.5, 4.6), Ring(-162.0, 4.4, 3.9, -0.5),
                Ring(-168.0, 4.0, 3.7, -1.0),
            ),
        arm =
            listOf(
                j(-11.5, -153.0, 0.0, 4.6), j(-16.0, -152.0, 0.0, 5.0), j(-19.0, -140.0, 0.5, 4.3),
                j(-21.3, -127.0, 1.0, 3.5), j(-22.5, -118.0, 1.2, 3.8), j(-23.8, -105.0, 1.5, 2.6),
                j(-24.4, -101.0, 1.0, 2.9), j(-25.2, -94.5, 0.2, 2.8), j(-25.8, -89.0, -0.3, 1.8), j(-26.0, -86.8, -0.5, 0.7),
            ),
        leg =
            listOf(
                j(-7.0, -117.0, 0.0, 9.0), j(-8.8, -106.0, 0.0, 9.6), j(-8.6, -85.0, -0.4, 8.2), j(-8.0, -62.0, -1.0, 5.3),
                j(-8.2, -48.0, 0.6, 5.8), j(-8.4, -27.0, 0.6, 4.1), j(-8.5, -10.0, 1.0, 3.3), j(-8.5, -4.0, 1.5, 3.1),
            ),
        foot = listOf(j(-8.5, -3.2, 4.0, 2.6), j(-8.5, -3.2, 1.5, 3.2), j(-8.8, -2.8, -5.5, 3.1), j(-9.1, -2.2, -12.0, 2.1), j(-9.2, -2.0, -14.0, 0.7)),
        extras = { chest() },
    )

/** The body's parts, each rigged to its own bones. */
private fun figure(b: Body, rig: EditableModel): List<EditableModel> {
    val parts = ArrayList<EditableModel>()
    parts += rigged(Mesh().apply { loft(b.torso, SKIN_TONE) }, rig, TORSO_BONES)
    parts += rigged(Mesh().apply { b.extras(this) }, rig, TORSO_BONES)
    for (side in listOf(-1.0, 1.0)) {
        fun mirror(js: List<Joint>) = js.map { Joint(V(it.p.x * -side, it.p.y, it.p.z), it.r) }
        val right = side > 0
        parts += rigged(Mesh().apply { tube(mirror(b.arm), SKIN_TONE) }, rig, if (right) ARM_BONES_POS else ARM_BONES_NEG)
        parts += rigged(Mesh().apply { tube(mirror(b.leg), SKIN_TONE); tube(mirror(b.foot), SKIN_TONE) }, rig, if (right) LEG_BONES_POS else LEG_BONES_NEG)
    }
    return parts
}

/** The willy: hanging from the crotch and angled a touch forward, a rounded head, two balls behind. */
private fun Mesh.willy() {
    tube(listOf(j(0.0, -104.0, -5.0, 3.3), j(0.0, -100.0, -8.5, 3.4), j(0.0, -92.0, -11.5, 3.3), j(0.0, -86.5, -13.8, 3.6)), SHAFT)
    tube(listOf(j(0.0, -86.5, -13.8, 3.9), j(0.0, -84.0, -14.8, 3.9), j(0.0, -81.5, -15.6, 2.6), j(0.0, -80.3, -16.0, 0.8)), TIP)
    for (side in listOf(-1.0, 1.0)) blob(V(side * 3.0, -98.0, -5.0), V(0.0, 1.0, 0.0), 3.9, BALLS)
}

/** The chest: two full, rounded breasts set into the torso, each with a darker nipple. */
private fun Mesh.chest() {
    for (side in listOf(-1.0, 1.0)) {
        val c = V(side * 6.3, -140.0, -5.5)
        val out = V(side * 0.2, 0.25, -1.0).unit()
        blob(c, out, 9.2, SKIN_TONE, sides = 14)
        blob(c + out * 8.9, out, 1.5, NIPPLE, sides = 8)
    }
}

/** The torso as a loft through its rings, capped top and bottom. */
private fun Mesh.loft(rings: List<Ring>, color: Int, sides: Int = 16) {
    fun at(r: Ring, k: Int): V {
        val a = 2 * Math.PI * k / sides
        return V(r.rx * Math.cos(a), r.y, r.cz + r.rz * Math.sin(a))
    }
    for (i in 0 until rings.size - 1) for (k in 0 until sides) {
        val a = 2 * Math.PI * (k + 0.5) / sides
        quad(at(rings[i], k), at(rings[i], k + 1), at(rings[i + 1], k + 1), at(rings[i + 1], k), color, V(Math.cos(a), 0.0, Math.sin(a)))
    }
    val bottom = rings.first(); val top = rings.last()
    for (k in 0 until sides) {
        tri(V(0.0, bottom.y, bottom.cz), at(bottom, k), at(bottom, k + 1), color, V(0.0, 1.0, 0.0))
        tri(V(0.0, top.y, top.cz), at(top, k), at(top, k + 1), color, V(0.0, -1.0, 0.0))
    }
}

/**
 * One smooth tube through [joints]: a ring at each joint, square to the limb there (the average of
 * the segments either side), every ring sharing one twist-free frame so the quads never shear.
 * Both ends are capped.
 */
private fun Mesh.tube(joints: List<Joint>, color: Int, sides: Int = 12) {
    val n = joints.size
    val dirs = List(n) { i -> (joints[minOf(i + 1, n - 1)].p - joints[maxOf(i - 1, 0)].p).unit() }
    var u = dirs[0].cross(if (Math.abs(dirs[0].z) < 0.9) V(0.0, 0.0, 1.0) else V(1.0, 0.0, 0.0)).unit()
    val rings = ArrayList<List<V>>()
    for (i in 0 until n) {
        // carry the frame along the limb (project the last u onto this ring's plane)
        val d = dirs[i]
        u = (u - d * u.dot(d)).unit()
        val w = d.cross(u)
        val r = joints[i].r
        rings += List(sides) { k ->
            val a = 2 * Math.PI * k / sides
            joints[i].p + u * (r * Math.cos(a)) + w * (r * Math.sin(a))
        }
    }
    for (i in 0 until n - 1) for (k in 0 until sides) {
        val k1 = (k + 1) % sides
        val mid = (joints[i].p + joints[i + 1].p) * 0.5
        val out = (rings[i][k] + rings[i + 1][k1]) * 0.5 - mid
        quad(rings[i][k], rings[i][k1], rings[i + 1][k1], rings[i + 1][k], color, out)
    }
    for (k in 0 until sides) {
        val k1 = (k + 1) % sides
        tri(joints[0].p, rings[0][k], rings[0][k1], color, dirs[0] * -1.0)
        tri(joints[n - 1].p, rings[n - 1][k], rings[n - 1][k1], color, dirs[n - 1])
    }
}

/** A smooth rounded blob of radius [r] round [c], its rings stacked along [axis]. */
private fun Mesh.blob(c: V, axis: V, r: Double, color: Int, sides: Int = 12) {
    val steps = listOf(-1.0, -0.86, -0.5, 0.0, 0.5, 0.86, 1.0)
    tube(steps.map { t -> Joint(c + axis * (r * t), r * Math.sqrt(Math.max(0.0, 1 - t * t)).coerceAtLeast(0.01)) }, color, sides)
}

/** The mesh as a model, each vertex on the bone of the nearest rig vertex whose bone is in [bones]. */
private fun rigged(mesh: Mesh, rig: EditableModel, bones: Set<Int>): EditableModel {
    val m = mesh.build()
    val candidates = (0 until rig.vertexCount).filter { rig.vskin[it] in bones }
    require(candidates.isNotEmpty()) { "no rig vertices on bones $bones" }
    val skins =
        IntArray(m.vertexCount) { v ->
            var best = 0; var bestD = Long.MAX_VALUE
            for (b in candidates) {
                val dx = (m.vx[v] - rig.vx[b]).toLong(); val dy = (m.vy[v] - rig.vy[b]).toLong(); val dz = (m.vz[v] - rig.vz[b]).toLong()
                val d = dx * dx + dy * dy + dz * dz
                if (d < bestD) { bestD = d; best = rig.vskin[b] }
            }
            best
        }
    return m.copy(vskin = skins, flat = BooleanArray(m.faceCount))
}

private fun V.unit(): V { val l = Math.sqrt(dot(this)); return V(x / l, y / l, z / l) }
private operator fun V.times(k: Double) = V(x * k, y * k, z * k)

// The player skeleton's bones, by part (found from the Man and Woman npcs' labels).
private val TORSO_BONES = setOf(2, 3, 4, 5, 8, 29, 30, 94)
private val ARM_BONES_NEG = setOf(17, 19, 20, 21, 27)
private val ARM_BONES_POS = setOf(22, 23, 25, 26, 28)
private val LEG_BONES_NEG = setOf(31, 32, 34, 39, 41, 42, 45, 48)
private val LEG_BONES_POS = setOf(35, 37, 38, 39, 40, 41, 46, 47)

private val SKIN_TONE = 4550
private val SHAFT = hsl(4, 3, 64)
private val TIP = hsl(2, 4, 60)
private val BALLS = hsl(4, 3, 58)
private val NIPPLE = hsl(2, 4, 54)

private const val MAN_HEAD = 215
private const val MAN_JAW = 246
private const val MAN_TORSO = 28515
private const val MAN_ARMS = 326
private const val MAN_UPPER_ARMS = 26632
private const val MAN_HANDS = 177
private const val MAN_LEGS = 12138
private const val MAN_FEET = 181
private const val WOMAN_HEAD = 390
private const val WOMAN_TORSO = 18554
private const val WOMAN_ARMS = 3476
private const val WOMAN_HANDS = 353
private const val WOMAN_JAW = 437

/** The Woman's torso ends this much higher than the Man's legs begin. */
private const val WAIST_GAP = 7

// ------------------------------------------------------------------------------- bikini woman

/**
 * A preview-only look for the caged woman, from the owner's reference: a fuller, curvy figure in
 * a two-piece swimsuit, warm tan skin, long straight dark hair with caramel streaks falling over
 * the shoulders, a thin gold necklace with a small pendant, and small gold hoops. Written to
 * `.data/npc-editor-preview/caged_woman_bikini.dat` for the boss preview only; it is not in any
 * pack, so no cache build or server picks it up.
 * Usage: BikiniWoman <cache dir>
 */
object BikiniWoman {
    @JvmStatic
    fun main(args: Array<String>) {
        val cache = Cache.load(File(args.getOrElse(0) { ".data/cache/LIVE" }).toPath())
        val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
        fun model(id: Int) = EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" })
        fun raised(m: EditableModel, dy: Int) = m.copy(vy = IntArray(m.vertexCount) { m.vy[it] - dy })
        val rig = bake(listOf(WOMAN_TORSO, WOMAN_ARMS, WOMAN_HANDS).map(::model) + listOf(raised(model(MAN_LEGS), WAIST_GAP), raised(model(MAN_FEET), WAIST_GAP)))

        // her head: the Woman's, in her skin and hair colours
        val head = bake(listOf(model(WOMAN_HEAD), model(WOMAN_JAW))).let { h ->
            h.copy(color = IntArray(h.faceCount) { when (h.color[it]) { 6798 -> HAIR; 4550 -> TAN; else -> h.color[it] } })
        }
        val headRig = head

        val parts = ArrayList<EditableModel>()
        parts += head
        // the body: torso, chest, arms, legs and feet, each on its own bones
        val torso = rigged(Mesh().apply { loft(CURVY.torso, TAN) }, rig, TORSO_BONES)
        // swimsuit bottom: the hips, from the crotch up to a low waistband
        parts += recolour(torso) { _, y, _ -> if (y > -118.5) SUIT else TAN }
        // chest, and the swimsuit top's cups over it
        for (side in listOf(-1.0, 1.0)) {
            val c = V(side * 6.6, -141.0, -6.2)
            val out = V(side * 0.22, 0.2, -1.0).unit()
            parts += rigged(Mesh().apply { blob(c, out, 7.6, TAN, sides = 14) }, rig, TORSO_BONES)
            val cup = rigged(Mesh().apply { blob(c + out * 0.5, out, 7.9, SUIT, sides = 14) }, rig, TORSO_BONES)
            // only the front of each cup shows (the rest sits inside the body): the edge is skin
            parts += recolour(cup) { x, y, z -> if ((x - c.x) * out.x + (y - c.y) * out.y + (z - c.z) * out.z > -1.5) SUIT else TAN }
            // halter strap up to the back of the neck
            parts += rigged(Mesh().apply { tube(listOf(j(side * 7.5, -147.5, -10.5, 0.9), j(side * 6.0, -155.0, -6.5, 0.9), j(side * 4.6, -161.0, -1.0, 0.9), j(side * 2.0, -162.5, 3.4, 0.9)), SUIT, sides = 5) }, rig, TORSO_BONES)
        }
        // the top's band round her back, just under the chest
        parts += rigged(Mesh().apply { loft(listOf(Ring(-135.5, 13.9, 8.6, -0.5), Ring(-138.5, 14.3, 8.6, -0.5)), SUIT) }, rig, TORSO_BONES)
        for (side in listOf(-1.0, 1.0)) {
            fun mirror(js: List<Joint>) = js.map { Joint(V(it.p.x * -side, it.p.y, it.p.z), it.r) }
            val right = side > 0
            parts += rigged(Mesh().apply { tube(mirror(CURVY.arm), TAN) }, rig, if (right) ARM_BONES_POS else ARM_BONES_NEG)
            parts += rigged(Mesh().apply { tube(mirror(CURVY.leg), TAN); tube(mirror(CURVY.foot), TAN) }, rig, if (right) LEG_BONES_POS else LEG_BONES_NEG)
        }
        // long straight hair: a curtain from the back of her head down past her shoulder blades,
        // and a lock down the front of each shoulder
        val back = Mesh().apply {
            curtain(
                listOf(Ring(-186.0, 12.0, 10.0, 1.0), Ring(-176.0, 13.6, 11.0, 1.5), Ring(-166.0, 13.8, 9.5, 3.0),
                    Ring(-156.0, 14.6, 8.4, 4.5), Ring(-144.0, 14.2, 7.6, 5.4), Ring(-132.0, 13.0, 6.8, 5.6)),
                fromDeg = -10.0, toDeg = 190.0,
            )
        }
        parts += splitRig(back, rig, headRig, -163)
        for (side in listOf(-1.0, 1.0)) {
            val lock = Mesh().apply {
                tube(listOf(j(side * 10.0, -178.0, -1.0, 2.4), j(side * 11.4, -168.0, -2.6, 2.6), j(side * 12.4, -158.0, -5.0, 2.8),
                    j(side * 12.6, -147.0, -8.0, 2.6), j(side * 12.0, -136.0, -9.0, 2.0), j(side * 11.4, -129.0, -8.8, 0.8)), HAIR_STREAK, sides = 8)
            }
            parts += splitRig(lock, rig, headRig, -163)
        }
        // necklace and pendant, and the hoops at her ears
        parts += rigged(Mesh().apply {
            val chain = (0..12).map { k -> val a = Math.PI * 2 * k / 12; j(5.6 * Math.sin(a), -158.5 + (Math.cos(a) - 0.3).coerceAtLeast(0.0) * 9.0, -1.0 - (5.6 + (Math.cos(a) - 0.3).coerceAtLeast(0.0) * 3.0) * Math.cos(a), 0.6) }
            tube(chain, GOLD, sides = 4)
            blob(V(0.0, -151.0, -8.6), V(0.0, 0.0, -1.0), 1.3, GOLD, sides = 6)
        }, rig, TORSO_BONES)
        for (side in listOf(-1.0, 1.0)) {
            parts += rigged(Mesh().apply {
                val hoop = (0..8).map { k -> val a = Math.PI * 2 * k / 8; j(side * 13.6, -170.5 + 2.2 * Math.cos(a), -1.8 + 2.2 * Math.sin(a), 0.6) }
                tube(hoop, GOLD, sides = 4)
            }, headRig, setOf(1, 3))
        }

        val woman = bake(parts)
        val out = File(".data/npc-editor-preview").apply { mkdirs() }
        File(out, "caged_woman_bikini.dat").writeBytes(ClassicModelEncoder.encode(woman))
        println("bikini woman: ${woman.vertexCount} vertices, ${woman.faceCount} faces")
    }

    /** [m] with each face's colour from [f] (its centre x, y, z). */
    private fun recolour(m: EditableModel, f: (Double, Double, Double) -> Int): EditableModel =
        m.copy(color = IntArray(m.faceCount) { i ->
            val x = (m.vx[m.fa[i]] + m.vx[m.fb[i]] + m.vx[m.fc[i]]) / 3.0
            val y = (m.vy[m.fa[i]] + m.vy[m.fb[i]] + m.vy[m.fc[i]]) / 3.0
            val z = (m.vz[m.fa[i]] + m.vz[m.fb[i]] + m.vz[m.fc[i]]) / 3.0
            f(x, y, z)
        })

    /** Hair: above [split] it moves with her head, below it with her body. */
    private fun splitRig(mesh: Mesh, rig: EditableModel, head: EditableModel, split: Int): EditableModel {
        val onBody = rigged(mesh, rig, TORSO_BONES)
        val onHead = rigged(mesh, head, setOf(1, 3))
        return onBody.copy(vskin = IntArray(onBody.vertexCount) { if (onBody.vy[it] < split) onHead.vskin[it] else onBody.vskin[it] })
    }

    /** An open curve of hair round her back ([fromDeg] to [toDeg], 0 = her left, 90 = straight behind), shaded in streaks, both sides drawn. */
    private fun Mesh.curtain(rings: List<Ring>, fromDeg: Double, toDeg: Double, steps: Int = 14) {
        fun at(r: Ring, k: Int): V {
            val a = Math.toRadians(fromDeg + (toDeg - fromDeg) * k / steps)
            return V(r.rx * Math.cos(a), r.y, r.cz + r.rz * Math.sin(a))
        }
        for (i in 0 until rings.size - 1) for (k in 0 until steps) {
            val a = Math.toRadians(fromDeg + (toDeg - fromDeg) * (k + 0.5) / steps)
            val out = V(Math.cos(a), 0.0, Math.sin(a))
            val colour = if (k % 3 == 1) HAIR_STREAK else HAIR
            quad(at(rings[i], k), at(rings[i], k + 1), at(rings[i + 1], k + 1), at(rings[i + 1], k), colour, out)
            quad(at(rings[i], k), at(rings[i], k + 1), at(rings[i + 1], k + 1), at(rings[i + 1], k), HAIR, out * -1.0)
        }
    }

    /** The Woman's shape, fuller: wider hips and thighs, a soft waist, fuller arms. */
    private val CURVY = Body(
        torso = listOf(
            Ring(-104.0, 7.0, 6.0), Ring(-107.0, 15.0, 9.4), Ring(-112.0, 18.4, 11.0, 0.3), Ring(-119.0, 17.8, 10.8, 0.2),
            Ring(-126.0, 14.8, 9.6, -0.8), Ring(-132.0, 13.6, 9.0, -0.8), Ring(-139.0, 14.0, 8.6, -0.6), Ring(-146.0, 14.6, 8.4, -0.6),
            Ring(-152.0, 15.2, 7.6), Ring(-156.0, 13.6, 6.6), Ring(-159.0, 6.8, 4.8), Ring(-162.0, 4.6, 4.1, -0.5),
            Ring(-168.0, 4.2, 3.9, -1.0),
        ),
        arm = listOf(
            j(-12.5, -153.0, 0.0, 5.4), j(-17.2, -152.0, 0.0, 5.9), j(-20.4, -140.0, 0.5, 5.2),
            j(-22.6, -127.0, 1.0, 4.2), j(-23.8, -118.0, 1.2, 4.3), j(-25.0, -105.0, 1.5, 3.0),
            j(-25.6, -101.0, 1.0, 3.2), j(-26.4, -94.5, 0.2, 3.0), j(-27.0, -89.0, -0.3, 1.9), j(-27.2, -86.8, -0.5, 0.7),
        ),
        leg = listOf(
            j(-8.0, -117.0, 0.0, 10.4), j(-9.8, -106.0, 0.0, 11.0), j(-9.4, -85.0, -0.4, 9.2), j(-8.4, -62.0, -1.0, 5.8),
            j(-8.6, -48.0, 0.6, 6.4), j(-8.6, -27.0, 0.6, 4.5), j(-8.6, -10.0, 1.0, 3.4), j(-8.5, -4.0, 1.5, 3.2),
        ),
        foot = listOf(j(-8.5, -3.2, 4.0, 2.6), j(-8.5, -3.2, 1.5, 3.2), j(-8.8, -2.8, -5.5, 3.1), j(-9.1, -2.2, -12.0, 2.1), j(-9.2, -2.0, -14.0, 0.7)),
        extras = {},
    )

    private val TAN = hsl(5, 3, 56)
    private val SUIT = hsl(31, 4, 34)
    private val HAIR = hsl(6, 4, 13)
    private val HAIR_STREAK = hsl(7, 4, 36)
    private val GOLD = hsl(8, 6, 66)
}

// ------------------------------------------------------------------------------- the amphitheatre singer

/**
 * The amphitheatre's rock singer: long straight black hair, round dark glasses, a long black coat
 * (the crier's coat, blacked out), black shirt, trousers and boots, pale skin, a gold cross on a
 * chain, and a microphone in his left hand. Everything rides the player skeleton, so player
 * animations (and his own singing sway) bend him properly.
 *
 * The model is baked [RAISE] units up, so he stands on top of the amphitheatre stage's deck
 * (solid blocks 120 tall over flat ground); off the stage he would float.
 * Usage: AmphitheatreSinger <cache dir> [out dir]
 */
object AmphitheatreSinger {
    @JvmStatic
    fun main(args: Array<String>) {
        val cache = Cache.load(File(args.getOrElse(0) { ".data/cache/LIVE" }).toPath())
        val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
        fun model(id: Int) = EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" })
        fun recolour(m: EditableModel, f: (Int, Double) -> Int) = m.copy(color = IntArray(m.faceCount) { i ->
            f(m.color[i], (m.vy[m.fa[i]] + m.vy[m.fb[i]] + m.vy[m.fc[i]]) / 3.0)
        })

        val rig = bake(listOf(MAN_TORSO, MAN_ARMS, MAN_UPPER_ARMS, MAN_HANDS, MAN_LEGS, MAN_FEET).map(::model))
        val parts = ArrayList<EditableModel>()
        // head: clean-shaven (the Man's moustache turned to skin), hair on top black
        val head = bake(listOf(model(MAN_HEAD), model(MAN_JAW)))
        parts += recolour(head) { c, y -> when { c == 6798 && y > -184 -> PALE; c == 6798 -> HAIR; c == 4550 -> PALE; else -> c } }
        // his hair: the game's "Straight" style (long, centre-parted, past the shoulders), taken
        // off the woman's head that wears it and blacked out. It is on the same head bones.
        val straight = model(STRAIGHT_HAIR_HEAD)
        parts += recolour(keepFaces(straight) { straight.color[it] == 6798 }) { _, _ -> HAIR }
        // body: black shirt and sleeves, black trousers and boots, pale hands
        parts += recolour(model(MAN_TORSO)) { c, _ -> if (c == 4550) PALE else BLACK }
        parts += recolour(model(MAN_ARMS)) { _, _ -> BLACK }
        parts += recolour(model(MAN_UPPER_ARMS)) { _, _ -> BLACK }
        parts += recolour(model(MAN_HANDS)) { c, _ -> if (c == 4550) PALE else BLACK }
        parts += recolour(model(MAN_LEGS)) { _, _ -> BLACK_CLOTH }
        parts += recolour(model(MAN_FEET)) { _, _ -> BOOTS }
        // the long black coat: the crier's, every colour taken to black, its trim a shade lighter
        parts += recolour(model(CRIER_COAT)) { c, _ -> if (((c shr 10) and 63) in 7..11 && (c and 127) > 40) COAT_TRIM else COAT }
        // round dark glasses: the half-moon spectacles with blacked-out lenses
        parts += recolour(model(SPECTACLES)) { c, _ -> if ((c and 127) > 60) LENS else FRAME }
        // gold cross on a chain, in front of the coat
        parts += rigged(Mesh().apply {
            val chain = (0..12).map { k -> val a = Math.PI * 2 * k / 12; val dip = (Math.cos(a) - 0.3).coerceAtLeast(0.0)
                j(6.4 * Math.sin(a), -162.0 + dip * 11.0, -1.0 - (6.2 + dip * 18.4) * Math.cos(a), 0.6) }
            tube(chain, GOLD, sides = 4)
            // (the coat's front is at z -19 here, so the cross sits just proud of it)
            box(-1.0, 1.0, -153.0, -141.0, -21.6, -19.6, GOLD)
            box(-3.8, 3.8, -150.4, -148.4, -21.6, -19.6, GOLD)
        }, rig, TORSO_BONES)
        // the microphone in his left fist (the hand his singing pose brings up to his mouth): a black
        // handle up out of the fist, a grille ball on top
        // Placed in his singing pose (fist up at his mouth) with the grille just short of his lips and
        // the handle running back out through the fist, then worked back to his resting pose.
        parts += rigged(Mesh().apply {
            tube(listOf(j(34.5, -97.2, 5.4, 1.5), j(30.8, -96.3, 0.7, 1.6), j(27.4, -95.5, -3.8, 1.9)), MIC, sides = 8)
            blob(V(25.5, -95.1, -6.2), V(-0.607, 0.140, -0.782), 2.8, MIC_HEAD, sides = 8)
        }, rig, setOf(28))

        val singer = bake(parts).let { m -> m.copy(vy = IntArray(m.vertexCount) { m.vy[it] - RAISE }) }
        val out = File(args.getOrElse(1) { ".data/npc-editor-preview" }).apply { mkdirs() }
        File(out, "tempestus_singer.dat").writeBytes(ClassicModelEncoder.encode(singer))
        println("singer: ${singer.vertexCount} vertices, ${singer.faceCount} faces -> ${out.path}")
    }

    private fun splitRig(mesh: Mesh, rig: EditableModel, head: EditableModel, split: Int): EditableModel {
        val onBody = rigged(mesh, rig, TORSO_BONES)
        val onHead = rigged(mesh, head, setOf(1, 3))
        return onBody.copy(vskin = IntArray(onBody.vertexCount) { if (onBody.vy[it] < split) onHead.vskin[it] else onBody.vskin[it] })
    }

    private fun Mesh.curtain(rings: List<Ring>, fromDeg: Double, toDeg: Double, steps: Int = 14) {
        fun at(r: Ring, k: Int): V {
            val a = Math.toRadians(fromDeg + (toDeg - fromDeg) * k / steps)
            return V(r.rx * Math.cos(a), r.y, r.cz + r.rz * Math.sin(a))
        }
        for (i in 0 until rings.size - 1) for (k in 0 until steps) {
            val a = Math.toRadians(fromDeg + (toDeg - fromDeg) * (k + 0.5) / steps)
            val out = V(Math.cos(a), 0.0, Math.sin(a))
            val colour = if (k % 4 == 1) HAIR_SHINE else HAIR
            quad(at(rings[i], k), at(rings[i], k + 1), at(rings[i + 1], k + 1), at(rings[i + 1], k), colour, out)
            quad(at(rings[i], k), at(rings[i], k + 1), at(rings[i + 1], k + 1), at(rings[i + 1], k), HAIR, out * -1.0)
        }
    }

    /** Just the faces of [m] that [keep] picks. */
    private fun keepFaces(m: EditableModel, keep: (Int) -> Boolean): EditableModel {
        val fs = (0 until m.faceCount).filter(keep)
        fun IntArray.pick() = IntArray(fs.size) { this[fs[it]] }
        return m.copy(fa = m.fa.pick(), fb = m.fb.pick(), fc = m.fc.pick(), color = m.color.pick(), alpha = m.alpha.pick(),
            priority = m.priority.pick(), flat = BooleanArray(fs.size) { m.flat[fs[it]] })
    }

    /**
     * How far up the stage deck's top is: its blocks' model is 240 tall but the loc squashes it to
     * 64/128 of that height.
     */
    private const val RAISE = 120
    private const val CRIER_COAT = 31813
    private const val SPECTACLES = 31791
    /**
     * The worn model of the long straight female hairstyle (identity kit 188: even on both sides,
     * smooth on top, straight down past the jaw): a head wearing it, of which only the hair is used.
     */
    private const val STRAIGHT_HAIR_HEAD = 47750
    private val PALE = hsl(4, 2, 82)
    private val BLACK = hsl(0, 0, 9)
    private val BLACK_CLOTH = hsl(0, 0, 12)
    private val BOOTS = hsl(0, 0, 6)
    private val COAT = hsl(0, 0, 8)
    private val COAT_TRIM = hsl(0, 0, 16)
    private val LENS = hsl(0, 0, 4)
    private val FRAME = hsl(0, 0, 20)
    private val HAIR = hsl(0, 0, 5)
    private val HAIR_SHINE = hsl(0, 0, 13)
    private val GOLD = hsl(8, 6, 66)
    private val MIC = hsl(0, 0, 10)
    private val MIC_HEAD = hsl(0, 0, 38)
}
