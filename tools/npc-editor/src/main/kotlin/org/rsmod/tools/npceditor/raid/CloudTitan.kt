package org.rsmod.tools.npceditor.raid

import dev.openrune.cache.filestore.definition.ModelDecoder
import dev.openrune.definition.type.model.MeshDecodingOption
import dev.openrune.filesystem.Cache
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.rsmod.tools.itemdesigner.ClassicModelEncoder
import org.rsmod.tools.itemdesigner.EditableModel

/**
 * Bakes the Cloud Titan on the human skeleton, so he can use player animations: a one-handed
 * pound with his club, stomps, kneeling, the elder maul's ground slam.
 *
 * His look is Obor's body wearing the Grand Museum's Cloud Titan armour, with Obor's club grown to
 * half his height. The bones come from the Man npc: an invisible copy of the Man, widened to
 * Obor's build, lends each of Obor's bone groups the label of the nearest human bone; the armour
 * then takes the label of the nearest body vertex. The club stays in Obor's fist, grown about its
 * grip, on that fist's bone, so the one-handed mace animations swing it. Storm details (horns, spikes,
 * glowing eyes and lightning, a cloud mantle) are built around the armour.
 *
 * Everything is built at a man's size; the boss file scales him up (scale = 355).
 * Usage: CloudTitan <cache dir>
 */
fun main(args: Array<String>) {
    val cache = Cache.load(File(args.getOrElse(0) { ".data/cache/LIVE" }).toPath())
    val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
    fun model(id: Int) = EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" })

    // Obor himself, at his own size and on his own giant skeleton (the one the giant animations
    // are made for), his little club taken out of his hand.
    val arms = model(OBOR_ARMS)
    val clubFaces = (0 until arms.faceCount).filter { arms.color[it] == OBOR_CLUB_WOOD }
    val clubVerts = clubFaces.flatMap { listOf(arms.fa[it], arms.fb[it], arms.fc[it]) }.toSet()
    val handLabel = arms.vskin[clubVerts.maxBy { arms.vz[it] }]
    // His head is in shadow inside the helm, so the visor reads as the dark T it is on the armour.
    // It is tucked in a little so his skull stays inside the helm.
    val head = model(OBOR_HEAD).let { h ->
        val cx = h.vx.average(); val cy = h.vy.average(); val cz = h.vz.average()
        h.copy(color = IntArray(h.faceCount) { VISOR_DARK },
            vx = IntArray(h.vertexCount) { (cx + (h.vx[it] - cx) * 0.88).roundToInt() },
            vy = IntArray(h.vertexCount) { (cy + (h.vy[it] - cy) * 0.88).roundToInt() },
            vz = IntArray(h.vertexCount) { (cz + (h.vz[it] - cz) * 0.88).roundToInt() })
    }
    val armsOnly = keepFaces(arms) { arms.color[it] != OBOR_CLUB_WOOD }
    // His bare chest and neck under the armour are dark padding, so no tan shows round the plate.
    // (His torso model holds his upper arms too: those stay bare skin.) The tops of the upper arms
    // are drawn in a little under the pauldrons, so they don't push out through the breastplate.
    val torso = model(OBOR_TORSO).let { t ->
        fun cx(f: Int) = (t.vx[t.fa[f]] + t.vx[t.fb[f]] + t.vx[t.fc[f]]) / 3.0
        val arm = (0 until t.vertexCount).filter { kotlin.math.abs(t.vx[it]) > CHEST_HALF }
        val top = arm.minOf { t.vy[it] }.toDouble(); val bottom = arm.maxOf { t.vy[it] }.toDouble()
        val cut = top + (bottom - top) * 0.45
        val tops = listOf(-1, 1).associateWith { side -> arm.filter { (t.vx[it] < 0) == (side < 0) && t.vy[it] < cut } }
        val ax = tops.mapValues { (_, vs) -> vs.map { t.vx[it] }.average() }
        val az = tops.mapValues { (_, vs) -> vs.map { t.vz[it] }.average() }
        fun k(i: Int) = if (kotlin.math.abs(t.vx[i]) <= CHEST_HALF || t.vy[i] >= cut) 1.0 else 0.82 + 0.18 * (t.vy[i] - top) / (cut - top)
        fun side(i: Int) = if (t.vx[i] < 0) -1 else 1
        t.copy(
            color = IntArray(t.faceCount) { if (t.color[it] in OBOR_SKIN && kotlin.math.abs(cx(it)) < CHEST_HALF) PADDING else t.color[it] },
            vx = IntArray(t.vertexCount) { (ax.getValue(side(it)) + (t.vx[it] - ax.getValue(side(it))) * k(it)).roundToInt() },
            vz = IntArray(t.vertexCount) { (az.getValue(side(it)) + (t.vz[it] - az.getValue(side(it))) * k(it)).roundToInt() },
        )
    }
    // Platelegs to match the armour: his leg wraps and bare knees become the armour's steel, the
    // wrap ties its brown straps, and each leg is a little bulkier, like plate.
    val legs = model(OBOR_LEGS).let { l ->
        val sides = listOf(-1, 1).associateWith { side -> (0 until l.vertexCount).filter { (l.vx[it] < 0) == (side < 0) } }
        val cx = sides.mapValues { (_, vs) -> vs.map { l.vx[it] }.average() }
        val cz = sides.mapValues { (_, vs) -> vs.map { l.vz[it] }.average() }
        fun side(i: Int) = if (l.vx[i] < 0) -1 else 1
        l.copy(
            color = IntArray(l.faceCount) { PLATELEG_COLOURS[l.color[it]] ?: l.color[it] },
            vx = IntArray(l.vertexCount) { (cx.getValue(side(it)) + (l.vx[it] - cx.getValue(side(it))) * PLATELEG_BULK).roundToInt() },
            vz = IntArray(l.vertexCount) { (cz.getValue(side(it)) + (l.vz[it] - cz.getValue(side(it))) * PLATELEG_BULK).roundToInt() },
        )
    }
    val body = join(listOf(head, torso, armsOnly, legs))
    // His upper arms' bones: the top of each arm, shoulder to above the elbow.
    val armFrom = model(OBOR_HEAD).vertexCount + model(OBOR_TORSO).vertexCount
    val armVs = (armFrom until armFrom + armsOnly.vertexCount).filter { it - armFrom in (armsOnly.fa + armsOnly.fb + armsOnly.fc).toSet() }
    val armTop = armVs.minOf { body.vy[it] }; val armBottom = armVs.maxOf { body.vy[it] }
    val upperArmVs = armVs.filter { body.vy[it] < armTop + (armBottom - armTop) * 0.2 }

    // The museum's Cloud Titan armour, in its own colours. It was made for Obor at 195%.
    val display = model(ARMOUR_DISPLAY)
    val armour = scaled(keepFaces(display) { f -> display.color[f] !in PLINTH && centreY(display, f) < -180 }, 1 / 1.95, 1 / 1.95, 1 / 1.95)
    // Each piece of armour (faces joined by shared corners) goes on the one bone most of it lies
    // nearest, so a plate moves as one solid piece instead of tearing.
    val pieces = pieces(armour)
    // A pauldron (a piece sitting out over a shoulder) rides on that side's upper arm instead.
    val shoulder = -body.vy.min() * 0.1
    val pieceLabel = pieces.map { piece ->
        val px = piece.map { armour.vx[it] }.average(); val py = piece.map { armour.vy[it] }.average(); val pz = piece.map { armour.vz[it] }.average()
        if (kotlin.math.abs(px) > shoulder) {
            val arm = upperArmVs.minBy { (body.vx[it] - px).let { d -> d * d } + (body.vy[it] - py).let { d -> d * d } + (body.vz[it] - pz).let { d -> d * d } }
            return@map body.vskin[arm]
        }
        piece.groupingBy { body.vskin[nearest(body, armour.vx[it].toDouble(), armour.vy[it].toDouble(), armour.vz[it].toDouble())] }.eachCount().maxBy { it.value }.key
    }
    val vertexPiece = IntArray(armour.vertexCount)
    pieces.forEachIndexed { i, p -> p.forEach { vertexPiece[it] = i } }
    val worn = armour.copy(vskin = IntArray(armour.vertexCount) { pieceLabel[vertexPiece[it]] })
    println("armour piece bones: " + pieces.indices.map { "${pieces[it].size} verts -> ${pieceLabel[it]}" })
    println("armour: ${pieces.size} pieces, sizes ${pieces.map { it.size }.sortedDescending().take(12)}")

    // Lightning painted flat on the plate, and the club in his hand.
    val glow = lightning(worn)
    val club = heldClub(arms, 1.0, handLabel, length = -body.vy.min() * 0.62)

    // A little more leg: everything below his hips stretches down, the rest rises with it. The
    // giant animations turn each bone about its own vertices, so the rig follows.
    val hips = -body.vy.min() * 0.30
    fun taller(m: EditableModel) = m.copy(vy = IntArray(m.vertexCount) { val y = m.vy[it]; (if (-y < hips) y * LEG_STRETCH else y - hips * (LEG_STRETCH - 1)).roundToInt() })

    val dressed = join(listOf(body, worn, glow, club).map(::taller))
    // Chained to the floor for the first part of the fight.
    val waistLabel = pieceLabel[pieces.indices.maxBy { pieces[it].size }]
    val chains = bonds(taller(worn), -dressed.vy.min().toDouble(), waistLabel, stillLabel(cache, GIANT_SKELETON, dressed))
    val titan = join(listOf(dressed, chains))
    val out = File("content/bosses/custom-bosses/pack/src/main/resources/pack/models/custom_npc_cloud_titan.dat")
    System.getenv("TITAN_DUMP")?.let { path ->
        fun arr(a: IntArray) = a.joinToString(",", "[", "]")
        File(path).writeText("{\"vx\":${arr(titan.vx)},\"vy\":${arr(titan.vy)},\"vz\":${arr(titan.vz)},\"fa\":${arr(titan.fa)},\"fb\":${arr(titan.fb)},\"fc\":${arr(titan.fc)},\"color\":${arr(titan.color)},\"skin\":${arr(titan.vskin)}}")
    }
    out.writeBytes(ClassicModelEncoder.encode(titan))
    println("Cloud Titan: ${titan.vertexCount} vertices, ${titan.faceCount} faces, ${titan.vy.min()} tall (Obor's skeleton, hand bone $handLabel)")
}

