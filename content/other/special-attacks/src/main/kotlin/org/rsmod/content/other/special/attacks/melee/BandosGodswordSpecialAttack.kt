package org.rsmod.content.other.special.attacks.melee

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.commons.types.MeleeAttackType
import org.rsmod.api.config.constants
import org.rsmod.api.npc.stat.statSub
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.specials.SpecialAttackManager
import org.rsmod.api.specials.SpecialAttackMap
import org.rsmod.api.specials.SpecialAttackRepository
import org.rsmod.api.specials.combat.MeleeSpecialAttack
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player

/** Warstrike: double accuracy, 21% more damage, and an npc's Defence drops by the damage dealt. */
class BandosGodswordSpecialAttack : SpecialAttackMap {
    override fun SpecialAttackRepository.register(manager: SpecialAttackManager) {
        registerMelee(RSCM.getReverseMapping(RSCMType.OBJ, BANDOS_GODSWORD), Warstrike(manager))
    }

    private class Warstrike(private val manager: SpecialAttackManager) : MeleeSpecialAttack {
        override suspend fun ProtectedAccess.attack(target: Npc, attack: CombatAttack.Melee): Boolean {
            val damage = strike(target, attack)
            if (damage > 0) target.statSub("stat.defence", damage, 0)
            return true
        }

        override suspend fun ProtectedAccess.attack(target: Player, attack: CombatAttack.Melee): Boolean {
            strike(target, attack)
            return true
        }

        private fun ProtectedAccess.strike(target: PathingEntity, attack: CombatAttack.Melee): Int {
            anim(RSCM.getReverseMapping(RSCMType.SEQ, WARSTRIKE_SEQ))
            spotanim(
                spot = RSCM.getReverseMapping(RSCMType.SPOTANIM, WARSTRIKE_SPOT),
                slot = constants.spotanim_slot_combat,
                height = 0,
            )
            val damage =
                manager.rollMeleeDamage(
                    source = this,
                    target = target,
                    attack = attack,
                    accuracyMultiplier = 2.0,
                    maxHitMultiplier = 1.21,
                    blockType = MeleeAttackType.Slash,
                )
            manager.giveCombatXp(this, target, attack, damage)
            manager.queueMeleeHit(this, target, damage)
            manager.continueCombat(this, target)
            return damage
        }
    }

    private companion object {
        private const val BANDOS_GODSWORD = 11804
        private const val WARSTRIKE_SEQ = 7642
        private const val WARSTRIKE_SPOT = 1212
    }
}
