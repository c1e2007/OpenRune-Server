package org.rsmod.content.bosses.dezion

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.SpotanimType
import jakarta.inject.Inject
import org.rsmod.api.bosses.dsl.*
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.BossPluginScript
import org.rsmod.api.bosses.spec.Condition
import org.rsmod.api.bosses.spec.DamageExpr
import org.rsmod.api.bosses.spec.Effect
import org.rsmod.api.combat.commons.player.finishNpcHit
import org.rsmod.api.npc.heal
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.HitType
import org.rsmod.game.map.collision.isWalkBlocked
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.LineValidator

/**
 * Dezion, final boss of the sanctum. His look, stats and drops come from the custom boss file
 * (`custom-bosses/dezion_savaage.toml`); the fight is here.
 *
 * - **Bolt rotation:** his right-hand crossbow alternates four ranged bolts with four magic
 *   hellfire bolts, calling out each switch ("Burn!" / "Bleed!"). Next to him, his left-hand axe
 *   cleaves as well, so melee means praying melee.
 * - **Soulfire bolt:** he marks you and takes aim for three ticks. If he can still see you when he
 *   fires, the bolt bursts your heart like an overload (shock and skeleton, four hits of 10).
 *   Hide behind a pillar to make it shatter.
 * - **Bone rain:** shadows grow under you and around the room, then bones fall on them.
 * - **Blood rite (66%):** he takes the throne, can't be hurt, and calls three hellhounds. Each
 *   hound still alive when the rite ends heals him.
 * - **Nightmare (33%):** faster attacks, soulfire more often, and bone storms that chase you.
 */
class Dezion @Inject constructor(deps: BossDeps) : BossPluginScript(deps) {

    private val lineOfSight by lazy { LineValidator(deps.collision) }

    override fun ScriptContext.startup() {
        BossCombat.register(this, spec, deps)

        deps.extensionRegistry.register(MARK) { _, _, target, _ -> target.spotanim(MARK_SPOT) }
        deps.extensionRegistry.register(SHOCK) { _, _, target, _ ->
            target.anim(SHOCK_SEQ)
            target.spotanim(SHOCK_SPOT)
        }
        deps.extensionRegistry.register(BONE_RAIN) { _, npc, _, params -> boneRain(npc, params as Int) }
        deps.extensionRegistry.register(BONE_STORM) { _, npc, _, params ->
            repeat(params as Int) { wave -> deps.worldQueues.add(1 + wave * 2) { if (alive(npc)) boneRain(npc, 3) } }
        }
        deps.extensionRegistry.register(RITE_START) { _, npc, _, _ ->
            deps.encounterRegistry.of(npc).invulnerable = true
        }
        deps.extensionRegistry.register(RITE_END) { _, npc, target, _ -> endRite(npc, target) }
    }

    /** Whether [npc] is still in the world and alive (delayed attacks must check before hitting). */
    private fun alive(npc: Npc): Boolean = npc.isSlotAssigned && npc.hitpoints > 0

    /** Shadows on every player's tile plus [extra] random tiles, then bones land on them. */
    private fun boneRain(npc: Npc, extra: Int) {
        val room = roomPlayers(npc)
        val tiles = room.map { it.coords }.toMutableSet()
        var tries = 0
        while (tiles.size < room.size + extra && tries++ < 60) {
            val tile = npc.spawnCoords.translate(deps.random.of(ROOM_SIZE) + ROOM_DX0, deps.random.of(ROOM_SIZE) + ROOM_DZ0)
            if (!deps.collision.isWalkBlocked(tile)) tiles += tile
        }
        val shadow = SpotanimType(SHADOW_SPOT.asRSCM(RSCMType.SPOTANIM))
        for (tile in tiles) {
            deps.worldRepo.spotanimMap(shadow, tile)
            val bones = SpotanimType(BONE_SPOTS[deps.random.of(BONE_SPOTS.size)].asRSCM(RSCMType.SPOTANIM))
            // The drop animation is 66 cycles; starting it 24 cycles in lands it as the 90-cycle shadow fills.
            deps.worldRepo.spotanimMap(bones, tile, delay = BONE_LAND_CYCLES - BONE_FALL_CYCLES)
        }
        deps.worldQueues.add(BONE_WINDUP) {
            // Dezion may have died while the bones fell: a hit can't come from a despawned npc
            if (!alive(npc)) return@add
            for (player in roomPlayers(npc)) {
                if (player.hitpoints > 0 && player.coords in tiles) {
                    val damage = BONE_DAMAGE.first + deps.random.of(BONE_DAMAGE.last - BONE_DAMAGE.first + 1)
                    player.finishNpcHit(npc, 1, HitType.Typeless, damage, deps.playerHitModifier)
                }
            }
        }
    }

