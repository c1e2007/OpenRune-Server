package org.rsmod.content.raids.toa

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.SpotanimType
import net.rsprot.protocol.game.outgoing.sound.MidiSongV2
import org.rsmod.api.npc.hit.queueHit
import org.rsmod.api.player.hit.queueHit
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.output.soundSynth
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.statHeal
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.HitType
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.game.proj.ProjAnim
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.flag.CollisionFlag

/**
 * Ported from RSPSApp/tsps (BSD-2-Clause), built from rsprox captures of live.
 *
 * Base class for every Tombs of Amascut room: challenge lifecycle, NPC/object management,
 * combat strikes, projectiles, graphics, and timing.
 */
internal abstract class ToaRoom(val raid: ToaRaid, val deps: ToaDeps) {
    abstract val key: String
    abstract val name: String

    open val puzzle: Boolean = false
    open val bossName: String? = null
    open val pathKey: String? = null
    open val pathIndex: Int = -1

    open val spawnCoords: CoordGrid = CoordGrid.NULL
    open val challengeCoords: CoordGrid = CoordGrid.NULL
    open val osmumtenCoords: CoordGrid? = null
    open val music: Int = -1
    open val autoStart: Int? = null

    private var startScheduled = false
    var hudNpc: Npc? = null
        private set

    enum class Stage { Idle, Started, Completed }

    var stage = Stage.Idle
        private set

    var startCycle = 0
        private set

    var destroyed = false
        private set

    val isStarted: Boolean
        get() = stage == Stage.Started

    val isCompleted: Boolean
        get() = stage == Stage.Completed

    val now: Int
        get() = deps.mapClock.cycle

    val settings: InvocationSettings
        get() = raid.settings

    private val npcs = LinkedHashSet<Npc>()
    private val locs = ArrayList<LocInfo>()

    fun build() {
        onBuild()
    }

    protected open fun onBuild() {}
    protected open fun onStart() {}
    protected open fun onComplete() {}
    open fun tick() {}
    open fun tickPlayer(player: Player) {}
    open fun onStep(player: Player, from: CoordGrid, to: CoordGrid) {}
    open fun modifyHit(npc: Npc, hit: HitInfo) {}

    fun owns(npc: Npc): Boolean = npc in npcs

    fun pathLevel(): Int =
        if (pathIndex in 0..3) raid.pathLevels[pathIndex] else 0

    fun maxHit(base: Int): Int =
        (base * ToaScaling.damageFactor(raid.raidLevel, pathLevel())).toInt()

    fun start() {
        if (stage != Stage.Idle) return
        stage = Stage.Started
        startCycle = now
        if (raid.startCycle < 0) raid.startCycle = now
        for (player in roomPlayers()) {
            player.mes("Challenge started: $name.")
            if (music >= 0) player.client.write(MidiSongV2(music, 0, 0, 0, 0))
        }
        onStart()
    }

    fun complete() {
        if (stage != Stage.Started) return
        stage = Stage.Completed
        val duration = now - startCycle
        raid.results.add(key to duration)
        val total = raid.results.sumOf { it.second }
        val durStr = formatTime(duration)
        val totStr = formatTime(total)

        for (player in roomPlayers()) {
            player.mes("Challenge complete: $name. Duration: <col=ef1020>$durStr</col>. Total: <col=ef1020>$totStr</col>")
            player.statHeal("stat.hitpoints", 255, 100)
            if (puzzle) sound(JINGLE_PUZZLE_DONE)
        }
        closeBossHud()
        onComplete()
        if (pathKey != null && bossName != null) {
            raid.completePath(pathKey!!)
        }
    }

    /** The party wiped: the room goes back to waiting for the challenge to be begun again. */
    fun reset() {
        stage = Stage.Idle
        startScheduled = false
        closeBossHud()
        onReset()
    }

    protected open fun onReset() {}

    fun destroy() {
        if (destroyed) return
        destroyed = true
        closeBossHud()
        for (npc in npcs.toList()) despawn(npc)
        for (loc in locs.toList()) removeLoc(loc)
    }

    // ---------------------------------------------------------------- players

    fun roomPlayers(): List<Player> =
        deps.raids.members(raid).filter { raid.roomKeyOf(it) == key }

    open fun fighters(): List<Player> =
        roomPlayers().filter { it.hitpoints > 0 && isStarted }

    open fun onArrive(player: Player) {
        val ticks = autoStart ?: return
        if (startScheduled || isStarted || isCompleted) return
        startScheduled = true
        later(ticks) { start() }
    }

    // ---------------------------------------------------------------- timing

    fun later(ticks: Int, action: () -> Unit) {
        deps.worldQueues.add(maxOf(1, ticks)) {
            if (!destroyed) runCatching(action).onFailure { it.printStackTrace() }
        }
    }

    // ---------------------------------------------------------------- npcs & locs