/** The model's separate pieces: groups of vertices joined through its faces. */
private fun pieces(m: EditableModel): List<List<Int>> {
    val parent = IntArray(m.vertexCount) { it }
    fun find(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; var c = i; while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }; return r }
    fun union(a: Int, b: Int) { parent[find(a)] = find(b) }
    for (f in 0 until m.faceCount) { union(m.fa[f], m.fb[f]); union(m.fb[f], m.fc[f]) }
    val used = (m.fa + m.fb + m.fc).toSet()
    return used.groupBy { find(it) }.values.toList()
}

private class Hit(val p: V, val n: V)

/** Where a ray from [o] along [d] first meets [m]'s surface, and that face's normal (toward the ray). */
private fun raycast(m: EditableModel, o: V, d: V): Hit? {
    var best = Double.MAX_VALUE; var hit: Hit? = null
    for (f in 0 until m.faceCount) {
        val a = V(m.vx[m.fa[f]].toDouble(), m.vy[m.fa[f]].toDouble(), m.vz[m.fa[f]].toDouble())
        val b = V(m.vx[m.fb[f]].toDouble(), m.vy[m.fb[f]].toDouble(), m.vz[m.fb[f]].toDouble())
        val c = V(m.vx[m.fc[f]].toDouble(), m.vy[m.fc[f]].toDouble(), m.vz[m.fc[f]].toDouble())
        val e1 = b - a; val e2 = c - a; val p = d.cross(e2); val det = e1.dot(p)
        if (kotlin.math.abs(det) < 1e-9) continue
        val t0 = o - a; val u = t0.dot(p) / det; if (u < 0 || u > 1) continue
        val q = t0.cross(e1); val v = d.dot(q) / det; if (v < 0 || u + v > 1) continue
        val t = e2.dot(q) / det
        if (t > 0 && t < best) {
            best = t
            var n = e1.cross(e2); val nl = sqrt(n.dot(n)); n = V(n.x / nl, n.y / nl, n.z / nl)
            if (n.dot(d) > 0) n = V(-n.x, -n.y, -n.z)
            hit = Hit(V(o.x + d.x * t, o.y + d.y * t, o.z + d.z * t), n)
        }
    }
    return hit
}

/**
 * Lightning running over the plate as flat paint: jagged lines laid on the armour's own surface,
 * lifted a hair off it, a pale core over a wider deep-blue glow. Nothing sticks out of him. Each
 * line takes the bone of the plate under it.
 */
