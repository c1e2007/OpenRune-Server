package org.rsmod.content.minigames.fracturedarchive.raid

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.hit.HitType
import org.rsmod.game.loc.LocInfo
import org.rsmod.map.CoordGrid

/**
 * Dreadnoth the Jellied (section 2, east): a great jelly that crawls after the party and spits out
 * jellies, then bounces round the room below a quarter of its health.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause), from spectator captures of five fights:
 * - Dreadnoth (5x5), 2,100/3,050/3,930/4,810 hitpoints for two to five. It crawls a tile every two
 *   ticks after its target and hits whoever is beside it.
 * - Volleys at 85, 65 and 45% (one, two, three volleys, six ticks apart): three damage tiles in or
 *   by its footprint and three spits at each player; where they land, jellies rise eight ticks
 *   after the last volley (twelve at most). A dead jelly leaves a damage tile. Damage tiles stay.
 * - Below 25%: "*glub glub*", then every eight ticks it jumps at its target (centred on them
 *   within five tiles, else five tiles towards them). A player under it is slammed and it heals by
 *   the damage; it spits as it lands.
 * - At 0 it splits into seven small jellies; the room is won when the last dies.
 * Every damage figure is an estimate in the source. Jellies here are driven by the room (they go
 * for the nearest fighter and hit when beside them).
 */
internal class DreadnothRoom(raid: TfaRaid, deps: TfaDeps) : TfaRoom(raid, deps) {
    override val key = "DREADNOTH"
    override val name = "Dreadnoth the Jellied"
    override val music = 895
    override val section = 2
    override val arrival = CoordGrid(4174, 5664, 0)
    override val transporter = CoordGrid(4184, 5663, 0)
    override val navigator = CoordGrid(4184, 5663, 0)

    private class Jelly(val npc: Npc, var awakeAt: Int, var nextHit: Int = 0, var dying: Boolean = false)

    lateinit var boss: Npc

        private set
    override val bossNpc: Npc? get() = if (::boss.isInitialized) boss else null
    private val spawning = ArrayList<CoordGrid>()
    private val tiles = HashMap<CoordGrid, LocInfo>()
    private val jellies = ArrayList<Jelly>()
    private var wave = 0
    private var phaseTwo = false
    private var dead = false
    private var split = false
    private var chased: Player? = null
    private var nextCrawl = 0
    private var nextMelee = 0
    private var nextJump = 0
    private var barValue = -1

    override fun onBuild() {
        boss = spawn(NPC_BOSS, BOSS_TILE)
        boss.faceSquare(raid.toInstance(BOSS_TILE.translate(-5, 2)))
    }

    override fun onStart() {
        setHitpoints(boss, scaled(HITPOINTS))
        for (player in fighters()) deps.bossBar.onOpen(player, boss)
        nextCrawl = now + CRAWL
        nextMelee = now + MELEE
    }

    override fun clearHazards() {
        for (loc in tiles.values.toList()) removeLoc(loc)
        tiles.clear()
        for (jelly in jellies) despawn(jelly.npc)
        jellies.clear()
        spawning.clear()
        wave = 0
        phaseTwo = false
        dead = false
        split = false
        chased = null
        nextCrawl = 0
        nextMelee = 0
        nextJump = 0
        barValue = -1
    }

    override fun tick(token: RoomLifecycle.Active) {
        if (!isStarted) return
        if (boss.mode != null) boss.noneMode()
        burn()
        for (tile in spawning) graphicAt("spotanim.jelly_spawning_idle", tile)
        jelliesAct()
        if (dead) {
            if (split && jellies.isEmpty()) complete()
            return
        }
        syncBar()
        val share = boss.hitpoints.toDouble() / max(1, boss.baseHitpointsLvl)
        if (!phaseTwo && share <= PHASE_TWO) {
            phaseTwo = true
            boss.say("*glub glub*")
            nextJump = now + FIRST_JUMP
        }
        if (phaseTwo) {
            if (now >= nextJump) jump()
            return
        }
        while (wave < WAVES.size && share <= WAVES[wave].first) volleys(WAVES[wave++].second)
        if (now >= nextCrawl) {
            nextCrawl = now + CRAWL
            crawl()
        }
        if (now >= nextMelee) melee()
    }

