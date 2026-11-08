package org.rsmod.content.minigames.fracturedarchive.raid

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.HitType
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

/**
 * Bork and the Smorks (section 1, east). Bork chases a player beating his gong; the Smorks' cannon
 * tower shells the rest of the party. Its heavy cannonball dazes Bork if it lands on him, and he
 * then stomps the room flat but for the tower's shadow.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause), from spectator captures of four fights and the Wiki:
 * - Bork (4x4) and the Smorks' tower (3x3) face the entrance. Hitpoints by party size: Bork
 *   1,500/2,180/2,810, the Smorks about 40% of that. Flat armour: Bork 10 (none while dazed, 2
 *   against magic), the Smorks 2.
 * - Bork's gong: eight ticks in, then every 7, 6, 5 or 4 ticks as the tempo rises, two strikes two
 *   ticks apart. The second shakes the tiles touching him; the first reaches his target when they
 *   stand two or three tiles off.
 * - The Smorks: volleys of bones (ranged) or potions (magic) at everyone but Bork's target; napalm
 *   (a splash towards the tower, then oil for 199 ticks: 6-7 a tick and a burn); the heavy
 *   cannonball at a player other than Bork's target. Landing on Bork dazes him; 14 ticks later he
 *   stomps: four shockwaves over the arena, safe only in the tower's shadow. Missing him, he stomps
 *   anyway.
 * - The tempo rises at the Smorks' 75/50/25%. Bork dead: the Smorks frenzy (a volley at everyone
 *   every two ticks, napalm between). The room is won when both have fallen.
 * Every damage figure is an estimate in the source (a spectator sees no damage on players).
 */
internal class BorkRoom(raid: TfaRaid, deps: TfaDeps) : TfaRoom(raid, deps) {
    override val key = "BORK"
    override val name = "Bork"
    override val music = 888
    override val section = 1
    override val arrival = CoordGrid(4173, 5599, 0)
    override val transporter = CoordGrid(4184, 5599, 0)
    override val navigator = CoordGrid(4184, 5599, 0)

    lateinit var bork: Npc

        private set

    override val bossNpc: Npc? get() = if (::bork.isInitialized) bork else null
    lateinit var smork: Npc
        private set

    private val oil = HashMap<CoordGrid, LocInfo>()
    private val burns = HashMap<Player, Int>()
    private var tempo = 0
    private var stunned = false
    private var stomping = false
    private var borkDead = false
    private var smorkDead = false
    private var target: Player? = null
    private var nextGong = 0
    private var nextBurn = 0
    private var stompSide = 0
    private var barValue = -1

    override fun onBuild() {
        bork = spawn(NPC_BORK, BORK_TILE)
        smork = spawn(NPC_SMORK, SMORK_TILE)
        val west = raid.toInstance(BORK_TILE.translate(-5, 0))
        bork.faceSquare(west)
        smork.faceSquare(west)
        // The tower stops projectiles (captured: invisible block-range locs on its 3x3).
        for (dx in 0 until 3) for (dz in 0 until 3) placeLoc("loc.invisible_type8_blockrange", SMORK_TILE.translate(dx, dz))
    }

    override fun onStart() {
        setHitpoints(bork, scaled(BORK_HP))
        setHitpoints(smork, scaled(SMORK_HP))
        for (player in fighters()) deps.bossBar.onOpen(player, bork)
        sound(12769)
        setTarget(fighters().firstOrNull { inArena(raid.toStatic(it.coords)) } ?: fighters().firstOrNull())
        nextGong = now + FIRST_GONG
        smorkCycle(FIRST_VOLLEY, first = true)
    }

    override fun clearHazards() {
        for (loc in oil.values.toList()) removeLoc(loc)
        oil.clear()
        burns.clear()
        tempo = 0
        stunned = false
        stomping = false
        borkDead = false
        smorkDead = false
        target = null
        nextGong = 0
        nextBurn = 0
        stompSide = 0
        barValue = -1
    }

