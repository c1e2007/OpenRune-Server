package org.rsmod.content.minigames.fracturedarchive.raid

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.SpotanimType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import net.rsprot.protocol.game.outgoing.sound.MidiSongV2
import org.rsmod.api.bosses.runtime.BossExtensionRegistry
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.npc.hit.modifier.NpcHitModifier
import org.rsmod.api.npc.hit.queueHit
import org.rsmod.api.player.hit.modifier.PlayerHitModifier
import org.rsmod.api.player.hit.queueHit
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.output.soundSynth
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.statHeal
import org.rsmod.api.random.GameRandom
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.HitType
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.game.proj.ProjAnim
import org.rsmod.game.queue.WorldQueueList
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

/** What the rooms need from the engine. */
@Singleton
internal class TfaDeps
@Inject
constructor(
    val raids: TfaRaids,
    val npcRepo: NpcRepository,
    val locRepo: LocRepository,
    val worldRepo: WorldRepository,
    val worldQueues: WorldQueueList,
    val mapClock: MapClock,
    val collision: CollisionFlagMap,
    val random: GameRandom,
    val playerHitModifier: PlayerHitModifier,
    val npcHitModifier: NpcHitModifier,
    val bossBar: BossHpBarScript,
    val extensionRegistry: BossExtensionRegistry,
)

/**
 * A room of the raid: its challenge, NPCs and locs. Rooms work in the real map's coordinates
 * ([TfaRaid.toInstance] places them in the raid's copy) and are driven by [tick], every tick.
 */
/**
 * Room lifecycle state enforcing dormancy contract at compile time:
 * a dormant room has no NPCs, no locs, and cannot be ticked.
 */
sealed class RoomLifecycle {
    data object Dormant : RoomLifecycle()
    class Active internal constructor(var activeTick: Int = 0) : RoomLifecycle()
    data object Completed : RoomLifecycle()
}

internal abstract class TfaRoom(val raid: TfaRaid, val deps: TfaDeps) {
    var lifecycle: RoomLifecycle = RoomLifecycle.Dormant
        private set
    abstract val key: String
    abstract val name: String

    /** Captured: only the Archive Guardian says "Challenge started". */
    open val announce: Boolean = false

    /** The room's music (midi id), from the captures. */
    open val music: Int = -1

    /** Where the party arrives (real map). */
    open val arrival: CoordGrid? = null

    /** The Archive transporter's landing tile in the arena: using it puts you in and starts the fight. */
    open val transporter: CoordGrid? = null

    /** A boss room starts this many ticks after the first arrival (null: it waits to be started). */
    open val autoStart: Int? = null

    /** Where the Alliance Navigator appears once the boss falls (null: no Navigator). */
    open val navigator: CoordGrid? = null

    /** The Nexus section this room's boss belongs to (0: none). */
    open val section: Int = 0
    open val bossNpc: Npc? get() = null

    private var startScheduled = false
    var navigatorNpc: Npc? = null
        private set

    private enum class Stage { Idle, Started, Completed }

    private var stage = Stage.Idle
    private var startCycle = 0
    var destroyed = false
        private set

    /** The party size the room scaled for: at least two (Wiki). */
    var size = 2
        private set

    private val npcs = LinkedHashSet<Npc>()
    private val locs = ArrayList<LocInfo>()

    val isStarted: Boolean
        get() = stage == Stage.Started

    val isCompleted: Boolean
        get() = stage == Stage.Completed

    val now: Int
        get() = deps.mapClock.cycle

    fun build() {
        size = maxOf(2, raid.partySize)
        onBuild()
    }

    protected open fun onBuild() {}

    protected open fun onStart() {}

    protected open fun onComplete() {}

    /** Subclasses clean up custom room hazards (mushrooms, vines, oil, etc.). */
    protected open fun clearHazards() {}

    /** Rebuilds initial room contents on reset. Defaults to [onBuild]. */
    protected open fun onReset() {
        onBuild()
    }

    protected open fun onDeactivate() {}

