package org.rsmod.content.raids.toa

import jakarta.inject.Inject
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.player.output.mes
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.module.PluginModule

class ToaModule : PluginModule() {
    override fun bind() {
        addSetBinding<PlayerDeathHook>(ToaSafeDeath::class.java)
        addSetBinding<PlayerRespawnHook>(ToaRespawnHook::class.java)
    }
}

/** Deaths in the tombs are safe: nothing is dropped (Wiki). */
internal class ToaSafeDeath @Inject constructor(private val raids: ToaRaids) : PlayerDeathHook {
    override val priority: Int = 10

    override fun handleDeath(context: PlayerDeathContext): PlayerDeathHandling? {
        if (!context.inInstance || raids.raidFor(context.player) == null) return null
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
 * The dead stay in the raid: back at the room's spawn, and while its challenge runs a ghost that
 * can't rejoin it until the party completes or fails it (OSRS). The death costs a fifth of your
 * points (at least 1,000).
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause) `RaidState.TombsOfAmascut.js` (onPlayerDied).
 */
internal class ToaRespawnHook @Inject constructor(private val raids: ToaRaids) : PlayerRespawnHook {
    override fun respawnCoords(player: Player): CoordGrid? {
        val raid = raids.raidFor(player) ?: return null
        val member = raid.member(player)
        raid.totalDeaths++
        member.deaths++
        member.points = maxOf(0, member.points - maxOf(1000, member.points / 5))
        player.mes("You have died. Total deaths: <col=ff0000>${raid.totalDeaths}</col>.")
        for (other in raids.members(raid)) {
            if (other != player) other.mes("<col=ff0000>${player.displayName.ifBlank { player.username }}</col> has died. Total deaths: <col=ff0000>${raid.totalDeaths}</col>.")
        }
        val room = raid.roomFor(player) as? ToaDefRoom ?: return raid.toInstance(ToaCoords.NEXUS_SPAWN)
        return when {
            room.key == "MAIN_HALL" || !room.isCompleted -> {
                if (room.key != "MAIN_HALL" && room.isStarted) {
                    member.ghost = true
                    player.mes("You will respawn when your party completes or fails the challenge.")
                }
                raid.toInstance(room.def.spawn)
            }
            else -> raid.toInstance(room.def.challenge ?: room.def.spawn)
        }
    }
}