private fun lightning(worn: EditableModel): EditableModel {
    val h = -worn.vy.min().toDouble()
    val rnd = java.util.Random(7)
    // (start x, start y as a share of his height down from the top, direction x, direction y, length,
    //  the side it is painted from)
    val front = V(0.0, 0.0, 1.0); val left = V(1.0, 0.0, 0.0); val right = V(-1.0, 0.0, 0.0)
    data class Line(val x: Double, val y: Double, val dx: Double, val dy: Double, val len: Double, val look: V)
    val lines = listOf(
        Line(-22.0, 0.28, 0.35, 1.0, 0.16, front), Line(18.0, 0.30, -0.3, 1.0, 0.13, front),
        Line(4.0, 0.42, 0.4, 1.0, 0.10, front),
        Line(-50.0, 0.20, 0.2, 1.0, 0.10, front), Line(50.0, 0.21, -0.25, 1.0, 0.09, front),
        Line(-8.0, 0.20, 0.3, 1.0, 0.09, left), Line(8.0, 0.20, -0.3, 1.0, 0.09, right),
    )
    val glow = Mesh(); val core = Mesh()
    for (line in lines) {
        // a jagged path in the painting plane, with one fork
        val pts = ArrayList<Pair<Double, Double>>()
        var x = line.x; var y = -h + line.y * h
        val step = line.len * h / 6
        pts += x to y
        for (i in 1..6) {
            val side = if (i % 2 == 0) 1 else -1
            x += line.dx * step + side * step * (0.45 + rnd.nextDouble() * 0.35); y += line.dy * step
            pts += x to y
        }
        val (fx, fy) = pts[3]; val sgn = if (line.dx >= 0) 1.0 else -1.0
        val fork = listOf(fx to fy, (fx + step * 0.9 * sgn) to (fy + step * 0.7), (fx + step * 1.3 * sgn) to (fy + step * 1.6))
        for (path in listOf(pts, fork)) {
            val hits = path.map { (px, py) ->
                val o = when (line.look) { front -> V(px, py, -1000.0); left -> V(-1000.0, py, px); else -> V(1000.0, py, px) }
                raycast(worn, o, line.look)
            }
            for (i in 0 until hits.size - 1) {
                val a = hits[i] ?: continue; val b = hits[i + 1] ?: continue
                val ab = b.p - a.p; val len = sqrt(ab.dot(ab))
                if (len > step * 2.2 || a.n.dot(b.n) < 0.3) continue // jumped onto another plate
                val n = V((a.n.x + b.n.x) / 2, (a.n.y + b.n.y) / 2, (a.n.z + b.n.z) / 2)
                val w0 = n.cross(ab); val wl = sqrt(w0.dot(w0)).coerceAtLeast(1e-6); val w = V(w0.x / wl, w0.y / wl, w0.z / wl)
                val taper = 1.0 - i.toDouble() / hits.size * 0.5
                fun strip(m: Mesh, width: Double, lift: Double, color: Int) {
                    fun at(p: V, s: Double) = V(p.x + n.x * lift + w.x * s, p.y + n.y * lift + w.y * s, p.z + n.z * lift + w.z * s)
                    m.quad(at(a.p, -width * taper), at(a.p, width * taper), at(b.p, width * taper * 0.85), at(b.p, -width * taper * 0.85), color, n)
                }
                strip(glow, 2.6, 0.9, LIGHTNING_GLOW)
                strip(core, 1.0, 1.4, LIGHTNING_CORE)
            }
        }
    }
    val painted = join(listOf(glow.build(), core.build()))
    val top = (worn.priority.maxOrNull() ?: 0) + 1
    return painted.copy(
        vskin = IntArray(painted.vertexCount) { worn.vskin[nearest(worn, painted.vx[it].toDouble(), painted.vy[it].toDouble(), painted.vz[it].toDouble())] },
        priority = IntArray(painted.faceCount) { (if (painted.color[it] == LIGHTNING_CORE) top + 1 else top).coerceAtMost(10) },
    )
}

/** Obor's skin colours. */
private val OBOR_SKIN = setOf(5578, 5582, 5586)
/** Under the armour: the plate's own dark steel. */
private const val PADDING = 39
/** Half his chest's width: torso-model vertices further out than this are his upper arms. */
private const val CHEST_HALF = 44
/** Obor's leg colours to the armour's: wraps and knees to its steels, wrap ties to its strap brown, soles dark. */
private val PLATELEG_COLOURS = mapOf(10638 to 49, 7475 to 59, 5578 to 55, 5582 to 55, 7355 to 4387, 53 to 39)
private const val PLATELEG_BULK = 1.1
private val VISOR_DARK = stormHsl(0, 0, 6)
private val LIGHTNING_GLOW = stormHsl(39, 6, 58)
private val LIGHTNING_CORE = stormHsl(38, 4, 104)

/**
 * What makes him the Cloud Titan rather than a hill giant in a museum suit, built around the
 * armour (display model units times [k], put through [slim] like the armour): glowing eyes in the
 * visor and lightning cracks glowing on the plate.
 */
private fun stormDetails(display: EditableModel, k: Double, slim: (V) -> V): EditableModel {
    val keep = (0 until display.faceCount).filter { display.color[it] !in PLINTH && centreY(display, it) < -180 }
    val vs = keep.flatMap { listOf(display.fa[it], display.fb[it], display.fc[it]) }.toSet()
    fun p(i: Int) = slim(V(display.vx[i] * k, display.vy[i] * k, display.vz[i] * k))
    val pts = vs.map(::p)
    val top = pts.minOf { it.y }; val bottom = pts.maxOf { it.y }; val h = bottom - top
    val maxX = pts.maxOf { kotlin.math.abs(it.x) }
    val mesh = Mesh()

    // the helm and its visor slit (the black faces)
    val helm = pts.filter { it.y < top + h * 0.2 && kotlin.math.abs(it.x) < maxX * 0.4 }
    val hx0 = helm.minOf { it.x }; val hx1 = helm.maxOf { it.x }; val hcz = helm.map { it.z }.average()
    val helmTop = helm.minOf { it.y }; val helmH = helm.maxOf { it.y } - helmTop
    val visor = keep.filter { display.color[it] == 0 }.flatMap { listOf(display.fa[it], display.fb[it], display.fc[it]) }.map(::p)
    if (visor.isNotEmpty()) {
        val vx0 = visor.minOf { it.x }; val vx1 = visor.maxOf { it.x }; val vy0 = visor.minOf { it.y }; val vy1 = visor.maxOf { it.y }
        val vz = visor.minOf { it.z } - 0.6
        for (side in listOf(-1.0, 1.0)) {
            val c = V((vx0 + vx1) / 2 + side * (vx1 - vx0) * 0.26, vy0 + (vy1 - vy0) * 0.16, vz)
            val r = (vx1 - vx0) * 0.09
            mesh.diamond(c, r, r * 0.55, EYE_GLOW)
        }
    }
    // a crack of lightning down each pauldron
    for (side in listOf(-1.0, 1.0)) {
        val pauldron = pts.filter { it.x * side > maxX * 0.5 && it.y < top + h * 0.42 }
        if (pauldron.isEmpty()) continue
        val crown = pauldron.minOf { it.y }; val px = pauldron.map { it.x }.average(); val pz = pauldron.map { it.z }.average()
        val span = pauldron.maxOf { it.z } - pauldron.minOf { it.z }
        // a crack of lightning down the pauldron's face
        val front = pauldron.minOf { it.z } - 0.5
        mesh.bolt(listOf(V(px - side * span * 0.1, crown + h * 0.03, front), V(px + side * span * 0.05, crown + h * 0.08, front),
            V(px - side * span * 0.04, crown + h * 0.12, front), V(px + side * span * 0.1, crown + h * 0.17, front)), h * 0.012, BOLT)
    }
    // two cracks of lightning across the breastplate
    val chest = pts.filter { kotlin.math.abs(it.x) < maxX * 0.3 && it.y > top + h * 0.22 && it.y < top + h * 0.5 }
    if (chest.isNotEmpty()) {
        val cz = chest.minOf { it.z } - 0.6; val cy0 = chest.minOf { it.y }; val cy1 = chest.maxOf { it.y }; val w = maxX * 0.28
        mesh.bolt(listOf(V(-w * 0.8, cy0 + 2, cz), V(-w * 0.2, cy0 + (cy1 - cy0) * 0.3, cz), V(-w * 0.55, cy0 + (cy1 - cy0) * 0.45, cz),
            V(w * 0.1, cy0 + (cy1 - cy0) * 0.8, cz), V(-w * 0.15, cy1, cz)), h * 0.014, BOLT)
        mesh.bolt(listOf(V(w * 0.75, cy0 + 4, cz), V(w * 0.3, cy0 + (cy1 - cy0) * 0.35, cz), V(w * 0.6, cy0 + (cy1 - cy0) * 0.55, cz),
            V(w * 0.25, cy0 + (cy1 - cy0) * 0.75, cz)), h * 0.011, BOLT)
    }
    val built = mesh.build()
    return built
}

