package org.rsmod.tools.npceditor

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.openrune.OsrsCacheProvider
import dev.openrune.cache.filestore.definition.ModelDecoder
import dev.openrune.definition.codec.ModelCodec
import dev.openrune.definition.type.ItemType
import dev.openrune.definition.type.NpcType
import dev.openrune.definition.type.SequenceType
import dev.openrune.definition.type.SpotAnimType
import dev.openrune.definition.type.model.MeshDecodingOption
import dev.openrune.filesystem.Cache
import io.netty.buffer.Unpooled
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import org.rsmod.tools.itemdesigner.ClassicModelEncoder
import org.rsmod.tools.itemdesigner.EditableModel

/**
 * The NPC editor: a local web page (http://localhost:8096) that shows any NPC in 3D and lets you
 * add item or NPC model parts to it, move and resize them, recolour by clicking, and save the
 * result as a custom NPC. Saving bakes every part into one model in the custom-bosses pack and
 * writes the NPC's boss file; "Build" then runs `createBosses` and the cache build.
 *
 * Freehand mode sculpts, paints and erases a part's own triangles. NPCs whose look is one of our
 * own pack models (the caged man and woman, say) can be saved straight back over that model.
 */
fun main() {
    val root = File(System.getProperty("user.dir"))
    val editor = NpcEditor(root)
    val port = System.getProperty("npceditor.port")?.toInt() ?: 8096
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0)
    server.createContext("/") { editor.handle(it) }
    server.executor = Executors.newFixedThreadPool(4)
    server.start()
    println("NPC editor ready: http://localhost:$port")
}

class NpcEditor(private val root: File) {
    private val json = jacksonObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
    private val cache = Cache.load(root.resolve(".data/cache/LIVE").toPath())
    private val npcs = HashMap<Int, NpcType>().also { OsrsCacheProvider.NPCDecoder(REV).load(cache, it) }
    private val items = HashMap<Int, ItemType>().also { OsrsCacheProvider.ItemDecoder(REV).load(cache, it) }
    private val seqs = HashMap<Int, SequenceType>().also { OsrsCacheProvider.SequenceDecoder(REV).load(cache, it) }
    private val kits by lazy { HashMap<Int, dev.openrune.definition.type.IdentityKitType>().also { OsrsCacheProvider.IdentityKitDecoder(REV).load(cache, it) } }
    private val locs by lazy { HashMap<Int, dev.openrune.definition.type.ObjectType>().also { OsrsCacheProvider.ObjectDecoder(REV).load(cache, it) } }
    private val spotanims = HashMap<Int, SpotAnimType>().also { OsrsCacheProvider.SpotAnimDecoder(REV).load(cache, it) }
    private val decoder = ModelDecoder(cache, listOf(MeshDecodingOption.ScaleVersionedMesh))
    private val modelCache = ConcurrentHashMap<Int, EditableModel>()
    /** Our own models: id to the pack .dat it is built from, so edits show without a cache build. */
    private val packModels = HashMap<Int, File>()
    private val npcNames = HashMap(gamevalNames(root.resolve("osrs-dumps/dump.npc")))
    private val backupDir = root.resolve(".data/npc-editor-backups")

    private val bossModule = root.resolve("content/bosses/custom-bosses")
    private val bossDir = bossModule.resolve("src/main/resources/custom-bosses")
    private val projectDir = bossModule.resolve("editor")
    private val modelDir = bossModule.resolve("pack/src/main/resources/pack/models")

    @Volatile private var build: Process? = null
    private val buildLog = StringBuffer()

    init {
        scanPackGamevals()
        println("Loaded ${npcs.size} npcs and ${items.size} items from the client cache, ${packModels.size} pack models.")
    }

