package org.rsmod.content.raids.toa

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

/** A box on one level of the real map. */
internal data class ToaBox(val minX: Int, val minZ: Int, val maxX: Int, val maxZ: Int) {
    fun contains(coords: CoordGrid): Boolean = coords.x in minX..maxX && coords.z in minZ..maxZ
}

/**
 * One of the raid's rooms, in the order the entries lead through them. There are no puzzle rooms:
 * each path door goes straight to its boss.
 * [spawn] is where a player
 * arrives (spread by up to [spreadX]/[spreadZ]), [challenge] where the teleport crystal and a
 * completed room put them, and [bounds] the fight or puzzle floor that counts as "in the challenge".
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause) `Shared.TombsOfAmascut.js` (ROOMS).
 */
internal data class ToaRoomDef(
    val key: String,
    val name: String,
    val spawn: CoordGrid,
    val spreadX: Int = 0,
    val spreadZ: Int = 0,
    val path: String? = null,
    val puzzle: Boolean = false,
    val boss: String? = null,
    val challenge: CoordGrid? = null,
    val bounds: ToaBox? = null,
    val excluded: List<ToaBox> = emptyList(),
    val osmumten: CoordGrid? = null,
    val next: String? = null,
    val wardens: Boolean = false,
)

/** The four paths off the Nexus, in the HUD's order (path varbit = index + 1). */
internal data class ToaPathDef(
    val key: String,
    val name: String,
    val first: String,
    /** The doorway in the Nexus, and the loc names of its open, unselected and completed states. */
    val entrance: CoordGrid,
    val door: String,
    /** The westmost of the [spread] + 1 tiles you land on returning from this path. */
    val back: CoordGrid,
    val spread: Int,
) {
    val unselected: String
        get() = "${door}_unselected"

    val closed: String
        get() = "${door}_closed"
}

internal object ToaRooms {
    val ROOMS: Map<String, ToaRoomDef> =
        listOf(
            ToaRoomDef("MAIN_HALL", "Beneath Cursed Sands", CoordGrid(3550, 5161, 0), spreadX = 2),
            ToaRoomDef(
                "CRONDIS_BOSS", "Jaws of Gluttony", CoordGrid(3958, 5407, 0), spreadZ = 2, path = "CRONDIS", boss = "Zebak",
                challenge = CoordGrid(3941, 5408, 0), bounds = ToaBox(3904, 5387, 3962, 5429),
                excluded = listOf(ToaBox(3957, 5404, 3960, 5414), ToaBox(3952, 5406, 3957, 5410)),
                osmumten = CoordGrid(3928, 5408, 0),
            ),
            ToaRoomDef(
                "SCABARAS_BOSS", "A Mother's Curse", CoordGrid(3535, 5408, 0), spreadZ = 2, path = "SCABARAS", boss = "Kephri",
                challenge = CoordGrid(3544, 5408, 0), bounds = ToaBox(3543, 5400, 3559, 5416), osmumten = CoordGrid(3558, 5408, 0),
            ),
            ToaRoomDef(
                "HET_BOSS", "Sands of Time", CoordGrid(3698, 5406, 1), spreadZ = 2, path = "HET", boss = "Akkha",
                challenge = CoordGrid(3689, 5408, 1), bounds = ToaBox(3670, 5395, 3691, 5419), osmumten = CoordGrid(3673, 5407, 1),
            ),
            ToaRoomDef(
                "APMEKEN_BOSS", "Ape-ex Predator", CoordGrid(3790, 5407, 0), spreadZ = 2, path = "APMEKEN", boss = "Ba-Ba",
                challenge = CoordGrid(3800, 5408, 0), bounds = ToaBox(3796, 5399, 3823, 5418), osmumten = CoordGrid(3817, 5408, 0),
            ),
            ToaRoomDef(
                "WARDENS_P1", "Amascut's Promise", CoordGrid(3807, 5176, 1), spreadX = 2, boss = "The Wardens", wardens = true,
                challenge = CoordGrid(3808, 5166, 1), bounds = ToaBox(3792, 5137, 3825, 5171), next = "WARDENS_P3",
            ),
            ToaRoomDef(
                "WARDENS_P3", "Amascut's Promise", CoordGrid(3935, 5168, 1), spreadX = 2, boss = "The Wardens", wardens = true,
                challenge = CoordGrid(3936, 5157, 1), bounds = ToaBox(3924, 5151, 3947, 5166), next = "REWARD",
            ),
            ToaRoomDef("REWARD", "Laid to Rest", CoordGrid(3680, 5170, 0), challenge = CoordGrid(3680, 5170, 0)),
        ).associateBy { it.key }

    val PATHS: List<ToaPathDef> =
        listOf(
            ToaPathDef("APMEKEN", "Apmeken", "APMEKEN_BOSS", CoordGrid(3562, 5146, 0), "loc.toa_nexus_apmeken_door", CoordGrid(3559, 5146, 0), 2),
            ToaPathDef("SCABARAS", "Scabaras", "SCABARAS_BOSS", CoordGrid(3559, 5155, 0), "loc.toa_nexus_scabaras_door", CoordGrid(3558, 5154, 0), 0),
            ToaPathDef("HET", "Het", "HET_BOSS", CoordGrid(3539, 5146, 0), "loc.toa_nexus_het_door", CoordGrid(3541, 5146, 0), 2),
            ToaPathDef("CRONDIS", "Crondis", "CRONDIS_BOSS", CoordGrid(3541, 5155, 0), "loc.toa_nexus_crondis_door", CoordGrid(3544, 5154, 0), 0),
        )