    /**
     * Deterministically resets the room: clears hazards, closes health bars, restores camera,
     * despawns Navigator, cancels pending exact moves, despawns NPCs, removes locs, resets stage,
     * and calls [onReset] to rebuild fresh contents.
     */
    fun closeBossBar(player: Player) {
        val b = bossNpc ?: return
        deps.bossBar.onClose(player, b)
    }

    fun closeBossBars() {
        val b = bossNpc ?: return
        for (player in roomPlayers()) {
            deps.bossBar.onClose(player, b)
        }
    }

    fun reset() {
        clearHazards()
        closeBossBars()
        for (player in roomPlayers()) {
            TfaCameraHandler.restore(player)
        }
        navigatorNpc?.let {
            despawn(it)
            navigatorNpc = null
        }
        for (npc in npcs.toList()) {
            npc.pendingExactMove = null
            despawn(npc)
        }
        for (loc in locs.toList()) {
            removeLoc(loc)
        }
        stage = Stage.Idle
        startScheduled = false
        startCycle = 0
        onReset()
    }

    /**
     * Called when a player enters the room. Activates if dormant and deterministically
     * resets state if not completed.
     */
    open fun onPlayerEnter(player: Player) {
        if (isCompleted) {
            onArrive(player)
            return
        }
        val wasDormant = lifecycle is RoomLifecycle.Dormant
        if (wasDormant) {
            size = maxOf(2, raid.partySize)
            lifecycle = RoomLifecycle.Active()
            reset()
        }
        onArrive(player)
    }

    /**
     * Called when a player leaves the room. If no players remain and the room is not completed,
     * deactivates the room and tears down its contents.
     */
    open fun onPlayerLeave(player: Player) {
        closeBossBar(player)
        TfaCameraHandler.restore(player)
        if (isCompleted) return
        if (roomPlayers().none { it != player }) {
            deactivate()
        }
    }

    /**
     * Deactivates the room, returning it to dormant state and tearing down its contents.
     */
    fun deactivate() {
        if (lifecycle is RoomLifecycle.Active) {
            clearHazards()
            for (player in roomPlayers()) {
                closeBossBar(player)
                TfaCameraHandler.restore(player)
            }
            navigatorNpc?.let {
                despawn(it)
                navigatorNpc = null
            }
            for (npc in npcs.toList()) {
                npc.pendingExactMove = null
                despawn(npc)
            }
            for (loc in locs.toList()) {
                removeLoc(loc)
            }
            stage = Stage.Idle
            startScheduled = false
            onDeactivate()
            lifecycle = RoomLifecycle.Dormant
        }
    }

    open fun tick(token: RoomLifecycle.Active) {}

    /** Whether [npc] is one of this room's. */
    fun owns(npc: Npc): Boolean = npc in npcs

    /** A player's hit on one of the room's NPCs, before it lands. */
    open fun modifyHit(npc: Npc, hit: HitInfo) {}

    // ---------------------------------------------------------------- the challenge

    fun start() {
        if (stage != Stage.Idle) return
        stage = Stage.Started
        startCycle = now
        size = maxOf(2, deps.raids.members(raid).size)
        if (raid.startCycle < 0) raid.startCycle = now
        for (player in roomPlayers()) {
            if (announce) player.mes("Challenge started: $name.")
            if (music >= 0) player.client.write(MidiSongV2(music, 0, 0, 0, 0))
        }
        onStart()
    }

    /** The challenge is won: everyone hears how long it took and is put back to full health. */
    fun complete() {
        if (stage != Stage.Started) return
        stage = Stage.Completed
        lifecycle = RoomLifecycle.Completed
        val duration = formatTime(now - startCycle)
        val total = formatTime(now - raid.startCycle)
        for (player in roomPlayers()) {
            player.mes("Challenge complete: $name. Duration: <col=ef1020>$duration</col>. Total: <col=ef1020>$total</col>")
            player.statHeal("stat.hitpoints", HEAL_ALL, 100)
            closeBossBar(player)
            TfaCameraHandler.restore(player)
        }
        if (section > 0) raid.section = maxOf(raid.section, section)
        navigator?.let { tile -> later(NAVIGATOR_DELAY) { navigatorNpc = spawn(NAVIGATOR, tile) } }
        onComplete()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        lifecycle = RoomLifecycle.Dormant
        clearHazards()
        closeBossBars()
        for (player in roomPlayers()) {
            TfaCameraHandler.restore(player)
        }
        for (npc in npcs.toList()) {
            npc.pendingExactMove = null
            despawn(npc)
        }
        for (loc in locs.toList()) removeLoc(loc)
    }

