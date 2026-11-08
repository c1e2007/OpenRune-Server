package org.rsmod.content.minigames.fracturedarchive.raid

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import org.rsmod.api.combat.commons.CombatEffects
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.hit.HitType
import org.rsmod.game.loc.LocInfo
import org.rsmod.map.CoordGrid

/**
 * The Archive Guardian, the first room. The Inert Guardian waits in the middle of the Nexus until
 * someone touches it; then it flies, shielded, and only grounds when its shield breaks.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause), which built it from rsprox captures of live (a duo
 * fighting it, four kills watched) and the Wiki:
 * - Touch: "Begin the challenge?", then "Challenge started: Archive Guardian." and its music.
 *   Five ticks later it wakes and the four batteries are charged. Its shield, the batteries and
 *   its health (twice the shield) scale with the party: 550/180/1,100 for two up to 1,260/400/2,520
 *   for five.
 * - Flying, it acts every 5 ticks: a ranged attack (landing four ticks later), and every fifth a
 *   special growing two mushrooms per player, one beside them and one three tiles off. A ripe
 *   mushroom bursts on a player beside it and poisons them. A target 7+ tiles away makes it swoop
 *   at them; a player under it is hit in melee. Melee can't reach it in the air.
 * - Shield broken: it lands. On the ground it doesn't attack; vines rise beside each player every
 *   three ticks from five ticks in. The first landing lasts 35 ticks (41 for five); later ones end
 *   three ticks after its health drops below the next third. Then it takes off with a full shield.
 * - Enraged (below a third): in the air with no ranged attacks; every 20 ticks a special, then
 *   "The Archive Guardian focuses intently on you!" and ten ticks later 43 damage through prayer.
 *   A charged battery within four tiles takes the beam instead (the player takes 20) and breaks,
 *   taking 40% of the shield; the second break grounds it for good, where it keeps its special,
 *   dives at its target and beams until it dies.
 * Damage other than the beam's, the swoop and the reach of vines, mushrooms and batteries are
 * estimates in the source.
 */
internal class GuardianRoom(raid: TfaRaid, deps: TfaDeps) : TfaRoom(raid, deps) {
    override val key = "GUARDIAN"
    override val name = "Archive Guardian"
    override val announce = true
    override val music = MUSIC
    override val arrival = TfaCoords.RAID_ARRIVAL

    /** The Nexus' doors on this level: all shut until the Guardian falls. */
    private val doors = HashMap<Int, Map<String, LocInfo>>()

    private enum class Phase { Inert, Waking, Flying, Landing, Grounded, Dead }

    private class Mushroom(val tile: CoordGrid, var loc: LocInfo, var ripe: Boolean = false, var burstAt: Int = 0)

    private var phase = Phase.Inert
    lateinit var guardian: Npc

        private set
    override val bossNpc: Npc? get() = if (::guardian.isInitialized) guardian else null
    private val batteries = ArrayList<Npc>()
    private val brokenBatteries = HashSet<Npc>()
    private val mushrooms = ArrayList<Mushroom>()
    private val vines = HashSet<Npc>()

    private var maxShield = 0
    private var maxHealth = 0
    private var health = 0
    private var landings = 0
    private var enraged = false
    private var final = false
    private var batteriesBroken = 0
    private var attacks = 0
    private var nextAttack = 0
    private var nextSwoop = 0
    private var nextEnrageSpecial = 0
    private var thirdsLeft = 2
    private var takingOff = false
    private var barValue = -1
    private var nextIdleGraphic = 0

    val isInert: Boolean
        get() = phase == Phase.Inert

    override fun onBuild() {
        guardian = spawn(NPC_START, GUARDIAN_TILE)
        guardian.faceSquare(raid.toInstance(GUARDIAN_TILE.translateZ(-5)))
        for (tile in BATTERY_TILES) batteries += spawn(NPC_BATTERY_INACTIVE, tile)
        for (section in 1..3) doors[section] = TfaNexus.placeSection(this, section, 0, open = false)
    }

