package org.rsmod.tools.npceditor.raid

import dev.openrune.OsrsCacheProvider
import dev.openrune.definition.type.ItemType
import dev.openrune.definition.type.NpcType
import dev.openrune.filesystem.Cache
import java.io.File

/** Prints the cache's item (or, with an n prefix, npc) definitions for the given ids. Usage: ItemCheck <cache dir> <id|n<id>>... */
fun main(args: Array<String>) {
    val cache = Cache.load(File(args[0]).toPath())
    val items = HashMap<Int, ItemType>().also { OsrsCacheProvider.ItemDecoder(241).load(cache, it) }
    val npcs = HashMap<Int, NpcType>().also { OsrsCacheProvider.NPCDecoder(241).load(cache, it) }
    // "n<id>" prints an npc, a plain id an item
    for (arg in args.drop(1)) {
        if (arg.startsWith("n")) println("npc $arg -> ${npcs[arg.drop(1).toInt()]}") else println("${arg} -> ${items[arg.toInt()]}")
    }
}
