package org.rsmod.content.raids.toa.akkha

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import kotlin.math.abs
import kotlin.math.max
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.content.raids.toa.ToaDefRoom
import org.rsmod.content.raids.toa.ToaDeps
import org.rsmod.content.raids.toa.ToaInvocation
import org.rsmod.content.raids.toa.ToaRaid
import org.rsmod.content.raids.toa.ToaRooms
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.hit.HitType
import org.rsmod.map.CoordGrid

/**
 * Path of Het, Akkha (Sands of Time). Akkha cycles melee, ranged and magic (each form only hurt by
 * the style it fears), and between attacks runs one of three specials: the memory of glowing
 * quadrants, a trail of orbs behind every player, or detonations around them. At 80/60/40/20% his
 * four shadows appear and blast their quadrant on a timer; while he stands on a quadrant whose
 * shadow lives he is immune. At zero he makes a final stand as four shadows, only one real and only
 * hurt in melee, while unstable orbs roll across the room.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause) `Akkha.TombsOfAmascut.js`. Wiki:
 * https://oldschool.runescape.wiki/w/Akkha. His attacks run on the room's tick (every
 * [ATTACK_SPEED] ticks), as tsps's combat method drives them.
 */
internal class AkkhaRoom(raid: ToaRaid, deps: ToaDeps) : ToaDefRoom(raid, deps, ToaRooms.ROOMS.getValue("HET_BOSS")) {
    private class Shadow(val npc: Npc, val index: Int, var counter: Int = 0, var delay: Int = 0, var immune: Boolean = false)

    private class TrailOrb(val npc: Npc, var life: Int, val quadrant: Int)

    private class UnstableOrb(val npc: Npc, val dx: Int, val dz: Int)

    private class FinalShadow(val npc: Npc, val real: Boolean, var hits: Int = 0)

    private val styles = listOf(HitType.Melee, HitType.Ranged, HitType.Magic)
    private var formIndex = 0
    private var attackCycles = 0
    private var specialIndex = 0
    private var memory = ArrayDeque<Pair<Int, () -> Unit>>()
    private var memoryDelay = 0
    private var trailTicks = 0
    private var detonationTicks = 0
    private val shadows = arrayOfNulls<Shadow>(4)
    private val finalShadows = ArrayList<FinalShadow>()
    private var realIndex = -1
    private val trailOrbs = ArrayList<TrailOrb>()
    private val unstableOrbs = ArrayList<UnstableOrb>()
    private var unstableTicks = -1
    private val lastTile = HashMap<Player, CoordGrid>()
    private val effects = HashMap<Player, HashMap<Int, Int>>()
    private var standing = false
    private var lastHp = -1
    private var nextAttack = 0
    private var target: Player? = null
    private var vanished = false

    private val doubleTrouble get() = settings.isActive(ToaInvocation.DoubleTrouble)
    private val keepBack get() = settings.isActive(ToaInvocation.KeepBack)
    private val stayVigilant get() = settings.isActive(ToaInvocation.StayVigilant)
    private val feelingSpecial get() = settings.isActive(ToaInvocation.FeelingSpecial)
    private val memoryIterations get() = 4 + minOf(2, pathLevel() / 2)

    lateinit var akkha: Npc
        private set

    val style: HitType
        get() = styles[formIndex]

    override fun onBuild() {
        formIndex = 0
        attackCycles = deps.random.of(5, 7)
        specialIndex = deps.random.of(0, 2)
        akkha = spawn(FORMS[0], SPAWN)
    }

    override fun onStart() {
        lastHp = akkha.hitpoints
        nextAttack = now + ATTACK_SPEED
        openBossHud(akkha)
    }

    override fun onComplete() = clearAdds()

    override fun onReset() {
        clearAdds()
        despawn(akkha)
        for (shadow in finalShadows) despawn(shadow.npc)
        finalShadows.clear()
        standing = false
        realIndex = -1
        unstableTicks = -1
        trailTicks = 0
        detonationTicks = 0
        memory.clear()
        vanished = false
        onBuild()
    }

    private fun clearAdds() {
        for (i in shadows.indices) shadows[i]?.let { despawn(it.npc) }
        shadows.fill(null)
        for (orb in trailOrbs) despawn(orb.npc)
        trailOrbs.clear()
        for (orb in unstableOrbs) despawn(orb.npc)
        unstableOrbs.clear()
    }

