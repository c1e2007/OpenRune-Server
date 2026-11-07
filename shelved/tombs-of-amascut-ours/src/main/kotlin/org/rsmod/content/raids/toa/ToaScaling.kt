package org.rsmod.content.raids.toa

import org.rsmod.game.entity.Npc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Ported from RSPSApp/tsps (BSD-2-Clause), built from rsprox captures of live.
 *
 * Scaling logic for Tombs of Amascut NPCs:
 * - Raid level (+0.4% per level)
 * - Path level (+8% first level, +5% each after)
 * - Party size (+90% per extra player up to 3, +60% after)
 * - Standard OSRS rounding: nearest 10 above 300, nearest 5 above 100
 */
internal object ToaScaling {
    fun pathFactor(pathLevel: Int): Double =
        if (pathLevel > 0) 1.08 + 0.05 * (pathLevel - 1) else 1.0

    fun hitpointFactor(raidLevel: Int, pathLevel: Int, partySize: Int): Double {
        val size = max(1, partySize)
        val party = 1.0 + 0.9 * (min(size, 3) - 1) + 0.6 * max(0, size - 3)
        return (1.0 + 0.004 * raidLevel) * party * pathFactor(pathLevel)
    }

    fun damageFactor(raidLevel: Int, pathLevel: Int): Double =
        min(2.5, 1.0 + 0.004 * raidLevel + (pathFactor(pathLevel) - 1.0))

    fun scaledHitpoints(baseHp: Int, raidLevel: Int, pathLevel: Int, partySize: Int): Int {
        var hp = (baseHp * hitpointFactor(raidLevel, pathLevel, partySize)).roundToInt()
        hp = when {
            hp > 300 -> ((hp + 5) / 10) * 10
            hp > 100 -> ((hp + 2) / 5) * 5
            else -> hp
        }
        return max(1, hp)
    }

    fun apply(npc: Npc, raidLevel: Int, pathLevel: Int, partySize: Int) {
        val base = npc.type.hitpoints
        val hp = scaledHitpoints(base, raidLevel, pathLevel, partySize)
        npc.baseHitpointsLvl = hp
        npc.hitpoints = hp
    }
}