private fun Mesh.spike(a: V, b: V, ra: Double, rb: Double, color: Int, sides: Int = 5) {
    val d = b - a
    val len = sqrt(d.dot(d))
    val axis = V(d.x / len, d.y / len, d.z / len)
    val ref = if (kotlin.math.abs(axis.y) < 0.9) V(0.0, -1.0, 0.0) else V(1.0, 0.0, 0.0)
    val u0 = axis.cross(ref); val ul = sqrt(u0.dot(u0)); val u = V(u0.x / ul, u0.y / ul, u0.z / ul)
    val w = axis.cross(u)
    fun ring(c: V, r: Double, k: Int): V {
        val ang = 2 * Math.PI * k / sides
        return V(c.x + r * (kotlin.math.cos(ang) * u.x + kotlin.math.sin(ang) * w.x), c.y + r * (kotlin.math.cos(ang) * u.y + kotlin.math.sin(ang) * w.y), c.z + r * (kotlin.math.cos(ang) * u.z + kotlin.math.sin(ang) * w.z))
    }
    for (k in 0 until sides) {
        val a0 = ring(a, ra, k); val a1 = ring(a, ra, k + 1); val b0 = ring(b, rb, k); val b1 = ring(b, rb, k + 1)
        val ang = 2 * Math.PI * (k + 0.5) / sides
        val out = V(kotlin.math.cos(ang) * u.x + kotlin.math.sin(ang) * w.x, kotlin.math.cos(ang) * u.y + kotlin.math.sin(ang) * w.y, kotlin.math.cos(ang) * u.z + kotlin.math.sin(ang) * w.z)
        if (rb < 0.05) tri(a0, a1, b, color, out) else quad(a0, a1, b1, b0, color, out)
    }
}

/** A curved horn: spikes chained along a quadratic curve, tapering to a pale point. */
private fun Mesh.horn(p0: V, p1: V, p2: V, r0: Double, color: Int, tip: Int, segments: Int = 5) {
    fun at(t: Double) = V((1 - t) * (1 - t) * p0.x + 2 * (1 - t) * t * p1.x + t * t * p2.x,
        (1 - t) * (1 - t) * p0.y + 2 * (1 - t) * t * p1.y + t * t * p2.y, (1 - t) * (1 - t) * p0.z + 2 * (1 - t) * t * p1.z + t * t * p2.z)
    for (i in 0 until segments) {
        val t0 = i.toDouble() / segments; val t1 = (i + 1.0) / segments
        spike(at(t0), at(t1), r0 * (1 - t0 * 0.85), if (i == segments - 1) 0.0 else r0 * (1 - t1 * 0.85), if (i >= segments - 2) tip else color)
    }
}

/** A flat four-pointed glow facing forward (-z). */
private fun Mesh.diamond(c: V, w: Double, h: Double, color: Int) {
    val l = V(c.x - w, c.y, c.z); val r = V(c.x + w, c.y, c.z); val t = V(c.x, c.y - h, c.z); val b = V(c.x, c.y + h, c.z)
    val f = V(0.0, 0.0, -1.0)
    tri(l, t, r, color, f); tri(l, r, b, color, f)
}

/** A thin glowing line from [a] to [b] standing just proud of a surface centred on [c]. */
private fun Mesh.crack(a: V, b: V, c: V, width: Double, color: Int) {
    fun out(p: V): V { val d = p - c; val l = sqrt(d.dot(d)); return V(d.x / l, d.y / l, d.z / l) }
    val na = out(a); val nb = out(b)
    val lift = width * 0.6
    val pa = V(a.x + na.x * lift, a.y + na.y * lift, a.z + na.z * lift)
    val pb = V(b.x + nb.x * lift, b.y + nb.y * lift, b.z + nb.z * lift)
    val d = pb - pa; val dl = sqrt(d.dot(d)).coerceAtLeast(1e-6)
    val dir = V(d.x / dl, d.y / dl, d.z / dl)
    val n = V((na.x + nb.x) / 2, (na.y + nb.y) / 2, (na.z + nb.z) / 2)
    val side0 = dir.cross(n); val sl = sqrt(side0.dot(side0)).coerceAtLeast(1e-6)
    val sd = V(side0.x / sl * width, side0.y / sl * width, side0.z / sl * width)
    quad(V(pa.x - sd.x, pa.y - sd.y, pa.z - sd.z), V(pa.x + sd.x, pa.y + sd.y, pa.z + sd.z), V(pb.x + sd.x, pb.y + sd.y, pb.z + sd.z), V(pb.x - sd.x, pb.y - sd.y, pb.z - sd.z), color, n)
}