    override fun tick(token: RoomLifecycle.Active) {
        if (!isStarted) return
        for (npc in listOf(bork, smork)) if (npc.mode != null) npc.noneMode()
        burnOil()
        if (!borkDead && !stunned && !stomping) {
            chase()
            if (now >= nextGong) gong()
        }
        syncBar()
        checkTempo()
    }

    // ---------------------------------------------------------------- Bork

    private fun setTarget(player: Player?) {
        target = player
        if (player != null) bork.facePlayer(player) else bork.resetFaceEntity()
    }

    /** He follows his target until he is beside them. */
    private fun chase() {
        if (target !in fighters()) setTarget(fighters().randomOrNull())
        val target = target ?: return
        if (distanceTo(bork, target.coords) <= 1) return
        bork.walk(target.coords)
    }

    /** Two strikes two ticks apart. The first reaches his target two or three tiles off. */
    private fun gong() {
        nextGong = now + GONG[tempo]
        val reach = target?.let { distanceTo(bork, it.coords) } ?: 1
        strikeGong(if (reach in 2..3) reach else 1)
        later(GONG_SECOND) { strikeGong(1) }
    }

    private fun strikeGong(rings: Int) {
        if (borkDead || stunned || stomping) return
        bork.anim("seq.npc_bork_gong_melee01")
        sound(10051)
        val origin = raid.toStatic(bork.coords).translate(2, 2)
        for (d in 1..rings) {
            for (tile in ring(bork, d)) graphicAt(DUST, tile, delay = abs(tile.x - origin.x) + abs(tile.z - origin.z))
        }
        for (player in fighters()) {
            val distance = distanceTo(bork, player.coords)
            if (distance in 1..rings) strike(bork, player, HitType.Melee, GONG_DAMAGE, 1, 0.5)
        }
    }

    /** The tiles at distance [d] from an NPC's footprint, on the arena, the tower left out (real map). */
    private fun ring(npc: Npc, d: Int): List<CoordGrid> {
        val at = raid.toStatic(npc.coords)
        val tiles = ArrayList<CoordGrid>()
        for (x in at.x - d until at.x + npc.size + d) {
            for (z in at.z - d until at.z + npc.size + d) {
                val tile = CoordGrid(x, z, 0)
                if (footprintDistance(at, npc.size, tile) == d && inArena(tile) && !onTower(tile)) tiles += tile
            }
        }
        return tiles
    }

    // ---------------------------------------------------------------- the Smorks

    /** One of their cycles: volleys, napalm, volleys, the heavy cannonball. */
    private fun smorkCycle(delay: Int, first: Boolean = false) {
        val before = if (first) 1 else deps.random.of(2, 3)
        val after = if (first) deps.random.of(1, 2) else 4 - before
        var at = delay
        repeat(before) {
            smorkLater(at) { volley() }
            at += spacing()
        }
        smorkLater(at) { napalm() }
        at += NAPALM_CAST + 2 * spacing() - 1
        repeat(after) {
            smorkLater(at) { volley() }
            at += spacing()
        }
        smorkLater(at) { heavyCannonball() }
    }

    private fun spacing(): Int = SPACING[tempo]

    private fun smorkLater(ticks: Int, action: () -> Unit) = later(ticks) { if (!smorkDead && !borkDead) action() }

    /** A volley at every player but Bork's target, all bones (ranged) or all potions (magic). */
    private fun volley(everyone: Boolean = false) {
        val targets = fighters().filter { everyone || it != target }
        if (targets.isEmpty()) return
        val magic = deps.random.randomBoolean()
        val projectile = if (magic) "spotanim.vfx_smork_mage_attack_projanim01" else "spotanim.vfx_smork_range_attack_projanim01"
        val flight = if (everyone) FLIGHT.last() else FLIGHT[tempo]
        smork.anim("seq.npc_smork_cannon_attack01")
        smork.faceSquare(targets.random().coords)
        for (player in targets) {
            projectile(smork, player, projectile, delay = 0, end = flight, angle = 20, startHeight = 270, endHeight = 100)
            strike(smork, player, if (magic) HitType.Magic else HitType.Ranged, VOLLEY_DAMAGE, flightTicks(flight), 0.0)
        }
    }

