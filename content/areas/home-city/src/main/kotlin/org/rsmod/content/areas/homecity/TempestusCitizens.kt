package org.rsmod.content.areas.homecity

import com.github.michaelbull.logging.InlineLogger
import dev.openrune.types.NpcMode
import jakarta.inject.Inject
import java.io.File
import java.util.Random
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onAiTimer
import org.rsmod.api.script.onGameStartup
import org.rsmod.game.entity.Npc
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

/**
 * The people of Tempestus: existing Varlamore npcs (Perican and Talkasti townsfolk), unchanged,
 * placed by district as planned in `Temptus-Project/notes/tempestus-npc-placement.md` (zone 2,
 * the amphitheatre, is the singer's: see [TempestusSinger]).
 *
 * Where people may walk comes from the owner's tile markers, `.data/tempestus/walk-areas.json`
 * (a Ground Markers export): each **red** outline closes off an area people may walk in, and
 * **blue** tiles inside are kept clear.
 * Wanderers spawn and stroll only inside the red area their district falls in. In a district
 * with no red outline yet, everyone stands still at their spot. The seed is fixed, so everyone
 * starts in the same place after every restart.
 */
class TempestusCitizens
@Inject
constructor(private val npcRepo: NpcRepository, private val collision: CollisionFlagMap) : PluginScript() {
    private val logger = InlineLogger()
    private val random = Random(SEED)
    /** Each strolling npc and the tiles it may walk on. */
    private val strollers = HashMap<Npc, List<CoordGrid>>()

    override fun ScriptContext.startup() {
        onGameStartup { populate() }
        for (type in ZONES.flatMap { it.wanderers }.toSet()) onAiTimer("npc.$type") { npc.stroll() }
    }

    private class Zone(val name: String, val x: Int, val z: Int, val radius: Int, val wanderers: List<String>, val standers: List<String>)

    private fun populate() {
        val areas = walkAreas()
        val taken = HashSet<CoordGrid>()
        var placed = 0
        var strolling = 0
        for (zone in ZONES) {
            // the marked area this district falls in: the one with the most walkable tiles in its circle
            val area = areas.maxByOrNull { a -> a.count { it.inZone(zone) } }?.takeIf { a -> a.count { it.inZone(zone) } >= 4 }
            val spots = (area?.filter { it.inZone(zone) } ?: freeTiles(zone)).filter { it !in taken }.shuffled(random)
            var next = 0
            for ((type, wanders) in zone.wanderers.map { it to true } + zone.standers.map { it to false }) {
                if (next >= spots.size) {
                    logger.warn { "Tempestus: no room left in ${zone.name} for $type" }
                    continue
                }
                val coords = spots[next++]
                val npc = runCatching { Npc("npc.$type", coords) }.getOrElse {
                    logger.warn { "Tempestus: unknown npc $type (${it.message})" }
                    null
                } ?: continue
                // nobody uses the game's own wander (it ignores the marked areas)
                npc.mode = NpcMode.None
                npcRepo.add(npc, Int.MAX_VALUE)
                if (wanders && area != null) {
                    strollers[npc] = area
                    npc.aiTimer(2 + random.nextInt(STROLL_TICKS.last))
                    strolling++
                }
                taken += coords
                placed++
            }
        }
        logger.info { "Tempestus: placed $placed townsfolk ($strolling strolling) in ${areas.size} marked walk areas" }
    }

    /** Every marker tile of one colour (its RRGGBB), on the ground floor. */
    private fun markers(rgb: String): Set<Long> {
        if (!AREAS_FILE.isFile) return emptySet()
        val out = HashSet<Long>()
        for (m in MARKER.findAll(AREAS_FILE.readText())) {
            val (region, rx, ry, level, colour) = m.destructured
            if (level.toInt() != 0 || colour.substring(2).uppercase() != rgb) continue
            out += key((region.toInt() shr 8) * 64 + rx.toInt(), (region.toInt() and 0xFF) * 64 + ry.toInt())
        }
        return out
    }

    /** A few tiles' walk to somewhere else in its own area, then a pause. */
    private fun Npc.stroll() {
        val area = strollers[this] ?: return
        aiTimer(STROLL_TICKS.first + random.nextInt(STROLL_TICKS.last - STROLL_TICKS.first + 1))
        val near = area.filter { Math.abs(it.x - coords.x) <= STROLL_REACH && Math.abs(it.z - coords.z) <= STROLL_REACH }
        if (near.isEmpty()) return
        walk(near[random.nextInt(near.size)])
    }

    private fun CoordGrid.inZone(zone: Zone): Boolean {
        val dx = x - zone.x; val dz = z - zone.z
        return dx * dx + dz * dz <= zone.radius * zone.radius
    }

    private fun walkable(x: Int, z: Int): Boolean =
        collision[x, z, 0] and BLOCKED == 0 && !(x in STAGE_X && z in STAGE_Z)

    /** Walkable tiles in a district's circle (for districts with no marked area). */
    private fun freeTiles(zone: Zone): List<CoordGrid> {
        val out = ArrayList<CoordGrid>()
        for (x in zone.x - zone.radius..zone.x + zone.radius) for (z in zone.z - zone.radius..zone.z + zone.radius) {
            val c = CoordGrid(x, z, 0)
            if (c.inZone(zone) && walkable(x, z)) out += c
        }
        return out
    }

    /**
     * The marked walk areas: everything a red outline closes off (a 4-way fill from outside can't
     * reach it), split into separate areas, keeping only walkable tiles that aren't blue.
     */
    private fun walkAreas(): List<List<CoordGrid>> {
        if (!AREAS_FILE.isFile) {
            logger.warn { "Tempestus: no ${AREAS_FILE.path}; nobody will stroll" }
            return emptyList()
        }
        val red = markers(RED); val blue = markers(BLUE)
        if (red.isEmpty()) return emptyList()
        val xs = red.map { (it shr 32).toInt() }; val zs = red.map { it.toInt() }
        val x0 = xs.min() - 1; val x1 = xs.max() + 1; val z0 = zs.min() - 1; val z1 = zs.max() + 1
        // outside: reached from the box's edge without crossing red
        val outside = HashSet<Long>()
        val queue = ArrayDeque<Long>()
        for (x in x0..x1) { queue += key(x, z0); queue += key(x, z1) }
        for (z in z0..z1) { queue += key(x0, z); queue += key(x1, z) }
        while (queue.isNotEmpty()) {
            val k = queue.removeFirst()
            val x = (k shr 32).toInt(); val z = k.toInt()
            if (x < x0 || x > x1 || z < z0 || z > z1 || k in red || !outside.add(k)) continue
            queue += key(x + 1, z); queue += key(x - 1, z); queue += key(x, z + 1); queue += key(x, z - 1)
        }
        // inside: the rest, split into separate areas
        val seen = HashSet<Long>()
        val areas = ArrayList<List<CoordGrid>>()
        for (sx in x0..x1) for (sz in z0..z1) {
            val start = key(sx, sz)
            if (start in outside || start in red || start in seen) continue
            val tiles = ArrayList<CoordGrid>()
            val q = ArrayDeque(listOf(start))
            seen += start
            while (q.isNotEmpty()) {
                val k = q.removeFirst()
                val x = (k shr 32).toInt(); val z = k.toInt()
                if (k !in blue && walkable(x, z)) tiles += CoordGrid(x, z, 0)
                for (n in listOf(key(x + 1, z), key(x - 1, z), key(x, z + 1), key(x, z - 1))) {
                    if (n in outside || n in red || n in seen) continue
                    seen += n; q += n
                }
            }
            if (tiles.size >= 4) areas += tiles
        }
        return areas
    }

    private fun key(x: Int, z: Int): Long = (x.toLong() shl 32) or (z.toLong() and 0xFFFFFFFFL)

    private companion object {
        const val SEED = 20261105L
        val AREAS_FILE = File(".data/tempestus/walk-areas.json")
        const val RED = "FF0000"
        const val BLUE = "00B0FF"
        val MARKER = Regex(""""regionId"\s*:\s*(\d+)\s*,\s*"regionX"\s*:\s*(\d+)\s*,\s*"regionY"\s*:\s*(\d+)\s*,\s*"z"\s*:\s*(\d+)\s*,\s*"color"\s*:\s*"#?([0-9A-Fa-f]{8})"""")
        /** Anything that stops a person standing on a tile. */
        const val BLOCKED = CollisionFlag.BLOCK_WALK or CollisionFlag.LOC or CollisionFlag.GROUND_DECOR
        /** The amphitheatre stage (and its edges), kept clear for the singer. */
        val STAGE_X = 1295..1305
        val STAGE_Z = 3207..3213
        /** A stroller walks somewhere up to this many tiles away, every this many ticks. */
        const val STROLL_REACH = 6
        val STROLL_TICKS = 8..20

        val ZONES = listOf(
            Zone("College of Bards", 1290, 3250, 12,
                wanderers = listOf("varlamore_citizen_normal_m_1", "varlamore_citizen_normal_f_2", "tal_teklan_citizen_normal_m_2", "tal_teklan_citizen_normal_f_1"),
                standers = listOf("fortis_academic_01", "fortis_academic_02", "fortis_academic_03", "fortis_academic_04",
                    "avium_savannah_bard_singer", "avium_savannah_bard_trumpet", "avium_savannah_bard_conch")),
            Zone("Student Halls", 1326, 3246, 11,
                wanderers = listOf("varlamore_citizen_normal_m_2", "varlamore_citizen_normal_m_3", "varlamore_citizen_normal_m_4",
                    "varlamore_citizen_normal_f_3", "varlamore_citizen_normal_f_4", "varlamore_citizen_normal_f_5",
                    "tal_teklan_citizen_normal_m_1", "tal_teklan_citizen_normal_m_3", "tal_teklan_citizen_normal_f_2", "tal_teklan_citizen_normal_f_3"),
                standers = listOf("fortis_bartender_1")),
            Zone("Broken Lute Inn", 1328, 3219, 6,
                wanderers = listOf("varlamore_citizen_poor_m_1", "varlamore_citizen_poor_m_2", "varlamore_citizen_poor_f_1", "varlamore_sailor_m_1", "varlamore_sailor_f_1"),
                standers = listOf("fortis_bartender_2")),
            Zone("Titan Cove", 1306, 3296, 10,
                wanderers = listOf("varlamore_worker_m_1", "varlamore_worker_f_1"),
                standers = listOf("varlamore_guard_m_1", "varlamore_guard_f_1", "tlati_guard_m_1", "tlati_guard_f_1")),
            Zone("East gardens", 1327, 3273, 6,
                wanderers = listOf("kastori_citizen_normal_m_1", "kastori_citizen_normal_f_1", "varlamore_citizen_normal_m_5", "varlamore_citizen_normal_f_1"),
                standers = emptyList()),
            Zone("Quiet Overlook", 1257, 3292, 9,
                wanderers = listOf("varlamore_wealthy_citizen_c", "varlamore_wealthy_citizen_d", "varlamore_citizen_rich_m_2", "varlamore_citizen_rich_f_2"),
                standers = emptyList()),
            Zone("Orchard isles", 1255, 3262, 9,
                wanderers = listOf("kastori_farmer_m_1", "kastori_farmer_f_1", "kastori_master_farmer_m_1", "tal_teklan_farmer"),
                standers = emptyList()),
            Zone("West dock", 1241, 3231, 8,
                wanderers = listOf("varlamore_sailor_m_2", "varlamore_sailor_f_2", "varlamore_worker_m_2", "varlamore_worker_f_2"),
                standers = listOf("varlamore_fisher_m_1", "varlamore_fisher_m_2", "varlamore_fisher_f_1", "varlamore_fisher_f_2", "kastori_fisher_m_1")),
            Zone("Blaine's Lighthouse", 1207, 3230, 3,
                wanderers = emptyList(),
                standers = listOf("varlamore_worker_m_3")),
            Zone("Undercroft mouth", 1263, 3208, 3,
                wanderers = emptyList(),
                standers = listOf("tlati_guard_m_2", "tlati_guard_f_2")),
            Zone("Families about town", 1300, 3238, 14,
                wanderers = listOf("varlamore_child_normal_m_2", "varlamore_child_normal_f_2", "tal_teklan_child_m_1", "tal_teklan_child_f_1", "varlamore_citizen_with_baby_m_1"),
                standers = emptyList()),
        )
    }
}