    private fun target(): Player? {
        if (chased !in fighters()) {
            chased = fighters().randomOrNull()
            chased?.let { boss.facePlayer(it) }
        }
        return chased
    }

    /** A tile a step at a time after its target. */
    private fun crawl() {
        val target = target() ?: return
        if (distanceTo(boss, target.coords) <= 1) return
        val at = boss.coords
        val step = at.translate((target.coords.x - (at.x + 2)).sign, (target.coords.z - (at.z + 2)).sign)
        if (!inArena(raid.toStatic(step), SIZE)) return
        boss.walk(step)
    }

    private fun melee() {
        val beside = fighters().filter { distanceTo(boss, it.coords) == 1 }
        if (beside.isEmpty()) return
        nextMelee = now + MELEE
        boss.anim("seq.dreadnoth_melee01")
        for (player in beside) strike(boss, player, HitType.Melee, MELEE_DAMAGE, 1, 0.0)
    }

    // ---------------------------------------------------------------- volleys and jellies

    private fun volleys(count: Int) {
        val landed = ArrayList<CoordGrid>()
        for (i in 0 until count) later(maxOf(1, i * VOLLEY_GAP)) { volley(landed) }
        later((count - 1) * VOLLEY_GAP + JELLIES_AFTER) {
            spawning.removeAll(landed.toSet())
            for (tile in landed.take(MAX_JELLIES)) raiseJelly(tile, JELLY_HP)
        }
    }

    private fun volley(landed: MutableList<CoordGrid>) {
        if (dead) return
        boss.anim("seq.dreadnoth_jump01")
        later(1) {
            for (tile in footprintTiles(3)) addDamageTile(tile)
            sound(12361)
            for (player in fighters()) {
                for ((delay, end) in PROJ01) {
                    val tile = freeTileNear(raid.toStatic(player.coords), 2, landed) ?: continue
                    landed += tile
                    projectileTo(boss, tile, "spotanim.vfx_dreadnoth_ranged_proj01", delay, end, 25, 450, 30)
                    later((end + 29) / 30) {
                        if (dead) return@later
                        graphicAt("spotanim.tob_bloat_blood_splat", tile)
                        spawning += tile
                        hitOn(tile, SPIT_DAMAGE)
                    }
                }
            }
        }
    }

    private fun raiseJelly(tile: CoordGrid, hitpoints: Int): Npc? {
        if (jellies.size >= MAX_JELLIES * 2) return null
        val npc = spawn(NPC_JELLY, tile)
        setHitpoints(npc, hitpoints)
        npc.anim("seq.jelly_spawn")
        jellies += Jelly(npc, now + JELLY_ATTACK)
        return npc
    }

    /** Each jelly keeps on the nearest fighter: a step a tick, a hit when beside them. */
    private fun jelliesAct() {
        for (jelly in jellies) {
            val npc = jelly.npc
            if (npc.mode != null) npc.noneMode()
            if (jelly.dying || now < jelly.awakeAt) continue
            val target = fighters().minByOrNull { distanceTo(npc, it.coords) } ?: continue
            npc.facePlayer(target)
            if (distanceTo(npc, target.coords) > 1) {
                npc.walk(target.coords)
            } else if (now >= jelly.nextHit) {
                jelly.nextHit = now + JELLY_ATTACK
                strike(npc, target, HitType.Melee, JELLY_DAMAGE, 1, 0.0)
            }
        }
    }

    // ---------------------------------------------------------------- damage tiles

    private fun addDamageTile(tile: CoordGrid) {
        if (tile in tiles || !inArena(tile, 1)) return
        tiles[tile] = placeLoc("loc.tfa_jelly_boss_damage_tile", tile)
        graphicAt("spotanim.tob_bloat_blood_splat", tile)
        sound(12387)
    }

    private fun burn() {
        if (tiles.isEmpty()) return
        for (player in fighters()) if (raid.toStatic(player.coords) in tiles) damage(boss, player, TILE_DAMAGE)
    }

    private fun hitOn(tile: CoordGrid, amount: Int) {
        for (player in fighters()) if (raid.toStatic(player.coords) == tile) damage(boss, player, deps.random.of(amount / 2, amount))
    }