    /** Napalm at a player: the line, the cast a tick later, the splash four after it, then oil. */
    private fun napalm() {
        val player = fighters().randomOrNull() ?: return
        smork.say(NAPALM_LINES.random())
        sound(NAPALM_VOICES.random())
        smork.faceSquare(player.coords)
        val at = raid.toStatic(player.coords)
        later(NAPALM_CAST) {
            if (smorkDead) return@later
            smork.anim("seq.npc_smork_cannon_attack01")
            sound(12240)
            graphicAt("spotanim.gargboss_debris_shadow_120", at)
            later(NAPALM_LANDS) { napalmLands(at) }
        }
    }

    private fun napalmLands(at: CoordGrid) {
        val tiles = splash(at)
        for (tile in tiles) {
            val delay = 3 * max(abs(tile.x - at.x), abs(tile.z - at.z))
            graphicAt("spotanim.vfx_smork_napalm_fire_spotanim01", tile, delay = delay)
            graphicAt("spotanim.vfx_smork_napalm_splat_spotanim01" + ROTATIONS.random(), tile, delay = delay)
        }
        sound(12239)
        for (player in fighters()) {
            if (raid.toStatic(player.coords) in tiles) damage(smork, player, deps.random.of(NAPALM_DAMAGE / 2, NAPALM_DAMAGE))
        }
        if (!borkDead && tiles.any { distanceTo(bork, raid.toInstance(it)) == 0 }) {
            damageNpc(smork, bork, deps.random.of(NAPALM_ON_BORK / 2, NAPALM_ON_BORK))
        }
        later(1) { spill(tiles) }
    }

    /** Oil on the splash's tiles, turned at random, for 199 ticks. */
    private fun spill(tiles: List<CoordGrid>) {
        for (tile in tiles) {
            oil.remove(tile)?.let { removeLoc(it) }
            val loc = placeLoc("loc.tfa_bork_ragged_tile", tile, LocShape.CentrepieceStraight, LocAngle[deps.random.of(0, 3)])
            oil[tile] = loc
            later(OIL_LASTS) {
                if (oil[tile] != loc) return@later
                oil.remove(tile)
                removeLoc(loc)
            }
        }
    }

    /** Oil: 6-7 a tick and a burn of 2 every four ticks, five times. */
    private fun burnOil() {
        for (player in fighters()) {
            if (raid.toStatic(player.coords) in oil) {
                damage(smork, player, deps.random.of(6, 7))
                burns[player] = BURN_HITS
            }
        }
        if (now < nextBurn) return
        nextBurn = now + BURN_EVERY
        for ((player, left) in burns.toList()) {
            if (left <= 0 || player !in fighters()) {
                burns.remove(player)
                continue
            }
            burns[player] = left - 1
            damage(smork, player, BURN_DAMAGE)
        }
    }

    /** The heavy cannonball at a player who isn't Bork's target, for him to be lured onto. */
    private fun heavyCannonball() {
        val others = fighters().filter { it != target }
        val player = (others.ifEmpty { fighters() }).randomOrNull() ?: return
        smork.say("Big bomb! Bork watch out!")
        smork.faceSquare(player.coords)
        later(BOMB_CAST) {
            if (smorkDead) return@later
            val at = raid.toStatic(player.coords)
            smork.anim("seq.npc_smork_big_cannon_attack01")
            sound(12248)
            graphicAt("spotanim.gargboss_debris_shadow_150", at)
            later(BOMB_LANDS) { cannonballLands(at) }
        }
    }