    fun handle(ex: HttpExchange) {
        try {
            val path = ex.requestURI.path
            val query = parseQuery(ex.requestURI.rawQuery)
            when {
                path == "/" -> send(ex, 200, "text/html; charset=utf-8", resource("npc-editor/index.html"))
                path == "/api/npcs" -> sendJson(ex, searchNpcs(query["q"].orEmpty()))
                path == "/api/npc" -> sendJson(ex, npcInfo(query.getValue("id").toInt()))
                path == "/api/items" -> sendJson(ex, searchItems(query["q"].orEmpty()))
                path == "/api/model" && query["file"] != null -> sendJson(ex, previewModelJson(query.getValue("file")))
                path == "/api/model" -> sendJson(ex, modelJson(query.getValue("id").toInt()))
                path == "/api/seq" -> sendJson(ex, seqInfo(query.getValue("id").toInt()))
                path == "/preview" -> send(ex, 200, "text/html; charset=utf-8", resource("npc-editor/preview.html"))
                path == "/api/frames" -> sendJson(ex, frames(query.getValue("seq").toInt()))
                path == "/api/animfile" -> send(ex, 200, "application/json; charset=utf-8", previewFile(query.getValue("name")).resolveSibling(query.getValue("name") + ".anim.json").readBytes())
                path == "/api/seqlist" -> sendJson(ex, seqList(query.getValue("skeleton").toInt()))
                path == "/api/bosses" -> sendJson(ex, bossDir.listFiles { f -> f.extension == "toml" }.orEmpty().map { it.nameWithoutExtension }.sorted())
                path == "/api/boss" -> sendJson(ex, bossInfo(query.getValue("id")))
                path == "/api/saveanim" && ex.requestMethod == "POST" -> sendJson(ex, saveAnim(json.readValue<SaveAnimRequest>(ex.requestBody.readBytes())))
                path == "/api/spotanims" -> sendJson(ex, spotanimInfo(query.getValue("names").split(',')))
                path == "/api/group" -> query.getValue("index").toInt().let { i -> query.getValue("archive").toInt().let { a -> sendJson(ex, mapOf("files" to cache.files(i, a).toList(), "count" to cache.fileCount(i, a), "last" to cache.lastFileId(i, a))) } }
                path == "/api/rawserver" -> sendJson(ex, mapOf("hex" to (serverCache.data(query.getValue("index").toInt(), query.getValue("archive").toInt(), query.getValue("file").toInt())?.joinToString("") { "%02x".format(it) }), "files" to serverCache.files(query.getValue("index").toInt(), query.getValue("archive").toInt()).size))
                path == "/api/raw" -> sendJson(ex, mapOf("hex" to (cache.data(query.getValue("index").toInt(), query.getValue("archive").toInt(), query.getValue("file").toInt())?.joinToString("") { "%02x".format(it) })))
                path == "/api/kits" -> sendJson(ex, kits.values.sortedBy { it.id }.map { mapOf("id" to it.id, "part" to it.bodyPartId, "models" to it.models, "selectable" to !it.nonSelectable, "from" to it.originalColours, "to" to it.modifiedColours) })
                path == "/api/loc" -> sendJson(ex, locInfo(query.getValue("id").toInt()))
                path == "/api/stamp" && query["file"] != null -> sendJson(ex, mapOf("stamp" to previewFile(query.getValue("file")).lastModified()))
                path == "/api/stamp" -> sendJson(ex, mapOf("stamp" to (packModels[query.getValue("model").toInt()]?.lastModified() ?: 0L)))
                path == "/api/item" -> {
                    val it = requireNotNull(items[query.getValue("id").toInt()]) { "No item" }
                    sendJson(
                        ex,
                        mapOf(
                            "id" to it.id, "name" to it.name, "inventoryModel" to it.inventoryModel,
                            "male" to listOf(it.maleModel0, it.maleModel1, it.maleModel2), "maleOffset" to it.maleOffset,
                            "female" to listOf(it.femaleModel0, it.femaleModel1, it.femaleModel2), "femaleOffset" to it.femaleOffset,
                            "maleHead" to listOf(it.maleHeadModel0, it.maleHeadModel1),
                            "zoom2d" to it.zoom2d, "xan2d" to it.xan2d, "yan2d" to it.yan2d, "zan2d" to it.zan2d,
                            "xOffset2d" to it.xOffset2d, "yOffset2d" to it.yOffset2d,
                            "equipSlot" to it.equipSlot, "override1" to it.appearanceOverride1, "override2" to it.appearanceOverride2,
                            "options" to it.interfaceOptions,
                            "params" to it.params,
                        ),
                    )
                }
                path == "/api/spotanim" -> {
                    val spot = requireNotNull(spotanims[query.getValue("id").toInt()]) { "No spotanim" }
                    sendJson(ex, mapOf("id" to spot.id, "model" to spot.modelId, "anim" to spot.animationId))
                }
                path == "/api/projects" -> sendJson(ex, projects())
                path == "/api/project" -> sendJson(ex, json.readTree(projectFile(query.getValue("id"))))
                path == "/api/save" && ex.requestMethod == "POST" -> sendJson(ex, save(json.readValue(ex.requestBody)))
                path == "/api/savemodel" && ex.requestMethod == "POST" -> sendJson(ex, saveModel(json.readValue(ex.requestBody)))
                path == "/api/build" && ex.requestMethod == "POST" -> sendJson(ex, startBuild())
                path == "/api/build" -> sendJson(ex, mapOf("running" to (build?.isAlive == true), "log" to buildLog.toString()))
                else -> send(ex, 404, "text/plain", "Not found".toByteArray())
            }
        } catch (e: Exception) {
            e.printStackTrace()
            sendJson(ex, mapOf("error" to (e.message ?: e.toString())), 500)
        }
    }

    private fun searchNpcs(q: String): List<Map<String, Any?>> {
        val needle = q.trim().lowercase()
        return npcs.values
            .asSequence()
            .filter { !it.models.isNullOrEmpty() && it.name.isNotBlank() && it.name != "null" }
            .filter { needle.isEmpty() || it.name.lowercase().contains(needle) || npcNames[it.id]?.contains(needle) == true }
            .sortedWith(compareBy({ !it.name.equals(q.trim(), ignoreCase = true) }, { it.name.length }, { it.id }))
            .take(80)
            .map { mapOf("id" to it.id, "name" to it.name, "gameval" to npcNames[it.id], "combat" to it.combatLevel, "parts" to it.models!!.size) }
            .toList()
    }

