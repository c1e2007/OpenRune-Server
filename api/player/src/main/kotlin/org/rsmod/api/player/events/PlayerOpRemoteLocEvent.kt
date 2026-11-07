package org.rsmod.api.player.events

import org.rsmod.events.UnboundEvent
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.LocInfo

/**
 * [player] clicked option [op] (1-5) on [loc], a loc in another world from the one they stand in:
 * e.g. a dock's gangplank clicked from the deck of a boat (a world entity, whose deck lives far
 * away from the root world). No route can reach such a loc, so it is published instead of being
 * walked to; content decides whether the player is close enough to act on it.
 */
public data class PlayerOpRemoteLocEvent(val player: Player, val loc: LocInfo, val op: Int) : UnboundEvent