    private fun cannonballLands(at: CoordGrid) {
        for (player in fighters()) {
            val p = raid.toStatic(player.coords)
            if (max(abs(p.x - at.x), abs(p.z - at.z)) <= 1) damage(smork, player, deps.random.of(BOMB_DAMAGE / 2, BOMB_DAMAGE))
        }
        if (borkDead) return
        if (distanceTo(bork, raid.toInstance(at)) == 0) {
            daze()
        } else {
            later(MISSED_STOMP) { stomp("Bork think it stomp time now!") }
            smorkCycle(AFTER_DAZE)
        }
    }

    // ---------------------------------------------------------------- the daze and the stomp

    /** Dazed for 14 ticks: no armour; then he stomps. */
    private fun daze() {
        stunned = true
        bork.anim("seq.npc_bork_14_cycle_stun01")
        bork.spotanim("spotanim.vfx_bork_14_cycle_stun_spotanim01")
        bork.say("Oof.")
        if (!smorkDead) smork.say(SORRY_LINES.random())
        for (synth in intArrayOf(3201, 12273, 12758, 12249)) sound(synth)
        later(STOMP_IN) { stomp("Bork very angry!!") }
        smorkCycle(AFTER_DAZE)
    }

    /** The stomp: four shockwaves 3, 6, 9 and 12 ticks in; a new target at 15; the gong at 19. */
    private fun stomp(line: String) {
        if (borkDead) return
        stomping = true
        stunned = false
        bork.say(line)
        bork.anim("seq.npc_bork_enraged_stomp_attack_in01")
        later(STOMP) {
            if (borkDead) return@later
            bork.anim("seq.npc_bork_enraged_stomp_attack01")
            bork.spotanim("spotanim.vfx_bork_enraged_stomp_spotanim01")
        }
        SHOCKWAVES.forEachIndexed { i, at -> later(at) { shockwave(i) } }
        later(RECOVER) { if (!borkDead) bork.anim("seq.npc_bork_enraged_stomp_attack_cycle_and_out01") }
        later(RETARGET) {
            if (borkDead) return@later
            setTarget(fighters().randomOrNull())
            target?.let { bork.say("Bork smash ${it.displayName.ifBlank { it.username }} now.") }
        }
        later(GONG_RESUMES) {
            stomping = false
            nextGong = now
        }
    }

    /** A shockwave over the arena from one of his feet, but the tower's shadow; with the Smorks gone, all of it. */
    private fun shockwave(index: Int) {
        if (borkDead) return
        val foot = foot(index)
        sound(10051)
        for (x in ARENA_MIN_X..ARENA_MAX_X) {
            for (z in ARENA_MIN_Z..ARENA_MAX_Z) {
                val tile = CoordGrid(x, z, 0)
                if (!inArena(tile) || onTower(tile) || shadowed(tile)) continue
                graphicAt(DUST, tile, delay = abs(x - foot.x) + abs(z - foot.z))
            }
        }
        for (player in fighters()) {
            val at = raid.toStatic(player.coords)
            if (inArena(at) && !shadowed(at)) damage(bork, player, deps.random.of(0, SHOCKWAVE_DAMAGE))
        }
    }

    /** The foot a shockwave rolls out from: the two on the side facing his target, in turn. */
    private fun foot(index: Int): CoordGrid {
        val at = raid.toStatic(bork.coords)
        if (index == 0) {
            val p = target?.let { raid.toStatic(it.coords) }
            val px = p?.x?.toDouble() ?: (at.x + 1.5)
            val pz = p?.z?.toDouble() ?: (at.z - 1.0)
            val angle = atan2(pz - (at.z + 1.5), px - (at.x + 1.5))
            stompSide = ((((angle / (PI / 4)).roundToInt() + 1) % 8) + 8) % 8
        }
        val (dx, dz) = FEET[(stompSide + index % 2) % 8]
        return at.translate(dx, dz)
    }

