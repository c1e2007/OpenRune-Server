package org.rsmod.content.bosses.custombosses

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.SpotanimType
import jakarta.inject.Inject
import org.rsmod.api.bosses.dsl.*
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.BossPluginScript
import org.rsmod.api.combat.commons.player.finishNpcHit
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onNpcQueue
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.npc.NpcStateEvents
import org.rsmod.game.hit.HitType
import org.rsmod.game.map.collision.isWalkBlocked
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

/** What the fight knows ahead of time, for the admin bot. A player reads the same things off the screen. */
internal object CloudTitanIntel {
    /** Enraged, strikes come too often to dodge early: step off in the last tick, and fight in between. */
    @JvmField var enraged = false
    /** The tick the next lightning lands: until then, Protect from Magic. */
    @JvmField var lightningLandsAt = 0
    private val danger = HashMap<CoordGrid, IntRange>()

    fun mark(tile: CoordGrid, from: Int, until: Int) {
        val old = danger[tile]
        danger[tile] = if (old == null || old.last < from) from..until else minOf(old.first, from)..maxOf(old.last, until)
    }

    /** Whether [tile] is hit at any point from [now] to [now] + [within]. */
    fun dangerous(tile: CoordGrid, now: Int, within: Int): Boolean {
        val range = danger[tile] ?: return false
        return range.first <= now + within && range.last >= now
    }

    fun forget(before: Int) {
        danger.values.removeIf { it.last < before }
    }
}

/**
 * The Cloud Titan, in his lair under Tempestus. Look and stats are in `custom-bosses/cloud_titan_human.toml`; the fight is here.
 * A melee fight, with one thing to read and one thing to dodge:
 *
 * - **Mace:** his main attack. Protect from Melee.
 * - **Lightning:** his left hand goes up, and a moment later lightning strikes you. Prayer is checked when it lands, so there's
 *   time to swap to Protect from Magic and back. It never misses, and the right prayer stops it completely.
 * - **Skyfall (special):** he calls the storm down. Waves of white 3x3 shadows appear under you, and lightning rises from them a
 *   moment later, wave after wave. Prayer does nothing: keep moving.
 * - **Enraged, at 25%:** no more left-hand lightning or storm. The mace comes faster and harder, and part of each hit gets through
 *   Protect from Melee, while lightning strikes the tile you're on every tick, 2 ticks after its tell. Keep moving around him.
 *
 * He never dies on screen: he kneels and fades away, and comes back at the centre of the room, where he can't move from.
 */
class CloudTitanFight @Inject constructor(deps: BossDeps, private val npcDeath: NpcDeath) : BossPluginScript(deps) {

    private var enraged = false
    /** When the animation he's playing ends, so he doesn't drop into the kneel halfway through a swing. */
    private var animEndsAt = 0

    override fun ScriptContext.startup() {
        BossCombat.register(this, spec, deps)
        deps.extensionRegistry.register(LIGHTNING) { _, npc, target, _ -> lightning(npc, target) }
        deps.extensionRegistry.register(SKYFALL) { _, npc, _, _ -> skyfall(npc) }
        deps.extensionRegistry.register(ENRAGE_START) { _, _, _, _ -> enraged = true; CloudTitanIntel.enraged = true }
        deps.extensionRegistry.register(ENRAGE_STRIKE) { _, npc, _, _ -> enrageStrike(npc) }
        deps.extensionRegistry.register(SWING_MARK) { _, _, _, _ -> playing(SWING_TICKS) }

        val titan = ServerCacheManager.getNpc(TITAN.asRSCM(RSCMType.NPC)) ?: error("No $TITAN")
        onNpcQueue(titan, "queue.death") { fall() }
        // BossCombat's own respawn handling frees him; he must never leave the centre of the room.
        onEvent<NpcStateEvents.Respawn> {
            if (npc.type.id != titan.id) return@onEvent
            val risen = npc
            enraged = false
            CloudTitanIntel.enraged = false
            risen.resetTransmog()
            risen.movementLocked = true
            deps.worldQueues.add(1) { risen.movementLocked = true }
        }
    }

    private fun alive(npc: Npc): Boolean = npc.isSlotAssigned && npc.hitpoints > 0

    private fun roomPlayers(npc: Npc): List<Player> =
        deps.playerList.filter { it.coords.level == npc.coords.level && it.coords.chebyshevDistance(npc.spawnCoords) <= ROOM_RADIUS && it.hitpoints > 0 }

    private fun spot(name: String) = SpotanimType(name.asRSCM(RSCMType.SPOTANIM))

    private fun roll(range: IntRange) = range.first + deps.random.of(range.last - range.first + 1)

    // --- Lightning: the left hand is the tell ----------------------------------------------------

    private fun playing(ticks: Int) {
        animEndsAt = deps.mapClock.cycle + ticks
    }

