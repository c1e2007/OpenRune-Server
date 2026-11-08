package org.rsmod.content.minigames.fracturedarchive

import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpHeld1
import org.rsmod.game.inv.Inventory
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * "Inspect" on the Horn of Bran unlocks the Zeal prayer, which then takes Piety's place in the
 * prayer book. The official unlock is more involved and not documented yet; here the horn is
 * consumed after a confirmation.
 */
class HornOfBranScript : PluginScript() {
    override fun ScriptContext.startup() {
        onOpHeld1(HORN) { inspect(it.inventory, it.slot) }
    }

    private suspend fun ProtectedAccess.inspect(inventory: Inventory, slot: Int) {
        if (vars[ZEAL_UNLOCKED] == 1) {
            mes("You have already learnt the Zeal prayer.")
            return
        }
        objbox(HORN, 400, "An ancient war horn. Its call still carries the zeal of Bran's warriors.")
        val learn =
            choice2(
                "Sound the horn and learn Zeal.",
                true,
                "Leave it.",
                false,
                title = "Learn the Zeal prayer? The horn will be used up.",
            )
        if (!learn) {
            return
        }
        if (invDel(inventory, HORN, 1, slot).failure) {
            return
        }
        vars[ZEAL_UNLOCKED] = 1
        objbox(
            HORN,
            400,
            "You have learnt the Zeal prayer. It replaces Piety in your prayer book, and needs " +
                "level 84 Prayer and level 75 Attack and Strength to use.",
        )
    }

    private companion object {
        const val HORN = "obj.tfa_zeal_reward"
        const val ZEAL_UNLOCKED = "varbit.prayer_zeal_unlocked"
    }
}
