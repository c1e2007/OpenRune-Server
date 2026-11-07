package org.rsmod.content.skills.sailing

import dev.openrune.OsrsCacheProvider
import dev.openrune.cache.MAPS
import dev.openrune.definition.type.OverlayType
import dev.openrune.filesystem.Cache
import dev.openrune.map.tile.MapTileDecoder
import dev.openrune.map.tile.MapTileSimpleDefinition
import dev.openrune.map.util.InlineByteBuf
import io.netty.buffer.Unpooled
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.nio.file.Paths
import java.util.BitSet
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareGrid
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

/**
 * Where boats may sail. The server's collision map treats open sea as walkable (only shorelines are
 * blocked), so water is identified from the map itself: a level 0 tile whose overlay uses a water
 * texture, with no bridge (dock, jetty) above it and nothing solid on it.
 *
 * Map squares are decoded lazily from the server cache the first time a boat needs them.
 */
@Singleton
class SeaChart @Inject constructor(private val collision: CollisionFlagMap) {
    private val cache: Cache by lazy {
        Cache.load(Paths.get(System.getProperty("user.dir")).resolve(Paths.get(".data", "cache", "SERVER")).normalize())
    }

    private val waterOverlays: Set<Int> by lazy {
        val overlays = HashMap<Int, OverlayType>()
        OsrsCacheProvider.OverlayDecoder().load(cache, overlays)
        overlays.filterValues { it.texture in WATER_TEXTURES || it.water > 0 }.keys
    }

    /** Per map square: bit (x * 64 + z) set when that level 0 tile is water. */
    private val squares = HashMap<Int, BitSet>()

    fun isNavigable(coords: CoordGrid): Boolean {
        if (!isWater(coords.x, coords.z)) return false
        if (!collision.isZoneAllocated(coords.x, coords.z, 0)) return true
        val flags = collision[coords.x, coords.z, 0]
        return flags and (CollisionFlag.LOC or CollisionFlag.BLOCK_WALK) == 0
    }

    /** Room for a hull: [coords] and every tile around it are navigable. */
    fun hasRoom(coords: CoordGrid, radius: Int = 1): Boolean =
        (-radius..radius).all { dx -> (-radius..radius).all { dz -> isNavigable(coords.translate(dx, dz)) } }

    private fun isWater(x: Int, z: Int): Boolean {
        val square = ((x shr 6) shl 8) or (z shr 6)
        val bits = squares.getOrPut(square) { loadSquare(square) }
        return bits[(x and 63) * 64 + (z and 63)]
    }

    private fun loadSquare(square: Int): BitSet {
        val bits = BitSet(64 * 64)
        val data = cache.data(MAPS, square, 0) ?: return bits
        val tiles = MapTileDecoder.decode(Unpooled.wrappedBuffer(data))
        val flags: MapTileSimpleDefinition = MapTileDecoder.decode(InlineByteBuf(data))
        for (x in 0 until 64) {
            for (z in 0 until 64) {
                val overlay = tiles.overlays[MapSquareGrid(x, z, 0)] ?: continue
                if (overlay.id !in waterOverlays) continue
                val bridged = flags[x, z, 1].toInt() and MapTileSimpleDefinition.LINK_BELOW != 0
                if (bridged) continue
                bits[x * 64 + z] = true
            }
        }
        return bits
    }

    private companion object {
        /** Classic water (1) and the Sailing-era shallow (130) and deep (131) ocean textures. */
        val WATER_TEXTURES = setOf(1, 130, 131)
    }
}