    /** The Guardian has fallen: section 1's doors open on its level, "slightly" then fully. */
    override fun onComplete() {
        fun swap(opened: Boolean) {
            doors[1]?.values?.forEach { removeLoc(it) }
            doors[1] = TfaNexus.placeSection(this, 1, 0, open = true, opened = opened)
        }
        swap(false)
        later(TfaNexus.DOOR_OPENS) { swap(true) }
    }

    /** Once a side is taken, the other door of that section closes. */
    fun closeOtherSide(section: Int, taken: String) {
        val placed = doors[section] ?: return
        val other = if (taken == "west") "east" else "west"
        val loc = placed[other] ?: return
        doors[section] = placed + (other to replaceLoc(loc, TfaNexus.CLOSED_DOOR))
    }

    /** "Touch": the challenge begins. */
    fun touched() {
        if (phase == Phase.Inert) start()
    }

    override fun onStart() {
        phase = Phase.Waking
        maxShield = scaled(SHIELD)
        maxHealth = maxShield * 2
        health = maxHealth
        guardian.spotanim(SPOT_SPAWN)
        guardian.anim(SEQ_SPAWN)
        later(TRANSFORM) { wake() }
    }

    /** It rises as the real Guardian; the start NPC (no attack option) gives way to it. */
    private fun wake() {
        val at = guardian.coords
        despawn(guardian)
        guardian = spawn(NPC_GUARDIAN, raid.toStatic(at))
        guardian.anim(SEQ_IDLE)
        for ((index, inactive) in batteries.toList().withIndex()) {
            val tile = raid.toStatic(inactive.coords)
            despawn(inactive)
            val battery = spawn(NPC_BATTERY_ACTIVE, tile)
            setHitpoints(battery, scaled(BATTERY))
            batteries[index] = battery
        }
        fly(first = true)
        for (player in fighters()) deps.bossBar.onOpen(player, guardian)
    }

    // ---------------------------------------------------------------- flying

    private fun fly(first: Boolean = false) {
        phase = Phase.Flying
        setHitpoints(guardian, maxShield)
        attacks = 0
        nextAttack = now + if (first) 4 else ATTACK
        nextSwoop = now + 1
        nextEnrageSpecial = now + if (first) 4 else ATTACK
    }

    override fun clearHazards() {
        for (mush in mushrooms) removeLoc(mush.loc)
        mushrooms.clear()
        for (vine in vines) despawn(vine)
        vines.clear()
        brokenBatteries.clear()
        batteries.clear()
        landings = 0
        enraged = false
        final = false
        batteriesBroken = 0
        attacks = 0
        nextAttack = 0
        nextSwoop = 0
        nextEnrageSpecial = 0
        thirdsLeft = 2
        takingOff = false
        barValue = -1
        nextIdleGraphic = 0
        phase = Phase.Inert
    }

    override fun tick(token: RoomLifecycle.Active) {
        if (phase == Phase.Inert && now >= nextIdleGraphic) {
            nextIdleGraphic = now + IDLE_GRAPHIC
            guardian.spotanim(SPOT_IDLE)
        }
        if (!isStarted) return
        keepQuiet()
        tickMushrooms()
        when {
            phase == Phase.Flying && enraged -> tickEnraged()
            phase == Phase.Flying -> tickFlying()
            phase == Phase.Grounded && final -> tickEnraged()
        }
        syncBar()
    }

    /** The room drives every attack: the NPCs' own combat stays off. */
    private fun keepQuiet() {
        for (npc in listOf(guardian) + batteries + vines) if (npc.mode != null) npc.noneMode()
    }

