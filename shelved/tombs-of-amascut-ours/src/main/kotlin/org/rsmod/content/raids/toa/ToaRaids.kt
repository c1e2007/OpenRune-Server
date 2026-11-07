package org.rsmod.content.raids.toa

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
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.queue.WorldQueueList
import org.rsmod.game.region.Region
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

/**
 * One raid member's state. Everyone starts on 5,000 reward points (Wiki), taken off again for the
 * loot; room points count once the room is completed.
 */
internal class ToaMember {
    var roomKey: String? = null
    var deaths = 0
    var points = ToaRaid.START_POINTS
    var roomPoints = 0
    var damageDone = 0
    var ghost = false
    var canClaimSupplies = false
}

/**
 * A raid in progress: the party, its private copy of the tombs, the room the party is in, team
 * deaths, the HUD and points. Rooms are built when the party enters them and torn down when the
 * party moves on.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause) `RaidState.TombsOfAmascut.js`.
 */
internal class ToaRaid(
    val session: InstanceSession,
    var leader: Player,
    val party: Boolean,
    val settings: InvocationSettings,
    val region: Region,
) {
    val leaderName: String
        get() = leader.displayName.ifBlank { leader.username }

    val rooms = LinkedHashMap<String, ToaRoom>()

    /** The room the party has reached (the leader's choice); members may still be catching up. */
    var roomKey: String? = null

    private val members = HashMap<Long, ToaMember>()

    val pathLevels = IntArray(4)
    var pathLevelsSeeded = false
    val pathsCompleted = ArrayList<String>()
    var pathKey: String? = null

    /** The raid's clock: from choosing the first path. */
    var startCycle = 0
    var totalTicks = -1
    val results = ArrayList<Pair<String, Int>>()

    var teamDeaths = 0
    var totalDeaths = 0
    val permittedTeamDeaths: Int = settings.permittedTeamDeaths()
    val timeLimitMinutes: Int = settings.timeLimitMinutes()

    /** The party size when the raid began (scaling uses the original party). */
    var partySize = 1
    var over = false

    val raidLevel: Int
        get() = settings.raidLevel

    fun member(player: Player): ToaMember = members.getOrPut(player.uuid ?: -1) { ToaMember() }

    fun forget(player: Player) {
        player.uuid?.let { members.remove(it) }
    }

    fun isLeader(player: Player): Boolean = leader == player

    fun roomKeyOf(player: Player): String? = member(player).roomKey

    fun roomFor(player: Player): ToaRoom? = roomKeyOf(player)?.let { rooms[it] }

    val room: ToaRoom?
        get() = roomKey?.let { rooms[it] }

    fun toInstance(static: CoordGrid): CoordGrid = ToaLayout.toInstance(region, static)

    fun toStatic(coords: CoordGrid): CoordGrid = ToaLayout.toStatic(region, coords)

    fun completePath(key: String) {
        if (key !in pathsCompleted) pathsCompleted += key
        pathKey = null
    }

    /** Room points for the room the player is in (Wiki: capped at 20,000; the Wardens 60,000). */
    fun addPoints(player: Player, amount: Int) {
        val member = member(player)
        val cap = if (member.roomKey?.startsWith("WARDENS") == true) WARDENS_ROOM_POINTS_CAP else ROOM_POINTS_CAP
        member.roomPoints = minOf(cap, member.roomPoints + amount)
    }

    /** The points the loot is rolled with: the total less the 5,000 everyone starts with. */
    fun lootPoints(player: Player): Int = maxOf(0, member(player).points - START_POINTS)

    companion object {
        const val START_POINTS = 5000
        const val TOTAL_POINTS_CAP = 64000
        const val ROOM_POINTS_CAP = 20000
        const val WARDENS_ROOM_POINTS_CAP = 60000
        const val MVP_POINTS_PER_PLAYER = 300
    }
}