    private fun endRite(npc: Npc, target: Player) {
        deps.encounterRegistry.of(npc).invulnerable = false
        val hounds =
            deps.npcRepo
                .findAll(ZoneKey.from(npc.coords), zoneRadius = 3)
                .filter { it.id == HOUND_ID && it.hitpoints > 0 }
                .toList()
        if (hounds.isEmpty()) {
            npc.say("No... my hounds!")
            return
        }
        hounds.forEach { it.spotanim(RITE_FEED_SPOT) }
        npc.heal(hounds.size * RITE_HEAL_PER_HOUND, showHitsplat = true)
        npc.say("Their blood is mine!")
        target.mes("<col=ff3030>Vane feeds on his surviving hellhounds!</col>")
    }

    private fun roomPlayers(npc: Npc): List<Player> =
        deps.playerList.filter { it.coords.level == npc.coords.level && it.coords.chebyshevDistance(npc.spawnCoords) <= ROOM_RADIUS }

    private fun canSee(npc: Npc, target: Player?): Boolean {
        if (target == null) return false
        return lineOfSight.hasLineOfSight(
            level = npc.coords.level,
            srcX = npc.coords.x,
            srcZ = npc.coords.z,
            destX = target.coords.x,
            destZ = target.coords.z,
            srcWidth = npc.size,
            srcLength = npc.size,
        )
    }

    override val spec =
        boss(DEZION) {
            stats(attackRate = 5)

            // --- Basic attacks -----------------------------------------------------------------

            val rangedBolt =
                sequence(
                    anim(FIRE_RIGHT),
                    projectile(
                        spotanim = BOLT_SPOT,
                        travel = "projanim.bolt",
                        hit = Effect.Hit(damage = DamageExpr.Roll(0..44), type = Ranged),
                    ),
                )
            val magicBolt =
                sequence(
                    anim(FIRE_RIGHT),
                    projectile(
                        spotanim = HELLFIRE_SPOT,
                        travel = "projanim.dragonfire",
                        hit = Effect.Hit(damage = DamageExpr.Roll(0..44), type = Magic),
                    ),
                )

            // Effects are built outside ability blocks: inside one, say()/setVarn() are the
            // builder's own steps, not effect values.
            val switchStyle =
                whenever(
                    varnAtLeast(BOLTS, 4),
                    sequence(
                        setVarn(BOLTS, 0),
                        switch(
                            STYLE,
                            0 to sequence(setVarn(STYLE, 1), say("Burn!")),
                            1 to sequence(setVarn(STYLE, 0), say("Bleed!")),
                        ),
                    ),
                )
            val bolt =
                ability("bolt") {
                    faceTarget()
                    include(switch(STYLE, 0 to rangedBolt, 1 to magicBolt))
                    addVarn(BOLTS, 1)
                    include(switchStyle)
                }

            val cleave =
                ability("cleave") {
                    anim(AXE_SWING)
                    hit {
                        damage(0..55).roll()
                        type(Melee)
                    }
                }

            val heavyCleave =
                ability("heavy_cleave") {
                    anim(AXE_SWING)
                    hit {
                        damage(0..66).roll()
                        type(Melee)
                    }
                }

            // --- Soulfire bolt (the overload) ----------------------------------------------------

            val overloadBurst =
                repeat(4, gap = 2, sequence(external(SHOCK), hit(DamageExpr.Fixed(10), Typeless)))

            val soulfireShot =
                whenever(
                    Condition.Custom { npc, target -> canSee(npc, target) },
                    then =
                        sequence(
                            anim(FIRE_RIGHT),
                            projectile(
                                spotanim = SOULFIRE_SPOT,
                                travel = "projanim.bolt",
                                hit = Effect.Hit(damage = DamageExpr.Roll(5..15), type = Typeless),
                                onImpact = overloadBurst,
                            ),
                        ),
                    otherwise =
                        sequence(
                            anim(FIRE_RIGHT),
                            say("Coward!"),
                            message("The soulfire bolt shatters against the pillar."),
                        ),
                )
            val soulfire =
                ability("soulfire_bolt") {
                    faceTarget()
                    say("Your heart will burst!")
                    include(external(MARK))
                    message("<col=ff3030>Vane takes aim at your heart. Break his line of sight!</col>")
                    wait(3)
                    include(soulfireShot)
                }

            // --- Phase entries -------------------------------------------------------------------

            val throneLeap = teleport(spawnTile(0, 2))
            val bloodRite =
                ability("blood_rite") {
                    interrupt()
                    say("Kneel before the throne!")
                    include(throneLeap)
                    lockMovement()
                    include(external(RITE_START))
                    summon(HOUND, count = 3, radius = 4, centeredOn = spawnTile(0, -10), duration = 60, owned = true)
                    message("<col=ff3030>Vane begins a blood rite! Slay his hellhounds before it completes!</col>")
                    include(external(BONE_STORM, params = 2))
                    wait(RITE_TICKS)
                    include(external(RITE_END))
                    unlockMovement()
                }

            val nightmare =
                ability("nightmare") {
                    interrupt()
                    say("NOW you see my true face!")
                    include(external(BONE_STORM, params = 3))
                }

            // --- Phases ----------------------------------------------------------------------------

            phase("hunt") {
                forceEveryAttacks(6, 8, soulfire)
                every(20..26, external(BONE_RAIN, params = 5))
                weightedSelectorRandom {
                    +random(cleave, weight = 6, requires = WithinMeleeRange)
                    +random(bolt, weight = 4)
                }
            }

            phase("blood_rite", entryHp = 0.66, attackRate = 4) {
                entry = bloodRite.name
                forceEveryAttacks(5, 7, soulfire)
                every(14..18, external(BONE_RAIN, params = 8))
                weightedSelectorRandom {
                    +random(cleave, weight = 6, requires = WithinMeleeRange)
                    +random(bolt, weight = 4)
                }
            }

            phase("nightmare", entryHp = 0.33, attackRate = 3) {
                entry = nightmare.name
                forceEveryAttacks(4, 5, soulfire)
                every(10..13, external(BONE_STORM, params = 3))
                weightedSelectorRandom {
                    +random(heavyCleave, weight = 6, requires = WithinMeleeRange)
                    +random(bolt, weight = 4)
                }
            }
        }

