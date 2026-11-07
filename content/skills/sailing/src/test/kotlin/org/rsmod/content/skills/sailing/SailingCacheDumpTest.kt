package org.rsmod.content.skills.sailing

import dev.openrune.OsrsCacheProvider
import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.definition.type.WorldEntityType
import dev.openrune.filesystem.Cache
import dev.openrune.map.loc.MapLocDefinition
import dev.openrune.map.loc.MapLocListDecoder
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import java.io.File
import java.nio.file.Paths
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/**
 * Development aid: dumps every world entity (boat) type and where the boat helms/sails sit on the
 * static map, so boats can be spawned from their real deck templates. Run with env
 * `SAILING_DUMP=<output file>`; skipped otherwise.
 */
class SailingCacheDumpTest {
    /** Prints each hull's default boat as [BoatConfig] builds it: part locs, stats, build materials. */
    @Test
    @EnabledIfEnvironmentVariable(named = "SAILING_CONFIGS", matches = ".+")
    fun `dump boat configs`() {
        val out = StringBuilder()
        val cache = ServerCacheManager.init(241)
        try {
            fun loc(id: Int?) = id?.let { RSCM.getReverseMapping(RSCMType.LOC, it) }
            for (type in BoatType.entries) {
                val c = BoatConfig(slot = 1, type = type)
                val row = type.row
                out.appendLine("## ${type.label} row=${row.rowId} typeId=${row.typeId} level=${row.levelRequired} ${row.sizeDesc} template=(${type.templateX(0)},${type.templateBaseZ}) zonesZ=${type.zonesZ}")
                out.appendLine("hull: " + row.hullOptions.joinToString { it.name + "/" + loc(it.hullLoc) + " s" + it.sailing + " c" + it.construction })
                out.appendLine("keel: " + row.keelOptions.joinToString { it.name + " s" + it.sailing })
                out.appendLine("sail: " + row.sailOptions.joinToString { it.name + " s" + it.sailing })
                out.appendLine("pattern: " + row.sailPatternOptions.joinToString { it.name })
                out.appendLine("steering: " + row.steeringOptions.joinToString { it.name + "/" + loc(it.locs.firstOrNull()?.loc) })
                out.appendLine("trim: " + row.trimOptions.joinToString { it.name })
                for (part in c.partLocs()) {
                    out.appendLine("  part (${part.localX},${part.localZ},${part.level}) ${loc(part.loc)} angle=${part.angle} shape=${part.shape}")
                }
                out.appendLine("  mast=${loc(c.mastLoc())} cloth=${loc(c.sailClothLoc())} helm=${loc(c.helmLoc())}")
                val st = c.stats()
                out.appendLine("  stats hp=${st.hpMax} base=${st.baseSpeed} cap=${st.speedCap} accel=${st.acceleration} boost=${st.boostDuration}")
                out.appendLine("  materials: " + c.baseMaterials().joinToString { "${it.second} x ${ServerCacheManager.getItem(it.first)?.name}" })
            }
            out.appendLine("port sarim dock: " + BoatConfig.dockFor("loc.sailing_gangplank_port_sarim")?.let { "${it.dockId} ${it.niceName}" })
            out.appendLine("pandemonium dock: " + BoatConfig.dockFor("loc.sailing_gangplank_the_pandemonium")?.let { "${it.dockId} ${it.niceName}" })
        } catch (t: Throwable) {
            out.appendLine("FAILED: $t")
            t.stackTrace.take(15).forEach { out.appendLine("  at $it") }
        } finally {
            cache.close()
        }
        File(System.getenv("SAILING_CONFIGS")).writeText(out.toString())
    }