    private fun lightning(npc: Npc, target: Player) {
        playing(LEFT_HAND_TICKS)
        CloudTitanIntel.lightningLandsAt = deps.mapClock.cycle + LIGHTNING_WINDUP
        deps.worldQueues.add(LIGHTNING_WINDUP) {
            if (!alive(npc) || !target.isSlotAssigned || target.hitpoints <= 0) return@add
            target.spotanim(LIGHTNING_SPOT)
            val blocked = target.vars[PROTECT_MAGIC] != 0
            val damage = if (blocked) 0 else roll(LIGHTNING_DAMAGE)
            target.finishNpcHit(npc, 1, HitType.Typeless, damage, deps.playerHitModifier)
        }
    }

    // --- Skyfall: 3x3 shadows, wave after wave ------------------------------------------------------

    private fun skyfall(npc: Npc) {
        playing(CHANNEL_TICKS)
        for (wave in 0 until SKYFALL_WAVES) {
            deps.worldQueues.add(1 + wave * SKYFALL_GAP) {
                if (alive(npc) && !enraged) skyfallWave(npc)
            }
        }
    }

    private fun skyfallWave(npc: Npc) {
        val tiles = LinkedHashSet<CoordGrid>()
        val centres = roomPlayers(npc).map { it.coords }
        for (centre in centres) {
            for (dx in -1..1) {
                for (dz in -1..1) {
                    val tile = centre.translate(dx, dz)
                    if (!deps.collision.isWalkBlocked(tile)) tiles += tile
                }
            }
        }
        val now = deps.mapClock.cycle
        CloudTitanIntel.forget(now)
        val shadow = spot(SHADOW)
        val bolt = spot(BOLT)
        for (tile in tiles) {
            CloudTitanIntel.mark(tile, now + SKYFALL_WINDUP, now + SKYFALL_WINDUP)
            deps.worldRepo.spotanimMap(shadow, tile, height = tellLift(tile))
            // the lightning rises just as the tell fills
            deps.worldRepo.spotanimMap(bolt, tile, delay = SHADOW_CYCLES)
        }
        deps.worldQueues.add(SKYFALL_WINDUP) {
            if (!alive(npc)) return@add
            for (player in roomPlayers(npc)) {
                if (player.coords in tiles) {
                    player.finishNpcHit(npc, 1, HitType.Typeless, roll(SKYFALL_DAMAGE), deps.playerHitModifier)
                }
            }
        }
    }

    // --- Enraged: one tile, wherever you stand, every tick ----------------------------------------------

    private fun enrageStrike(npc: Npc) {
        if (!enraged || !alive(npc)) return
        val now = deps.mapClock.cycle
        CloudTitanIntel.forget(now)
        val shadow = spot(SHADOW)
        val bolt = spot(BOLT)
        for (player in roomPlayers(npc)) {
            val tile = player.coords
            CloudTitanIntel.mark(tile, now + ENRAGED_WINDUP, now + ENRAGED_WINDUP)
            deps.worldRepo.spotanimMap(shadow, tile, height = tellLift(tile))
            deps.worldRepo.spotanimMap(bolt, tile, delay = ENRAGED_WINDUP * CYCLES_PER_TICK)
            deps.worldQueues.add(ENRAGED_WINDUP) {
                if (alive(npc) && player.isSlotAssigned && player.hitpoints > 0 && player.coords == tile) {
                    player.finishNpcHit(npc, 1, HitType.Typeless, roll(ENRAGED_STRIKE_DAMAGE), deps.playerHitModifier)
                }
            }
        }
    }

    // --- The tell has to clear the room's floor ----------------------------------------------------------

    private fun radius(x: Int, z: Int) = kotlin.math.hypot((x - ROOM_X).toDouble(), (z - ROOM_Z).toDouble())

    /** The room's terrain at a tile corner: same numbers as its generator, room_gen.py. */
    private fun cornerHeight(x: Int, z: Int): Int {
        val r = radius(x, z)
        val height =
            when {
                r >= 7.3 -> OUTER_FLOOR.toDouble()
                r > 6.7 -> INNER_FLOOR + (OUTER_FLOOR - INNER_FLOOR) * (r - 6.7) / 0.6
                r >= 4.3 -> INNER_FLOOR.toDouble()
                r > 3.9 -> CIRCLE_FLOOR + (INNER_FLOOR - CIRCLE_FLOOR) * (r - 3.9) / 0.4
                else -> CIRCLE_FLOOR.toDouble()
            }
        return height.toInt() / 8 * 8
    }

    /**
     * Effects stand on the tile's average height, but the floor models are level. A tile crossing the circle's rim or the curb's slope
     * has floor above that average, which would cut the tell off, so the tell goes up by the difference.
     */
    private fun tellLift(tile: CoordGrid): Int {
        val corners = listOf(tile.x to tile.z, tile.x + 1 to tile.z, tile.x to tile.z + 1, tile.x + 1 to tile.z + 1)
        val ground = corners.sumOf { cornerHeight(it.first, it.second) } / 4
        val furthest = corners.maxOf { radius(it.first, it.second) }
        val floor =
            when {
                furthest >= 7.3 -> OUTER_FLOOR + 3
                furthest >= 4.0 -> INNER_FLOOR + 2
                else -> CIRCLE_FLOOR + 2
            }
        return maxOf(0, floor - ground) + TELL_CLEARANCE
    }

