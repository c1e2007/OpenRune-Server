package org.rsmod.content.bosses.dezion

import jakarta.inject.Inject
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.weapons.MeleeWeapon
import org.rsmod.api.weapons.WeaponAttackManager
import org.rsmod.api.weapons.WeaponMap
import org.rsmod.api.weapons.WeaponRepository
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player
import org.rsmod.plugin.module.PluginModule

class AdminSwordModule : PluginModule() {
    override fun bind() {
        addSetBinding<WeaponMap>(AdminSwordWeapon::class.java)
    }
}

/**
 * The admin joke sword: every swing hits for exactly the target's remaining hitpoints, so it
 * one-hits anything. Its stats (deathplate_items.toml) are maxed too, for the equipment screen.
 */
class AdminSwordWeapon @Inject constructor() : WeaponMap {
    override fun WeaponRepository.register(manager: WeaponAttackManager) {
        register(SWORD, Smite(manager))
    }

    private class Smite(private val manager: WeaponAttackManager) : MeleeWeapon {
        override suspend fun ProtectedAccess.attack(target: Npc, attack: CombatAttack.Melee): Boolean {
            smite(target, target.hitpoints, attack)
            return true
        }

        override suspend fun ProtectedAccess.attack(target: Player, attack: CombatAttack.Melee): Boolean {
            smite(target, target.hitpoints, attack)
            return true
        }

        private fun ProtectedAccess.smite(target: PathingEntity, hitpoints: Int, attack: CombatAttack.Melee) {
            val damage = hitpoints.coerceAtLeast(1)
            manager.playWeaponFx(this, attack)
            manager.giveCombatXp(this, target, attack, damage)
            manager.queueMeleeHit(this, target, damage)
            manager.continueCombat(this, target)
        }
    }

    companion object {
        const val SWORD = "obj.admin_sword"
    }
}
