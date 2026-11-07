package org.rsmod.content.bosses.dezion

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpHeld3
import org.rsmod.api.weapons.RangedWeapon
import org.rsmod.api.weapons.WeaponAttackManager
import org.rsmod.api.weapons.WeaponMap
import org.rsmod.api.weapons.WeaponRepository
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player
import org.rsmod.plugin.module.PluginModule
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class WeaponXXModule : PluginModule() {
    override fun bind() {
        addSetBinding<WeaponMap>(WeaponXXWeapons::class.java)
    }
}

/**
 * Weapon XX: a two-handed siege crossbow carrying a throwing axe. It needs no ammunition (its
 * ranged strength is built in). The crossbow form fires bone bolts; the axe form hurls the axe,
 * which returns, for faster, shorter-ranged throws that hit 20% lighter. Charges: not used yet.
 */
class WeaponXXWeapons @Inject constructor() : WeaponMap {
    override fun WeaponRepository.register(manager: WeaponAttackManager) {
        register(CROSSBOW, Shot(manager, BOLT_TRAVEL, "projanim.bolt", damageScale = 1.0))
        register(AXE, Shot(manager, AXE_TRAVEL, "projanim.thrown", damageScale = 0.8))
    }

    private class Shot(
        private val manager: WeaponAttackManager,
        private val travel: String,
        private val projanim: String,
        private val damageScale: Double,
    ) : RangedWeapon {
        override suspend fun ProtectedAccess.attack(target: Npc, attack: CombatAttack.Ranged): Boolean {
            fire(target, attack)
            return true
        }

        override suspend fun ProtectedAccess.attack(target: Player, attack: CombatAttack.Ranged): Boolean {
            fire(target, attack)
            return true
        }

        private fun ProtectedAccess.fire(target: PathingEntity, attack: CombatAttack.Ranged) {
            manager.playWeaponFx(this, attack)
            val proj = manager.spawnProjectile(this, target, travel, projanim)
            val (serverDelay, clientDelay) = proj.durations
            val damage = (manager.rollRangedDamage(this, target, attack) * damageScale).toInt()
            manager.giveCombatXp(this, target, attack, damage)
            manager.queueRangedHit(this, target, null, damage, clientDelay, serverDelay)
            manager.continueCombat(this, target)
        }
    }

    companion object {
        const val CROSSBOW = "obj.weapon_xx"
        const val AXE = "obj.weapon_xx_axe"
        private const val BOLT_TRAVEL = "spotanim.ascension_crossbowbolt_travel"
        private const val AXE_TRAVEL = "spotanim.dragon_taxe_travel"
    }
}

/** "Swap-mode" on Weapon XX in the inventory: unclip the axe, or clip it back onto the prod. */
class WeaponXXSwap @Inject constructor() : PluginScript() {
    override fun ScriptContext.startup() {
        onOpHeld3(WeaponXXWeapons.CROSSBOW) { swap(it.inventory, it.slot, WeaponXXWeapons.AXE, "You unclip the axe, ready to throw.") }
        onOpHeld3(WeaponXXWeapons.AXE) { swap(it.inventory, it.slot, WeaponXXWeapons.CROSSBOW, "You clip the axe back onto the prod.") }
    }

    private fun ProtectedAccess.swap(inv: org.rsmod.game.inv.Inventory, slot: Int, into: String, message: String) {
        val type = ServerCacheManager.getItem(into.asRSCM(RSCMType.OBJ)) ?: return
        invReplaceSlot(inv, slot, 1, type)
        mes(message)
    }
}
