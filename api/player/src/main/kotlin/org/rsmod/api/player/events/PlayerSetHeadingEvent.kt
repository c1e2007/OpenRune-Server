package org.rsmod.api.player.events

import org.rsmod.events.UnboundEvent
import org.rsmod.game.entity.Player

/**
 * The client asked to turn the world entity (boat) [player] is steering towards [heading], a
 * 0-15 sector of 22.5 degrees (0 south, 4 west, 8 north, 12 east).
 */
public data class PlayerSetHeadingEvent(val player: Player, val heading: Int) : UnboundEvent