    /** [count] tiles in or beside its footprint (real map). */
    private fun footprintTiles(count: Int): List<CoordGrid> {
        val at = raid.toStatic(boss.coords)
        val all = ArrayList<CoordGrid>()
        for (x in at.x - 1..at.x + SIZE) for (z in at.z - 1..at.z + SIZE) all += CoordGrid(x, z, 0)
        return all.shuffled().filter { inArena(it, 1) }.take(count)
    }

    private fun freeTileNear(centre: CoordGrid, radius: Int, taken: List<CoordGrid>): CoordGrid? {
        val options = ArrayList<CoordGrid>()
        for (dx in -radius..radius) {
            for (dz in -radius..radius) {
                val tile = centre.translate(dx, dz)
                if (!inArena(tile, 1) || distanceTo(boss, raid.toInstance(tile)) == 0 || tile in taken || !floorFree(tile)) continue
                options += tile
            }
        }
        return options.randomOrNull()
    }

    // ---------------------------------------------------------------- the second phase

    /** A jump at its target: on them within five tiles, else five tiles the nearest of eight ways. */
    private fun jump() {
        nextJump = now + JUMP
        val at = raid.toStatic(boss.coords)
        val goal = target()?.let { raid.toStatic(it.coords) } ?: at.translate(2, 2)
        var dx = goal.x - 2 - at.x
        var dz = goal.z - 2 - at.z
        if (max(abs(dx), abs(dz)) > JUMP_REACH) {
            val octant = (atan2(dz.toDouble(), dx.toDouble()) / (PI / 4)).roundToInt()
            dx = cos(octant * PI / 4).roundToInt() * JUMP_REACH
            dz = sin(octant * PI / 4).roundToInt() * JUMP_REACH
        }
        val landing = CoordGrid((at.x + dx).coerceIn(JUMP_MIN_X, ARENA_MAX_X - 4), (at.z + dz).coerceIn(ARENA_MIN_Z, ARENA_MAX_Z - 4), 0)
        boss.anim("seq.dreadnoth_jump02")
        graphicAt("spotanim.tfa_boss_jelly_5x5_jump", landing.translate(2, 2))
        val start = boss.coords
        val end = raid.toInstance(landing)
        PathingEntityCommon.exactMove(boss, start, end, delay1 = 0, delay2 = JUMP_CYCLES, dir = 0, collision = deps.collision)
        later((JUMP_CYCLES + 29) / 30) {
            slam(landing)
            spit()
        }
    }

    private fun spit() {
        if (dead) return
        for (tile in footprintTiles(deps.random.of(1, 3))) addDamageTile(tile)
        for (player in fighters()) {
            val tile = raid.toStatic(player.coords)
            projectile(boss, player, "spotanim.vfx_dreadnoth_ranged_proj01", delay = 0, end = 90, angle = 25, startHeight = 450, endHeight = 30)
            strike(boss, player, HitType.Ranged, SPIT_DAMAGE, 3, 0.0)
            projectileTo(boss, tile, "spotanim.vfx_dreadnoth_ranged_proj02", 0, 180, 30, 650, 60)
            sound(12362)
            later(PROJ02_TILE) { addDamageTile(tile) }
        }
    }

    private fun slam(landing: CoordGrid) {
        if (dead) return
        var dealt = 0
        for (player in fighters()) {
            val at = raid.toStatic(player.coords)
            if (at.x !in landing.x..landing.x + 4 || at.z !in landing.z..landing.z + 4) continue
            val amount = minOf(player.hitpoints, deps.random.of(SLAM_DAMAGE / 2, SLAM_DAMAGE))
            damage(boss, player, amount)
            dealt += amount
        }
        if (dealt > 0) boss.hitpoints = minOf(boss.baseHitpointsLvl, boss.hitpoints + dealt)
    }

    // ---------------------------------------------------------------- deaths

    override fun modifyHit(npc: Npc, hit: HitInfo) {
        if (npc == boss) {
            if (dead) {
                hit.damage = 0
                return
            }
            if (hit.damage >= npc.hitpoints) {
                hit.damage = max(0, npc.hitpoints - 1)
                fall()
            }
            return
        }
        val jelly = jellies.firstOrNull { it.npc == npc } ?: return
        if (jelly.dying) {
            hit.damage = 0
            return
        }
        if (hit.damage >= npc.hitpoints) {
            hit.damage = max(0, npc.hitpoints - 1)
            jellyDies(jelly)
        }
    }

