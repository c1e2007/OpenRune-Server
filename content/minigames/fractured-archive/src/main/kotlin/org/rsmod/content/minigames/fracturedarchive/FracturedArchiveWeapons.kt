package org.rsmod.content.minigames.fracturedarchive

import jakarta.inject.Inject
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.manager.CombatChargeManager
import org.rsmod.api.obj.charges.ObjChargeManager.Companion.isFailure
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.weapons.MagicWeapon
import org.rsmod.api.weapons.MeleeWeapon
import org.rsmod.api.weapons.WeaponAttackManager
import org.rsmod.api.weapons.WeaponMap
import org.rsmod.api.weapons.WeaponRepository
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player

class FracturedArchiveWeapons @Inject constructor(private val charges: CombatChargeManager) :
    WeaponMap {
    override fun WeaponRepository.register(manager: WeaponAttackManager) {
        register("obj.obligator", Obligator(manager, charges))
        register("obj.zoryas_tome", ZoryasTome(manager, charges))
        register("obj.zoryas_tome_uncharged", UnchargedZoryasTome(manager))
    }

    /**
     * Uses one charge per swing, then hands the swing back to the standard melee flow. Its passive
     * and special attack are not documented yet.
     */
    private class Obligator(
        private val manager: WeaponAttackManager,
        private val charges: CombatChargeManager,
    ) : MeleeWeapon {
        override suspend fun ProtectedAccess.attack(
            target: Npc,
            attack: CombatAttack.Melee,
        ): Boolean = useCharge()

        override suspend fun ProtectedAccess.attack(
            target: Player,
            attack: CombatAttack.Melee,
        ): Boolean = useCharge()

        /** @return `true` (attack handled) only when combat had to stop. */
        private fun ProtectedAccess.useCharge(): Boolean {
            val result = charges.attemptDetractWeapon(player, OBLIGATOR_CHARGES)
            if (result.isFailure()) {
                manager.stopCombat(this)
                return true
            }
            if (result.fullyUncharged) {
                mes("Your Obligator has run out of charges.")
            }
            return false
        }
    }

    private class ZoryasTome(
        private val manager: WeaponAttackManager,
        private val charges: CombatChargeManager,
    ) : MagicWeapon {
        override suspend fun ProtectedAccess.attack(
            target: Npc,
            attack: CombatAttack.Staff,
        ): Boolean {
            cast(target, attack)
            return true
        }

        override suspend fun ProtectedAccess.attack(
            target: Player,
            attack: CombatAttack.Staff,
        ): Boolean {
            cast(target, attack)
            return true
        }

        private fun ProtectedAccess.cast(target: PathingEntity, attack: CombatAttack.Staff) {
            val chargeResult = charges.attemptDetractWeapon(player, ZORYAS_TOME_CHARGES)
            if (chargeResult.isFailure()) {
                manager.stopCombat(this)
                return
            }
            manager.setNextAttackDelay(this, ATTACK_RATE)

            anim("seq.tfa_human_zorya_tome_attack")
            spotanim("spotanim.vfx_zorya_tome_standard_spotanim")

            val proj =
                manager.spawnProjectile(
                    source = this,
                    target = target,
                    spotanim = "spotanim.vfx_zorya_tome_proj",
                    projanim = "projanim.magic_spell",
                )
            val (serverDelay, clientDelay) = proj.durations

            val castSound = "synth.toa_shadow_weapon_cast_fire_01"
            val splash = manager.rollStaffSplash(this, target, attack)
            if (splash) {
                manager.playSplashFx(this, target, clientDelay, castSound, soundRadius = 10)
                manager.queueSplashHit(this, target, clientDelay, serverDelay)
            } else {
                val damage = manager.rollStaffMaxHit(this, target, BASE_MAX_HIT)
                manager.playMagicHitFx(
                    source = this,
                    target = target,
                    clientDelay = clientDelay,
                    castSound = castSound,
                    soundRadius = 10,
                    hitSpot = "spotanim.vfx_zorya_tome_impact",
                    hitSpotHeight = 124,
                    hitSound = "synth.contact_darkness_impact",
                )
                manager.giveCombatXp(this, target, attack, damage)
                manager.queueMagicHit(this, target, damage, clientDelay, serverDelay)
            }

            if (chargeResult.fullyUncharged) {
                manager.stopCombat(this)
                mes("Zorya's tome has run out of charges.")
                return
            }
            manager.continueCombat(this, target)
        }

        private companion object {
            const val ATTACK_RATE = 3
            const val BASE_MAX_HIT = 18
        }
    }

    private class UnchargedZoryasTome(private val manager: WeaponAttackManager) : MagicWeapon {
        override suspend fun ProtectedAccess.attack(
            target: Npc,
            attack: CombatAttack.Staff,
        ): Boolean {
            terminateAttack()
            return true
        }

        override suspend fun ProtectedAccess.attack(
            target: Player,
            attack: CombatAttack.Staff,
        ): Boolean {
            terminateAttack()
            return true
        }

        private fun ProtectedAccess.terminateAttack() {
            mes("Zorya's tome has no charges! You need to charge it with ascension shards.")
            manager.stopCombat(this)
        }
    }
}
