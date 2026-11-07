package org.rsmod.api.game.process.player

import jakarta.inject.Inject
import org.rsmod.api.player.events.PlayerMovementEvent
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.api.registry.worldentity.WorldEntityRegistry
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Player

public class PlayerRegionProcessor @Inject constructor(
    private val regionReg: RegionRegistry,
    private val eventBus: EventBus,
    private val worldEntities: WorldEntityRegistry,
) {
    public fun process(player: Player) {
        player.assignRegionUid()
        player.assignLastKnownNormalCoord()
    }

    private fun Player.assignRegionUid() {
        // A world entity deck is drawn through its own rebuild packet; the player's map is the
        // normal root world around the entity, so they are not "in" an instanced region.
        val region = regionReg[coords]?.takeIf { worldEntities.at(coords) == null }
        regionUid = region?.uid
    }

    private fun Player.assignLastKnownNormalCoord() {
        if (!RegionRegistry.inWorkingArea(coords)) {
            val event = PlayerMovementEvent.CoordsMovedEvent(this, lastKnownNormalCoord)
            eventBus.publish(event)
            lastKnownNormalCoord = coords
        }
    }
}
