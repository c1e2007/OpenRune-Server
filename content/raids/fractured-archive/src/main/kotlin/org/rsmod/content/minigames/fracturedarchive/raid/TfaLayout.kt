package org.rsmod.content.minigames.fracturedarchive.raid

import org.rsmod.api.repo.region.RegionStaticTemplate
import org.rsmod.api.repo.region.RegionTemplate
import org.rsmod.map.CoordGrid

/**
 * The Fractured Archive's map. The lobby (square 64_86) is the real, shared map. The raid is a
 * private copy of the Archive's squares: the Nexus with the Archive Guardian (64_87, the Guardian
 * on level 0 and the hub on level 2), each boss's room, Ocellus (level 1) and the vault (level 2).
 *
 * The squares span x 63-65 and z 86-90, so the copy keeps them where they sit relative to each
 * other (a large region holds 5 x 5 squares): slot = square - (63, 86). Room code works in the
 * real map's coordinates and converts with the instance manager.
 */
internal object TfaLayout {
    private const val SQUARE_TILES = 64
    private const val ZONE_TILES = 8
    private const val ZONES_PER_SQUARE = SQUARE_TILES / ZONE_TILES
    private const val ORIGIN_X = 63
    private const val ORIGIN_Z = 86

    /** The Archive's squares, as live's instances copy them. */
    val SQUARES = listOf(64 to 87, 65 to 87, 63 to 86, 65 to 88, 65 to 86, 64 to 88, 64 to 90)

    fun template(): RegionStaticTemplate =
        RegionTemplate.createLarge {
            for ((mx, mz) in SQUARES) {
                copyAllLevels(mx * ZONES_PER_SQUARE, mz * ZONES_PER_SQUARE) {
                    zoneWidth = ZONES_PER_SQUARE
                    zoneLength = ZONES_PER_SQUARE
                    regionZoneX = (mx - ORIGIN_X) * ZONES_PER_SQUARE
                    regionZoneZ = (mz - ORIGIN_Z) * ZONES_PER_SQUARE
                }
            }
        }

    /** Whether a real-map coord is on one of the Archive's squares. */
    fun inArchive(coords: CoordGrid): Boolean = (coords.x shr 6) to (coords.z shr 6) in SQUARES
}

/** Real-map coordinates (captured on live unless noted). */
internal object TfaCoords {
    /** Where crawling in from the Chasm of Tears puts you. */
    val LOBBY_ARRIVAL = CoordGrid(4127, 5508, 0)

    /** The Chasm's side of the shortcut, east of the cavity (estimate: never used in a capture). */
    val CHASM_EXIT = CoordGrid(4053, 4568, 0)

    /** Inside the Archive, at its south entrance. */
    val RAID_ARRIVAL = CoordGrid(4127, 5571, 0)

    /** Back in the lobby after a wipe, in front of the Archive Door. */
    val WIPE_RETURN = CoordGrid(4130, 5560, 0)

    /** Leaving the raid by its exit. */
    val LEAVE = CoordGrid(4128, 5559, 0)

    /** The lobby's map square (region 16470). */
    const val LOBBY_SQUARE_X = 64
    const val LOBBY_SQUARE_Z = 86

    fun inLobby(coords: CoordGrid): Boolean =
        coords.level == 0 && coords.x shr 6 == LOBBY_SQUARE_X && coords.z shr 6 == LOBBY_SQUARE_Z
}
