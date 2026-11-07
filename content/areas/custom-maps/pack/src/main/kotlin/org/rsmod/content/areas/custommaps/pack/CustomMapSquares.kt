package org.rsmod.content.areas.custommaps.pack

import java.io.File

/** One custom map square folder, named `<x>_<z>` after its map square coordinates. */
class CustomMapSquare(val folder: File, val x: Int, val z: Int) {
    val regionId: Int
        get() = (x shl 8) or z

    fun file(fileId: Int): File = File(folder, "$fileId.dat")
}

object CustomMapSquares {
    /** Cache index holding map squares; each group is a square (`x shl 8 or z`). */
    const val MAPS_INDEX = 5

    /** The files the editor changes: 0 = terrain, 1 = locs. */
    val MAP_FILES = listOf(0, 1)

    /**
     * Files every square in the client's map layout carries besides terrain and locs (2 is the
     * square's lighting and fog). The editor doesn't touch them, but a brand-new square needs them
     * or the client crashes loading it, so a square folder may carry its own copies.
     */
    val EXTRA_FILES = listOf(2, 3, 4)

    private val NAME = Regex("""(\d+)_(\d+)""")

    fun list(dir: File): List<CustomMapSquare> =
        dir.listFiles().orEmpty()
            .filter(File::isDirectory)
            .mapNotNull { folder ->
                val match = NAME.matchEntire(folder.name) ?: return@mapNotNull null
                val (x, z) = match.destructured
                CustomMapSquare(folder, x.toInt(), z.toInt())
            }
            .sortedBy { it.regionId }

    fun folderFor(dir: File, regionId: Int): File =
        File(dir, "${regionId shr 8}_${regionId and 0xFF}")
}