    private fun quadrantOf(static: CoordGrid): Int =
        if (static.x >= QUADRANT_BASE.x) (if (static.z >= QUADRANT_BASE.z) 0 else 1) else if (static.z >= QUADRANT_BASE.z) 3 else 2

    /** He can't be hurt while standing in a quadrant whose shadow is alive. */
    private fun onShadedQuadrant(): Boolean {
        val centre = raid.toStatic(akkha.coords).translate(1, 1)
        val shadow = shadows[quadrantOf(centre)] ?: return false
        return shadow.npc.hitpoints > 0 && shadow.npc.isSlotAssigned
    }

    // -------------------------------------------------------------- tick

    override fun tick() {
        if (!isStarted) return
        for (npc in listOf(akkha) + shadows.mapNotNull { it?.npc } + finalShadows.map { it.npc }) if (npc.mode != null) npc.noneMode()
        tickSteps()
        tickMemory()
        tickTimers()
        tickShadows()
        tickTrailOrbs()
        if (realIndex != -1 && unstableTicks > 0 && --unstableTicks <= 0) {
            unstableTicks = UNSTABLE_INTERVAL
            spawnUnstableOrbs()
        }
        moveUnstableOrbs()
        checkThresholds()
        if (!standing && memory.isEmpty()) combat()
    }

    /** He keeps on his target, closing the gap at range too (Wiki), and swings every few ticks. */
    private fun combat() {
        if (target !in fighters()) target = fighters().randomOrNull()
        val target = target ?: return
        akkha.facePlayer(target)
        val reach = if (style == HitType.Melee) 1 else 3
        if (distanceTo(akkha, target.coords) > reach) akkha.walk(target.coords)
        if (now < nextAttack) return
        if (style == HitType.Melee && !withinReach(akkha, target)) return
        nextAttack = now + ATTACK_SPEED
        attack(target)
    }

    /** At 80/60/40/20% of his health the shadows appear (and later return). */
    private fun checkThresholds() {
        if (standing || lastHp < 0) return
        val hp = akkha.hitpoints
        var share = 0.8
        while (share > 0.1) {
            val threshold = (akkha.baseHitpointsLvl * share).toInt()
            if (lastHp > threshold && hp <= threshold && hp > 0) {
                spawnShadows(first = share > 0.7)
                break
            }
            share -= 0.2
        }
        lastHp = hp
    }

    private fun tickTimers() {
        if (detonationTicks > 0) {
            if (--detonationTicks == 8) {
                for (player in fighters()) player.mes("<col=a53fff>You have been marked for detonation!</col>")
            } else if (detonationTicks <= 0) {
                detonate()
            }
        }
        if (trailTicks > 0) {
            if (--trailTicks == 20) {
                for (player in fighters()) {
                    player.mes("<col=a53fff>Magical orbs begin to materialise behind you!</col>")
                    lastTile[player] = raid.toStatic(player.coords)
                }
            } else if (trailTicks <= 0) {
                for (player in fighters()) player.mes("<col=229628>The magical orbs stop materialising.</col>")
                lastTile.clear()
            }
        }
    }

    private fun trailing(): Boolean = trailTicks in 1..20

    // -------------------------------------------------------------- attacks

    /** One swing: every few attacks a special and (usually) a change of style. */
    private fun attack(target: Player) {
        if (attackCycles > 0 && --attackCycles <= 0) {
            attackCycles = deps.random.of(5, 7)
            val players = fighters().size
            if (doubleTrouble) {
                specialIndex %= if (players < 2) 1 else 2
                if (specialIndex == 0) memoryBlast() else startDetonation()
                trailTicks = TRAIL_TICKS
            } else {
                specialIndex %= if (players < 2) 2 else 3
                when (specialIndex) {
                    0 -> memoryBlast()
                    1 -> {
                        akkha.anim("seq.npc_akkha_attack_magic_03_spear")
                        trailTicks = TRAIL_TICKS
                    }
                    else -> startDetonation()
                }
            }
            specialIndex++
            if (!stayVigilant || deps.random.of(0, 2) == 0) changeStyle()
            return
        }
        if (style == HitType.Melee) {
            akkha.anim("seq.npc_akkha_attack_melee_spear")
            cleave(target)
        } else {
            volley(magic = style == HitType.Magic)
            if (keepBack) cleave(null)
        }
        if (stayVigilant && deps.random.of(0, 2) == 0) changeStyle()
    }