/** Every raid, its instance and its tick. */
@Singleton
internal class ToaRaids
@Inject
constructor(
    private val manager: InstanceManager,
    private val clock: MapClock,
    private val regions: RegionRegistry,
    private val players: PlayerList,
    private val worldQueues: WorldQueueList,
    private val collision: CollisionFlagMap,
) {
    private val active = HashMap<InstanceId, ToaRaid>()
    private var ticking = false

    /** Builds the Nexus as a raid is created, before anyone is moved in; set by [ToaScript]. */
    var onCreated: ((ToaRaid) -> Unit)? = null

    /** Runs every raid's rooms each tick; set by [ToaScript]. */
    var onTick: ((ToaRaid) -> Unit)? = null

    val raids: Collection<ToaRaid>
        get() = active.values

    fun raidFor(player: Player): ToaRaid? = sessionFor(player)?.let { active[it.id] }

    fun raidFor(npc: Npc): ToaRaid? = manager.instanceForNpc(npc)?.let { active[it] }

    fun sessionFor(player: Player): InstanceSession? = manager.sessionForPlayer(player)?.takeIf { it.key == KEY }

    /** Everyone inside [raid]. */
    fun members(raid: ToaRaid): List<Player> = players.filter { it.uuid != null && it.uuid in raid.session.occupants }

    fun attachNpc(raid: ToaRaid, npc: Npc) = manager.attachNpc(raid.session.id, npc)

    /** Starts a raid for [player]: solo, or a party others join by the leader's name. */
    suspend fun ProtectedAccess.begin(party: Boolean, settings: InvocationSettings): ToaRaid? {
        if (manager.sessionForPlayer(player) != null) {
            mes("You are already inside an instance.")
            return null
        }
        val access = if (party) InstanceAccess.Friends else InstanceAccess.Private
        return when (val result = manager.create(player, KEY, spec(party), access, clock.cycle)) {
            is InstanceManager.Result.Failed -> {
                mes(result.reason)
                null
            }
            is InstanceManager.Result.Created -> {
                active.keys.removeIf { manager.sessionForId(it) == null }
                val nexus = manager.resolveCoord(result.session, ToaCoords.NEXUS_SPAWN)
                val region = nexus?.let { regions[it] }
                if (region == null) {
                    mes("The tombs couldn't be prepared. Try again.")
                    return null
                }
                val raid = ToaRaid(result.session, player, party, settings.copy(), region)
                active[result.session.id] = raid
                onCreated?.invoke(raid)
                startTicking()
                enter(result.session, result.enter)
                raid
            }
            is InstanceManager.Result.Joined -> {
                enter(result.session, result.enter)
                active[result.session.id]
            }
        }
    }

    /** Joins the party raid led by [leaderName], while it's still in the Nexus. */
    suspend fun ProtectedAccess.join(leaderName: String): ToaRaid? {
        if (manager.sessionForPlayer(player) != null) {
            mes("You are already inside an instance.")
            return null
        }
        val session = manager.sessionForKeyAndMemberName(KEY, leaderName)
        val raid = session?.let { active[it.id] }
        if (session == null || raid == null) {
            mes("There is no raid in progress for '$leaderName'.")
            return null
        }
        if (!raid.party) {
            mes("${raid.leaderName} is raiding solo.")
            return null
        }
        if (raid.startCycle > 0) {
            mes("${raid.leaderName}'s party has already set off down a path.")
            return null
        }
        return when (val result = manager.join(player, session, clock.cycle)) {
            is InstanceManager.Result.Failed -> {
                mes(result.reason)
                null
            }
            is InstanceManager.Result.Joined -> {
                enter(session, result.enter)
                raid
            }
            is InstanceManager.Result.Created -> null
        }
    }

    /** Takes [player] out of the raid, back to the lobby. */
    suspend fun ProtectedAccess.leave(to: CoordGrid = ToaCoords.LOBBY_RETURN) {
        val session = sessionFor(player) ?: return
        withInstanceLeaveTransition(InstanceEnterTransition()) {
            manager.leave(player, session, clock.cycle)
            telejump(to, TeleportType.Exempt)
        }
    }

    /** Takes [player] out of the raid with no script running (a failed raid). */
    fun kick(player: Player, to: CoordGrid = ToaCoords.LOBBY_RETURN) {
        val session = sessionFor(player) ?: return
        manager.leave(player, session, clock.cycle)
        PathingEntityCommon.telejump(player, collision, to)
    }

    private suspend fun ProtectedAccess.enter(session: InstanceSession, enter: CoordGrid) {
        withInstanceEnterTransition(InstanceEnterTransition()) {
            telejump(enter, TeleportType.Exempt)
            manager.finalizeEntry(player, session, clock.cycle)
        }
    }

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
                raid.over = true
                for (room in raid.rooms.values) runCatching { room.destroy() }.onFailure { it.printStackTrace() }
                iterator.remove()
                continue
            }
            runCatching { onTick?.invoke(raid) }.onFailure { it.printStackTrace() }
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
                    template = ToaLayout.template(),
                    enterCoord = ToaLayout.regionLocal(ToaCoords.NEXUS_SPAWN),
                    exitCoord = ToaCoords.LOBBY_RETURN,
                ),
            settingsRowId = 0,
        )

    companion object {
        const val KEY = "tombs_of_amascut"
        const val MAX_PARTY = 8
    }
}