    /** In the tower's shadow: every line from his middle 2x2 to the tile passes over the tower. */
    private fun shadowed(tile: CoordGrid): Boolean {
        if (smorkDead) return false
        val at = raid.toStatic(bork.coords)
        val origins = listOf(1.5 to 1.5, 2.5 to 1.5, 1.5 to 2.5, 2.5 to 2.5).map { (dx, dz) -> at.x + dx to at.z + dz }
        val targets = listOf(0.3 to 0.3, 0.7 to 0.3, 0.3 to 0.7, 0.7 to 0.7).map { (dx, dz) -> tile.x + dx to tile.z + dz }
        return origins.all { (ox, oz) -> targets.all { (tx, tz) -> overTower(ox, oz, tx, tz) } }
    }

    private fun checkTempo() {
        if (smorkDead || tempo >= TEMPO_AT.size) return
        val percent = 100 * smork.hitpoints / max(1, smork.baseHitpointsLvl)
        if (percent > TEMPO_AT[tempo]) return
        val (borkLine, smorkLine) = TEMPO_LINES[tempo]
        tempo++
        if (!borkDead) bork.say(borkLine)
        smork.say(smorkLine)
    }

    // ---------------------------------------------------------------- damage and deaths

    /** Flat armour; neither falls to a hit, the room decides. */
    override fun modifyHit(npc: Npc, hit: HitInfo) {
        if ((npc == bork && borkDead) || (npc == smork && smorkDead)) {
            hit.damage = 0
            return
        }
        val armour =
            when (npc) {
                bork -> if (stunned) 0 else if (hit.type == HitType.Magic) 2 else 10
                smork -> 2
                else -> 0
            }
        if (hit.fromPlayer) hit.damage = max(0, hit.damage - armour)
        if (hit.damage >= npc.hitpoints) {
            hit.damage = max(0, npc.hitpoints - 1)
            if (npc == bork) borkFalls() else if (npc == smork) smorkFalls()
        }
    }

    private fun borkFalls() {
        if (borkDead) return
        borkDead = true
        bork.resetFaceEntity()
        bork.anim("seq.npc_bork_death01")
        bork.spotanim("spotanim.vfx_bork_death_spotanim01")
        bork.say("Smorks... avenge... Bork.")
        later(BORK_GONE) {
            despawn(bork)
            if (!smorkDead) smork.say("Human die for that!")
            later(FRENZY_AFTER) { frenzy(deps.random.of(2, 3)) }
            checkWon()
        }
    }

    /** Bork gone: a volley at everyone every two ticks, napalm between. */
    private fun frenzy(volleys: Int) {
        if (smorkDead) return
        if (volleys == 0) {
            napalm()
            later(NAPALM_CAST + 3) { frenzy(FRENZY_VOLLEYS) }
            return
        }
        volley(everyone = true)
        later(FRENZY) { frenzy(volleys - 1) }
    }

    private fun smorkFalls() {
        if (smorkDead) return
        smorkDead = true
        smork.say("Uh oh.")
        sound(12761)
        later(SMORK_GRAPHICS) {
            smork.spotanim("spotanim.vfx_smork_death_explosion_spotanim01")
            smork.spotanim("spotanim.vfx_smork_goblins_death_spotanim01", slot = 1)
            smork.spotanim("spotanim.vfx_smork_tower_death_spotanim01", slot = 2)
            sound(12251)
        }
        later(SMORK_GONE) {
            despawn(smork)
            checkWon()
        }
        // Without the Smorks no cannonball dazes him: he stomps on his own, the whole arena.
        if (!borkDead) stompAlone()
    }

    private fun stompAlone() {
        later(STOMP_ALONE) {
            if (borkDead || isCompleted) return@later
            if (!stunned && !stomping) stomp("Bork think it stomp time now!")
            stompAlone()
        }
    }

