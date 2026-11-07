package org.rsmod.content.areas.custommaps.pack

import dev.openrune.cache.tools.TaskPriority
import dev.openrune.cache.tools.tasks.CacheTask
import dev.openrune.filesystem.Cache
import java.io.File

/**
 * Writes every square folder in [dir] (`<x>_<z>/0.dat`, `1.dat`, and `2-4.dat` for new squares)
 * into the maps index.
 */
class PackCustomMapSquares(private val dir: File) : CacheTask() {
    override val priority: TaskPriority
        get() = TaskPriority.MAPS

    override fun init(cache: Cache) {
        for (square in CustomMapSquares.list(dir)) {
            for (file in CustomMapSquares.MAP_FILES + CustomMapSquares.EXTRA_FILES) {
                val data = square.file(file).takeIf(File::isFile)?.readBytes() ?: continue
                cache.write(CustomMapSquares.MAPS_INDEX, square.regionId, file, data, null)
            }
        }
    }
}
