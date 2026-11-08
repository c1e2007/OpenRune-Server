package org.rsmod.content.minigames.fracturedarchive

import jakarta.inject.Inject
import org.rsmod.api.death.PlayerDeathCleanupHook
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.api.death.TestLootSource
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.weapons.WeaponMap
import org.rsmod.content.minigames.fracturedarchive.raid.TfaCameraHandler
import org.rsmod.content.minigames.fracturedarchive.raid.TfaCoords
import org.rsmod.content.minigames.fracturedarchive.raid.TfaRaids
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.module.PluginModule

class FracturedArchiveModule : PluginModule() {
    override fun bind() {
        addSetBinding<WeaponMap>(FracturedArchiveWeapons::class.java)
        addSetBinding<PlayerDeathHook>(TfaSafeDeath::class.java)
        addSetBinding<PlayerRespawnHook>(TfaRespawnHook::class.java)
        addSetBinding<PlayerDeathCleanupHook>(TfaDeathCleanupHook::class.java)
        addSetBinding<TestLootSource>(TfaTestLoot::class.java)
    }
}

/**
 * A death in the raid keeps everything. (Live keeps the dead in the room to watch and takes items
 * only when the party wipes; until spectating is ported, the dead go back to the lobby.)
 */
internal class TfaSafeDeath @Inject constructor(private val instances: InstanceManager) : PlayerDeathHook {
    override val priority: Int = 10

    override fun handleDeath(context: PlayerDeathContext): PlayerDeathHandling? {
        if (!context.inInstance || instances.sessionForPlayer(context.player)?.key != TfaRaids.KEY) return null
        return PlayerDeathHandling(
            keepCount = Int.MAX_VALUE,
            dropReceiver = null,
            dropDuration = 0,
            revealDelay = 0,
            supplyPile = false,
            untradeableHandling = UntradeableHandling.KEEP,
        )
    }
}

/**
 * On death inside a room, cleans up camera and notifies room exit.
 * In a party: the room remains active for surviving members.
 * In solo: roomPlayers becomes empty, safely deactivating the room.
 */
internal class TfaDeathCleanupHook @Inject constructor(private val raids: TfaRaids) : PlayerDeathCleanupHook {
    override fun cleanup(player: Player) {
        val raid = raids.raidFor(player) ?: return
        val room = raid.rooms[raid.roomKeyOf(player)]
        room?.onPlayerLeave(player)
        TfaCameraHandler.restore(player)
    }
}

/** The dead wake in the lobby, in front of the Archive Door. */
internal class TfaRespawnHook @Inject constructor(private val instances: InstanceManager) : PlayerRespawnHook {
    override fun respawnCoords(player: Player): CoordGrid? {
        if (instances.sessionForPlayer(player)?.key != TfaRaids.KEY) return null
        return TfaCoords.WIPE_RETURN
    }
}