    private fun tickFlying() {
        if (now >= nextSwoop && now < nextAttack - 1) maybeSwoop()
        if (now < nextAttack) return
        nextAttack = now + ATTACK
        attacks++
        val under = fighters().filter { isUnder(it) }
        if (under.isNotEmpty()) {
            guardian.anim(SEQ_MELEE)
            for (player in under) strike(guardian, player, HitType.Melee, MELEE, MELEE_LANDS, MELEE_PRAYED)
            return
        }
        if (attacks % SPECIAL_EVERY == 0) special() else ranged()
    }

    private fun isUnder(player: Player): Boolean {
        val dx = player.coords.x - guardian.coords.x
        val dz = player.coords.z - guardian.coords.z
        return dx in 0 until SIZE && dz in 0 until SIZE
    }

    private fun target(): Player? = fighters().randomOrNull()

    private fun centre(): CoordGrid = guardian.coords.translate(SIZE / 2, SIZE / 2)

    private fun ranged() {
        val target = target() ?: return
        guardian.facePlayer(target)
        guardian.anim(SEQ_RANGED)
        guardian.spotanim(SPOT_RANGED_CAST)
        val targets = if (deps.random.of(100) < RANGED_SPREAD_PERCENT) fighters() else listOf(target)
        for (player in targets) {
            projectile(guardian, player, SPOT_RANGED_PROJECTILE, delay = 48, end = 116, angle = 127)
            // The prayer counts as the attack is thrown; a few miss outright (~13%, captured).
            val accurate = deps.random.of(100) >= RANGED_MISS_PERCENT
            strike(guardian, player, HitType.Ranged, RANGED, RANGED_LANDS, RANGED_PRAYED, accurate)
            later(RANGED_LANDS) { if (player in fighters()) player.spotanim(SPOT_RANGED_HIT, slot = 2) }
        }
    }

    /** Two mushrooms per player: one beside them, one three tiles off. */
    private fun special() {
        guardian.anim(SEQ_SPECIAL)
        guardian.spotanim(SPOT_SPECIAL)
        for (player in fighters()) {
            for (distance in intArrayOf(1, 3)) freeTileAround(player.coords, distance)?.let { growMushroom(it) }
        }
    }

    /** A free floor tile at exactly [distance] (Chebyshev) from [coords], as a real-map tile. */
    private fun freeTileAround(coords: CoordGrid, distance: Int): CoordGrid? {
        val origin = raid.toStatic(coords)
        val ring = ArrayList<CoordGrid>()
        for (dx in -distance..distance) {
            for (dz in -distance..distance) {
                if (max(abs(dx), abs(dz)) == distance) ring += origin.translate(dx, dz)
            }
        }
        return ring.shuffled().firstOrNull { tile ->
            TfaLayout.inArchive(tile) &&
                floorFree(tile) &&
                !isUnderGuardian(tile) &&
                vines.none { raid.toStatic(it.coords) == tile } &&
                mushrooms.none { it.tile == tile }
        }
    }

    private fun isUnderGuardian(static: CoordGrid): Boolean {
        val at = raid.toStatic(guardian.coords)
        return static.x - at.x in 0 until SIZE && static.z - at.z in 0 until SIZE
    }

    /** Lands a few tiles from a far-off target (the source's estimate of how live picks it). */
    private fun maybeSwoop() {
        val target = target() ?: return
        val centre = centre()
        val distance = max(abs(target.coords.x - centre.x), abs(target.coords.z - centre.z))
        if (distance < SWOOP_FROM) return
        val sx = Integer.signum(centre.x - target.coords.x)
        val sz = Integer.signum(centre.z - target.coords.z)
        val landing = target.coords.translate(sx * SWOOP_LAND - SIZE / 2, sz * SWOOP_LAND - SIZE / 2)
        if (!TfaLayout.inArchive(raid.toStatic(landing))) return
        guardian.anim(SEQ_SWOOSH)
        swoopTo(landing)
        nextSwoop = now + ATTACK * 2
    }