    private fun checkWon() {
        if (borkDead && smorkDead && isStarted && !owns(smork) && !owns(bork)) complete()
    }

    /** The oil crumbles. */
    override fun onComplete() {
        for (player in roomPlayers()) deps.bossBar.onClose(player, bork)
        for ((tile, loc) in oil) {
            graphicAt("spotanim.vfx_smork_napalm_despawn_spotanim01" + ROTATIONS.random(), tile)
            removeLoc(loc)
        }
        oil.clear()
    }

    private fun syncBar() {
        val current = if (borkDead) 0 else bork.hitpoints
        if (current == barValue) return
        barValue = current
        for (player in fighters()) deps.bossBar.onUpdate(player, bork, current, bork.baseHitpointsLvl)
    }

    // ---------------------------------------------------------------- geometry (real map)

    private fun distanceTo(npc: Npc, coords: CoordGrid): Int = footprintDistance(npc.coords, npc.size, coords)

    private fun footprintDistance(at: CoordGrid, size: Int, tile: CoordGrid): Int {
        val dx = if (tile.x < at.x) at.x - tile.x else if (tile.x >= at.x + size) tile.x - (at.x + size - 1) else 0
        val dz = if (tile.z < at.z) at.z - tile.z else if (tile.z >= at.z + size) tile.z - (at.z + size - 1) else 0
        return max(dx, dz)
    }

    /** The napalm's splash from a tile towards the tower (or away from it on its doorstep), on the arena. */
    private fun splash(at: CoordGrid): List<CoordGrid> {
        var dx = SMORK_TILE.x + 1 - at.x
        var dz = SMORK_TILE.z + 1 - at.z
        if (max(abs(dx), abs(dz)) <= 3) {
            dx = -dx
            dz = -dz
        }
        val sx = dx.sign.takeIf { it != 0 } ?: 1
        val sz = dz.sign.takeIf { it != 0 } ?: 1
        val offsets =
            when {
                abs(dx) > 2 * abs(dz) -> SPLASH_STRAIGHT.map { (a, b) -> a * sx to b }
                abs(dz) > 2 * abs(dx) -> SPLASH_STRAIGHT.map { (a, b) -> b to a * sz }
                else -> SPLASH_DIAGONAL.map { (a, b) -> a * sx to b * sz }
            }.toMutableList()
        val beside = NEIGHBOURS.filter { it !in offsets }.shuffled().take(deps.random.of(0, DRIPS))
        offsets += beside
        return offsets.map { (ox, oz) -> at.translate(ox, oz) }.filter { inArena(it) && !onTower(it) }
    }

    private fun onTower(tile: CoordGrid): Boolean = tile.x in SMORK_TILE.x..SMORK_TILE.x + 2 && tile.z in SMORK_TILE.z..SMORK_TILE.z + 2

    private fun overTower(ox: Double, oz: Double, tx: Double, tz: Double): Boolean {
        val steps = 64
        for (i in 1 until steps) {
            val px = ox + (tx - ox) * i / steps
            val pz = oz + (tz - oz) * i / steps
            if (px >= SMORK_TILE.x && px <= SMORK_TILE.x + 3 && pz >= SMORK_TILE.z && pz <= SMORK_TILE.z + 3) return true
        }
        return false
    }

    /** The arena: its square, the four corners cut. */
    private fun inArena(tile: CoordGrid): Boolean {
        if (tile.x !in ARENA_MIN_X..ARENA_MAX_X || tile.z !in ARENA_MIN_Z..ARENA_MAX_Z) return false
        return !((tile.x == ARENA_MIN_X || tile.x == ARENA_MAX_X) && (tile.z == ARENA_MIN_Z || tile.z == ARENA_MAX_Z))
    }

    /** A projectile's client-cycle flight in game ticks (30 cycles a tick), rounded up. */
    private fun flightTicks(cycles: Int): Int = maxOf(1, (cycles + 29) / 30)