/** A jagged line of lightning laid flat on the front of the plate. */
private fun Mesh.bolt(path: List<V>, width: Double, color: Int) {
    val f = V(0.0, 0.0, -1.0)
    for (i in 0 until path.size - 1) {
        val a = path[i]; val b = path[i + 1]
        val dx = b.x - a.x; val dy = b.y - a.y; val l = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6)
        val nx = -dy / l * width; val ny = dx / l * width
        val taper = 1.0 - i.toDouble() / path.size * 0.6
        quad(V(a.x - nx * taper, a.y - ny * taper, a.z), V(a.x + nx * taper, a.y + ny * taper, a.z), V(b.x + nx * taper * 0.8, b.y + ny * taper * 0.8, b.z), V(b.x - nx * taper * 0.8, b.y - ny * taper * 0.8, b.z), if (color == BOLT) boltShade(i) else color, f)
    }
}

/**
 * The man's (widened) vertices on torso bones: in the chest-to-hips band, on no arm bone, so a
 * belly rigged to them only moves with the body.
 */
private fun torsoBones(bones: EditableModel, arms: Map<Double, ArmBones>): List<Int> {
    val top = bones.vy.min().toDouble()
    val armLabels = arms.values.flatMap { listOf(it.upper, it.fore, it.hand) }.toSet()
    return bones.vy.indices.filter { bones.vy[it] < top * 0.42 && bones.vy[it] > top * 0.78 && bones.vskin[it] !in armLabels }
}

/** One arm's human bones, shoulder to fist. */
private class ArmBones(val upper: Int, val fore: Int, val hand: Int)

/**
 * The man's arm bones on each side (x < 0 is his right): every bone group whose middle hangs out
 * beside the body between shoulder and hip, ordered top to bottom.
 */
private fun armBones(man: EditableModel): Map<Double, ArmBones> {
    val top = man.vy.min().toDouble()
    val groups = man.vskin.distinct().map { label ->
        val vs = man.vskin.indices.filter { man.vskin[it] == label }
        Triple(label, vs.map { man.vx[it] }.average(), vs.map { man.vy[it] }.average())
    }
    val chest = man.vx.indices.filter { man.vy[it] > top * 0.75 && man.vy[it] < top * 0.6 }.maxOf { kotlin.math.abs(man.vx[it]) } * 0.7
    return listOf(-1.0, 1.0).associateWith { side ->
        val arm = groups.filter { (_, x, y) -> x * side > chest && y > top * 0.85 && y < top * 0.35 }.sortedBy { it.third }
        require(arm.size >= 3) { "Could not find the man's arm bones on side $side: $arm" }
        ArmBones(arm.first().first, arm[arm.size / 2].first, arm.last().first)
    }.also { println("arm bones: " + it.mapValues { (_, b) -> "upper ${b.upper}, forearm ${b.fore}, hand ${b.hand}" }) }
}

/**
 * Gives the flat colours some depth: each face a little lighter toward his head and darker toward
 * his feet, with a small, steady variation face to face. The glowing colours are left as they are.
 */
private fun shaded(m: EditableModel): EditableModel {
    val top = m.vy.min().toDouble(); val h = -top
    val glows = setOf(EYE_GLOW, CLUB_CRACK) + (0..4).map { boltShade(it) }
    val color = IntArray(m.faceCount) { f ->
        val c = m.color[f]
        if (c == 0 || c in glows) return@IntArray c
        val y = (m.vy[m.fa[f]] + m.vy[m.fb[f]] + m.vy[m.fc[f]]) / 3.0
        val down = ((y - top) / h).coerceIn(0.0, 1.0)
        val wobble = (((f * 2654435761L) ushr 16) % 7 - 3).toInt()
        stormHsl(hue(c), sat(c), (light(c) * (1.14 - 0.32 * down)).roundToInt() + wobble)
    }
    return m.copy(color = color)
}

/** Lightning darkening along its length: [i] = 0 is the bright start. */
private fun boltShade(i: Int) = stormHsl(37, 7, 76 - i.coerceAtMost(4) * 7)

private fun armourPoints(m: EditableModel) = (0 until m.vertexCount).map { V(m.vx[it].toDouble(), m.vy[it].toDouble(), m.vz[it].toDouble()) }

private fun EditableModel.mapVertices(f: (V) -> V): EditableModel {
    val moved = (0 until vertexCount).map { f(V(vx[it].toDouble(), vy[it].toDouble(), vz[it].toDouble())) }
    return copy(vx = IntArray(vertexCount) { moved[it].x.roundToInt() }, vy = IntArray(vertexCount) { moved[it].y.roundToInt() }, vz = IntArray(vertexCount) { moved[it].z.roundToInt() })
}

private fun smooth01(t: Double) = t.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

/**
 * Shrinks each pauldron toward its own middle and draws it in a little, so he is less top-heavy.
 * The change fades out toward the chest and arms, so the plate stays joined up.
 */
private fun pauldronSlimmer(pts: List<V>): (V) -> V {
    val top = pts.minOf { it.y }; val h = pts.maxOf { it.y } - top
    val maxX = pts.maxOf { kotlin.math.abs(it.x) }
    val centres = listOf(-1.0, 1.0).associateWith { side ->
        val r = pts.filter { it.x * side > maxX * 0.5 && it.y < top + h * 0.45 }
        V(r.map { it.x }.average(), r.map { it.y }.average(), r.map { it.z }.average())
    }
    return { p ->
        val side = if (p.x < 0) -1.0 else 1.0
        val c = centres.getValue(side)
        val w = smooth01((kotlin.math.abs(p.x) - maxX * 0.36) / (maxX * 0.16)) * smooth01((top + h * 0.56 - p.y) / (h * 0.1))
        val k = 1 - 0.24 * w
        V(c.x + (p.x - c.x) * k - side * maxX * 0.07 * w, c.y + (p.y - c.y) * k, c.z + (p.z - c.z) * k)
    }
}

/**
 * The helm as in the concept art: a chunk broken out of its crown on his left, the plate there
 * pushed in and the skin of his head showing through.
 */
private fun brokenHelm(m: EditableModel): EditableModel {
    val pts = armourPoints(m)
    val top = pts.minOf { it.y }; val h = pts.maxOf { it.y } - top
    val maxX = pts.maxOf { kotlin.math.abs(it.x) }
    val helm = pts.indices.filter { pts[it].y < top + h * 0.2 && kotlin.math.abs(pts[it].x) < maxX * 0.4 }
    val hx0 = helm.minOf { pts[it].x }; val hx1 = helm.maxOf { pts[it].x }
    val hz0 = helm.minOf { pts[it].z }; val hz1 = helm.maxOf { pts[it].z }
    val hTop = helm.minOf { pts[it].y }; val hH = helm.maxOf { pts[it].y } - hTop
    val c = V((hx0 + hx1) / 2, hTop + hH * 0.5, (hz0 + hz1) / 2)
    // the break: upper part of his left side (+x), front half
    fun inBreak(p: V) = p.x > c.x + (hx1 - hx0) * 0.02 && p.y < hTop + hH * 0.42 && p.z < c.z + (hz1 - hz0) * 0.3
    val broken = helm.filter { inBreak(pts[it]) }.toSet()
    val vx = m.vx.copyOf(); val vy = m.vy.copyOf(); val vz = m.vz.copyOf()
    for (i in broken) {
        val p = pts[i]
        vx[i] = (c.x + (p.x - c.x) * 0.8).roundToInt(); vy[i] = (c.y + (p.y - c.y) * 0.86).roundToInt(); vz[i] = (c.z + (p.z - c.z) * 0.8).roundToInt()
    }
    val color = IntArray(m.faceCount) { f ->
        val n = listOf(m.fa[f], m.fb[f], m.fc[f]).count { it in broken }
        when { n >= 2 -> HEAD_SKIN; n == 1 -> BROKEN_EDGE; else -> m.color[f] }
    }
    return m.copy(vx = vx, vy = vy, vz = vz, color = color)
}