    /** Melee hits his target and anyone beside them in reach. */
    private fun cleave(target: Player?) {
        for (player in fighters()) {
            if (target != null && chebyshev(player.coords, target.coords) > 1) continue
            if (!withinReach(akkha, player)) continue
            strike(akkha, player, HitType.Melee, MAX_STYLE, 1, PRAYER_MELEE)
        }
    }

    /** Ranged and magic hit everyone in the fight. */
    private fun volley(magic: Boolean) {
        akkha.anim(if (magic) "seq.npc_akkha_attack_magic_spear" else "seq.npc_akkha_attack_ranged_spear")
        later(1) {
            if (akkha.hitpoints <= 0) return@later
            for (player in fighters()) {
                val tiles = chebyshev(akkha.coords, player.coords)
                val cycles = 30 + 3 * tiles
                projectile(akkha, player, if (magic) "spotanim.akkha_magic_travel" else "spotanim.akkha_ranged_travel", 0, cycles, 16, 101, 34)
                sound(if (magic) SYNTH_MAGIC_HIT else SYNTH_RANGED_HIT)
                strike(akkha, player, if (magic) HitType.Magic else HitType.Ranged, MAX_STYLE, (cycles + 29) / 30, PRAYER_RANGED_MAGIC)
            }
        }
    }

    private fun changeStyle() {
        sound(SYNTH_STYLE)
        formIndex = (formIndex + 1) % FORMS.size
        if (formIndex == 0) akkha.resetTransmog() else akkha.transmog(type(FORMS[formIndex]), Int.MAX_VALUE)
    }

    private fun startDetonation() {
        akkha.anim("seq.npc_akkha_attack_magic_01_spear")
        detonationTicks = DETONATION_TICKS
    }

