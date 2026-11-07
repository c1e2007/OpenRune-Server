package org.rsmod.content.areas.homecity

import dev.openrune.types.NpcMode
import jakarta.inject.Inject
import org.rsmod.api.random.GameRandom
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onAiTimer
import org.rsmod.api.script.onGameStartup
import org.rsmod.game.entity.Npc
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * The caged man and woman either side of the plaza portal: one in each birdcage, crying now and
 * then. The cages themselves are part of the city map (CityDesigner's plaza).
 */
class CagedFolk
@Inject
constructor(private val npcRepo: NpcRepository, private val random: GameRandom) : PluginScript() {
    override fun ScriptContext.startup() {
        onGameStartup { spawn() }
        onAiTimer(MAN) { npc.weep() }
        onAiTimer(WOMAN) { npc.weep() }
    }

    private fun spawn() {
        for ((type, coords) in listOf(MAN to MAN_CAGE, WOMAN to WOMAN_CAGE)) {
            val npc = Npc(type, coords)
            npc.mode = NpcMode.None
            npcRepo.add(npc, Int.MAX_VALUE)
        }
    }

    private fun Npc.weep() {
        aiTimer(random.of(20..60))
        anim("seq.emote_cry")
    }

    private companion object {
        const val MAN = "npc.home_caged_man"
        const val WOMAN = "npc.home_caged_woman"
        val MAN_CAGE = CoordGrid(1981, 3476, 0)
        val WOMAN_CAGE = CoordGrid(1986, 3476, 0)
    }
}
