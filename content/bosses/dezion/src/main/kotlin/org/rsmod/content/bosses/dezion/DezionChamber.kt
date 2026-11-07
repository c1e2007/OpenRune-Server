package org.rsmod.content.bosses.dezion

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.suppressAttacks
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpLoc1
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Dezion's chamber in the raid: through the nexus's north-east gate. One way in and out. He rises when someone comes in and doesn't
 * come back on his own; his fight is the same one as in the Sanctum (Dezion.kt), and the Sanctum's own chapel is untouched.
 */
class DezionChamber
@Inject
constructor(
    private val deps: BossDeps,
    private val bossHpBar: BossHpBarScript,
    private val aiPlayerInteractions: AiPlayerInteractions,
) : PluginScript() {

    private val dezionId by lazy { DEZION.asRSCM(RSCMType.NPC) }

    override fun ScriptContext.startup() {
        onOpLoc1(GATE) { enter() }
        onOpLoc1(WAY_OUT) { telejump(BACK_TO_NEXUS) }
    }

    private fun ProtectedAccess.enter() {
        mes("You push through the gate. Something waits among the bones.")
        telejump(ARRIVAL)
        if (findDezion() == null) {
            val player = player
            deps.worldQueues.add(SPAWN_DELAY_TICKS) { rise(player) }
        }
    }

    private fun findDezion(): Npc? =
        deps.npcRepo.findAll(ZoneKey.from(SPAWN), zoneRadius = 3).firstOrNull { it.id == dezionId && it.hitpoints > 0 }

    private fun rise(player: Player) {
        if (findDezion() != null) return
        val type = ServerCacheManager.getNpc(dezionId) ?: return
        val npc = Npc(type, SPAWN)
        npc.respawns = false
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        npc.say(SPAWN_SAY)
        deps.suppressAttacks(npc, SPAWN_SUPPRESS_TICKS)
        bossHpBar.onOpen(player, npc)
        npc.apPlayer2(player, aiPlayerInteractions)
    }

    private companion object {
        private const val DEZION = "npc.custom_boss_dezion_savaage"
        private const val GATE = "loc.nexus_arch_ne"
        private const val WAY_OUT = "loc.dezion_room_arch"
        private const val SPAWN_SAY = "Another lamb for the slaughter."
        private const val SPAWN_DELAY_TICKS = 4
        private const val SPAWN_SUPPRESS_TICKS = 3

        private const val SQUARE_X = 19 * 64
        private const val SQUARE_Z = 156 * 64

        /** Inside the arch in the east wall, with room for his bone rain and hounds around him: see dezion_gen.py. */
        private val ARRIVAL = CoordGrid(SQUARE_X + 38, SQUARE_Z + 28, 0)
        private val SPAWN = CoordGrid(SQUARE_X + 32, SQUARE_Z + 35, 0)
        private val BACK_TO_NEXUS = CoordGrid(1251, 154 * 64 + 35, 0)
    }
}