    /**
     * Writes `<type>.txt` name tables (id=name per line) into the directory in env `SAILING_NAMES`,
     * plus `varbits.txt` (varbit=varp:lsb-msb), for reading RSProx transcripts of live Sailing.
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "SAILING_NAMES", matches = ".+")
    fun `dump names`() {
        val dir = File(System.getenv("SAILING_NAMES")).apply { mkdirs() }
        val cache = ServerCacheManager.init(241)
        try {
            val types = listOf(RSCMType.LOC, RSCMType.VARP, RSCMType.VARBIT, RSCMType.NPC, RSCMType.OBJ, RSCMType.DBROW, RSCMType.DBTABLE, RSCMType.INTERFACE, RSCMType.SEQ, RSCMType.SPOTANIM, RSCMType.ENUM, RSCMType.SYNTH, RSCMType.INV, RSCMType.CLIENTSCRIPT, RSCMType.MIDI, RSCMType.JINGLE)
            for (type in types) {
                val text = StringBuilder()
                for (id in 0 until 70000) {
                    val name = runCatching { RSCM.getReverseMapping(type, id) }.getOrNull() ?: continue
                    if (name.isBlank() || name == id.toString()) continue
                    text.append(id).append('=').append(name).appendLine()
                }
                File(dir, "${type.prefix}.txt").writeText(text.toString())
            }
            val components = StringBuilder()
            for (iface in listOf(161, 164, 165, 72, 593, 934, 935, 936, 937, 938, 939, 940, 941, 942)) {
                for (child in 0 until 400) {
                    val packed = (iface shl 16) or child
                    val name = runCatching { RSCM.getReverseMapping(RSCMType.COMPONENT, packed) }.getOrNull() ?: continue
                    if (name.isBlank() || name == packed.toString()) continue
                    components.append(iface).append(':').append(child).append('=').append(name).appendLine()
                }
            }
            File(dir, "component.txt").writeText(components.toString())
            val bits = StringBuilder()
            for (id in 0 until 30000) {
                val bit = ServerCacheManager.getVarbit(id) ?: continue
                bits.appendLine("$id=${bit.varp}:${bit.startBit}-${bit.endBit}")
            }
            File(dir, "varbits.txt").writeText(bits.toString())
        } finally {
            cache.close()
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SAILING_ROWS", matches = ".+")
    fun `dump boat rows`() {
        val out = StringBuilder()
        val cache = ServerCacheManager.init(241)
        try {
            val seen = HashSet<Int>()
            fun dump(id: Int, depth: Int) {
                if (depth > 3 || !seen.add(id)) return
                val row = ServerCacheManager.getDbrow(id) ?: return
                val name = runCatching { RSCM.getReverseMapping(RSCMType.DBROW, id) }.getOrNull()
                val table = runCatching { RSCM.getReverseMapping(RSCMType.DBTABLE, row.tableId) }.getOrNull()
                out.appendLine("${"  ".repeat(depth)}dbrow $id $name table=$table")
                row.columnTypes?.forEachIndexed { column, values ->
                    if (values == null || values.isEmpty()) return@forEachIndexed
                    out.appendLine("${"  ".repeat(depth)}  col $column = ${values.joinToString()}")
                }
                // Follow anything that looks like a dbrow reference (sail/steering/hull options, hotspots).
                for (values in row.columnTypes.orEmpty()) {
                    values?.forEach { v -> if (v is Int && ServerCacheManager.getDbrow(v) != null && v in 8000..9999) dump(v, depth + 1) }
                }
            }
            (System.getenv("SAILING_ROW_IDS") ?: "8111").split(",").forEach { dump(it.trim().toInt(), 0) }
        } finally {
            cache.close()
        }
        File(System.getenv("SAILING_ROWS")).writeText(out.toString())
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SAILING_DUMP", matches = ".+")
    fun `dump boats`() {
        val out = StringBuilder()
        val server = ServerCacheManager.init(241)
        try {
            for ((label, cache) in listOf("SERVER" to server, "LIVE" to liveCache())) {
                val types = HashMap<Int, WorldEntityType>()
                runCatching { OsrsCacheProvider.WorldEntityDecoder().load(cache, types) }
                    .onFailure { out.appendLine("## $label world entities failed: $it") }
                out.appendLine("## $label world entities (${types.size})")
                for ((id, type) in types.toSortedMap()) {
                    out.appendLine("$id $type")
                }
            }
            out.appendLine("## boat locs on the static map")
            val boatLocs =
                ServerCacheManager.getObjects().keys.mapNotNull { id ->
                    val name = runCatching { RSCM.getReverseMapping(RSCMType.LOC, id) }.getOrNull() ?: return@mapNotNull null
                    if (name.startsWith("loc.sailing_boat_")) id to name else null
                }.toMap()
            out.appendLine("## ${boatLocs.size} boat loc types")
            for (x in 0 until 256) {
                for (z in 0 until 256) {
                    val group = (x shl 8) or z
                    val data = server.data(MAPS, group, 1) ?: continue
                    val list = runCatching { MapLocListDecoder.decode(InlineByteBuf(data)) }.getOrNull() ?: continue
                    for (packed in list.spawns) {
                        val loc = MapLocDefinition(packed)
                        val name = boatLocs[loc.id] ?: continue
                        out.appendLine(
                            "$name ${x * 64 + loc.localX} ${z * 64 + loc.localZ} ${loc.level} " +
                                "shape=${loc.shape} angle=${loc.angle}"
                        )
                    }
                }
            }
        } finally {
            server.close()
        }
        File(System.getenv("SAILING_DUMP")).writeText(out.toString())
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SAILING_PORT", matches = ".+")
    fun `dump port sarim`() {
        val out = StringBuilder()
        val cache = ServerCacheManager.init(241)
        try {
            out.appendLine("## sailing / gangplank / dock locs around Port Sarim")
            for (x in 46..48) {
                for (z in 48..51) {
                    val group = (x shl 8) or z
                    val data = cache.data(MAPS, group, 1) ?: continue
                    for (packed in MapLocListDecoder.decode(InlineByteBuf(data)).spawns) {
                        val loc = MapLocDefinition(packed)
                        val name = runCatching { RSCM.getReverseMapping(RSCMType.LOC, loc.id) }.getOrNull() ?: continue
                        if (!name.contains("gangplank") && !name.contains("sailing") && !name.contains("dock") && !name.contains("moor")) continue
                        val type = ServerCacheManager.getObject(loc.id)
                        out.appendLine(
                            "$name ${x * 64 + loc.localX} ${z * 64 + loc.localZ} ${loc.level} shape=${loc.shape} " +
                                "angle=${loc.angle} size=${type?.width}x${type?.length} name=${type?.name} ops=${type?.actions}"
                        )
                    }
                }
            }
            // Server collision for the area, built the same way the game server loads the map.
            val collision = org.rsmod.routefinder.collision.CollisionFlagMap()
            for (x in 46..48) {
                for (z in 48..51) {
                    val group = (x shl 8) or z
                    val tileData = cache.data(MAPS, group, 0) ?: continue
                    val locData = cache.data(MAPS, group, 1) ?: continue
                    val tiles = dev.openrune.map.tile.MapTileDecoder.decode(InlineByteBuf(tileData))
                    val spawns = MapLocListDecoder.decode(InlineByteBuf(locData))
                    for (level in 0..3) for (cx in (x * 64)..(x * 64 + 63) step 8) {
                        for (cz in (z * 64)..(z * 64 + 63) step 8) collision.allocateIfAbsent(cx, cz, level)
                    }
                    val square = org.rsmod.map.square.MapSquareKey(x, z)
                    dev.openrune.map.GameMapDecoder.putMaps(collision, square, tiles)
                    dev.openrune.map.GameMapDecoder.putLocs(dev.openrune.map.GameMapBuilder(), collision, square, tiles, spawns)
                }
            }
            val overlays = HashMap<Int, dev.openrune.definition.type.OverlayType>()
            OsrsCacheProvider.OverlayDecoder().load(cache, overlays)
            out.appendLine("## overlays used here: " + listOf(1, 9, 118, 315, 324, 325, 441, 444, 446, 447).joinToString { id ->
                val t = overlays[id]; "$id(water=${t?.water}, texture=${t?.texture}, rgb=${t?.primaryRgb})"
            })
            for (name in listOf("loc.sailing_gangplank_port_sarim", "loc.sailing_boat_steering_kandarin_2x5_wood", "loc.sailing_boat_sail_kandarin_2x5_wood", "loc.sailing_boat_hull_kandarin_2x5_wood")) {
                val id = RSCM.getRSCMOrNull(name, RSCMType.LOC) ?: continue
                val t = ServerCacheManager.getObject(id) ?: continue
                val varbitName = runCatching { RSCM.getReverseMapping(RSCMType.VARBIT, t.multiVarBit) }.getOrNull()
                val varpName = runCatching { RSCM.getReverseMapping(RSCMType.VARP, t.multiVarp) }.getOrNull()
                out.appendLine("$name id=$id ops=${t.actions} varbit=${t.multiVarBit}($varbitName) varp=${t.multiVarp}($varpName) default=${t.multiDefault}")
                t.transforms?.forEachIndexed { i, tid ->
                    if (tid < 0) return@forEachIndexed
                    val tt = ServerCacheManager.getObject(tid)
                    val tn = runCatching { RSCM.getReverseMapping(RSCMType.LOC, tid) }.getOrNull()
                    out.appendLine("   [$i] $tid $tn name=${tt?.name} ops=${tt?.actions}")
                }
            }
            out.appendLine("## all overlays with water set: " + overlays.filterValues { it.water > 0 }.keys.sorted())
            out.appendLine("## level 0 overlay ids (x 3020-3075 step 1, z 3250-3150 step 5); -- = none")
            val full = HashMap<Int, dev.openrune.map.tile.MapTileDefinition>()
            for (z in 3250 downTo 3150 step 5) {
                val row = StringBuilder()
                for (x in 3020..3075) {
                    val group = ((x shr 6) shl 8) or (z shr 6)
                    val def = full.getOrPut(group) {
                        dev.openrune.map.tile.MapTileDecoder.decode(io.netty.buffer.Unpooled.wrappedBuffer(cache.data(MAPS, group, 0)!!))
                    }
                    val overlay = def.overlays[org.rsmod.map.square.MapSquareGrid(x and 63, z and 63, 0)]
                    row.append(if (overlay == null) "--- " else "%03d ".format(overlay.id))
                }
                out.appendLine("$z $row")
            }
            out.appendLine("## level 0 collision (x 3020-3075, z 3150-3250): '.' walkable, '~' blocked floor, 'L' loc, '?' other")
            for (z in 3250 downTo 3150) {
                val row = StringBuilder()
                for (x in 3020..3075) {
                    val flags = collision[x, z, 0]
                    row.append(
                        when {
                            flags and org.rsmod.routefinder.flag.CollisionFlag.LOC != 0 -> 'L'
                            flags and org.rsmod.routefinder.flag.CollisionFlag.BLOCK_WALK != 0 -> '~'
                            flags == 0 -> '.'
                            else -> '?'
                        }
                    )
                }
                out.appendLine("$z $row")
            }
        } finally {
            cache.close()
        }
        File(System.getenv("SAILING_PORT")).writeText(out.toString())
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SAILING_TILES", matches = ".+")
    fun `dump template tiles`() {
        val out = StringBuilder()
        val cache = ServerCacheManager.init(241)
        try {
            // Raft (1x3) and skiff (2x5) wood templates, one zone each.
            for ((label, baseX, baseZ) in listOf(Triple("raft", 3840, 6456), Triple("skiff", 3840, 6448))) {
                val group = ((baseX shr 6) shl 8) or (baseZ shr 6)
                val data = cache.data(MAPS, group, 0) ?: continue
                val tiles = dev.openrune.map.tile.MapTileDecoder.decode(InlineByteBuf(data))
                for (level in 0..3) {
                    out.appendLine("## $label level $level (rows north to south, flags hex)")
                    for (dz in 7 downTo 0) {
                        val row =
                            (0..7).joinToString(" ") { dx ->
                                "%02x".format(tiles[(baseX + dx) and 63, (baseZ + dz) and 63, level].toInt() and 0xFF)
                            }
                        out.appendLine(row)
                    }
                }
            }
        } finally {
            cache.close()
        }
        File(System.getenv("SAILING_TILES")).writeText(out.toString())
    }

    private fun liveCache(): Cache =
        Cache.load(Paths.get(System.getProperty("user.dir")).resolve(Paths.get(".data", "cache", "LIVE")).normalize())
}