    private fun jellyDies(jelly: Jelly) {
        jelly.dying = true
        jelly.npc.anim("seq.jelly_death")
        addDamageTile(raid.toStatic(jelly.npc.coords))
        later(JELLY_GONE) {
            jellies -= jelly
            despawn(jelly.npc)
        }
    }

    /** It splits into seven small jellies; the room is won once they're gone. */
    private fun fall() {
        if (dead) return
        dead = true
        boss.anim("seq.dreadnoth_death01")
        spawning.clear()
        for (player in roomPlayers()) deps.bossBar.onClose(player, boss)
        val centre = raid.toStatic(boss.coords)
        later(DEATH_SPLIT) {
            repeat(SPLIT) {
                raiseJelly(centre.translate(deps.random.of(0, 4), deps.random.of(0, 4)), SMALL_JELLY_HP)?.anim("seq.npc_jelly_jump_1")
            }
            split = true
        }
        later(DEATH_GONE) { despawn(boss) }
    }

    override fun onComplete() {
        for (loc in tiles.values) removeLoc(loc)
        tiles.clear()
    }

    private fun syncBar() {
        if (boss.hitpoints == barValue) return
        barValue = boss.hitpoints
        for (player in fighters()) deps.bossBar.onUpdate(player, boss, boss.hitpoints, boss.baseHitpointsLvl)
    }

    private fun distanceTo(npc: Npc, coords: CoordGrid): Int {
        val at = npc.coords
        val size = npc.size
        val dx = if (coords.x < at.x) at.x - coords.x else if (coords.x >= at.x + size) coords.x - (at.x + size - 1) else 0
        val dz = if (coords.z < at.z) at.z - coords.z else if (coords.z >= at.z + size) coords.z - (at.z + size - 1) else 0
        return max(dx, dz)
    }

    private fun inArena(tile: CoordGrid, size: Int): Boolean =
        tile.x >= ARENA_MIN_X && tile.z >= ARENA_MIN_Z && tile.x + size - 1 <= ARENA_MAX_X && tile.z + size - 1 <= ARENA_MAX_Z

    companion object {
        const val NPC_BOSS = "npc.tfa_jelly_boss"
        const val NPC_JELLY = "npc.tfa_jelly_minion"
        val NPC_TYPES = listOf(NPC_BOSS, NPC_JELLY)

        private val BOSS_TILE = CoordGrid(4189, 5661, 0)
        private const val SIZE = 5
        private const val ARENA_MIN_X = 4181
        private const val ARENA_MAX_X = 4198
        private const val ARENA_MIN_Z = 5656
        private const val ARENA_MAX_Z = 5670
        private const val JUMP_MIN_X = 4184

        private val HITPOINTS = mapOf(2 to 2100, 3 to 3050, 4 to 3930, 5 to 4810)
        private val WAVES = listOf(0.85 to 1, 0.65 to 2, 0.45 to 3)
        private const val PHASE_TWO = 0.25

        private const val CRAWL = 2
        private const val MELEE = 5
        private const val VOLLEY_GAP = 6
        private const val JELLIES_AFTER = 8
        private const val JELLY_GONE = 3
        private const val FIRST_JUMP = 5
        private const val JUMP = 8
        private const val JUMP_CYCLES = 90
        private const val JUMP_REACH = 5
        private const val PROJ02_TILE = 6
        private const val DEATH_SPLIT = 3
        private const val DEATH_GONE = 4
        private const val JELLY_ATTACK = 4

        private const val MELEE_DAMAGE = 35
        private const val SPIT_DAMAGE = 20
        private const val TILE_DAMAGE = 8
        private const val SLAM_DAMAGE = 40
        private const val JELLY_DAMAGE = 8

        private val PROJ01 = listOf(10 to 90, 12 to 120, 14 to 150)
        private const val MAX_JELLIES = 12
        private const val JELLY_HP = 75
        private const val SMALL_JELLY_HP = 37
        private const val SPLIT = 7
    }
}