    /** Three tiles out from every player in a plus (or with Feeling Special, maybe an x). */
    private fun detonate() {
        val cross = feelingSpecial && deps.random.of(0, 1) == 0
        val steps = if (cross) listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1) else listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0)
        val hit = HashSet<CoordGrid>()
        val players = fighters()
        for (player in players) {
            val origin = raid.toStatic(player.coords)
            val quadrant = quadrantOf(origin)
            for ((dx, dz) in steps) {
                var tile = origin
                repeat(3) {
                    tile = tile.translate(dx, dz)
                    if (tile in hit || !floorFree(tile)) return@repeat
                    hit += tile
                    graphicAt(QUADRANT_GRAPHICS[quadrant], tile, height = if (quadrant == 3) 124 else 0)
                    for (victim in players) {
                        if (raid.toStatic(victim.coords) != tile) continue
                        damage(akkha, victim, maxHit(MAX_DETONATION) + deps.random.of(0, 2))
                        applyEffect(victim, quadrant)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------- memory

    /** He vanishes, lights the quadrants in an order, then blasts every quadrant but the lit one, in turn. */
    private fun memoryBlast() {
        akkha.anim("seq.npc_akkha_attack_magic_02_spear")
        val order = mutableListOf(deps.random.of(0, 3))
        for (i in 1 until 4) order += (order[i - 1] + if (deps.random.of(0, 1) == 0) 3 else 1) % 4
        var shown = 0
        val light = {
            val quadrant = order[shown++ % 4]
            val (name, tile) = QUADRANT_LIGHTS[quadrant]
            val loc = placeLoc(name, tile)
            later(1) { removeLoc(loc) }
            sound(SYNTH_SYMBOL)
        }
        val steps = ArrayDeque<Pair<Int, () -> Unit>>()
        steps += 1 to { for (player in fighters()) player.mes("<col=6800bf>Sections of the room start to glow...</col>") }
        steps += 1 to {
            vanished = true
            akkha.anim("seq.npc_akkha_teleport_disappear_spear")
        }
        steps += 2 to {
            akkha.telejump(deps.collision, raid.toInstance(MEMORY_TILE))
            light()
        }
        for (i in 1 until memoryIterations) steps += (if (feelingSpecial && i == memoryIterations - 1) 0 else 2) to light
        for (i in 0 until memoryIterations) {
            val lit = order[i % 4]
            steps += (if (i == memoryIterations - 1) 3 else if (feelingSpecial) 2 else 4) to { quadrantBlast(false, (0..3).filter { it != lit }) }
        }
        steps += 1 to {
            akkha.telejump(deps.collision, raid.toInstance(MEMORY_TILE))
            akkha.anim("seq.npc_akkha_teleport_appear_spear")
        }
        steps += 0 to { vanished = false }
        memory = steps
        memoryDelay = 2
    }

    private fun tickMemory() {
        if (memory.isEmpty()) return
        if (memoryDelay > 0 && --memoryDelay > 0) return
        while (memory.isNotEmpty() && memoryDelay <= 0) {
            val (delay, action) = memory.removeFirst()
            action()
            memoryDelay = delay
        }
    }

    /** Fire across whole quadrants from their corner (or, from a shadow, towards it). */
    private fun quadrantBlast(fromShadow: Boolean, quadrants: List<Int>) {
        sound(SYNTH_QUADRANT)
        for (quadrant in quadrants) {
            val origin = QUADRANT_ORIGINS[quadrant]
            val tiles = quadrantTiles(quadrant)
            fun delayOf(tile: CoordGrid): Int {
                val distance = max(abs(tile.x - origin.x), abs(tile.z - origin.z)) * 3
                return if (fromShadow) 27 - distance else distance
            }
            for (tile in tiles) graphicAt(QUADRANT_GRAPHICS[quadrant], tile, delay = 30 + delayOf(tile), height = if (quadrant == 3) 124 else 0)
            for (tick in 0..1) {
                later(tick) {
                    for (tile in tiles) {
                        val delay = delayOf(tile)
                        if ((tick == 0 && delay >= 18) || (tick == 1 && delay < 18)) continue
                        for (player in fighters()) {
                            if (raid.toStatic(player.coords) != tile) continue
                            damage(akkha, player, maxHit(MAX_QUADRANT) + deps.random.of(0, 2))
                            applyEffect(player, quadrant)
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------- shadows

    private fun spawnShadows(first: Boolean) {
        for (player in fighters()) {
            player.mes(if (first) "<col=ef0083>Shadows appear throughout the room!</col>" else "<col=ef0083>The shadows in the room are restored!</col>")
        }
        for (i in 0 until 4) {
            val shadow = shadows[i]
            if (shadow == null || shadow.npc.hitpoints <= 0 || !shadow.npc.isSlotAssigned) {
                val npc = spawn("npc.akkha_shadow", SHADOW_TILES[i])
                npc.anim("seq.npc_akkha_spawn_spear")
                shadows[i] = Shadow(npc, i, immune = !first)
            } else {
                shadow.npc.hitpoints = shadow.npc.baseHitpointsLvl
                shadow.counter = 0
                shadow.delay = 0
                shadow.immune = false
            }
        }
    }

    /** Each shadow fills its timer and then blasts its own quadrant. */
    private fun tickShadows() {
        if (memory.isNotEmpty()) return
        for (shadow in shadows) {
            if (shadow == null || shadow.npc.hitpoints <= 0) continue
            if (shadow.delay <= 0) {
                if (++shadow.counter >= SHADOW_TIMER) {
                    shadow.counter = 0
                    shadow.delay = 4
                }
            } else if (--shadow.delay == 3) {
                shadow.npc.anim("seq.npc_akkha_attack_magic_02_spear")
            } else if (shadow.delay == 2) {
                quadrantBlast(true, listOf(shadow.index))
            }
        }
    }

    /** Killing a shadow shields the others until the next threshold. */
    private fun shadowDied(shadow: Shadow) {
        for (other in shadows) if (other != null && other !== shadow && other.npc.hitpoints > 0) other.immune = true
        shadows[shadow.index] = null
        later(1) { despawn(shadow.npc) }
    }

    // -------------------------------------------------------------- orbs

    /** A trail orb wherever a player stepped from while the orbs materialise. */
    private fun tickSteps() {
        for (player in fighters()) {
            val here = raid.toStatic(player.coords)
            val last = lastTile[player]
            lastTile[player] = here
            if (!trailing() || last == null || last == here) continue
            sound(SYNTH_TRAIL)
            spawnTrailOrb(last)
            if (feelingSpecial) spawnTrailOrb(here.translate(Integer.signum(here.x - last.x), Integer.signum(here.z - last.z)))
        }
    }

    private fun spawnTrailOrb(tile: CoordGrid) {
        if (!floorFree(tile) || trailOrbs.any { raid.toStatic(it.npc.coords) == tile }) return
        val quadrant = quadrantOf(tile)
        val npc = spawn(TRAIL_ORBS[quadrant], tile, scale = false)
        trailOrbs += TrailOrb(npc, TRAIL_ORB_LIFE, quadrant)
    }

    private fun tickTrailOrbs() {
        for (orb in trailOrbs.toList()) {
            val victim = fighters().firstOrNull { it.coords == orb.npc.coords }
            if (victim != null) {
                damage(orb.npc, victim, maxHit(MAX_TRAIL) + deps.random.of(0, 2))
                sound(QUADRANT_SOUNDS[orb.quadrant])
                victim.spotanim(QUADRANT_GRAPHICS[orb.quadrant], height = if (orb.quadrant == 3) 124 else 0)
                applyEffect(victim, orb.quadrant)
            }
            if (victim != null || --orb.life <= 0) {
                trailOrbs -= orb
                despawn(orb.npc)
            }
        }
    }

    private fun spawnUnstableOrbs() {
        for (path in AkkhaTables.UNSTABLE_ORB_PATHS.toList().shuffled().take(6)) {
            val npc = spawn("npc.akkha_enrage_orb", CoordGrid(path[0], path[1], LEVEL), scale = false)
            unstableOrbs += UnstableOrb(npc, path[2], path[3])
        }
    }

    /** Unstable orbs roll in a straight line, splitting their damage between up to two players. */
    private fun moveUnstableOrbs() {
        for (orb in unstableOrbs.toList()) {
            val victims = fighters().filter { it.coords == orb.npc.coords }
            if (victims.isNotEmpty()) {
                val dealt = maxHit(MAX_UNSTABLE) / minOf(2, victims.size) + deps.random.of(0, 2)
                for (victim in victims) damage(orb.npc, victim, dealt)
                unstableOrbs -= orb
                despawn(orb.npc)
                continue
            }
            val next = raid.toStatic(orb.npc.coords).translate(orb.dx, orb.dz)
            if (!floorFree(next)) {
                orb.npc.spotanim("spotanim.akkha_enrage_orb_impact", delay = 10, height = 158)
                unstableOrbs -= orb
                later(1) { despawn(orb.npc) }
                continue
            }
            PathingEntityCommon.telejump(orb.npc, deps.collision, raid.toInstance(next))
        }
    }

    // -------------------------------------------------------------- effects

    /** Each quadrant's element: darkness, lightning, ice or fire. */
    private fun applyEffect(player: Player, quadrant: Int) {
        val last = effects.getOrPut(player) { HashMap() }
        val cooldown = intArrayOf(4, 6, 25, 30)[quadrant]
        if (now <= (last[quadrant] ?: Int.MIN_VALUE / 2) + cooldown) return
        last[quadrant] = now
        when (quadrant) {
            0 -> {
                player.mes("<col=ff3045>You have been consumed by darkness!</col>")
                for (tick in 1..4) later(tick) { if (affected(player)) damage(akkha, player, 5) }
            }
            1 -> {
                player.mes("<col=ff3045>You have been struck by lightning and can't use protection prayers!</col>")
                for (prayer in PROTECTION_PRAYERS) VarPlayerIntMapSetter.set(player, prayer, 0)
            }
            2 -> {
                player.mes("<col=ff3045>Your attacks have been slowed by some ice!</col>")
                later(24) { if (affected(player)) player.mes("<col=229628>The ice around you melts away.</col>") }
            }
            else -> {
                player.say("Argh! It burns!")
                player.mes("<col=ff3045>You have been set alight!</col>")
                for (burn in 0..4) {
                    later(1 + burn * 2) {
                        if (!affected(player)) return@later
                        sound(SYNTH_FIRE)
                        damage(akkha, player, 3)
                        player.spotanim("spotanim.firebolt_impact", height = 124)
                        for (other in fighters()) if (other != player && chebyshev(other.coords, player.coords) <= 1) applyEffect(other, 3)
                        if (burn == 4) player.mes("<col=229628>The fire around you goes out.</col>")
                    }
                }
            }
        }
    }

    private fun affected(player: Player): Boolean = isStarted && player.hitpoints > 0 && inChallenge(player)

    // -------------------------------------------------------------- final stand

    /** Out of health: he makes a final stand as four shadows, one of them him. */
    private fun finalStand() {
        standing = true
        akkha.anim("seq.npc_akkha_attack_magic_04_spear")
        for (player in fighters()) player.mes("<col=ef0083>Akkha makes his final stand!</col>")
        for (shadow in shadows) shadow?.let { despawn(it.npc) }
        shadows.fill(null)
        trailTicks = 0
        detonationTicks = 0
        later(3) {
            val max = akkha.baseHitpointsLvl
            despawn(akkha)
            realIndex = deps.random.of(0, 3)
            for ((index, tile) in SHADOW_TILES.withIndex()) {
                val real = index == realIndex
                val npc = spawn(if (real) "npc.akkha_enrage" else "npc.akkha_shadow_enrage", tile, scale = false)
                npc.anim("seq.npc_akkha_teleport_appear_spear")
                npc.baseHitpointsLvl = max
                npc.hitpoints = (max * FINAL_SHARE).toInt()
                finalShadows += FinalShadow(npc, real)
            }
            openBossHud(finalShadows[realIndex].npc)
            unstableTicks = UNSTABLE_INTERVAL
        }
    }

    /** Enough hits on the real one and it swaps places with one of the fakes. */
    private fun finalShadowHit(shadow: FinalShadow) {
        if (!shadow.real || ++shadow.hits < 1 + raid.partySize * 2) return
        shadow.hits = 0
        val swap = finalShadows.filter { it !== shadow }.randomOrNull() ?: return
        shadow.npc.anim("seq.npc_akkha_teleport_disappear_spear")
        swap.npc.anim("seq.npc_akkha_teleport_disappear_spear")
        later(1) {
            val here = shadow.npc.coords
            PathingEntityCommon.telejump(shadow.npc, deps.collision, swap.npc.coords)
            PathingEntityCommon.telejump(swap.npc, deps.collision, here)
            shadow.npc.anim("seq.npc_akkha_teleport_appear_spear")
            swap.npc.anim("seq.npc_akkha_teleport_appear_spear")
        }
    }

    private fun realShadowDied(real: FinalShadow) {
        real.npc.anim("seq.npc_akkha_death_spear")
        for (shadow in finalShadows) if (shadow !== real) despawn(shadow.npc)
        complete()
    }

    // -------------------------------------------------------------- damage

    /** Immunities: his form's weakness only, never on a shaded quadrant; shadows and the final stand. */
    override fun modifyHit(npc: Npc, hit: HitInfo) {
        if (npc == akkha) {
            if (standing || vanished) {
                hit.damage = 0
                return
            }
            if (hit.fromPlayer) {
                if (onShadedQuadrant()) {
                    hit.attacker?.mes("<col=ef0083>Akkha is currently immune to your attacks, but his shadows are still disrupted.</col>")
                    hit.damage = 0
                }
                val weakness = when (style) {
                    HitType.Melee -> HitType.Magic
                    HitType.Ranged -> HitType.Melee
                    else -> HitType.Ranged
                }
                if (hit.type != weakness) hit.damage = 0
            }
            if (hit.damage >= npc.hitpoints) {
                hit.damage = max(0, npc.hitpoints - 1)
                finalStand()
            }
            return
        }
        shadows.firstOrNull { it?.npc == npc }?.let { shadow ->
            if (shadow.immune) {
                hit.attacker?.mes("<col=ff289d>This shadow is currently immune to your attacks.</col>")
                hit.damage = 0
                return
            }
            if (hit.damage >= npc.hitpoints) {
                hit.damage = max(0, npc.hitpoints - 1)
                shadowDied(shadow)
            }
            return
        }
        finalShadows.firstOrNull { it.npc == npc }?.let { shadow ->
            if (!shadow.real || hit.type != HitType.Melee) hit.damage = 0
            finalShadowHit(shadow)
            if (shadow.real && hit.damage >= npc.hitpoints) {
                hit.damage = max(0, npc.hitpoints - 1)
                realShadowDied(shadow)
            }
            return
        }
        hit.damage = 0
    }

    // -------------------------------------------------------------- geometry

    private fun quadrantTiles(quadrant: Int): List<CoordGrid> =
        AkkhaTables.QUADRANT_COLUMNS[quadrant].flatMap { (x, first, last) -> (first..last).map { CoordGrid(x, it, LEVEL) } }

    private fun chebyshev(a: CoordGrid, b: CoordGrid): Int = max(abs(a.x - b.x), abs(a.z - b.z))

    private fun distanceTo(npc: Npc, coords: CoordGrid): Int {
        val at = npc.coords
        val dx = if (coords.x < at.x) at.x - coords.x else max(0, coords.x - (at.x + npc.size - 1))
        val dz = if (coords.z < at.z) at.z - coords.z else max(0, coords.z - (at.z + npc.size - 1))
        return max(dx, dz)
    }

    /** Beside his footprint, not on a diagonal corner. */
    private fun withinReach(npc: Npc, player: Player): Boolean {
        val at = npc.coords
        val target = player.coords
        val dx = if (target.x < at.x) at.x - target.x else max(0, target.x - (at.x + npc.size - 1))
        val dz = if (target.z < at.z) at.z - target.z else max(0, target.z - (at.z + npc.size - 1))
        return max(dx, dz) <= 1 && !(dx == 1 && dz == 1)
    }

    private fun type(name: String) = requireNotNull(ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC))) { "Missing npc type: $name" }

    companion object {
        /** Melee, ranged and magic forms, in the order he cycles them. */
        val FORMS = listOf("npc.akkha_melee", "npc.akkha_range", "npc.akkha_mage")

        /** Every NPC the room scripts, for the hit and AI hooks. */
        val NPC_TYPES =
            FORMS + listOf(
                "npc.akkha_shadow", "npc.akkha_shadow_enrage", "npc.akkha_enrage", "npc.akkha_enrage_orb",
                "npc.akkha_trail_orb_darkness", "npc.akkha_trail_orb_lightning", "npc.akkha_trail_orb_freeze", "npc.akkha_trail_orb_burn",
            )

        private const val LEVEL = 1
        private val SPAWN = CoordGrid(3673, 5407, LEVEL)
        private val MEMORY_TILE = CoordGrid(3680, 5406, LEVEL)
        private val QUADRANT_BASE = CoordGrid(3681, 5408, LEVEL)
        private val QUADRANT_ORIGINS =
            listOf(CoordGrid(3681, 5408, LEVEL), CoordGrid(3681, 5407, LEVEL), CoordGrid(3680, 5407, LEVEL), CoordGrid(3680, 5408, LEVEL))
        private val SHADOW_TILES =
            listOf(CoordGrid(3685, 5412, LEVEL), CoordGrid(3685, 5401, LEVEL), CoordGrid(3674, 5401, LEVEL), CoordGrid(3674, 5412, LEVEL))
        private val QUADRANT_LIGHTS =
            listOf(
                "loc.akkha_symbol_glow_darkness" to CoordGrid(3682, 5409, LEVEL),
                "loc.akkha_symbol_glow_lightning" to CoordGrid(3682, 5406, LEVEL),
                "loc.akkha_symbol_glow_freeze" to CoordGrid(3679, 5406, LEVEL),
                "loc.akkha_symbol_glow_burn" to CoordGrid(3679, 5409, LEVEL),
            )
        private val QUADRANT_GRAPHICS =
            listOf("spotanim.akkha_darkness", "spotanim.akkha_lightning", "spotanim.akkha_freeze", "spotanim.akkha_burn")
        private val QUADRANT_SOUNDS = intArrayOf(5591, 3887, 173, 156)
        private val TRAIL_ORBS =
            listOf("npc.akkha_trail_orb_darkness", "npc.akkha_trail_orb_lightning", "npc.akkha_trail_orb_freeze", "npc.akkha_trail_orb_burn")
        private val PROTECTION_PRAYERS =
            listOf("varbit.prayer_protectfrommelee", "varbit.prayer_protectfrommissiles", "varbit.prayer_protectfrommagic")

        private const val SYNTH_STYLE = 5585
        private const val SYNTH_SYMBOL = 5667
        private const val SYNTH_QUADRANT = 5727
        private const val SYNTH_TRAIL = 5722
        private const val SYNTH_FIRE = 4827
        private const val SYNTH_RANGED_HIT = 5640
        private const val SYNTH_MAGIC_HIT = 5774

        private const val ATTACK_SPEED = 6
        private const val MAX_STYLE = 22
        private const val MAX_QUADRANT = 14
        private const val MAX_TRAIL = 13
        private const val MAX_DETONATION = 15
        private const val MAX_UNSTABLE = 13
        private const val PRAYER_MELEE = 0.25
        private const val PRAYER_RANGED_MAGIC = 0.15
        private const val SHADOW_TIMER = 50
        private const val TRAIL_TICKS = 22
        private const val DETONATION_TICKS = 10
        private const val TRAIL_ORB_LIFE = 8
        private const val UNSTABLE_INTERVAL = 3
        private const val FINAL_SHARE = 0.2
    }
}