    private fun swoopTo(landing: CoordGrid) {
        val start = guardian.coords
        val dx = landing.x - start.x
        val dz = landing.z - start.z
        PathingEntityCommon.exactMove(guardian, start, landing, delay1 = 0, delay2 = SWOOP_CYCLES, dir = angleOf(dx, dz), collision = deps.collision)
    }

    // ---------------------------------------------------------------- mushrooms

    private fun growMushroom(tile: CoordGrid) {
        val mushroom = Mushroom(tile, placeLoc(LOC_MUSHROOM_SPAWN, tile))
        mushrooms += mushroom
        later(MUSHROOM_RIPENS) {
            if (mushroom !in mushrooms) return@later
            mushroom.loc = replaceLoc(mushroom.loc, LOC_MUSHROOM_ACTIVE)
            mushroom.ripe = true
            locAnim(mushroom.loc, SEQ_MUSHROOM_IDLE)
        }
    }

    private fun tickMushrooms() {
        for (mushroom in mushrooms.toList()) {
            if (!mushroom.ripe) continue
            val near = fighters().filter { player ->
                val at = raid.toStatic(player.coords)
                at.level == mushroom.tile.level && max(abs(at.x - mushroom.tile.x), abs(at.z - mushroom.tile.z)) <= MUSHROOM_REACH
            }
            if (mushroom.burstAt == 0 && near.isNotEmpty()) mushroom.burstAt = now + MUSHROOM_FUSE
            if (mushroom.burstAt > 0 && now >= mushroom.burstAt) burst(mushroom, near)
        }
    }

    private fun burst(mushroom: Mushroom, players: List<Player>) {
        mushrooms -= mushroom
        val popped = replaceLoc(mushroom.loc, LOC_MUSHROOM_DESPAWN)
        sound(SYNTH_MUSHROOM_POP)
        for (player in players) {
            CombatEffects.poison(player, POISON)
            player.mes("You have been poisoned!")
        }
        later(MUSHROOM_GONE) { removeLoc(popped) }
    }

    // ---------------------------------------------------------------- the shield and the ground

    /** A hit on one of the room's NPCs: hitpoints never run out here, the room decides. */
    override fun modifyHit(npc: Npc, hit: HitInfo) {
        if (npc == guardian) {
            when {
                phase != Phase.Flying && phase != Phase.Grounded -> hit.damage = 0
                phase == Phase.Flying && hit.fromPlayer && hit.type == HitType.Melee -> {
                    hit.damage = 0
                    hit.attacker?.mes("It's flying too high to hit using melee.")
                }
            }
            if (hit.damage >= npc.hitpoints) {
                hit.damage = max(0, npc.hitpoints - 1)
                if (phase == Phase.Flying) breakShield() else if (phase == Phase.Grounded) die()
            }
            return
        }
        if (npc in batteries) {
            if (npc in brokenBatteries || !isStarted) {
                hit.damage = 0
                return
            }
            // Players charge a battery by hitting it (Wiki: "~40% damage to shield"); full, it breaks.
            if (hit.damage >= npc.hitpoints) {
                hit.damage = max(0, npc.hitpoints - 1)
                destroyBattery(npc)
            }
            return
        }
        if (npc in vines) hit.damage = 0
    }

    private fun breakShield() {
        phase = Phase.Landing
        guardian.resetFaceEntity()
        later(LAND_AFTER_BREAK) { land() }
    }