    // ---------------------------------------------------------------- players

    /** Party members in the raid, alive. */
    fun roomPlayers(): List<Player> = deps.raids.members(raid).filter { raid.roomKeyOf(it) == key }

    /** A player reached the room: a boss room with [autoStart] starts that long after the first. */
    open fun onArrive(player: Player) {
        val ticks = autoStart ?: return
        if (startScheduled || isStarted || isCompleted) return
        startScheduled = true
        later(ticks) { start() }
    }

    fun fighters(): List<Player> = roomPlayers().filter { it.hitpoints > 0 && isStarted }

    /** A value from a captured per-party-size table; past the largest size it grows by the last step. */
    fun scaled(table: Map<Int, Int>): Int {
        val sizes = table.keys.sorted()
        val wanted = maxOf(sizes.first(), size)
        table[wanted]?.let { return it }
        val last = sizes.last()
        val step = table.getValue(last) - table.getValue(sizes[sizes.size - 2])
        return table.getValue(last) + step * (wanted - last)
    }

    // ---------------------------------------------------------------- timing

    /** Runs [action] [ticks] ticks from now, unless the room has gone. */
    fun later(ticks: Int, action: () -> Unit) {
        deps.worldQueues.add(maxOf(1, ticks)) {
            // A room's mistake must never stop the server: it's logged and the raid carries on.
            if (!destroyed) runCatching(action).onFailure { it.printStackTrace() }
        }
    }

    // ---------------------------------------------------------------- npcs and locs

    fun spawn(type: String, static: CoordGrid): Npc {
        val npc = Npc(type, raid.toInstance(static))
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        deps.raids.attachNpc(raid, npc)
        npc.noneMode()
        npcs += npc
        return npc
    }

    fun despawn(npc: Npc) {
        // The instance may have removed it already (the raid ending).
        if (npcs.remove(npc) && npc.isSlotAssigned) runCatching { deps.npcRepo.del(npc, Int.MAX_VALUE) }
    }

    fun placeLoc(type: String, static: CoordGrid, shape: LocShape = LocShape.CentrepieceStraight, angle: LocAngle = LocAngle.West): LocInfo {
        @Suppress("DEPRECATION")
        val loc = deps.locRepo.add(raid.toInstance(static), type, Int.MAX_VALUE, angle, shape)
        locs += loc
        return loc
    }

    fun removeLoc(loc: LocInfo) {
        if (locs.remove(loc)) runCatching { deps.locRepo.del(loc, Int.MAX_VALUE) }
    }

    /** Swaps a placed loc for another on the same tile. */
    fun replaceLoc(loc: LocInfo, type: String): LocInfo {
        removeLoc(loc)
        val static = raid.toStatic(loc.coords)
        return placeLoc(type, static, loc.shape, loc.angle)
    }

    fun locAnim(loc: LocInfo, seq: String) = deps.worldRepo.locAnim(loc, seq)

    /** Sets [npc]'s maximum and current hitpoints. */
    fun setHitpoints(npc: Npc, hitpoints: Int) {
        npc.baseHitpointsLvl = hitpoints
        npc.hitpoints = hitpoints
    }

    /** Whether [static] is open floor in the raid's copy. */
    fun floorFree(static: CoordGrid): Boolean {
        val tile = raid.toInstance(static)
        if (!deps.collision.isZoneAllocated(tile.x, tile.z, tile.level)) return false
        return deps.collision[tile.x, tile.z, tile.level] and (CollisionFlag.BLOCK_WALK or CollisionFlag.LOC) == 0
    }

    // ---------------------------------------------------------------- effects

    fun spot(name: String): SpotanimType = SpotanimType(name.asRSCM(RSCMType.SPOTANIM))

