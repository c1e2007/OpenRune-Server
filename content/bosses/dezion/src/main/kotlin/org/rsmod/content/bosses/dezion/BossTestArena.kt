package org.rsmod.content.bosses.dezion

import dev.or2.central.account.Rights
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.suppressAttacks
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.script.onCommand
import org.rsmod.api.script.SharedLocOp1
import org.rsmod.game.entity.Npc
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Boss testing arena (map square 14_14, built by `RaidDesigner -Drooms=arena`). `::bosstest`
 * takes you there; inspecting the summoning obelisk spawns a boss on the far side of the hall or
 * clears the ones it spawned.
 */
class BossTestArena
@Inject
constructor(
    private val deps: BossDeps,
    private val bossHpBar: BossHpBarScript,
    private val protectedAccess: ProtectedAccessLauncher,
) : PluginScript() {

    private val spawned = ArrayList<Npc>()

    override fun ScriptContext.startup() {
        onCommand("bosstest") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Go to the boss testing arena"
            cheat { protectedAccess.launch(player) { telejump(ARRIVAL, TeleportType.Exempt) } }
        }
        // ToA owns the obelisk's op1; this arena's copy is claimed through it.
        SharedLocOp1.claim(OBELISK, ::inArena) { summonMenu() }
    }

    private suspend fun ProtectedAccess.summonMenu() {
        val pick =
            choice4(
                "Summon Vane", "npc.custom_boss_dezion_savaage",
                "Summon the Ashen Warden", "npc.custom_boss_ashen_warden",
                "Clear the arena", CLEAR,
                "Nevermind", CANCEL,
                title = "The obelisk hums with power...",
            )
        when (pick) {
            CANCEL -> return
            CLEAR -> clear()
            else -> summon(pick)
        }
    }

    private fun ProtectedAccess.summon(npcName: String) {
        val type = ServerCacheManager.getNpc(npcName.asRSCM(RSCMType.NPC)) ?: run {
            mes("That boss isn't built into the cache yet.")
            return
        }
        val npc = Npc(type, BOSS_SPAWN)
        npc.respawns = false
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        deps.suppressAttacks(npc, SPAWN_SUPPRESS_TICKS)
        spawned += npc
        bossHpBar.onOpen(player, npc)
        mes("<col=7f0000>${type.name} answers the obelisk's call.</col>")
    }

    private fun ProtectedAccess.clear() {
        val alive = spawned.filter { it.hitpoints > 0 }
        alive.forEach { deps.npcRepo.del(it, Int.MAX_VALUE) }
        spawned.clear()
        mes(if (alive.isEmpty()) "The arena is already empty." else "The obelisk banishes ${alive.size} boss(es).")
    }

    private fun inArena(coords: CoordGrid): Boolean = coords.x shr 6 == ARENA_X && coords.z shr 6 == ARENA_Z

    private companion object {
        private const val OBELISK = "loc.toa_grouping_board"
        private const val CLEAR = "clear"
        private const val CANCEL = "cancel"
        private const val SPAWN_SUPPRESS_TICKS = 4

        private const val ARENA_X = 14
        private const val ARENA_Z = 14
        private val ARRIVAL = CoordGrid(ARENA_X * 64 + 31, ARENA_Z * 64 + 18, 0)
        private val BOSS_SPAWN = CoordGrid(ARENA_X * 64 + 31, ARENA_Z * 64 + 36, 0)
    }
}