    /**
     * On the ground. The first landing lasts its captured time; later ones end three ticks after
     * the health drops below the next third (the last enrages it). After the enraged flight it
     * lands for good.
     */
    private fun land() {
        phase = Phase.Grounded
        landings++
        final = enraged
        guardian.transmog(type(NPC_UNSHIELDED), Int.MAX_VALUE)
        guardian.anim(SEQ_LAND)
        guardian.spotanim(SPOT_LAND)
        graphicAt(SPOT_LANDING_BLAST, raid.toStatic(centre()), delay = 20)
        setHitpoints(guardian, maxHealth)
        guardian.hitpoints = max(1, health)
        thirdsLeft = thirdsAbove(health)
        takingOff = false
        if (final) {
            nextEnrageSpecial = now + ENRAGE_CYCLE
            return
        }
        val window =
            when {
                landings == 1 && size >= 5 -> FIRST_WINDOW_FIVE
                landings == 1 -> FIRST_WINDOW
                else -> FIRST_WINDOW + WINDOW_GROWTH * (landings - 1)
            }
        val landing = landings
        var at = VINES_FROM
        while (at < window - VINE_ATTACKS.first()) {
            later(at) { if (phase == Phase.Grounded && landings == landing && !final) raiseVines() }
            at += VINE_EVERY
        }
        later(window) { if (phase == Phase.Grounded && landings == landing) takeOff() }
    }

    private fun thirdsAbove(value: Int): Int = listOf(2.0 / 3, 1.0 / 3).count { value > maxHealth * it }

    private fun takeOff() {
        if (phase != Phase.Grounded || final) return
        health = max(1, guardian.hitpoints)
        guardian.resetTransmog()
        guardian.anim(SEQ_TAKE_OFF)
        guardian.spotanim(SPOT_TAKE_OFF)
        fly()
    }

    /** A vine beside each player, facing them; it lashes three times and sinks. */
    private fun raiseVines() {
        for (player in fighters()) {
            val tile = freeTileAround(player.coords, 1) ?: continue
            val vine = spawn(NPC_TENTACLE, tile)
            vines += vine
            vine.faceSquare(player.coords)
            vine.anim(SEQ_TENTACLE_SPAWN)
            vine.spotanim(SPOT_TENTACLE_INTRO)
            sound(SYNTH_TENTACLE)
            for (attackAt in VINE_ATTACKS) {
                later(attackAt) {
                    if (vine !in vines) return@later
                    vine.anim(SEQ_TENTACLE_ATTACK)
                    for (target in fighters()) {
                        val reach = max(abs(target.coords.x - vine.coords.x), abs(target.coords.z - vine.coords.z))
                        if (reach > VINE_REACH || target.coords.level != vine.coords.level) continue
                        // Damage with no attacker style, so it doesn't pull auto retaliate onto the vine.
                        val rolled = deps.random.of(0, VINE)
                        damage(vine, target, if (protects(target, HitType.Melee)) (rolled * VINE_PRAYED).toInt() else rolled)
                    }
                }
            }
            later(VINE_DESPAWN) { if (vine in vines) vine.anim(SEQ_TENTACLE_DESPAWN) }
            later(VINE_GONE) {
                vines -= vine
                despawn(vine)
            }
        }
    }

    // ---------------------------------------------------------------- enraged

    /** On the ground, each third crossed ends the landing three ticks later; the last enrages it. */
    private fun checkThirds() {
        if (final || takingOff) return
        val above = thirdsAbove(health)
        if (above >= thirdsLeft) return
        thirdsLeft = above
        takingOff = true
        val landing = landings
        later(TAKE_OFF_AFTER_THIRD) {
            if (phase != Phase.Grounded || landings != landing) return@later
            if (above == 0) {
                enraged = true
                nextEnrageSpecial = now + ATTACK
            }
            takeOff()
        }
    }

    /** Enraged (in the air, then on the ground for good): special, the beam five ticks later. */
    private fun tickEnraged() {
        if (now < nextEnrageSpecial) return
        nextEnrageSpecial = now + ENRAGE_CYCLE
        special()
        if (final) later(DIVE_AFTER_SPECIAL) { dive() }
        later(FOCUS_AFTER_SPECIAL) { focusOn() }
    }

