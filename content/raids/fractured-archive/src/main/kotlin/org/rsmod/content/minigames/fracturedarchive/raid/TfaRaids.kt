package org.rsmod.content.minigames.fracturedarchive.raid

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.instances.InstanceAccess
import org.rsmod.api.instances.InstanceArea
import org.rsmod.api.instances.InstanceEnterTransition
import org.rsmod.api.instances.InstanceId
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.instances.InstanceSpec
import org.rsmod.api.instances.withInstanceEnterTransition
import org.rsmod.api.instances.withInstanceLeaveTransition
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.instances.RegionLocal
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.queue.WorldQueueList
import org.rsmod.map.CoordGrid

/**
 * One raid: its private copy of the Archive, the party in it and its rooms. Rooms are built the
 * first time the party reaches them and tick with the raid.
 */
internal class TfaRaid(val session: InstanceSession, val leaderName: String, val party: Boolean) {
    val rooms = LinkedHashMap<String, TfaRoom>()

    /** The party size when the raid began (rooms scale on it, at least two, as live does). */
    var partySize = 1

    /** The raid's clock, from the first challenge started. */
    var startCycle = -1

    /** Real map to instance: the copy keeps the squares together, so one offset converts them. */
    var dx = 0
    var dz = 0

    /** Bosses beaten past the Guardian (0-3), and the side taken through each Nexus section. */
    var section = 0
    val path = HashMap<Int, String>()

    /** Which room each member is in, by account uuid; everyone starts in the Guardian's. */
    private val roomOf = HashMap<Long, String>()

    fun roomKeyOf(player: Player): String = player.uuid?.let { roomOf[it] } ?: TfaRaids.GUARDIAN_KEY

    fun setRoom(player: Player, key: String) {
        player.uuid?.let { roomOf[it] = key }
    }

    fun toInstance(static: CoordGrid): CoordGrid = CoordGrid(static.x + dx, static.z + dz, static.level)

    fun toStatic(coords: CoordGrid): CoordGrid = CoordGrid(coords.x - dx, coords.z - dz, coords.level)
}