    private fun npcInfo(id: Int): Map<String, Any?> {
        val npc = requireNotNull(npcs[id]) { "No npc $id" }
        return mapOf(
            "id" to id,
            "name" to npc.name,
            "gameval" to npcNames[id],
            "models" to npc.models.orEmpty(),
            "recolour" to recolourMap(npc.originalColours, npc.modifiedColours),
            "widthScale" to npc.widthScale,
            "heightScale" to npc.heightScale,
            "size" to npc.size,
            "combat" to npc.combatLevel,
            "standAnim" to npc.standAnim,
            "walkAnim" to npc.walkAnim,
            "packModels" to npc.models.orEmpty().mapNotNull { m -> packModels[m]?.let { mapOf("id" to m, "name" to it.nameWithoutExtension) } },
        )
    }

    /** An animation's length in client cycles (30 per game tick). */
    private fun seqInfo(id: Int): Map<String, Any?> {
        val seq = requireNotNull(seqs[id]) { "No seq $id" }
        val cycles =
            if (seq.skeletalId >= 0) seq.skeletalRangeEnd - seq.skeletalRangeBegin else seq.frameDelays.orEmpty().sum()
        return mapOf("id" to id, "cycles" to cycles, "ticks" to cycles / 30.0, "skeletal" to (seq.skeletalId >= 0), "skeleton" to skeletonOf(seq))
    }

    /** The skeleton (framemap) an animation's frames are built for: only models rigged to it animate right. */
    private fun skeletonOf(seq: SequenceType): Int? {
        if (seq.skeletalId >= 0) return seq.skeletalId
        val frame = seq.frameIDs?.firstOrNull() ?: return null
        val data = runCatching { cache.data(0, frame ushr 16, frame and 0xFFFF) }.getOrNull() ?: return null
        return ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
    }

    // ---------------------------------------------------------------- animation preview

    /** Every seq's name from the gamevals ("seq" table of name=id lines). */
    private val seqNames: Map<Int, String> by lazy {
        val table = dev.openrune.gamevals.GameValDat.read(root.resolve(".data/gamevals-binary/gamevals.dat"))["seq"].orEmpty()
        table.mapNotNull { e -> e.substringAfterLast('=').toIntOrNull()?.let { it to e.substringBeforeLast('=') } }.toMap()
    }
    private val seqIds: Map<String, Int> by lazy { seqNames.entries.associate { (id, name) -> name to id } }
    private val skeletons = ConcurrentHashMap<Int, Map<String, Any?>>()
    private val seqSkeleton: Map<Int, Int> by lazy { seqs.mapNotNull { (id, seq) -> runCatching { skeletonOf(seq) }.getOrNull()?.let { id to it } }.toMap() }

    /**
     * A skeleton (framemap): for each transform slot its type (0 origin, 1 move, 2 turn, 3 scale,
     * 5 transparency) and the vertex labels it works on.
     */
    private fun framemap(id: Int): Map<String, Any?> = skeletons.getOrPut(id) {
        val b = Unpooled.wrappedBuffer(requireNotNull(cache.data(1, id, 0)) { "No skeleton $id" })
        val n = b.readUnsignedByte().toInt()
        val types = IntArray(n) { b.readUnsignedByte().toInt() }
        val counts = IntArray(n) { b.readUnsignedByte().toInt() }
        val labels = List(n) { i -> IntArray(counts[i]) { b.readUnsignedByte().toInt() } }
        mapOf("id" to id, "types" to types, "labels" to labels)
    }

    /**
     * A classic (frame-by-frame) animation, decoded as the client does: each frame is a list of
     * transforms (skeleton slot, x, y, z), and each frame's delay is in client cycles (20 ms).
     */
    private fun frames(seqId: Int): Map<String, Any?> {
        val seq = requireNotNull(seqs[seqId]) { "No seq $seqId" }
        require(seq.skeletalId < 0) { "Seq $seqId is a skeletal (new-style) animation: the preview only plays classic ones." }
        val ids = seq.frameIDs.orEmpty()
        val skeleton = requireNotNull(skeletonOf(seq)) { "Seq $seqId has no frames" }
        @Suppress("UNCHECKED_CAST") val types = framemap(skeleton)["types"] as IntArray
        val frames = ids.map { fid ->
            val data = requireNotNull(cache.data(0, fid ushr 16, fid and 0xFFFF)) { "No frame $fid" }
            val head = Unpooled.wrappedBuffer(data); val vals = Unpooled.wrappedBuffer(data)
            head.readUnsignedShort()
            val length = head.readUnsignedByte().toInt()
            vals.skipBytes(3 + length)
            fun smart(): Int { val peek = vals.getUnsignedByte(vals.readerIndex()).toInt(); return if (peek < 128) vals.readUnsignedByte() - 64 else vals.readUnsignedShort() - 0xC000 }
            val out = ArrayList<IntArray>()
            var last = -1
            for (i in 0 until length) {
                val flags = head.readUnsignedByte().toInt()
                if (flags <= 0) continue
                if (types[i] != 0) for (j in i - 1 downTo last + 1) if (types[j] == 0) { out += intArrayOf(j, 0, 0, 0); break }
                val def = if (types[i] == 3) 128 else 0
                out += intArrayOf(i, if (flags and 1 != 0) smart() else def, if (flags and 2 != 0) smart() else def, if (flags and 4 != 0) smart() else def)
                last = i
            }
            out
        }
        return mapOf("id" to seqId, "name" to seqNames[seqId], "skeleton" to framemap(skeleton), "delays" to seq.frameDelays.orEmpty(), "frames" to frames)
    }

