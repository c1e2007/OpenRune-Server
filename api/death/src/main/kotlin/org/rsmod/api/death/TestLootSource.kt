package org.rsmod.api.death

import org.rsmod.game.entity.Player

/**
 * A reward `::testloot` can roll by [name] that is not an npc's drop, such as a raid chest. When
 * the command's first argument matches [name] it calls [testLoot] instead of firing kill hooks.
 */
public interface TestLootSource {
    public val name: String

    /** Rolls [count] rewards for [player] and hands them over the way the source sees fit. */
    public fun testLoot(player: Player, count: Int)
}