@Singleton
internal class TfaRaids
@Inject
constructor(
    private val manager: InstanceManager,
    private val clock: MapClock,
    private val players: PlayerList,
    private val worldQueues: WorldQueueList,
) {
    private val active = HashMap<InstanceId, TfaRaid>()

    /** Builds a new raid's first room; set by [TfaScript]. Runs before anyone is moved in. */
    var onCreated: ((TfaRaid) -> Unit)? = null
    var onEntered: ((TfaRaid, Player) -> Unit)? = null
    private var ticking = false

    val raids: Collection<TfaRaid>
        get() = active.values

    fun raidFor(player: Player): TfaRaid? = sessionFor(player)?.let { active[it.id] }

    fun raidFor(npc: Npc): TfaRaid? = manager.instanceForNpc(npc)?.let { active[it] }

    fun sessionFor(player: Player): InstanceSession? = manager.sessionForPlayer(player)?.takeIf { it.key == KEY }

    /** Everyone inside [raid]. */
    fun members(raid: TfaRaid): List<Player> = players.filter { it.uuid != null && it.uuid in raid.session.occupants }

    fun attachNpc(raid: TfaRaid, npc: Npc) = manager.attachNpc(raid.session.id, npc)

    /** Starts a raid for [player], solo or a party others join by the leader's name. */
    suspend fun ProtectedAccess.begin(party: Boolean) {
        if (manager.sessionForPlayer(player) != null) {
            mes("You are already inside an instance.")
            return
        }
        val access = if (party) InstanceAccess.Friends else InstanceAccess.Private
        when (val result = manager.create(player, KEY, spec(party), access, clock.cycle)) {
            is InstanceManager.Result.Failed -> mes(result.reason)
            is InstanceManager.Result.Created -> {
                active.keys.removeIf { manager.sessionForId(it) == null }
                val raid = TfaRaid(result.session, player.displayName.ifBlank { player.username }, party)
                active[result.session.id] = raid
                manager.resolveCoord(result.session, TfaCoords.RAID_ARRIVAL)?.let {
                    raid.dx = it.x - TfaCoords.RAID_ARRIVAL.x
                    raid.dz = it.z - TfaCoords.RAID_ARRIVAL.z
                }
                onCreated?.invoke(raid)
                startTicking()
                enter(result.session, result.enter)
                if (party) mes("Your party's raid has begun. Others can join it at the Archive Door with your name.")
            }
            is InstanceManager.Result.Joined -> enter(result.session, result.enter)
        }
    }

    /** Joins the party raid led by [leaderName]. */
    suspend fun ProtectedAccess.join(leaderName: String) {
        if (manager.sessionForPlayer(player) != null) {
            mes("You are already inside an instance.")
            return
        }
        val session = manager.sessionForKeyAndMemberName(KEY, leaderName)
        val raid = session?.let { active[it.id] }
        if (session == null || raid == null) {
            mes("There is no raid in progress for '$leaderName'.")
            return
        }
        if (!raid.party) {
            mes("${raid.leaderName} is raiding alone.")
            return
        }
        if (raid.rooms.values.any { it.isStarted || it.isCompleted }) {
            mes("${raid.leaderName}'s party has already begun the challenge.")
            return
        }
        when (val result = manager.join(player, session, clock.cycle)) {
            is InstanceManager.Result.Failed -> mes(result.reason)
            is InstanceManager.Result.Joined -> {
                enter(session, result.enter)
                mes("You join ${raid.leaderName}'s party.")
            }
            is InstanceManager.Result.Created -> Unit
        }
    }

    /** Leaves the raid by its exit, back to the lobby. */
    suspend fun ProtectedAccess.leave(to: CoordGrid = TfaCoords.LEAVE) {
        val session = sessionFor(player) ?: return
        val raid = active[session.id]
        if (raid != null) {
            raid.rooms[raid.roomKeyOf(player)]?.onPlayerLeave(player)
        }
        TfaCameraHandler.restore(player)
        withInstanceLeaveTransition(InstanceEnterTransition()) {
            manager.leave(player, session, clock.cycle)
            telejump(to, TeleportType.Exempt)
        }
    }

    private suspend fun ProtectedAccess.enter(session: InstanceSession, enter: CoordGrid) {
        withInstanceEnterTransition(InstanceEnterTransition()) {
            telejump(enter, TeleportType.Exempt)
            manager.finalizeEntry(player, session, clock.cycle)
        }
        val raid = active[session.id]
        if (raid != null) {
            onEntered?.invoke(raid, player)
        }
    }

    /** The rooms run every tick while any raid is open. */
    private fun startTicking() {
        if (ticking) return
        ticking = true
        worldQueues.add(1) { tick() }
    }

    private fun tick() {
        val iterator = active.values.iterator()
        while (iterator.hasNext()) {
            val raid = iterator.next()
            if (manager.sessionForId(raid.session.id) == null) {
                raid.rooms.values.forEach { room -> runCatching { room.destroy() }.onFailure { it.printStackTrace() } }
                iterator.remove()
                continue
            }
            for (room in raid.rooms.values.toList()) {
                val roomActive = room.lifecycle as? RoomLifecycle.Active ?: continue
                runCatching {
                    roomActive.activeTick++
                    room.tick(roomActive)
                }.onFailure { it.printStackTrace() }
            }
        }
        if (active.isEmpty()) {
            ticking = false
            return
        }
        worldQueues.add(1) { tick() }
    }

    private fun spec(party: Boolean): InstanceSpec =
        InstanceSpec(
            fee = 0,
            maxPlayers = if (party) MAX_PARTY else 1,
            reclaimTicks = 0,
            graceTicks = 0,
            destroyWhenEmpty = true,
            area =
                InstanceArea.template(
                    template = TfaLayout.template(),
                    enterCoord = regionLocal(TfaCoords.RAID_ARRIVAL),
                    exitCoord = TfaCoords.LEAVE,
                ),
            settingsRowId = 0,
        )

    private fun regionLocal(static: CoordGrid): RegionLocal =
        RegionLocal(level = static.level, regionZoneX = static.mx, regionZoneZ = static.mz, localX = static.lx, localZ = static.lz)

    companion object {
        const val GUARDIAN_KEY = "GUARDIAN"
        const val KEY = "fractured_archive"

        /** Up to eight (Wiki); the HUD and the party screens have eight slots. */
        const val MAX_PARTY = 8
    }
}