    /** Every classic animation made for one skeleton, so any of them can be tried on a model rigged to it. */
    private fun seqList(skeleton: Int): List<Map<String, Any?>> =
        seqSkeleton.filterValues { it == skeleton }.keys.sorted().map { id ->
            val seq = seqs.getValue(id)
            mapOf("id" to id, "name" to seqNames[id], "ticks" to seq.frameDelays.orEmpty().sum() / 30.0)
        }

    /** What the preview needs from a custom boss file: its model, size, scale and animations. */
    private fun bossInfo(id: String): Map<String, Any?> {
        val file = bossDir.resolve("$id.toml")
        require(file.isFile) { "No boss $id" }
        val text = file.readText()
        fun num(key: String) = Regex("""(?m)^$key\s*=\s*(\d+)""").find(text)?.groupValues?.get(1)?.toInt()
        val anims = LinkedHashMap<String, Int?>()
        var section = ""; var attack = ""
        text.lineSequence().forEach { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.startsWith("[")) section = line.trim('[', ']')
            if (section == "attacks" && line.startsWith("name")) attack = line.substringAfter('=').trim().trim('"')
            val m = Regex(""""seq\.([a-z0-9_]+)"""").find(line) ?: return@forEach
            val key = if (section == "attacks") "attack: $attack" else line.substringBefore('=').trim()
            anims.putIfAbsent(key, seqIds[m.groupValues[1]])
        }
        val model = packModels.entries.firstOrNull { it.value.nameWithoutExtension == "custom_npc_$id" }?.key
        return mapOf("id" to id, "model" to model, "scale" to (num("scale") ?: 100), "size" to (num("size") ?: 1), "anims" to anims)
    }

    private val spotanimIds: Map<String, Int> by lazy {
        dev.openrune.gamevals.GameValDat.read(root.resolve(".data/gamevals-binary/gamevals.dat"))["spotanim"].orEmpty()
            .mapNotNull { e -> e.substringAfterLast('=').toIntOrNull()?.let { e.substringBeforeLast('=') to it } }.toMap()
    }

    /** Each named spotanim's animation and how long it plays, to time a hit to its landing. */
    private fun spotanimInfo(names: List<String>): List<Map<String, Any?>> = names.map { name ->
        val id = spotanimIds[name.trim()]
        val spot = id?.let { spotanims[it] }
        val seq = spot?.animationId?.let { seqs[it] }
        val cycles = seq?.frameDelays.orEmpty().sum()
        mapOf("name" to name, "id" to id, "seq" to spot?.animationId, "cycles" to cycles, "ticks" to cycles / 30.0)
    }

    // ---------------------------------------------------------------- saving converted animations

    data class SaveAnimRequest(val name: String, val skeleton: Int, val delays: List<Int>, val frames: List<List<List<Int>>>, val from: String? = null)

    private val packRes = bossModule.resolve("pack/src/main/resources")
    private val serverCache by lazy { Cache.load(root.resolve(".data/cache/SERVER").toPath()) }