    /** The final landing's dive at its target. */
    private fun dive() {
        val target = target() ?: return
        if (phase != Phase.Grounded) return
        val landing = target.coords.translate(-SIZE / 2, -SIZE / 2)
        if (!TfaLayout.inArchive(raid.toStatic(landing))) return
        guardian.anim(SEQ_SWOOSH)
        swoopTo(landing)
    }

    private fun focusOn() {
        if (!enraged || (phase != Phase.Flying && !(phase == Phase.Grounded && final))) return
        val target = target() ?: return
        guardian.facePlayer(target)
        guardian.anim(SEQ_ENRAGED)
        guardian.spotanim(SPOT_ENRAGED, slot = 2)
        target.mes("<col=ef7d00>The Archive Guardian focuses intently on you!</col>")
        later(BEAM_AFTER_FOCUS) { beam(target) }
    }

    /** The beam lands where the player stands; a charged battery close by takes it instead. */
    private fun beam(target: Player) {
        if (target !in fighters() || (phase != Phase.Flying && !final)) return
        guardian.faceSquare(target.coords)
        if (phase == Phase.Grounded) later(1) { if (phase == Phase.Grounded) guardian.resetFaceEntity() }
        val battery =
            batteries.firstOrNull { npc ->
                npc !in brokenBatteries &&
                    max(abs(npc.coords.x - target.coords.x), abs(npc.coords.z - target.coords.z)) <= BATTERY_REACH
            }
        if (battery == null) {
            damage(guardian, target, BEAM)
            return
        }
        damage(guardian, target, BEAM_ABSORBED)
        // The beam fills it at once; its breaking is the battery's.
        destroyBattery(battery)
    }

    private fun destroyBattery(battery: Npc) {
        if (battery in brokenBatteries) return
        brokenBatteries += battery
        battery.anim(SEQ_BATTERY_DESPAWN)
        later(BATTERY_DESTROYED) {
            battery.transmog(type(NPC_BATTERY_DESTROYED), Int.MAX_VALUE)
            sound(SYNTH_BATTERY_EXPLODE)
        }
        batteriesBroken++
        val second = batteriesBroken >= 2
        later(BATTERY_DAMAGE) {
            if (phase != Phase.Flying) return@later
            if (second) {
                // The second break grounds it at once: the rest of the shield goes, and as much
                // again from its health (captured: 612 to 524, 342 to 274, 801 to 581).
                val rest = guardian.hitpoints
                health = max(1, health - rest)
                guardian.hitpoints = 1
                breakShield()
                return@later
            }
            val dealt = minOf(guardian.hitpoints - 1, (maxShield * BATTERY_SHARE).toInt())
            damageNpc(guardian, guardian, dealt)
        }
    }

    // ---------------------------------------------------------------- the end

    /** The kill: its death, then seven ticks later the dead Guardian and the batteries gone. */
    private fun die() {
        if (phase == Phase.Dead) return
        phase = Phase.Dead
        health = 0
        guardian.anim(SEQ_DEATH)
        guardian.spotanim(SPOT_DEATH, height = 200, slot = 2)
        for (vine in vines.toList()) despawn(vine)
        vines.clear()
        later(DEATH) {
            guardian.transmog(type(NPC_DEAD), Int.MAX_VALUE)
            for (battery in batteries) despawn(battery)
            clearMushrooms()
            complete()
        }
        later(HUD_GONE) { for (player in roomPlayers()) deps.bossBar.onClose(player, guardian) }
    }

    private fun clearMushrooms() {
        for (mushroom in mushrooms) removeLoc(mushroom.loc)
        mushrooms.clear()
    }

    // ---------------------------------------------------------------- the boss bar

    /** The bar follows the shield in the air and the health on the ground; thirds are checked on health. */
    private fun syncBar() {
        val (current, maximum) =
            when (phase) {
                Phase.Flying -> guardian.hitpoints to maxShield
                Phase.Landing -> 0 to maxShield
                Phase.Grounded -> guardian.hitpoints to maxHealth
                else -> return
            }
        if (phase == Phase.Grounded) {
            health = current
            checkThirds()
        }
        if (current == barValue) return
        barValue = current
        for (player in fighters()) deps.bossBar.onUpdate(player, guardian, current, maximum)
    }