    /** A graphic on a real-map tile. */
    fun graphicAt(spotanim: String, static: CoordGrid, height: Int = 0, delay: Int = 0) =
        deps.worldRepo.spotanimMap(spot(spotanim), raid.toInstance(static), height, delay)

    /** A projectile from [source] onto [target], with live's timings (client cycles). */
    fun projectile(source: Npc, target: Player, spotanim: String, delay: Int, end: Int, angle: Int, startHeight: Int = 0, endHeight: Int = 0) {
        val proj =
            ProjAnim(
                spotanim = spot(spotanim).id,
                startHeight = startHeight,
                endHeight = endHeight,
                startTime = delay,
                endTime = end,
                angle = angle,
                progress = 0,
                sourceIndex = source.slotId + 1,
                targetIndex = -(target.slotId + 1),
                startCoord = source.coords,
                endCoord = target.coords,
            )
        deps.worldRepo.projAnim(proj)
    }

    /** A projectile from [source] onto a real-map tile. */
    fun projectileTo(source: Npc, static: CoordGrid, spotanim: String, delay: Int, end: Int, angle: Int, startHeight: Int, endHeight: Int) {
        val proj =
            ProjAnim(
                spotanim = spot(spotanim).id,
                startHeight = startHeight,
                endHeight = endHeight,
                startTime = delay,
                endTime = end,
                angle = angle,
                progress = 0,
                sourceIndex = source.slotId + 1,
                targetIndex = 0,
                startCoord = source.coords,
                endCoord = raid.toInstance(static),
            )
        deps.worldRepo.projAnim(proj)
    }

    /** A sound by synth id for everyone in the raid. */
    fun sound(synth: Int) = roomPlayers().forEach { it.soundSynth(synth) }

    // ---------------------------------------------------------------- damage

    /** Whether [player] prays against [type]. */
    fun protects(player: Player, type: HitType): Boolean =
        when (type) {
            HitType.Melee -> player.vars["varbit.prayer_protectfrommelee"] > 0
            HitType.Ranged -> player.vars["varbit.prayer_protectfrommissiles"] > 0
            HitType.Magic -> player.vars["varbit.prayer_protectfrommagic"] > 0
            else -> false
        }

    /**
     * An attack in one style landing [delay] ticks from now, up to [maxHit]. The matching
     * protection prayer lets [prayed] of it through.
     */
    fun strike(npc: Npc, player: Player, type: HitType, maxHit: Int, delay: Int, prayed: Double, accurate: Boolean = true) {
        val damage = if (accurate) deps.random.of(0, maxHit) else 0
        // The standard modifier takes off what prayer blocks; penetration lets [prayed] through.
        player.queueHit(npc, maxOf(1, delay), type, damage, deps.playerHitModifier, penetration = (prayed * 100).toInt())
    }

    /** Damage with no style (prayer doesn't touch it). */
    fun damage(npc: Npc, player: Player, amount: Int, delay: Int = 1) {
        if (amount <= 0) return
        // The engine queues hits at least a tick ahead.
        player.queueHit(npc, maxOf(1, delay), HitType.Typeless, amount, deps.playerHitModifier)
    }

    /** Damage on one of the room's NPCs, shown as a hitsplat. */
    fun damageNpc(source: Npc, target: Npc, amount: Int) {
        if (amount <= 0) return
        target.queueHit(source, 1, HitType.Typeless, amount, deps.npcHitModifier)
    }

    /** A hit on a room NPC, as its modify hook sees it: change [damage] to change the hit. */
    class HitInfo(var damage: Int, val fromPlayer: Boolean, val type: HitType, val attacker: Player?)

    companion object {
        private const val HEAL_ALL = 255
        private const val NAVIGATOR_DELAY = 3
        const val NAVIGATOR = "npc.tfa_room_navigator"
    }

    private fun formatTime(ticks: Int): String {
        val centis = ticks * 60
        val minutes = centis / 6000
        val seconds = (centis % 6000) / 100
        val hundredths = centis % 100
        return "%d:%02d.%02d".format(minutes, seconds, hundredths)
    }
}