    /**
     * Saves an animation (frames on one skeleton, as the preview plays them) into the custom-bosses
     * pack, so the next cache build packs it: the frames as `pack/anims/<name>.rsanim`, an
     * `[[animation]]` config in `pack/configs/custom_anims.toml`, and `seq.<name>` in the pack's
     * gamevals. Saving the same name again replaces it and keeps its id.
     */
    private fun saveAnim(req: SaveAnimRequest): Map<String, Any?> {
        require(Regex("[a-z][a-z0-9_]{2,40}").matches(req.name)) { "Name it with lower_case_letters_and_underscores" }
        require(req.frames.isNotEmpty() && req.frames.size == req.delays.size) { "No frames to save" }
        @Suppress("UNCHECKED_CAST") val types = framemap(req.skeleton)["types"] as IntArray
        require(types.size <= 255) { "Skeleton ${req.skeleton} is too big for a classic frame" }

        val gamevals = packRes.resolve("gamevals.toml")
        val seqs = seqGamevals(gamevals)
        val id = seqs[req.name] ?: ((seqs.values.maxOrNull() ?: (FIRST_CUSTOM_SEQ - 1)) + 1)
        seqs[req.name] = id
        writeSeqGamevals(gamevals, seqs)

        val archive = FIRST_FRAME_ARCHIVE + (id - FIRST_CUSTOM_SEQ)
        val bytes = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(bytes).use { out ->
            out.writeBytes("RSAN"); out.writeByte(1); out.writeShort(archive); out.writeShort(req.frames.size)
            // frame files are numbered from 1, as in the game's own frame groups: the client
            // misses the last frame of a group numbered from 0 (and the npc vanishes)
            req.frames.forEachIndexed { i, frame ->
                val data = encodeFrame(req.skeleton, types, frame)
                out.writeShort(i + 1); out.writeShort(data.size); out.write(data)
            }
        }
        val animDir = packRes.resolve("pack/anims").apply { mkdirs() }
        animDir.resolve("${req.name}.rsanim").writeBytes(bytes.toByteArray())

        val configFile = packRes.resolve("pack/configs/custom_anims.toml")
        val blocks = LinkedHashMap<String, String>()
        if (configFile.isFile) {
            configFile.readText().split("[[animation]]").drop(1).forEach { b ->
                val name = Regex("""id\s*=\s*"seq\.([a-z0-9_]+)"""").find(b)?.groupValues?.get(1) ?: return@forEach
                blocks[name] = "[[animation]]" + b.trimEnd() + "\n"
            }
        }
        blocks[req.name] = buildString {
            appendLine("[[animation]]")
            req.from?.let { appendLine("# converted from $it in the boss preview") }
            appendLine("id = \"seq.${req.name}\"")
            appendLine("frameIDs = [${req.frames.indices.joinToString(", ") { ((archive shl 16) or (it + 1)).toString() }}]")
            appendLine("frameDelays = [${req.delays.joinToString(", ")}]")
            appendLine("frameStep = -1")
            appendLine("forcedPriority = 5")
            appendLine("leftHandItem = -1")
            appendLine("rightHandItem = -1")
            appendLine("maxLoops = 99")
            appendLine("precedenceAnimating = -1")
            appendLine("priority = -1")
            appendLine("replyMode = 2")
            // no debug name: the codec writes it as opcode 18, which the game's own seqs never have
            // and the client misreads (the npc vanishes while it plays)
            appendLine("debugName = \"\"")
        }
        configFile.writeText("# Animations saved from the boss preview (npc editor). Packed by every cache build.\n\n" + blocks.values.joinToString("\n"))
        // The server keeps its own copy of every seq (config group 57), which an incremental cache
        // build only repacks when the server's own configs change: without it the server doesn't
        // know the new seq, and the npc errors out of the world when it plays it. Clearing the
        // server build's state makes the next build repack it (about two minutes).
        root.resolve(".data/cache/incremental_server").deleteRecursively()
        return mapOf("ok" to true, "seq" to "seq.${req.name}", "id" to id, "frames" to req.frames.size, "ticks" to req.delays.sum() / 30.0)
    }

    /**
     * One classic frame, as the client reads it: the skeleton id, a flag byte per slot (which of
     * x, y, z it sets), then the values as signed smarts. Joints without an offset are left for the
     * client to fill in (it uses the joint before each transform); everything else is written.
     */
    private fun encodeFrame(skeleton: Int, types: IntArray, frame: List<List<Int>>): ByteArray {
        val bySlot = HashMap<Int, List<Int>>()
        // joints (type 0) with an offset are written too: they move the pivot their limb turns
        // about. Joints without one the client fills in by itself.
        for (t in frame) if (t[0] in types.indices && types[t[0]] != 5) bySlot.putIfAbsent(t[0], t)
        val flags = ByteArray(types.size)
        val values = java.io.ByteArrayOutputStream()
        fun smart(v: Int) {
            if (v in -64..63) values.write(v + 64)
            else { val u = (v.coerceIn(-16384, 16383) + 0xC000); values.write(u ushr 8); values.write(u and 0xFF) }
        }
        for (i in types.indices) {
            val t = bySlot[i] ?: continue
            val def = if (types[i] == 3) 128 else 0
            var f = 0
            if (t[1] != def) f = f or 1
            if (t[2] != def) f = f or 2
            if (t[3] != def) f = f or 4
            if (f == 0) continue
            flags[i] = f.toByte()
            if (f and 1 != 0) smart(t[1]); if (f and 2 != 0) smart(t[2]); if (f and 4 != 0) smart(t[3])
        }
        val out = java.io.ByteArrayOutputStream()
        out.write(skeleton ushr 8); out.write(skeleton and 0xFF); out.write(types.size)
        out.write(flags); out.write(values.toByteArray())
        return out.toByteArray()
    }

    /** The `[gamevals.seq]` names and ids in the pack's gamevals file. */
    private fun seqGamevals(file: File): LinkedHashMap<String, Int> {
        val out = LinkedHashMap<String, Int>()
        if (!file.isFile) return out
        var inSeq = false
        file.forEachLine { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.startsWith("[")) inSeq = line == "[gamevals.seq]"
            else if (inSeq && '=' in line) line.substringAfter('=').trim().toIntOrNull()?.let { out[line.substringBefore('=').trim()] = it }
        }
        return out
    }

