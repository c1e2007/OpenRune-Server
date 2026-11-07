package org.rsmod.content.areas.custommaps.pack

import dev.openrune.filesystem.Cache
import java.io.File
import kotlin.system.exitProcess

/**
 * `export <live> <editor> <maps>`: copies every square whose terrain or locs differ between the
 * editor's working cache and the client cache into the pack.
 *
 * `sync <live> <editor> <maps>`: replaces the editor's working cache with a fresh copy of the client
 * cache (which already contains this pack's squares after a cache build).
 */
fun main(args: Array<String>) {
    if (args.size != 4) {
        println("Usage: export|sync <liveCache> <editorCache> <mapsDir>")
        exitProcess(1)
    }
    val (mode, live, editor, maps) = args
    when (mode) {
        "export" -> export(File(live), File(editor), File(maps))
        "sync" -> sync(File(live), File(editor))
        else -> error("Unknown mode: $mode")
    }
}

private fun export(live: File, editor: File, maps: File) {
    require(editor.isDirectory) { "No editor cache at $editor - run syncMapEditor first." }
    val liveCache = Cache.load(live.toPath())
    val editorCache = Cache.load(editor.toPath())
    val liveSquares = liveCache.archives(CustomMapSquares.MAPS_INDEX).toSet()

    var exported = 0
    for (regionId in editorCache.archives(CustomMapSquares.MAPS_INDEX)) {
        val isNew = regionId !in liveSquares
        val changed =
            CustomMapSquares.MAP_FILES.filter { file ->
                val edited = editorCache.read(regionId, file)
                edited != null && (isNew || !edited.contentEquals(liveCache.read(regionId, file)))
            }
        if (changed.isEmpty()) continue

        val folder = CustomMapSquares.folderFor(maps, regionId)
        folder.mkdirs()
        for (file in CustomMapSquares.MAP_FILES) {
            val data = editorCache.read(regionId, file) ?: continue
            File(folder, "$file.dat").writeBytes(data)
        }
        exported++
        val kind = if (isNew) "new square" else "changed ${changed.joinToString { if (it == 0) "terrain" else "objects" }}"
        println("Exported ${folder.name} (region $regionId): $kind")
    }
    println(if (exported == 0) "No edited squares found." else "Exported $exported square(s) to $maps")
}

private fun sync(live: File, editor: File) {
    editor.mkdirs()
    val files = live.listFiles { f -> f.name.startsWith("main_file_cache") }.orEmpty()
    require(files.isNotEmpty()) { "No client cache at $live - build the cache first." }
    for (file in files) {
        file.copyTo(File(editor, file.name), overwrite = true)
    }
    println("Editor cache refreshed from $live (${files.size} files).")
}

private fun Cache.read(regionId: Int, file: Int): ByteArray? =
    runCatching { data(CustomMapSquares.MAPS_INDEX, regionId, file, null) }.getOrNull()
