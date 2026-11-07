package org.rsmod.api.net.rsprot.handlers

import jakarta.inject.Inject
import net.rsprot.protocol.game.incoming.misc.user.SetHeading
import org.rsmod.api.player.events.PlayerSetHeadingEvent
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Player

class SetHeadingHandler @Inject constructor(private val eventBus: EventBus) :
    MessageHandler<SetHeading> {
    override fun handle(player: Player, message: SetHeading) {
        val heading = message.heading
        if (heading !in 0..15) return
        eventBus.publish(PlayerSetHeadingEvent(player, heading))
    }
}