    private fun writeSeqGamevals(file: File, seqs: Map<String, Int>) {
        val kept = StringBuilder()
        var inSeq = false
        if (file.isFile) file.forEachLine { raw ->
            val line = raw.trim()
            if (line.startsWith("[")) inSeq = line == "[gamevals.seq]"
            if (!inSeq) kept.appendLine(raw)
        }
        val text = kept.toString().trimEnd() + "\n\n[gamevals.seq]\n" + seqs.entries.joinToString("") { "${it.key} = ${it.value}\n" }
        file.writeText(text)
    }

    private fun searchItems(q: String): List<Map<String, Any?>> {
        val needle = q.trim().lowercase()
        if (needle.length < 2) return emptyList()
        return items.values
            .asSequence()
            .filter { it.maleModel0 > 0 && it.name.lowercase().contains(needle) && it.noteTemplateId <= 0 && it.placeholderTemplate <= 0 }
            .sortedWith(compareBy({ it.name.length }, { it.id }))
            .distinctBy { listOf(it.maleModel0, it.maleModel1, it.maleModel2, it.originalColours, it.modifiedColours) }
            .take(80)
            .map {
                mapOf(
                    "id" to it.id,
                    "name" to it.name,
                    "models" to listOf(it.maleModel0, it.maleModel1, it.maleModel2).filter { m -> m > 0 },
                    "offset" to it.maleOffset,
                    "recolour" to recolourMap(it.originalColours, it.modifiedColours),
                )
            }
            .toList()
    }

    private fun model(id: Int): EditableModel {
        packModels[id]?.takeIf { it.isFile }?.let { file ->
            // Read fresh every time: the file is what Save over changes.
            return EditableModel.from(ModelCodec(id, listOf(MeshDecodingOption.ScaleVersionedMesh)).read(Unpooled.wrappedBuffer(file.readBytes())))
        }
        return modelCache.getOrPut(id) { EditableModel.from(requireNotNull(decoder.getModel(id)) { "No model $id" }) }
    }

    /** Reads every pack's gamevals.toml for our own npc names and model files. */
    private fun scanPackGamevals() {
        root.resolve("content").walkTopDown()
            .onEnter { it.name != "build" && it.name != ".gradle" && it.name != "node_modules" }
            .filter { it.name == "gamevals.toml" && it.parentFile.invariantSeparatorsPath.endsWith("src/main/resources") }
            .forEach { toml ->
                var table = ""
                toml.forEachLine { raw ->
                    val line = raw.substringBefore('#').trim()
                    if (line.startsWith("[")) table = line.trim('[', ']').trim()
                    val name = line.substringBefore('=').trim()
                    val id = line.substringAfter('=', "").trim().toIntOrNull() ?: return@forEachLine
                    when (table) {
                        "gamevals.npc" -> npcNames.putIfAbsent(id, name)
                        "gamevals.models" -> packModels[id] = toml.parentFile.resolve("pack/models/$name.dat")
                    }
                }
            }
    }

    data class SaveModelRequest(val model: Int, val recolour: Map<Int, Int> = emptyMap(), val parts: List<PartEdit>)

    /**
     * Bakes the parts over one of our own pack models, so every NPC and pet using it changes. The
     * old file is copied to .data/npc-editor-backups first.
     */
    private fun saveModel(req: SaveModelRequest): Map<String, Any?> {
        val file = requireNotNull(packModels[req.model]?.takeIf { it.isFile }) { "Model ${req.model} is not one of our pack models" }
        // The npc definition still applies its own recolours in game, so they are not baked in twice.
        val parts = req.parts.map { it.copy(sourceRecolour = emptyMap()) }
        val baked = ModelBaker.bake(parts.map { it to model(it.model) }, req.recolour)
        backupDir.mkdirs()
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val backup = backupDir.resolve("${file.nameWithoutExtension}-$stamp.dat")
        file.copyTo(backup, overwrite = true)
        file.writeBytes(ClassicModelEncoder.encode(baked))
        return mapOf(
            "ok" to true,
            "model" to file.relativeTo(root).path,
            "backup" to backup.relativeTo(root).path,
            "vertices" to baked.vertexCount,
            "faces" to baked.faceCount,
        )
    }