private fun recoloured(m: EditableModel, f: (Int) -> Int) = m.copy(color = IntArray(m.faceCount) { f(m.color[it]) })
private fun hue(c: Int) = (c shr 10) and 63
private fun sat(c: Int) = (c shr 7) and 7
private fun light(c: Int) = c and 127
private fun stormHsl(h: Int, s: Int, l: Int): Int = (h shl 10) or (s shl 7) or l.coerceIn(0, 127)

private val EYE_GLOW = stormHsl(36, 6, 124)
private val BOLT = stormHsl(37, 7, 76)
/** His head's skin where the helm is broken (the ashen skin, a shade darker in the shadow). */
private val HEAD_SKIN = stormHsl(4, 2, 50)
private val BROKEN_EDGE = stormHsl(40, 1, 16)
private val CLUB_GRIP = stormHsl(7, 3, 90)
private val CLUB_BAND = stormHsl(6, 4, 44)
private val CLUB_WOOD = stormHsl(5, 4, 34)
private val CLUB_WOOD_DARK = stormHsl(5, 4, 24)
private val CLUB_STONE = stormHsl(40, 0, 74)
private val CLUB_STONE_SHADE = stormHsl(40, 0, 62)
private val CLUB_CAP = stormHsl(40, 0, 40)
private val CLUB_STONE_DARK = stormHsl(40, 1, 26)
private val CLUB_CRACK = stormHsl(37, 7, 68)
/** The display's band under each pauldron. */
private const val PAULDRON_BAND = 2221
/** How much longer his legs are than Obor's. */
private const val LEG_STRETCH = 1.12
/** His head and helm's width and depth, as a share of Obor's... */
private const val HEAD_SCALE = 0.78
/** ...and his head's height, which shrinks less so he keeps a neck above the pauldrons. */
private const val HEAD_HEIGHT = 0.88

/**
 * The Cloud Titan's club, built from the concept art: a pommel and a cream grip wrapped in tan
 * bands, a brown shaft thickening toward the head, five gnarled roots with thorns, and a big
 * angular boulder caught in them. It is [length] long and lies where Obor's own club lies in his
 * fist (scaled by [fit] like his body), grip in the fist, on the right hand's bone [handLabel].
 */
private fun heldClub(arms: EditableModel, fit: Double, handLabel: Int, length: Double): EditableModel {
    val wood = scaled(keepFaces(arms) { arms.color[it] == OBOR_CLUB_WOOD }, fit, fit, fit)
    val used = (wood.fa + wood.fb + wood.fc).toSet()
    val gi = used.maxBy { wood.vz[it] }; val ti = used.minBy { wood.vz[it] }
    val grip = V(wood.vx[gi].toDouble(), wood.vy[gi].toDouble(), wood.vz[gi].toDouble())
    val tip = V(wood.vx[ti].toDouble(), wood.vy[ti].toDouble(), wood.vz[ti].toDouble())
    val d = tip - grip; val dl = sqrt(d.dot(d))
    val a = V(d.x / dl, d.y / dl, d.z / dl)
    var s0 = a.cross(V(0.0, -1.0, 0.0)); if (s0.dot(s0) < 1e-6) s0 = a.cross(V(1.0, 0.0, 0.0))
    val sl = sqrt(s0.dot(s0)); val side = V(s0.x / sl, s0.y / sl, s0.z / sl); val up = side.cross(a)
    val L = length
    /** A point [t] of the way along the club, [r] out from its axis at angle [ang] (degrees). */
    fun at(t: Double, r: Double = 0.0, ang: Double = 0.0): V {
        val th = Math.toRadians(ang)
        return V(grip.x + a.x * t * L + (side.x * kotlin.math.cos(th) + up.x * kotlin.math.sin(th)) * r,
            grip.y + a.y * t * L + (side.y * kotlin.math.cos(th) + up.y * kotlin.math.sin(th)) * r,
            grip.z + a.z * t * L + (side.z * kotlin.math.cos(th) + up.z * kotlin.math.sin(th)) * r)
    }
    val mesh = Mesh()
    // The club from the owner's reference: a capped, flared pommel; a grip wrapped in pale cloth
    // with dark leather bands; a trunk flaring wide toward the head and splitting into roots that
    // grip a big faceted boulder with two short stone spikes on top.
    mesh.spike(at(-0.07), at(-0.045), L * 0.03, L * 0.05, CLUB_CAP, sides = 6)
    mesh.spike(at(-0.045), at(0.02), L * 0.058, L * 0.044, CLUB_BAND, sides = 6)
    mesh.spike(at(0.02), at(0.34), L * 0.04, L * 0.046, CLUB_GRIP, sides = 6)
    for (t in listOf(0.07, 0.15, 0.23, 0.31)) mesh.spike(at(t), at(t + 0.035), L * 0.047, L * 0.049, CLUB_BAND, sides = 6)
    mesh.spike(at(0.34), at(0.5), L * 0.048, L * 0.062, CLUB_WOOD, sides = 6)
    mesh.spike(at(0.5), at(0.64), L * 0.062, L * 0.09, CLUB_WOOD, sides = 6)
    // the boulder: a big rock with two smaller ones fused into it, all flat facets
    val rnd = java.util.Random(19)
    val bumps = DoubleArray(64) { 0.88 + rnd.nextDouble() * 0.24 }
    val r = L * 0.2
    mesh.lump(at(0.82), r, r * 0.95, r, 6, 4, { bumps[it % bumps.size] }) { CLUB_STONE }
    mesh.lump(at(0.8, r * 0.75, 40.0), r * 0.6, r * 0.6, r * 0.6, 5, 3, { bumps[(it + 17) % bumps.size] }) { CLUB_STONE_SHADE }
    mesh.lump(at(0.86, r * 0.7, 210.0), r * 0.55, r * 0.55, r * 0.55, 5, 3, { bumps[(it + 33) % bumps.size] }) { CLUB_STONE }
    // two short spikes on the far end of the rock
    mesh.spike(at(0.98, r * 0.35, 100.0), at(1.1, r * 0.55, 100.0), r * 0.16, 0.0, CLUB_STONE_SHADE, sides = 4)
    mesh.spike(at(0.96, r * 0.4, 300.0), at(1.06, r * 0.75, 300.0), r * 0.13, 0.0, CLUB_STONE_SHADE, sides = 4)
    // four roots out of the trunk's top, curling up over the rock
    val roots = java.util.Random(44)
    for (k in 0 until 4) {
        val ang = 20.0 + k * 90 + roots.nextDouble() * 30
        val base = at(0.6, L * 0.06, ang)
        val bend = at(0.72, r * (1.05 + roots.nextDouble() * 0.15), ang + roots.nextDouble() * 15)
        val end = at(0.86 + roots.nextDouble() * 0.06, r * (0.95 + roots.nextDouble() * 0.15), ang + 10 + roots.nextDouble() * 20)
        mesh.horn(base, bend, end, L * 0.034, CLUB_WOOD, CLUB_WOOD_DARK, segments = 4)
    }
    val built = mesh.build()
    return built.copy(vskin = IntArray(built.vertexCount) { handLabel })
}

