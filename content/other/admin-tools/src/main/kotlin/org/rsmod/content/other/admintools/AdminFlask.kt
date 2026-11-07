package org.rsmod.content.other.admintools

import org.rsmod.api.config.constants
import org.rsmod.api.mechanics.toxins.Toxin.cureAllToxins
import org.rsmod.api.player.output.UpdateRun
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.StatBoostDecayPrevention
import org.rsmod.api.player.stat.stat
import org.rsmod.api.player.stat.statAdd
import org.rsmod.api.player.stat.statBase
import org.rsmod.api.player.stat.statBoost
import org.rsmod.api.script.onOpHeld1
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * "Drink" on the drinking flask: ambrosia's hitpoint and prayer over-restore, its full run energy
 * and toxin cure, and the smelling salts' combat boost. Reusable, silent, no client timer. The
 * boost does not decay: it stays until something lowers the stats or the player dies.
 */
class AdminFlask : PluginScript() {
    override fun ScriptContext.startup() {
        onOpHeld1(FLASK) { drink() }
        onPlayerLogin { StatBoostDecayPrevention.restorePersistent(player) }
    }

    private fun ProtectedAccess.drink() {
        if (!requireAdmin()) {
            return
        }
        for (name in SALTS_STATS) {
            player.statBoost(name, constant = SALTS_CONSTANT, percent = SALTS_PERCENT)
        }
        player.raiseTo(HITPOINTS, percent = AMBROSIA_HP_PERCENT, constant = AMBROSIA_HP_CONSTANT)
        player.raiseTo(PRAYER, percent = AMBROSIA_PRAYER_PERCENT, constant = AMBROSIA_PRAYER_CONSTANT)
        player.runEnergy = constants.run_max_energy
        UpdateRun.energy(player, player.runEnergy)
        player.cureAllToxins()
        StatBoostDecayPrevention.addPersistent(player, SALTS_STATS + HITPOINTS)
    }

    private fun Player.raiseTo(name: String, percent: Int, constant: Int) {
        val base = statBase(name)
        val target = base + base * percent / 100 + constant
        val current = stat(name)
        if (current < target) {
            statAdd(name, constant = target - current, percent = 0)
        }
    }

    private companion object {
        const val FLASK = "obj.doti_flask"
        const val HITPOINTS = "stat.hitpoints"
        const val PRAYER = "stat.prayer"
        const val AMBROSIA_HP_PERCENT = 25
        const val AMBROSIA_HP_CONSTANT = 2
        const val AMBROSIA_PRAYER_PERCENT = 20
        const val AMBROSIA_PRAYER_CONSTANT = 5
        const val SALTS_PERCENT = 16
        const val SALTS_CONSTANT = 11
        val SALTS_STATS =
            listOf("stat.attack", "stat.strength", "stat.defence", "stat.ranged", "stat.magic")
    }
}