    /** A loc's size and models, with each model's height (how far it rises above its base). */
    private fun locInfo(id: Int): Map<String, Any?> {
        val loc = requireNotNull(locs[id]) { "No loc $id" }
        val models = loc.objectModels.orEmpty()
        return mapOf(
            "id" to id, "name" to loc.name, "sizeX" to loc.sizeX, "sizeY" to loc.sizeY, "models" to models,
            "types" to loc.objectTypes, "solid" to loc.solid, "clipType" to loc.clipType, "modelSizeX" to loc.modelSizeX, "modelSizeY" to loc.modelSizeY, "modelSizeZ" to loc.modelSizeZ, "offsetX" to loc.offsetX, "offsetY" to loc.offsetY, "offsetZ" to loc.offsetZ, "clipped" to loc.modelClipped,
            "heights" to models.map { m -> runCatching { model(m).let { mm -> mapOf("model" to m, "top" to -mm.vy.min(), "bottom" to -mm.vy.max()) } }.getOrNull() },
        )
    }

    /** A model only for looking at: `.data/npc-editor-preview/<name>.dat`, in no pack and never in the game. */
    private fun previewFile(name: String): File {
        require(ID.matches(name)) { "Preview names are lower_case_with_underscores" }
        return root.resolve(".data/npc-editor-preview/$name.dat")
    }

    private fun previewModelJson(name: String): Map<String, Any> {
        val file = previewFile(name)
        require(file.isFile) { "No preview model $name" }
        val m = EditableModel.from(ModelCodec(0, listOf(MeshDecodingOption.ScaleVersionedMesh)).read(Unpooled.wrappedBuffer(file.readBytes())))
        return mapOf("id" to 0, "vx" to m.vx, "vy" to m.vy, "vz" to m.vz, "fa" to m.fa, "fb" to m.fb, "fc" to m.fc, "color" to m.color, "alpha" to m.alpha, "skin" to m.vskin)
    }

    private fun modelJson(id: Int): Map<String, Any> {
        val m = model(id)
        return mapOf("id" to id, "vx" to m.vx, "vy" to m.vy, "vz" to m.vz, "fa" to m.fa, "fb" to m.fb, "fc" to m.fc, "color" to m.color, "alpha" to m.alpha, "skin" to m.vskin)
    }

    data class SaveRequest(
        val id: String,
        val name: String,
        val examine: String = "",
        val baseNpc: Int,
        val combat: Int = 1,
        val hitpoints: Int = 10,
        val scale: Int = 100,
        val size: Int = 1,
        val recolour: Map<Int, Int> = emptyMap(),
        val parts: List<PartEdit>,
    )

    private fun save(req: SaveRequest): Map<String, Any?> {
        require(ID.matches(req.id)) { "The id must be lower_case_with_underscores (letters, numbers, _)" }
        val baseName = requireNotNull(npcNames[req.baseNpc]) { "Npc ${req.baseNpc} has no gameval name in osrs-dumps/dump.npc" }

        val baked = ModelBaker.bake(req.parts.map { it to model(it.model) }, req.recolour)
        modelDir.mkdirs()
        val modelFile = modelDir.resolve("custom_npc_${req.id}.dat")
        modelFile.writeBytes(ClassicModelEncoder.encode(baked))

        projectDir.mkdirs()
        projectFile(req.id).writeText(json.writerWithDefaultPrettyPrinter().writeValueAsString(req))

        bossDir.mkdirs()
        val bossFile = bossDir.resolve("${req.id}.toml")
        val look =
            linkedMapOf(
                "name" to quote(req.name),
                "examine" to quote(req.examine.ifBlank { "A ${req.name}." }),
                "looks_like" to quote("npc.$baseName"),
                "custom_model" to "true",
                "scale" to req.scale.toString(),
                "size" to req.size.toString(),
                "combat_level" to req.combat.toString(),
            )
        val created = !bossFile.exists()
        bossFile.writeText(if (created) newBossFile(look, req) else updateLook(bossFile.readText(), look))
        return mapOf(
            "ok" to true,
            "created" to created,
            "bossFile" to bossFile.relativeTo(root).path,
            "model" to modelFile.relativeTo(root).path,
            "vertices" to baked.vertexCount,
            "faces" to baked.faceCount,
        )
    }

    private fun newBossFile(look: Map<String, String>, req: SaveRequest): String = buildString {
        appendLine("# Made in the NPC editor. Its look is baked into pack/models/custom_npc_${req.id}.dat;")
        appendLine("# reopen it in the editor to change the look. Everything below can be edited here.")
        appendLine("# See ashen_warden.toml for every field.")
        look.forEach { (k, v) -> appendLine("$k = $v") }
        appendLine()
        appendLine("[stats]")
        appendLine("hitpoints = ${req.hitpoints}")
        appendLine("attack = ${maxOf(1, req.combat / 2)}")
        appendLine("strength = ${maxOf(1, req.combat / 2)}")
        appendLine("defence = ${maxOf(1, req.combat / 2)}")
        appendLine("attack_rate = 4")
        appendLine("respawn_ticks = 50")
        appendLine("aggressive = false")
        appendLine()
        appendLine("[anims]")
        appendLine("defend = \"seq.human_unarmedblock\"")
        appendLine()
        appendLine("[[attacks]]")
        appendLine("name = \"punch\"")
        appendLine("style = \"melee\"")
        appendLine("max_hit = ${maxOf(1, req.combat / 10)}")
        appendLine("anim = \"seq.human_unarmedpunch\"")
    }

