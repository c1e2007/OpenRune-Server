package org.rsmod.api.game.process.player

import jakarta.inject.Inject
import org.rsmod.api.registry.worldentity.WorldEntityRegistry
import org.rsmod.api.utils.map.BuildAreaUtils
import org.rsmod.game.entity.Player
import org.rsmod.map.zone.ZoneKey

public class PlayerBuildAreaProcessor
@Inject
constructor(private val worldEntities: WorldEntityRegistry) {
    public constructor() : this(WorldEntityRegistry())

    public fun process(player: Player) {
        player.processBuildAreaChange()
    }

    private fun Player.processBuildAreaChange() {
        // On a world entity (e.g. a boat deck) the map is built around where the entity sits in
        // the root world, not around the deck's instanced coords.
        val rootCoords = worldEntities.rootCoords(coords)
        val rebuildBuildArea =
            regionRebuildPending || BuildAreaUtils.isOutsideOfBuildArea(rootCoords, buildArea)
        if (rebuildBuildArea) {
            buildArea = BuildAreaUtils.calculateBuildArea(ZoneKey.from(rootCoords))
        }
    }
}