/**
 * A rough sphere ([rx], [ry] and [rz] across), [seg] around by [rings] down; [jitter] pushes each
 * ring vertex in or out, [color] picks each face's colour from its index.
 */
private fun Mesh.lump(c: V, rx: Double, ry: Double, rz: Double, seg: Int, rings: Int, jitter: (Int) -> Double = { 1.0 }, color: (Int) -> Int) {
    fun at(i: Int, j: Int): V {
        if (j == 0) return V(c.x, c.y - ry, c.z)
        if (j == rings) return V(c.x, c.y + ry, c.z)
        val th = Math.PI * j / rings; val ph = 2 * Math.PI * (i % seg) / seg
        val k = jitter(j * seg + (i % seg))
        return V(c.x + rx * k * kotlin.math.sin(th) * kotlin.math.cos(ph), c.y - ry * k * kotlin.math.cos(th), c.z + rz * k * kotlin.math.sin(th) * kotlin.math.sin(ph))
    }
    var face = 0
    for (j in 0 until rings) for (i in 0 until seg) {
        val p = at(i, j); val q = at(i + 1, j); val r = at(i + 1, j + 1); val t = at(i, j + 1)
        val out = V((p.x + r.x) / 2 - c.x, (p.y + r.y) / 2 - c.y, (p.z + r.z) / 2 - c.z)
        when (j) {
            0 -> tri(p, r, t, color(face++), out)
            rings - 1 -> tri(p, q, t, color(face++), out)
            else -> quad(p, q, r, t, color(face++), out)
        }
    }
}

private fun nearest(m: EditableModel, x: Double, y: Double, z: Double): Int {
    var best = 0; var bd = Double.MAX_VALUE
    for (i in 0 until m.vertexCount) {
        val dx = m.vx[i] - x; val dy = m.vy[i] - y; val dz = m.vz[i] - z
        val d = dx * dx + dy * dy + dz * dz
        if (d < bd) { bd = d; best = i }
    }
    return best
}

/** Width (x) of the model in a band at [frac] of its height from the feet. */
private fun width(m: EditableModel, frac: Double): Double = band(m, frac).let { vs -> vs.maxOf { m.vx[it] } - vs.minOf { m.vx[it] } }.toDouble()
private fun depth(m: EditableModel, frac: Double): Double = band(m, frac).let { vs -> vs.maxOf { m.vz[it] } - vs.minOf { m.vz[it] } }.toDouble()
private fun band(m: EditableModel, frac: Double): List<Int> {
    val top = m.vy.min(); val y = top * frac
    return m.vy.indices.filter { kotlin.math.abs(m.vy[it] - y) < -top * 0.06 }
}

private fun centreY(m: EditableModel, f: Int) = (m.vy[m.fa[f]] + m.vy[m.fb[f]] + m.vy[m.fc[f]]) / 3.0

private fun scaled(m: EditableModel, sx: Double, sy: Double, sz: Double) =
    m.copy(vx = IntArray(m.vertexCount) { (m.vx[it] * sx).roundToInt() }, vy = IntArray(m.vertexCount) { (m.vy[it] * sy).roundToInt() }, vz = IntArray(m.vertexCount) { (m.vz[it] * sz).roundToInt() })

private fun moved(m: EditableModel, dx: Double, dy: Double, dz: Double) =
    m.copy(vx = IntArray(m.vertexCount) { (m.vx[it] + dx).roundToInt() }, vy = IntArray(m.vertexCount) { (m.vy[it] + dy).roundToInt() }, vz = IntArray(m.vertexCount) { (m.vz[it] + dz).roundToInt() })

/** The model with only the faces [keep] says yes to (every vertex kept). */
private fun keepFaces(m: EditableModel, keep: (Int) -> Boolean): EditableModel {
    val fs = (0 until m.faceCount).filter(keep)
    fun IntArray.pick() = IntArray(fs.size) { this[fs[it]] }
    return m.copy(fa = m.fa.pick(), fb = m.fb.pick(), fc = m.fc.pick(), color = m.color.pick(), alpha = m.alpha.pick(), priority = m.priority.pick(), flat = BooleanArray(fs.size) { m.flat[fs[it]] })
}