    /** Replaces the look lines at the top of an existing boss file, keeping everything else. */
    private fun updateLook(text: String, look: Map<String, String>): String {
        val lines = text.lines().toMutableList()
        val firstTable = lines.indexOfFirst { it.trimStart().startsWith("[") }.let { if (it < 0) lines.size else it }
        val remaining = LinkedHashMap(look)
        for (i in 0 until firstTable) {
            val key = lines[i].substringBefore("=").trim()
            if (!lines[i].trimStart().startsWith("#") && key in remaining) lines[i] = "$key = ${remaining.remove(key)}"
        }
        val insert = remaining.map { (k, v) -> "$k = $v" }
        lines.addAll(firstTable, insert)
        return lines.joinToString("\n")
    }

    private fun projects(): List<String> =
        projectDir.listFiles { f -> f.extension == "json" }.orEmpty().map { it.nameWithoutExtension }.sorted()

    private fun projectFile(id: String): File {
        require(ID.matches(id)) { "Bad id" }
        return projectDir.resolve("$id.json")
    }

    private fun startBuild(): Map<String, Any?> {
        if (build?.isAlive == true) return mapOf("running" to true)
        buildLog.setLength(0)
        val gradlew = root.resolve(if (System.getProperty("os.name").startsWith("Windows")) "gradlew.bat" else "gradlew").path
        val pb =
            ProcessBuilder(
                    gradlew,
                    ":content:bosses:custom-bosses:custom-bosses-pack:createBosses",
                    ":or-cache:mergePluginGamevals",
                    ":or-cache:buildCache",
                    "--console=plain",
                    "--no-build-cache",
                    "-q",
                )
                .directory(root)
                .redirectErrorStream(true)
        pb.environment()["JAVA_TOOL_OPTIONS"] = "-Dopenrune.cs2.bundles=file:///C:/Users/cjeas/AppData/Roaming/openrune/cs2-local/"
        val process = pb.start()
        build = process
        Thread {
            process.inputStream.bufferedReader().forEachLine { buildLog.append(it).append('\n') }
            buildLog.append(if (process.waitFor() == 0) "\nBUILD DONE. Restart the server to see your NPC.\n" else "\nBUILD FAILED (see above).\n")
        }.apply { isDaemon = true }.start()
        return mapOf("running" to true)
    }

    private fun recolourMap(from: List<Int>?, to: List<Int>?): Map<Int, Int> =
        if (from == null || to == null) emptyMap() else from.indices.associate { (from[it] and 0xFFFF) to (to[it] and 0xFFFF) }

    /** A page, from the source folder when it is there, so page edits show on a refresh. */
    private fun resource(path: String): ByteArray =
        root.resolve("tools/npc-editor/src/main/resources/$path").takeIf { it.isFile }?.readBytes()
            ?: requireNotNull(NpcEditor::class.java.classLoader.getResourceAsStream(path)) { "Missing $path" }.readBytes()

    private fun sendJson(ex: HttpExchange, body: Any, code: Int = 200) =
        send(ex, code, "application/json", json.writeValueAsBytes(body))

    private fun send(ex: HttpExchange, code: Int, type: String, body: ByteArray) {
        ex.responseHeaders.add("Content-Type", type)
        ex.sendResponseHeaders(code, body.size.toLong())
        ex.responseBody.use { it.write(body) }
    }

    private fun parseQuery(raw: String?): Map<String, String> =
        raw.orEmpty().split('&').filter { '=' in it }.associate {
            URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
        }

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private companion object {
        const val REV = 241
        /** Our own animations start here, clear of the game's (its highest seq is about 14,500). */
        const val FIRST_CUSTOM_SEQ = 30000
        /**
         * ...and their frames go in their own frame groups from here. (20000-20099 held the first
         * saves, numbered from 0; a cache build never empties a group, so those stay unused.)
         */
        const val FIRST_FRAME_ARCHIVE = 20100
        val ID = Regex("[a-z][a-z0-9_]*")

        /** `// 3106` followed by `[man]` in the npc dump gives id 3106 the gameval name `man`. */
        fun gamevalNames(dump: File): Map<Int, String> {
            if (!dump.isFile) return emptyMap()
            val names = HashMap<Int, String>()
            var id = -1
            dump.forEachLine { line ->
                when {
                    line.startsWith("// ") -> id = line.substring(3).trim().toIntOrNull() ?: -1
                    line.startsWith("[") && id >= 0 -> {
                        names[id] = line.trim().removePrefix("[").removeSuffix("]")
                        id = -1
                    }
                }
            }
            return names
        }
    }
}