    companion object {
        const val NPC_BORK = "npc.tfa_bork"
        const val NPC_SMORK = "npc.tfa_smork"
        val NPC_TYPES = listOf(NPC_BORK, NPC_SMORK)

        private val BORK_TILE = CoordGrid(4194, 5603, 0)
        private val SMORK_TILE = CoordGrid(4190, 5598, 0)
        private const val ARENA_MIN_X = 4184
        private const val ARENA_MAX_X = 4198
        private const val ARENA_MIN_Z = 5591
        private const val ARENA_MAX_Z = 5607

        private val BORK_HP = mapOf(2 to 1500, 3 to 2180, 4 to 2810)
        private val SMORK_HP = mapOf(2 to 600, 3 to 870, 4 to 1120)

        private const val FIRST_GONG = 8
        private val GONG = intArrayOf(7, 6, 5, 4)
        private const val GONG_SECOND = 2
        private const val FIRST_VOLLEY = 13
        private val SPACING = intArrayOf(7, 6, 5, 4)
        private const val AFTER_DAZE = 39
        private const val NAPALM_CAST = 1
        private const val NAPALM_LANDS = 4
        private const val OIL_LASTS = 199
        private const val BOMB_CAST = 2
        private const val BOMB_LANDS = 5
        private const val STOMP_IN = 14
        private const val STOMP = 2
        private val SHOCKWAVES = intArrayOf(3, 6, 9, 12)
        private const val RECOVER = 8
        private const val RETARGET = 15
        private const val GONG_RESUMES = 19
        private const val MISSED_STOMP = 2
        private const val STOMP_ALONE = 45
        private const val BORK_GONE = 7
        private const val FRENZY_AFTER = 4
        private const val FRENZY = 2
        private const val FRENZY_VOLLEYS = 5
        private const val SMORK_GRAPHICS = 2
        private const val SMORK_GONE = 9
        private const val BURN_EVERY = 4
        private const val BURN_HITS = 5
        private val FLIGHT = intArrayOf(150, 120, 90, 90)

        private const val GONG_DAMAGE = 30
        private const val VOLLEY_DAMAGE = 25
        private const val NAPALM_DAMAGE = 35
        private const val NAPALM_ON_BORK = 50
        private const val BURN_DAMAGE = 2
        private const val BOMB_DAMAGE = 40
        private const val SHOCKWAVE_DAMAGE = 35

        private const val DUST = "spotanim.tfa_wave_dust_short"
        private val ROTATIONS = listOf("", "_90", "_180", "_270")
        private val NAPALM_LINES = listOf("Burny gloop!", "Fireeeeeeeeee!", "Hot stuff!")
        private val SORRY_LINES = listOf("Bork! We sorry! No go!", "No! Fearless leader!", "That you fault!")
        private val TEMPO_LINES =
            listOf(
                "Bork get into it!" to "Smorks go faster!",
                "Bork make fast drum!" to "Smorks feeling drum beat now!",
                "Bork maximum crush!" to "Smorks go fastest!",
            )
        private val NAPALM_VOICES = listOf(12747, 12748, 12750, 12751, 12752, 12753, 12754, 12755, 12756)
        private val TEMPO_AT = intArrayOf(75, 50, 25)

        private val SPLASH_STRAIGHT = listOf(0 to 0, 1 to -1, 1 to 0, 1 to 1, 2 to -1, 2 to 0, 2 to 1)
        private val SPLASH_DIAGONAL = listOf(0 to 0, 1 to 1, 1 to 2, 2 to 1, 2 to 2)
        private val NEIGHBOURS = listOf(-1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1)
        private const val DRIPS = 2

        /** His footprint's edge tiles but the corners, anticlockwise from the south edge's east one. */
        private val FEET = listOf(2 to 0, 3 to 1, 3 to 2, 2 to 3, 1 to 3, 0 to 2, 0 to 1, 1 to 0)
    }
}