private fun join(parts: List<EditableModel>): EditableModel {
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

/** The Man npc's body parts (human skeleton). */
private val MAN = listOf(215, 246, 28515, 326, 26632, 177, 12138, 181)

private const val OBOR_HEAD = 17463
private const val OBOR_TORSO = 17446
private const val OBOR_ARMS = 17434
private const val OBOR_LEGS = 17467
private const val OBOR_CLUB_WOOD = 4502

private const val ARMOUR_DISPLAY = 52365
/** The display's plinth and pole colours. */
private val PLINTH = setOf(5400, 5404, 5268, 5413, 5223, 5318, 5330, 38459, 5314, 5351, 2609)

/**
 * His bonds for the first part of the fight: an iron band round his waist, and four heavy chains
 * from it down to iron loops on a round binding plate set under his feet. The plate is round so
 * it looks the same however he turns (he turns to face whoever he fights, and the plate turns with
 * him). The band and the top links ride on [waistLabel]; the plate, loops and the rest of each
 * chain are on [stillLabel], a bone no animation moves, so they never shift.
 */
private fun bonds(worn: EditableModel, height: Double, waistLabel: Int, stillLabel: Int): EditableModel {
    val moving = Mesh(); val still = Mesh()
    // the waist: just above the loincloth, as wide as the armour there
    val waistY = -height * 0.5
    val band = worn.vy.indices.filter { kotlin.math.abs(worn.vy[it] - waistY) < 12 }
    val rx = band.maxOf { kotlin.math.abs(worn.vx[it]) } * 1.04 + 2
    val rz = band.maxOf { kotlin.math.abs(worn.vz[it]) } * 1.04 + 2
    val cz = band.map { worn.vz[it] }.average()
    fun waist(a: Double) = V(rx * kotlin.math.cos(a), waistY, cz + rz * kotlin.math.sin(a))
    // the band: a flat iron hoop of 16 plates
    val n = 16
    for (i in 0 until n) {
        val a0 = 2 * Math.PI * i / n; val a1 = 2 * Math.PI * (i + 1) / n
        val p0 = waist(a0); val p1 = waist(a1)
        val out = V(kotlin.math.cos((a0 + a1) / 2), 0.0, kotlin.math.sin((a0 + a1) / 2))
        moving.quad(V(p0.x, p0.y - 5, p0.z), V(p1.x, p1.y - 5, p1.z), V(p1.x, p1.y + 5, p1.z), V(p0.x, p0.y + 5, p0.z), BAND_IRON, out)
        // its top and bottom edges, so it reads as a solid band from above
        val q0 = V(p0.x * 0.93, p0.y, cz + (p0.z - cz) * 0.93); val q1 = V(p1.x * 0.93, p1.y, cz + (p1.z - cz) * 0.93)
        moving.quad(V(q0.x, q0.y - 5, q0.z), V(q1.x, q1.y - 5, q1.z), V(p1.x, p1.y - 5, p1.z), V(p0.x, p0.y - 5, p0.z), BAND_EDGE, V(0.0, -1.0, 0.0))
        moving.quad(V(q0.x, q0.y + 5, q0.z), V(q1.x, q1.y + 5, q1.z), V(p1.x, p1.y + 5, p1.z), V(p0.x, p0.y + 5, p0.z), BAND_EDGE, V(0.0, 1.0, 0.0))
    }
    // the binding plate: a round iron plate under his feet, with a raised rim
    still.prism(0.0, 0.0, PLATE_RADIUS, 0.0, -2.0, 20, PLATE_IRON)
    still.prism(0.0, 0.0, PLATE_RADIUS + 4, 0.0, -1.0, 20, PLATE_RIM, caps = true, topRadius = PLATE_RADIUS + 3)
    // four loops on the plate's rim, on the diagonals, and a chain from the band to each
    for (k in 0 until 4) {
        val a = Math.PI / 4 + k * Math.PI / 2
        val radial = V(kotlin.math.cos(a), 0.0, kotlin.math.sin(a)); val tangent = V(-radial.z, 0.0, radial.x)
        val base = V(radial.x * LOOP_AT, -2.0, radial.z * LOOP_AT)
        // a square iron plate bolted down under each loop
        still.box(base.x - 9, base.x + 9, -2.0, -4.0, base.z - 9, base.z + 9, PLATE_RIM)
        // the loop: an arch of six bars standing up out of the plate
        val pts = (0..6).map { i ->
            val t = Math.PI * i / 6
            V(base.x + tangent.x * LOOP_R * kotlin.math.cos(t), base.y - 2 - LOOP_R * kotlin.math.sin(t), base.z + tangent.z * LOOP_R * kotlin.math.cos(t))
        }
        for (i in 0 until 6) still.spike(pts[i], pts[i + 1], 2.4, 2.4, LOOP_IRON, sides = 4)
        // the chain, from the band down to the top of the loop
        val top = waist(a); val bottom = pts[3]
        val d = bottom - top; val len = sqrt(d.dot(d)); val axis = V(d.x / len, d.y / len, d.z / len)
        var side0 = axis.cross(V(0.0, -1.0, 0.0)); val sl = sqrt(side0.dot(side0)); side0 = V(side0.x / sl, side0.y / sl, side0.z / sl)
        val side1 = axis.cross(side0)
        val links = kotlin.math.ceil(len / LINK_PITCH).toInt()
        for (j in 0 until links) {
            val c = V(top.x + d.x * (j + 0.5) / links, top.y + d.y * (j + 0.5) / links, top.z + d.z * (j + 0.5) / links)
            val u = if (j % 2 == 0) side0 else side1
            fun at(along: Double, across: Double) = V(c.x + axis.x * along + u.x * across, c.y + axis.y * along + u.y * across, c.z + axis.z * along + u.z * across)
            val l = LINK_LENGTH / 2; val w = LINK_WIDTH / 2
            val m = if (j < 2) moving else still
            val colour = if (j % 2 == 0) CHAIN_IRON else CHAIN_IRON_LIGHT
            m.spike(at(-l, -w), at(l, -w), 1.6, 1.6, colour, sides = 4)
            m.spike(at(-l, w), at(l, w), 1.6, 1.6, colour, sides = 4)
            m.spike(at(-l, -w), at(-l, w), 1.6, 1.6, colour, sides = 4)
            m.spike(at(l, -w), at(l, w), 1.6, 1.6, colour, sides = 4)
        }
    }
    val a = moving.build().let { it.copy(vskin = IntArray(it.vertexCount) { waistLabel }) }
    val b = still.build().let { it.copy(vskin = IntArray(it.vertexCount) { stillLabel }) }
    return join(listOf(a, b))
}

/** A bone label no slot of [skeleton] moves, so whatever is on it stays where it is modelled. */
private fun stillLabel(cache: Cache, skeleton: Int, model: EditableModel): Int {
    val b = io.netty.buffer.Unpooled.wrappedBuffer(requireNotNull(cache.data(1, skeleton, 0)) { "No skeleton $skeleton" })
    val n = b.readUnsignedByte().toInt()
    b.skipBytes(n)
    val counts = IntArray(n) { b.readUnsignedByte().toInt() }
    val used = HashSet<Int>()
    for (i in 0 until n) repeat(counts[i]) { used += b.readUnsignedByte().toInt() }
    used += model.vskin.toSet()
    return (200 downTo 1).first { it !in used }
}

private const val PLATE_RADIUS = 104.0
private const val LOOP_AT = 92.0
private const val LOOP_R = 9.0
private const val LINK_LENGTH = 13.0
private const val LINK_WIDTH = 7.0
private const val LINK_PITCH = 9.5
private const val GIANT_SKELETON = 1081
private val BAND_IRON = stormHsl(40, 0, 30)
private val BAND_EDGE = stormHsl(40, 0, 22)
private val CHAIN_IRON = stormHsl(40, 0, 34)
private val CHAIN_IRON_LIGHT = stormHsl(40, 0, 44)
private val LOOP_IRON = stormHsl(40, 0, 28)
private val PLATE_IRON = stormHsl(40, 1, 30)
private val PLATE_RIM = stormHsl(40, 0, 22)