    fun spawn(type: String, static: CoordGrid, scale: Boolean = true): Npc {
        val npc = Npc(type, raid.toInstance(static))
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        deps.raids.attachNpc(raid, npc)
        npc.noneMode()
        if (scale) {
            ToaScaling.apply(npc, raid.raidLevel, pathLevel(), raid.partySize)
        }
        npcs += npc
        return npc
    }

    fun despawn(npc: Npc?) {
        if (npc == null) return
        if (npcs.remove(npc) && npc.isSlotAssigned) {
            runCatching { deps.npcRepo.del(npc, Int.MAX_VALUE) }
        }
    }

    fun placeLoc(
        type: String,
        static: CoordGrid,
        shape: LocShape = LocShape.CentrepieceStraight,
        angle: LocAngle = LocAngle.West,
    ): LocInfo {
        @Suppress("DEPRECATION")
        val loc = deps.locRepo.add(raid.toInstance(static), type, Int.MAX_VALUE, angle, shape)
        locs += loc
        return loc
    }

    fun removeLoc(loc: LocInfo?) {
        if (loc == null) return
        if (locs.remove(loc)) {
            runCatching { deps.locRepo.del(loc, Int.MAX_VALUE) }
        }
    }

    fun replaceLoc(loc: LocInfo, type: String): LocInfo {
        removeLoc(loc)
        val static = raid.toStatic(loc.coords)
        return placeLoc(type, static, loc.shape, loc.angle)
    }

    fun locAnim(loc: LocInfo, seq: String) = deps.worldRepo.locAnim(loc, seq)

    /** Whether [static] is open floor in the raid's copy. */
    fun floorFree(static: CoordGrid): Boolean {
        val tile = raid.toInstance(static)
        if (!deps.collision.isZoneAllocated(tile.x, tile.z, tile.level)) return false
        return deps.collision[tile.x, tile.z, tile.level] and (CollisionFlag.BLOCK_WALK or CollisionFlag.LOC) == 0
    }

    fun spot(name: String): SpotanimType = SpotanimType(name.asRSCM(RSCMType.SPOTANIM))

    fun graphicAt(spotanim: String, static: CoordGrid, height: Int = 0, delay: Int = 0) =
        deps.worldRepo.spotanimMap(spot(spotanim), raid.toInstance(static), height, delay)

    fun projectile(
        source: Npc,
        target: Player,
        spotanim: String,
        delay: Int,
        end: Int,
        angle: Int,
        startHeight: Int = 0,
        endHeight: Int = 0,
    ) {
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

    fun projectileTo(
        source: Npc,
        static: CoordGrid,
        spotanim: String,
        delay: Int,
        end: Int,
        angle: Int,
        startHeight: Int = 0,
        endHeight: Int = 0,
    ) {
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

    fun sound(synth: Int) = roomPlayers().forEach { it.soundSynth(synth) }

    fun strike(
        npc: Npc,
        player: Player,
        type: HitType,
        baseMaxHit: Int,
        delay: Int,
        prayed: Double = 0.0,
        scale: Boolean = true,
    ) {
        val max = if (scale) maxHit(baseMaxHit) else baseMaxHit
        val damage = deps.random.of(0, max)
        var through = prayed
        if (settings.isActive(ToaInvocation.QuietPrayers)) {
            through += 0.10
        }
        val pen = (through.coerceIn(0.0, 1.0) * 100).toInt()
        player.queueHit(npc, maxOf(1, delay), type, damage, deps.playerHitModifier, penetration = pen)
    }

    fun damage(npc: Npc, player: Player, amount: Int, delay: Int = 1) {
        if (amount <= 0) return
        player.queueHit(npc, maxOf(1, delay), HitType.Typeless, amount, deps.playerHitModifier)
    }

    fun damageNpc(source: Npc, target: Npc, amount: Int) {
        if (amount <= 0) return
        target.queueHit(source, 1, HitType.Typeless, amount, deps.npcHitModifier)
    }

    fun openBossHud(npc: Npc) {
        hudNpc = npc
        updateBossHud()
    }

    fun updateBossHud() {
        val npc = hudNpc ?: return
        for (p in roomPlayers()) {
            deps.bossBar.onUpdate(p, npc, npc.hitpoints, npc.baseHitpointsLvl)
        }
    }

    fun closeBossHud() {
        val npc = hudNpc ?: return
        for (p in roomPlayers()) {
            deps.bossBar.onClose(p, npc)
        }
        hudNpc = null
    }

    class HitInfo(var damage: Int, val fromPlayer: Boolean, val type: HitType, val attacker: Player?)

    companion object {
        const val JINGLE_PUZZLE_DONE = 295

        fun formatTime(ticks: Int): String {
            val centis = ticks * 60
            val minutes = centis / 6000
            val seconds = (centis % 6000) / 100
            val hundredths = centis % 100
            return "%d:%02d.%02d".format(minutes, seconds, hundredths)
        }
    }
}
