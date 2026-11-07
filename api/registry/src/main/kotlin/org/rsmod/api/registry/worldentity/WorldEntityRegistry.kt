package org.rsmod.api.registry.worldentity

import jakarta.inject.Singleton
import org.rsmod.game.region.Region
import org.rsmod.map.CoordGrid

/**
 * A world entity (e.g. a boat) currently in the world: its own instanced "deck" region plus where
 * it sits, and which way it faces, in the root world.
 *
 * Positions are in fine units (128 per tile) so movement can be sub-tile, as the client expects.
 * Angles are 0-2047 (0 south, 512 west, 1024 north, 1536 east).
 *
 * @property index the world entity index shared with the client (1..4095).
 * @property typeId the world entity config id.
 * @property region the instanced region holding the deck.
 * @property sizeX deck width in zones.
 * @property sizeZ deck length in zones.
 * @property activeLevel the deck level players stand on.
 */
public class WorldEntity(
    public val index: Int,
    public val typeId: Int,
    public val region: Region,
    public val sizeX: Int,
    public val sizeZ: Int,
    public val activeLevel: Int,
    public var fineX: Int,
    public var fineZ: Int,
    public var angle: Int,
    public var rootLevel: Int = 0,
) {
    /** The root-world tile the world entity's pivot sits on. */
    public val rootCoords: CoordGrid
        get() = CoordGrid(fineX shr 7, fineZ shr 7, rootLevel)

    /** Whether [coords] are on this world entity's deck. */
    public operator fun contains(coords: CoordGrid): Boolean =
        coords.x in region.southWest.x until region.southWest.x + sizeX * ZONE_TILES &&
            coords.z in region.southWest.z until region.southWest.z + sizeZ * ZONE_TILES

    private companion object {
        const val ZONE_TILES = 8
    }
}

/** All active world entities, looked up by index or by a coord on their deck. */
@Singleton
public class WorldEntityRegistry {
    private val byIndex = HashMap<Int, WorldEntity>()

    public val all: Collection<WorldEntity>
        get() = byIndex.values

    public fun nextFreeIndex(): Int? = (1..MAX_INDEX).firstOrNull { it !in byIndex }

    public fun add(entity: WorldEntity) {
        check(entity.index !in byIndex) { "World entity index already in use: ${entity.index}" }
        byIndex[entity.index] = entity
    }

    public fun remove(entity: WorldEntity) {
        byIndex.remove(entity.index, entity)
    }

    public operator fun get(index: Int): WorldEntity? = byIndex[index]

    /** The world entity whose deck contains [coords], or null when [coords] are not on any deck. */
    public fun at(coords: CoordGrid): WorldEntity? =
        if (coords.x < WORLDENTITY_MIN_X) null else byIndex.values.firstOrNull { coords in it }

    /** [coords] translated to the root world when on a deck, otherwise [coords] unchanged. */
    public fun rootCoords(coords: CoordGrid): CoordGrid = at(coords)?.rootCoords ?: coords

    private companion object {
        const val MAX_INDEX = 4095
        const val WORLDENTITY_MIN_X = org.rsmod.api.registry.region.RegionRegistry.WORLDENTITY_MIN_X
    }
}