    private fun type(name: String) = requireNotNull(ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC))) { "Missing npc type: $name" }

    private fun angleOf(dx: Int, dz: Int): Int = ((atan2(dx.toDouble(), dz.toDouble()) * 1024 / PI + 1024).toInt() % 2048 + 2048) % 2048

    companion object {
        const val NPC_START = "npc.tfa_guardian_start"
        const val NPC_GUARDIAN = "npc.tfa_guardian"
        const val NPC_UNSHIELDED = "npc.tfa_guardian_unshielded"
        const val NPC_DEAD = "npc.tfa_guardian_dead"
        const val NPC_BATTERY_INACTIVE = "npc.tfa_guardian_battery_inactive"
        const val NPC_BATTERY_ACTIVE = "npc.tfa_guardian_battery_active"
        const val NPC_BATTERY_DESTROYED = "npc.tfa_guardian_battery_destroyed"
        const val NPC_TENTACLE = "npc.archive_guardian_tentacle"

        /** Every NPC type the room scripts, for the combat and hit hooks. */
        val NPC_TYPES = listOf(NPC_START, NPC_GUARDIAN, NPC_BATTERY_INACTIVE, NPC_BATTERY_ACTIVE, NPC_TENTACLE)

        private const val LOC_MUSHROOM_SPAWN = "loc.tfa_guardian_mushroom_spawn"
        private const val LOC_MUSHROOM_ACTIVE = "loc.tfa_guardian_mushroom_active"
        private const val LOC_MUSHROOM_DESPAWN = "loc.tfa_guardian_mushroom_despawn"

        private const val SEQ_SPAWN = "seq.npc_archive_guardian_spawn01"
        private const val SEQ_IDLE = "seq.npc_archive_guardian_idle01"
        private const val SEQ_RANGED = "seq.npc_archive_guardian_range_attack01"
        private const val SEQ_MELEE = "seq.npc_archive_guardian_melee_attack01"
        private const val SEQ_SPECIAL = "seq.npc_archive_guardian_special_attack01"
        private const val SEQ_SWOOSH = "seq.npc_archive_guardian_swoosh_attack01"
        private const val SEQ_ENRAGED = "seq.npc_archive_guardian_enraged_phase01"
        private const val SEQ_LAND = "seq.npc_archive_guardian_idle_to_ground01"
        private const val SEQ_TAKE_OFF = "seq.npc_archive_guardian_ground_to_flying01"
        private const val SEQ_DEATH = "seq.npc_archive_guardian_death01"
        private const val SEQ_TENTACLE_SPAWN = "seq.npc_guardian_archive_tentacle_spawn01"
        private const val SEQ_TENTACLE_ATTACK = "seq.npc_guardian_archive_tentacle_attack01"
        private const val SEQ_TENTACLE_DESPAWN = "seq.npc_guardian_archive_tentacle_despawn01"
        private const val SEQ_BATTERY_DESPAWN = "seq.guthixian_battery_despawn"
        private const val SEQ_MUSHROOM_IDLE = "seq.nightmare_infection_spotanim_idle"

        private const val SPOT_IDLE = "spotanim.vfx_guardian_spawn_idle_spotanim01"
        private const val SPOT_SPAWN = "spotanim.vfx_guardian_spawn_spotanim01"
        private const val SPOT_RANGED_CAST = "spotanim.vfx_guardian_ranged_spotanim01"
        private const val SPOT_RANGED_PROJECTILE = "spotanim.vfx_guardian_ranged_projanim01"
        private const val SPOT_RANGED_HIT = "spotanim.vfx_guardian_ranged_hitanim01"
        private const val SPOT_SPECIAL = "spotanim.vfx_guardian_special_attack_spotanim01"
        private const val SPOT_ENRAGED = "spotanim.vfx_guardian_enraged_phase_spotanim01"
        private const val SPOT_LAND = "spotanim.vfx_guardian_idletoground_spotanim01"
        private const val SPOT_TAKE_OFF = "spotanim.vfx_guardian_groundtoidle_spotanim01"
        private const val SPOT_LANDING_BLAST = "spotanim.tfa_arena_sword_drop_explosion_instant"
        private const val SPOT_TENTACLE_INTRO = "spotanim.vfx_guardian_tentacle_intro_spotanim01"
        private const val SPOT_DEATH = "spotanim.vfx_ocellus_null"

        private const val MUSIC = 887
        private const val SYNTH_MUSHROOM_POP = 12175
        private const val SYNTH_TENTACLE = 12218
        private const val SYNTH_BATTERY_EXPLODE = 12184

        /** The room's layout (real map, captured). The Guardian is 5x5. */
        private val GUARDIAN_TILE = CoordGrid(4125, 5597, 0)
        private val BATTERY_TILES =
            listOf(CoordGrid(4139, 5592, 0), CoordGrid(4139, 5605, 0), CoordGrid(4114, 5605, 0), CoordGrid(4114, 5592, 0))
        private const val SIZE = 5

        // Timings in ticks (captured unless noted).
        private const val IDLE_GRAPHIC = 3
        private const val TRANSFORM = 5
        private const val ATTACK = 5
        private const val SPECIAL_EVERY = 5
        private const val RANGED_LANDS = 4
        private const val MELEE_LANDS = 1
        private const val MUSHROOM_RIPENS = 3
        private const val MUSHROOM_FUSE = 2
        private const val MUSHROOM_GONE = 2
        private const val LAND_AFTER_BREAK = 3
        private const val FIRST_WINDOW = 35
        private const val FIRST_WINDOW_FIVE = 41
        private const val WINDOW_GROWTH = 6
        private const val TAKE_OFF_AFTER_THIRD = 3
        private const val VINES_FROM = 5
        private const val VINE_EVERY = 3
        private val VINE_ATTACKS = intArrayOf(3, 6, 9)
        private const val VINE_DESPAWN = 12
        private const val VINE_GONE = 13
        private const val ENRAGE_CYCLE = 20
        private const val FOCUS_AFTER_SPECIAL = 5
        private const val BEAM_AFTER_FOCUS = 10
        private const val BATTERY_DESTROYED = 2
        private const val BATTERY_DAMAGE = 4
        private const val DEATH = 7
        private const val HUD_GONE = 15
        private const val DIVE_AFTER_SPECIAL = 3

        // Damage: the beam's 43 and 20 are captured, the rest estimates in the source.
        private const val RANGED = 25
        private const val RANGED_PRAYED = 0.4
        private const val RANGED_MISS_PERCENT = 13
        private const val MELEE = 35
        private const val MELEE_PRAYED = 0.5
        private const val VINE = 20
        private const val VINE_PRAYED = 0.5
        private const val POISON = 10
        private const val BEAM = 43
        private const val BEAM_ABSORBED = 20

        /** Hitpoints by party size (captured with 2-5): the shield and the batteries; health is twice the shield. */
        private val SHIELD = mapOf(2 to 550, 3 to 800, 4 to 1030, 5 to 1260)
        private val BATTERY = mapOf(2 to 180, 3 to 250, 4 to 330, 5 to 400)
        private const val BATTERY_SHARE = 0.4
        private const val SWOOP_FROM = 7
        private const val SWOOP_LAND = 3
        private const val SWOOP_CYCLES = 48
        private const val RANGED_SPREAD_PERCENT = 22
        private const val BATTERY_REACH = 4
        private const val VINE_REACH = 1
        private const val MUSHROOM_REACH = 1
    }
}
