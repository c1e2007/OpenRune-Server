package org.rsmod.content.interfaces.prayer.tab

import dev.openrune.definition.type.VarBitType
import dev.openrune.types.aconverted.SynthType
import org.rsmod.api.player.stat.baseAttackLvl
import org.rsmod.api.player.stat.baseDefenceLvl
import org.rsmod.api.player.stat.basePrayerLvl
import org.rsmod.api.player.stat.baseStrengthLvl
import org.rsmod.game.entity.Player

data class Prayer(
    val id: Int,
    val name: String,
    val level: Int,
    val sound: Int,
    val enabled: String,
    val drainEffect: Int,
    val overhead: Int?,
    val unlocked: VarBitType?,
    val unlockState: Int,
    val defenceReq: Int?,
    val lockedMessage: String?,
) {
    val plainLockedMessage: String? =
        lockedMessage?.replace("<col=000080>", "")?.replace("</col>", "")?.replace("<br>", " ")

    fun hasAllRequirements(player: Player): Boolean {
        if (unlocked != null && player.vars[unlocked] < unlockState) {
            return false
        } else if (defenceReq != null && player.baseDefenceLvl < defenceReq) {
            return false
        } else if (isZeal(player) && !hasZealCombatLevels(player)) {
            return false
        }
        return hasBaseRequirement(player)
    }

    fun hasBaseRequirement(player: Player): Boolean = player.basePrayerLvl >= levelFor(player)

    /**
     * Zeal (unlocked with the Horn of Bran) takes Piety's place in the prayer book: the client swaps
     * the button, and the server keeps Piety's id and varbit but applies Zeal's requirements.
     */
    fun isZeal(player: Player): Boolean =
        id == PIETY_ID && player.vars["varbit.prayer_zeal_unlocked"] == 1

    fun levelFor(player: Player): Int = if (isZeal(player)) ZEAL_PRAYER_LEVEL else level

    fun nameFor(player: Player): String = if (isZeal(player)) "Zeal" else name

    private fun hasZealCombatLevels(player: Player): Boolean =
        player.baseAttackLvl >= ZEAL_COMBAT_LEVEL && player.baseStrengthLvl >= ZEAL_COMBAT_LEVEL

    companion object {
        const val PIETY_ID = 26
        const val ZEAL_PRAYER_LEVEL = 84
        const val ZEAL_COMBAT_LEVEL = 75

        const val ZEAL_LOCKED_MESSAGE =
            "You need a <col=000080>Prayer</col> level of $ZEAL_PRAYER_LEVEL, and " +
                "<col=000080>Attack</col> and <col=000080>Strength</col> levels of " +
                "$ZEAL_COMBAT_LEVEL in order to use <col=000080>Zeal</col>."
    }
}
