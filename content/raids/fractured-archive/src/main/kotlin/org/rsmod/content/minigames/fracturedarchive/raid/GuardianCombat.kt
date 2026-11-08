package org.rsmod.content.minigames.fracturedarchive.raid

import org.rsmod.api.bosses.dsl.*
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.spec.*
import org.rsmod.api.bosses.validation.SpecValidator
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.player.PlayerUid

import org.rsmod.plugin.scripts.ScriptContext

/**
 * Archive Guardian combat specification ported to declarative BossSpec DSL.
 * Room-level hazards (mushrooms, vines, batteries, doors, transporters, and Alliance Navigator)
 * remain under GuardianRoom ownership.
 */
internal object GuardianCombat {
    const val NPC = GuardianRoom.NPC_GUARDIAN
    const val NPC_UNSHIELDED = GuardianRoom.NPC_UNSHIELDED

    fun buildSpec(): BossSpec {
        val isUnder =
            Condition.Custom { npc, target ->
                if (target == null) {
                    false
                } else {
                    val dx = target.coords.x - npc.coords.x
                    val dz = target.coords.z - npc.coords.z
                    dx in 0 until 5 && dz in 0 until 5
                }
            }

        val spec =
            boss(NPC, NPC_UNSHIELDED) {
                stats(attackRate = 5)

                val melee =
                    ability("melee") {
                        attackDelay = 5
                        anim("seq.npc_archive_guardian_melee_attack01")
                        hit {
                            damage((0..35).roll())
                            type(HitType.Melee)
                            penetration(50)
                            delay = 1
                        }
                    }

                val ranged =
                    ability("ranged") {
                        attackDelay = 5
                        anim("seq.npc_archive_guardian_range_attack01")
                        spotanim("spotanim.vfx_guardian_ranged_spotanim01")
                        projectile {
                            spotanim = "spotanim.vfx_guardian_ranged_projanim01"
                            config = ProjectileConfig(startDelay = 48, travelTime = 68, angle = 127)
                            hit {
                                damage((0..25).roll())
                                type(HitType.Ranged)
                                penetration(40)
                                delay = 4
                                spotanim("spotanim.vfx_guardian_ranged_hitanim01")
                            }
                        }
                    }

                val special =
                    ability("special") {
                        attackDelay = 5
                        anim("seq.npc_archive_guardian_special_attack01")
                        spotanim("spotanim.vfx_guardian_special_attack_spotanim01")
                        include(external("tfa.guardian_special"))
                    }

                val enrageSpecial =
                    ability("enrage_special") {
                        attackDelay = 20
                        include(external("tfa.guardian_enrage_cycle"))
                    }

                phase("flying", idleAnim = "seq.npc_archive_guardian_idle01") {
                    forceEveryAttacks(4, 4, special)
                    weightedSelectorRandom {
                        +random(melee, weight = 1, requires = isUnder)
                        +random(ranged, weight = 1)
                    }
                }

                phase("grounded", transmog = "npc.tfa_guardian_unshielded", lockMovement = true) {}

                phase("enraged", attackRate = 20) {
                    weightedSelectorRandom {
                        +random(enrageSpecial, weight = 1)
                    }
                }
            }

        val errors = SpecValidator.validate(spec)
        check(errors.isEmpty()) {
            "GuardianSpec validation failed:\n" + errors.joinToString("\n") { it.message }
        }
        return spec
    }

    fun register(ctx: ScriptContext, deps: BossDeps, raids: TfaRaids) {
        val spec = buildSpec()
        BossCombat.register(
            ctx = ctx,
            spec = spec,
            deps = deps,
            onLethal = { npc ->
                val room = GuardianRoom.of(npc, raids)
                room?.onGuardianLethal()
            },
            onModifyHit = {
                val room = GuardianRoom.of(npc, raids)
                if (room != null) {
                    val attacker = hit.sourceUid?.let { PlayerUid(it).resolve(deps.playerList) }
                    val info = TfaRoom.HitInfo(hit.damage, hit.isFromPlayer, hit.type, attacker)
                    room.modifyGuardianHit(npc, info)
                    hit.damage = info.damage
                }
            },
        )

        deps.extensionRegistry.register("tfa.guardian_special") { ctx ->
            val room = GuardianRoom.of(ctx.npc, raids) ?: return@register
            room.triggerSpecial()
        }

        deps.extensionRegistry.register("tfa.guardian_enrage_cycle") { ctx ->
            val room = GuardianRoom.of(ctx.npc, raids) ?: return@register
            room.triggerEnrageCycle(ctx.target)
        }
    }
}
