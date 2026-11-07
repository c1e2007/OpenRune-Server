package org.rsmod.content.areas.homecity

import dev.openrune.types.NpcMode
import jakarta.inject.Inject
import java.io.File
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onAiTimer
import org.rsmod.api.script.onGameStartup
import org.rsmod.game.entity.Npc
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

/**
 * The singer on the Tempestus amphitheatre stage. He stands centre stage facing the audience,
 * swaying with the mic (his stand animation), and sings one line over his head every few ticks,
 * looping through `.data/tempestus/singer_lines.txt` (one line per row; blank rows and `#` rows
 * are skipped). The file is read again each time he starts the song over, so edits show up
 * without a restart.
 *
 * The stage deck is solid blocks standing on flat ground, so anyone walking on it would sink to
 * the waist: its tiles are blocked for walking, and his model is baked high enough to stand on top.
 */
class TempestusSinger
@Inject
constructor(private val npcRepo: NpcRepository, private val collision: CollisionFlagMap) : PluginScript() {
    private var lines: List<String> = emptyList()
    private var next = 0

    override fun ScriptContext.startup() {
        onGameStartup {
            blockDeck()
            spawn()
        }
        onAiTimer(SINGER) { npc.sing() }
    }

    private fun blockDeck() {
        for (x in DECK_X) for (z in DECK_Z) collision.add(x, z, 0, CollisionFlag.BLOCK_WALK)
    }

    private fun spawn() {
        val npc = Npc(SINGER, STAGE)
        npc.mode = NpcMode.None
        npcRepo.add(npc, Int.MAX_VALUE)
        npc.faceSquare(AUDIENCE)
        npc.aiTimer(FIRST_LINE_DELAY)
    }

    private fun Npc.sing() {
        aiTimer(LINE_TICKS)
        faceSquare(AUDIENCE)
        if (next >= lines.size) {
            lines = readLines()
            next = 0
        }
        if (lines.isEmpty()) return
        say(lines[next++])
    }

    private fun readLines(): List<String> =
        LINES_FILE.takeIf { it.isFile }?.readLines(Charsets.UTF_8).orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }

    private companion object {
        const val SINGER = "npc.tempestus_singer"
        /** Centre stage, on the deck. */
        val STAGE = CoordGrid(1300, 3210, 0)
        /**
         * Where he turns to: the audience is to the south, but a standing npc's face-square comes
         * out the opposite way round in game, so he is aimed north to face them.
         */
        val AUDIENCE = CoordGrid(1300, 3220, 0)
        /** The stage deck's tiles (blocks 120 tall). */
        val DECK_X = 1297..1303
        val DECK_Z = 3209..3211
        /** A line every this many ticks (3 seconds). */
        const val LINE_TICKS = 5
        const val FIRST_LINE_DELAY = 5
        val LINES_FILE = File(".data/tempestus/singer_lines.txt")
    }
}