    private companion object {
        private const val DEZION = "npc.custom_boss_dezion_savaage"
        private const val HOUND = "npc.hellhound"
        private val HOUND_ID by lazy { HOUND.asRSCM(RSCMType.NPC) }

        private const val STYLE = "varn.dezion_style"
        private const val BOLTS = "varn.dezion_bolts"

        private const val FIRE_RIGHT = "seq.tfa_human_ascension_crossbow_fire_right_pvn"
        private const val AXE_SWING = "seq.pmoon_macuahuitl_crush"
        private const val BOLT_SPOT = "spotanim.ascension_crossbowbolt_travel"
        private const val HELLFIRE_SPOT = "spotanim.dragon_ranged_fire_attack"
        private const val SOULFIRE_SPOT = "spotanim.dttd_bone_crossbowbolt_travel_sp_attack"
        private const val MARK_SPOT = "spotanim.toa_path_apmeken_sight_warning"
        private const val SHOCK_SEQ = "seq.human_killerwatt_electricshock"
        private const val SHOCK_SPOT = "spotanim.skeleton_killerwatt_electricshock"
        private const val SHADOW_SPOT = "spotanim.gargboss_debris_shadow_90"
        private const val RITE_FEED_SPOT = "spotanim.skeleton_killerwatt_electricshock"
        private val BONE_SPOTS =
            listOf(
                "spotanim.magictraining_bone_drop1",
                "spotanim.magictraining_bone_drop2",
                "spotanim.magictraining_bone_drop3",
                "spotanim.magictraining_bone_drop4",
            )

        private const val MARK = "dezion.mark"
        private const val SHOCK = "dezion.shock"
        private const val BONE_RAIN = "dezion.bone_rain"
        private const val BONE_STORM = "dezion.bone_storm"
        private const val RITE_START = "dezion.rite_start"
        private const val RITE_END = "dezion.rite_end"

        private const val BONE_LAND_CYCLES = 90
        private const val BONE_FALL_CYCLES = 66
        private const val BONE_WINDUP = 3
        private val BONE_DAMAGE = 25..40

        private const val RITE_TICKS = 25
        private const val RITE_HEAL_PER_HOUND = 150

        /**
         * The room's 25x25 floor relative to Dezion's spawn tile (local 31,37 in region 2574): the
         * floor spans local 19..43 on both axes.
         */
        private const val ROOM_SIZE = 25
        private const val ROOM_DX0 = -12
        private const val ROOM_DZ0 = -18
        private const val ROOM_RADIUS = 20
    }
}