    // --- The end: he kneels and fades. No drops or kill until he has a drop table ---------------------------

    private suspend fun StandardNpcAccess.fall() {
        noneMode()
        hideAllOps()
        val left = animEndsAt - deps.mapClock.cycle
        if (left > 0) delay(left)
        val fading = npc
        for (stage in 1..FADE_STAGES) {
            val type = ServerCacheManager.getNpc("npc.titan_fade_$stage".asRSCM(RSCMType.NPC)) ?: continue
            deps.worldQueues.add(FADE_START + stage - 1) { if (fading.isSlotAssigned) fading.transmog(type, Int.MAX_VALUE) }
        }
        npcDeath.deathNoDrops(this)
    }

    // --- The fight --------------------------------------------------------------------------------

    override val spec =
        boss(TITAN) {
            stats(attackRate = 5)

            val swing =
                ability("mace_swing") {
                    faceTarget()
                    anim(MACE_SWING)
                    include(external(SWING_MARK))
                    hit {
                        damage(0..44).roll()
                        type(Melee)
                    }
                }

            val enragedSwing =
                ability("mace_swing_enraged") {
                    faceTarget()
                    anim(MACE_SWING)
                    include(external(SWING_MARK))
                    hit {
                        damage(ENRAGED_DAMAGE).roll()
                        type(Melee)
                        penetration(ENRAGED_PENETRATION)
                    }
                }

            val lightning =
                ability("lightning") {
                    faceTarget()
                    anim(LEFT_HAND)
                    include(external(LIGHTNING))
                }

            val skyfall =
                ability("skyfall") {
                    faceTarget()
                    anim(CHANNEL)
                    say("Stand in Judgment!")
                    include(external(SKYFALL))
                    wait(SKYFALL_WAVES * SKYFALL_GAP + SKYFALL_WINDUP)
                }

            val enrage =
                ability("enrage") {
                    say(ENRAGE_LINE)
                    include(external(ENRAGE_START))
                }

            phase("fight", lockMovement = true) {
                forceEveryAttacks(9, 11, skyfall)
                weightedSelectorRandom {
                    +random(swing, weight = 7, requires = WithinMeleeRange)
                    +random(lightning, weight = 3)
                }
            }

            phase("enraged", entryHp = ENRAGE_AT, lockMovement = true, attackRate = ENRAGED_RATE) {
                entry = enrage.name
                every(ENRAGED_GAP, external(ENRAGE_STRIKE))
                weightedSelectorRandom {
                    +random(enragedSwing, weight = 1, requires = WithinMeleeRange)
                }
            }
        }

    private companion object {
        private const val TITAN = "npc.custom_boss_cloud_titan_human"
        private const val PROTECT_MAGIC = "varbit.prayer_protectfrommagic"

        // Animations, all the game's own, on his human skeleton
        private const val MACE_SWING = "seq.human_inquisitors_mace_crush"
        private const val LEFT_HAND = "seq.human_cast_vicious_strike"
        private const val CHANNEL = "seq.human_eye_of_ayak_special"
        private const val CHANNEL_TICKS = 5


        // Effects
        private const val LIGHTNING_SPOT = "spotanim.fx_voidwaker_impact"
        private const val SHADOW = "spotanim.titan_shadow"
        private const val BOLT = "spotanim.tfa_dagonhai_saradomin_damage_lightning"

        // Extension handlers
        private const val LIGHTNING = "cloud_titan.lightning"
        private const val SKYFALL = "cloud_titan.skyfall"
        private const val ENRAGE_START = "cloud_titan.enrage_start"
        private const val SWING_MARK = "cloud_titan.swing_mark"
        private const val ENRAGE_STRIKE = "cloud_titan.enrage_strike"

        private const val LIGHTNING_WINDUP = 3
        private val LIGHTNING_DAMAGE = 35..50

        private const val SKYFALL_WAVES = 5
        private const val SKYFALL_GAP = 3
        private const val SKYFALL_WINDUP = 3
        private val SKYFALL_DAMAGE = 30..45
        private const val SHADOW_CYCLES = 90

        private const val ROOM_RADIUS = 26

        private const val ENRAGE_AT = 0.25
        private const val ENRAGE_LINE = "Enough. Time to meet your demise."
        private const val ENRAGED_RATE = 3
        private val ENRAGED_DAMAGE = 10..60
        private const val ENRAGED_PENETRATION = 40
        private const val ENRAGED_GAP = 1
        private const val ROOM_X = 1248
        private const val ROOM_Z = 9632
        private const val OUTER_FLOOR = 320
        private const val INNER_FLOOR = 192
        private const val CIRCLE_FLOOR = 168
        private const val TELL_CLEARANCE = 8
        private const val ENRAGED_WINDUP = 2
        private const val CYCLES_PER_TICK = 30
        private val ENRAGED_STRIKE_DAMAGE = 30..45
        private const val SWING_TICKS = 3
        private const val LEFT_HAND_TICKS = 2
        private const val FADE_START = 3
        private const val FADE_STAGES = 5
    }
}