    val PATH_BY_KEY: Map<String, ToaPathDef> = PATHS.associateBy { it.key }

    fun pathIndex(key: String?): Int = PATHS.indexOfFirst { it.key == key }

    val WARDENS_ENTRANCE = CoordGrid(3548, 5134, 0)
    const val WARDENS_DOOR = "loc.toa_nexus_wardens_door"
    const val WARDENS_DOOR_OPEN = "loc.toa_nexus_wardens_door_open"
}

/**
 * A room built from its [ToaRoomDef]: the challenge floor, and the room's name as the raid
 * announces it ("Path of X" for a puzzle, the boss for a boss room). Room ports subclass it.
 */
internal open class ToaDefRoom(raid: ToaRaid, deps: ToaDeps, val def: ToaRoomDef) : ToaRoom(raid, deps) {
    override val key: String = def.key
    override val name: String =
        if (def.puzzle) "Path of ${ToaRooms.PATH_BY_KEY[def.path]?.name}" else def.boss ?: def.name
    override val puzzle: Boolean = def.puzzle
    override val bossName: String? = def.boss
    override val pathKey: String? = def.path
    override val pathIndex: Int = ToaRooms.pathIndex(def.path)
    override val spawnCoords: CoordGrid = def.spawn
    override val challengeCoords: CoordGrid = def.challenge ?: CoordGrid.NULL
    override val osmumtenCoords: CoordGrid? = def.osmumten

    /** Whether [player] stands on the room's fight or puzzle floor. */
    fun inChallenge(player: Player): Boolean {
        val bounds = def.bounds ?: return false
        val at = raid.toStatic(player.coords)
        if (at.level != def.spawn.level && at.level != (def.challenge?.level ?: def.spawn.level)) return false
        if (!bounds.contains(at)) return false
        return def.excluded.none { it.contains(at) }
    }

    /** Party members on the challenge floor, alive and not ghosts. */
    override fun fighters(): List<Player> =
        roomPlayers().filter { it.hitpoints > 0 && !raid.member(it).ghost && inChallenge(it) }

    /** Where a player arrives: [ToaRoomDef.spawn], spread along its axis. */
    fun arrivalTile(random: Int): CoordGrid {
        val spread = maxOf(def.spreadX, def.spreadZ)
        val offset = if (spread > 0) random % (spread + 1) else 0
        return if (def.spreadX > 0) def.spawn.translate(offset, 0) else def.spawn.translate(0, offset)
    }
}

/**
 * The Nexus (main hall): choosing a path, path levels, and the way down to the Wardens once all
 * four paths are done. (The helpful spirit's supplies come with the Supplies port.)
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause) `Nexus.TombsOfAmascut.js`.
 */
internal class NexusRoom(raid: ToaRaid, deps: ToaDeps) : ToaDefRoom(raid, deps, ToaRooms.ROOMS.getValue("MAIN_HALL")) {
    private val increases = IntArray(4)

    /** The path the leader chose this visit; the other unfinished doors close. */
    var startedPath: String? = null
        private set

    override fun onBuild() {
        val done = raid.pathsCompleted.size
        if (!raid.pathLevelsSeeded) {
            increases.fill(raid.settings.startingPathLevel())
            raid.pathLevelsSeeded = true
        }
        if (raid.settings.isActive(ToaInvocation.WalkThePath)) {
            if (done == 1) levelRandomPaths(2) else if (done == 2 || done == 3) levelRandomPaths(1)
        }
        if (done == ToaRooms.PATHS.size) setDoor(ToaRooms.WARDENS_ENTRANCE, ToaRooms.WARDENS_DOOR_OPEN)
        increases.forEachIndexed { i, amount -> raid.pathLevels[i] += amount }
        for (key in raid.pathsCompleted) {
            val path = ToaRooms.PATH_BY_KEY.getValue(key)
            setDoor(path.entrance, path.closed)
        }
        startedPath = null
    }

    override fun onArrive(player: Player) {
        increases.forEachIndexed { i, amount ->
            if (amount > 0) player.mes("You hear a mysterious rumbling coming from the Path of ${ToaRooms.PATHS[i].name}.")
        }
    }

    private fun levelRandomPaths(amount: Int) {
        val open = ToaRooms.PATHS.filter { it.key !in raid.pathsCompleted }
        repeat(amount) { if (open.isNotEmpty()) increases[ToaRooms.pathIndex(open.random().key)]++ }
    }

    /** The leader picks the party's path; the other unfinished doors close. */
    fun selectPath(key: String) {
        startedPath = key
        raid.pathKey = key
        for (path in ToaRooms.PATHS) {
            if (path.key == key || path.key in raid.pathsCompleted) continue
            setDoor(path.entrance, path.unselected)
        }
    }

    /** Swaps the map's door at [static] for another state, keeping its rotation. */
    private fun setDoor(static: CoordGrid, name: String) {
        val loc = deps.locRepo.findExact(raid.toInstance(static), LocShape.CentrepieceStraight) ?: return
        val type = ServerCacheManager.getObject(name.asRSCM(RSCMType.LOC)) ?: return
        deps.locRepo.change(loc, type, Int.MAX_VALUE)
    }
}
