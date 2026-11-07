package org.rsmod.content.areas.custommaps.pack

import dev.openrune.cache.tools.tasks.CacheTask
import dev.openrune.pack.PluginPack
import java.io.File

/**
 * Custom map squares made in the map editor. Each square lives in `pack/maps/<x>_<z>/` as the raw
 * map files (`0.dat` terrain, `1.dat` locs) and is written over the cache's copy on every cache
 * build, so edits survive OSRS updates.
 */
class CustomMapsPluginPack : PluginPack() {
    override fun shouldAlwaysPack(): Boolean = true

    override fun extraTasks(): List<CacheTask> {
        val dir = resourceRoot()?.let { File(it, MAPS_DIR) } ?: return emptyList()
        return if (dir.isDirectory) listOf(PackCustomMapSquares(dir)) else emptyList()
    }

    private companion object {
        const val MAPS_DIR = "maps"
    }
}
