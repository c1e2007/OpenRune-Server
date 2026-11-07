package org.rsmod.content.raids.toa

import org.rsmod.api.instances.RegionLocal
import org.rsmod.api.repo.region.RegionStaticTemplate
import org.rsmod.api.repo.region.RegionTemplate
import org.rsmod.game.region.Region
import org.rsmod.map.CoordGrid

/**
 * Ported from RSPSApp/tsps (BSD-2-Clause), built from rsprox captures of live.
 *
 * Map layout for Tombs of Amascut:
 * The raid is composed of 12 distinct instanced rooms copied from the static map into a
 * 5x5 Large Region template (320x320 tiles, 40x40 zones of 8x8 tiles).
 *
 * The real map squares sit on a 4x3 grid:
 * - Square columns (X): 55 (Nexus, Scabaras), 57 (Het, Vault), 59 (Apmeken, Wardens P1), 61 (Crondis, Wardens P3)
 * - Square rows (Z): 80 (Hubs/Finales), 82 (Puzzles), 84 (Bosses)
 *
 * We pack them into slots:
 * - slotX = (squareX - 55) / 2  (range 0..3)
 * - slotZ = (squareZ - 80) / 2  (range 0..2)
 *
 * This provides exact 1:1 bidirectional coordinate translation with zero overlaps.
 */
enum class ToaRoomType(val key: String, val squareX: Int, val squareZ: Int) {
    Nexus("MAIN_HALL", 55, 80),
    KephriBoss("SCABARAS_BOSS", 55, 84),

    RewardVault("REWARD", 57, 80),
    AkkhaBoss("HET_BOSS", 57, 84),

    WardensP1("WARDENS_P1", 59, 80),
    BaBaBoss("APMEKEN_BOSS", 59, 84),

    WardensP3("WARDENS_P3", 61, 80),
    ZebakBoss("CRONDIS_BOSS", 61, 84);

    val square: Int
        get() = (squareX shl 8) or squareZ

    val slotX: Int
        get() = (squareX - 55) / 2

    val slotZ: Int
        get() = (squareZ - 80) / 2

    val baseX: Int
        get() = squareX * ToaLayout.SQUARE_TILES

    val baseZ: Int
        get() = squareZ * ToaLayout.SQUARE_TILES
}

internal object ToaLayout {
    const val SQUARE_TILES = 64
    private const val ZONE_TILES = 8
    private const val ZONES_PER_SQUARE = SQUARE_TILES / ZONE_TILES

    val ROOM_BY_KEY: Map<String, ToaRoomType> = ToaRoomType.entries.associateBy { it.key }

    fun template(): RegionStaticTemplate =
        RegionTemplate.createLarge {
            for (room in ToaRoomType.entries) {
                copyAllLevels(room.squareX * ZONES_PER_SQUARE, room.squareZ * ZONES_PER_SQUARE) {
                    zoneWidth = ZONES_PER_SQUARE
                    zoneLength = ZONES_PER_SQUARE
                    regionZoneX = room.slotX * ZONES_PER_SQUARE
                    regionZoneZ = room.slotZ * ZONES_PER_SQUARE
                }
            }
        }

    fun toInstance(region: Region, static: CoordGrid): CoordGrid {
        val sqX = static.x / SQUARE_TILES
        val sqZ = static.z / SQUARE_TILES
        val slotX = (sqX - 55) / 2
        val slotZ = (sqZ - 80) / 2
        val localX = static.x % SQUARE_TILES
        val localZ = static.z % SQUARE_TILES
        return CoordGrid(
            region.southWest.x + slotX * SQUARE_TILES + localX,
            region.southWest.z + slotZ * SQUARE_TILES + localZ,
            static.level,
        )
    }

    fun toStatic(region: Region, instanceCoords: CoordGrid): CoordGrid {
        val relX = instanceCoords.x - region.southWest.x
        val relZ = instanceCoords.z - region.southWest.z
        val slotX = relX / SQUARE_TILES
        val slotZ = relZ / SQUARE_TILES
        val localX = relX % SQUARE_TILES
        val localZ = relZ % SQUARE_TILES
        val sqX = 55 + slotX * 2
        val sqZ = 80 + slotZ * 2
        return CoordGrid(sqX * SQUARE_TILES + localX, sqZ * SQUARE_TILES + localZ, instanceCoords.level)
    }

    fun roomAt(coords: CoordGrid): ToaRoomType? {
        val sqX = coords.x / SQUARE_TILES
        val sqZ = coords.z / SQUARE_TILES
        return ToaRoomType.entries.firstOrNull { it.squareX == sqX && it.squareZ == sqZ }
    }

    fun regionLocal(static: CoordGrid): RegionLocal =
        RegionLocal(
            level = static.level,
            regionZoneX = static.mx,
            regionZoneZ = static.mz,
            localX = static.lx,
            localZ = static.lz,
        )
}

/**
 * Static map coordinates for Tombs of Amascut (revision 241).
 * Ported from RSPSApp/tsps Shared.TombsOfAmascut.js.
 */
internal object ToaCoords {
    val LOBBY = CoordGrid(3358, 9119, 0)
    val LOBBY_ENTRANCE = CoordGrid(3359, 9128, 0)
    val LOBBY_RETURN = CoordGrid(3358, 9113, 0)
    val NECROPOLIS_EXIT = CoordGrid(3357, 2713, 0)

    val NEXUS_SPAWN = CoordGrid(3550, 5161, 0)
    val SUPPLY_SPIRIT = CoordGrid(3548, 5154, 0)

    val CRONDIS_BOSS_SPAWN = CoordGrid(3958, 5407, 0)
    val CRONDIS_BOSS_CHALLENGE = CoordGrid(3941, 5408, 0)
    val CRONDIS_OSMUMTEN = CoordGrid(3928, 5408, 0)

    val SCABARAS_BOSS_SPAWN = CoordGrid(3535, 5408, 0)
    val SCABARAS_BOSS_CHALLENGE = CoordGrid(3544, 5408, 0)
    val SCABARAS_OSMUMTEN = CoordGrid(3558, 5408, 0)

    val HET_BOSS_SPAWN = CoordGrid(3698, 5406, 1)
    val HET_BOSS_CHALLENGE = CoordGrid(3689, 5408, 1)
    val HET_OSMUMTEN = CoordGrid(3673, 5407, 1)

    val APMEKEN_BOSS_SPAWN = CoordGrid(3790, 5407, 0)
    val APMEKEN_BOSS_CHALLENGE = CoordGrid(3800, 5408, 0)
    val APMEKEN_OSMUMTEN = CoordGrid(3817, 5408, 0)

    val WARDENS_P1_SPAWN = CoordGrid(3807, 5176, 1)
    val WARDENS_P1_CHALLENGE = CoordGrid(3808, 5166, 1)
    val WARDENS_P3_SPAWN = CoordGrid(3935, 5168, 1)
    val WARDENS_P3_CHALLENGE = CoordGrid(3936, 5157, 1)

    val REWARD_SPAWN = CoordGrid(3680, 5170, 0)
    val REWARD_SPIRIT = CoordGrid(3680, 5143, 0)
    val SARCOPHAGUS = CoordGrid(3679, 5140, 0)
}
