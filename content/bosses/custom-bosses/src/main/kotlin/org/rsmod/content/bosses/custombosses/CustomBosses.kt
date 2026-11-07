package org.rsmod.content.bosses.custombosses

import com.github.michaelbull.logging.InlineLogger
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.or2.central.account.Rights
import jakarta.inject.Inject
import org.rsmod.api.bosses.dsl.*
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.spec.BossSpec
import org.rsmod.api.bosses.spec.Effect
import org.rsmod.api.bosses.spec.HitType
import org.rsmod.api.bosses.spec.TargetExpr
import org.rsmod.api.player.output.mes
import org.rsmod.api.script.onCommand
import org.rsmod.game.cheat.Cheat
import org.rsmod.game.entity.Npc
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Loads every boss file listed in `custom-bosses/index.txt`, builds its fight with the boss DSL
 * and registers it. `::boss <id>` spawns one next to you; `::bosses` lists them.
 */
class CustomBosses @Inject constructor(private val deps: BossDeps) : PluginScript() {

    private val logger = InlineLogger()
    private val loaded = linkedMapOf<String, CustomBossDef>()

    override fun ScriptContext.startup() {
        for (id in bossIds()) {
            val text = resource("custom-bosses/$id.toml") ?: continue
            val def = runCatching { CustomBossDef.parse(text) }.getOrElse {
                logger.error { "Custom boss '$id' could not be read: ${it.message}" }
                continue
            }
            if (!npcExists(id)) {
                logger.warn { "Custom boss '$id' has no npc yet: run createBosses, then build the cache." }
                continue
            }
            // With no attacks it is a plain npc and keeps the normal npc combat of its looks_like.
            if (def.attacks.isNotEmpty()) BossCombat.register(this, spec(id, def), deps)
            loaded[id] = def
        }
        logger.info { "Loaded ${loaded.size} custom boss(es): ${loaded.keys.joinToString()}" }

        onCommand("boss") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Spawn a custom boss next to you: ::boss <id>"
            cheat { spawnBoss() }
        }
        onCommand("bosses") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "List the custom bosses"
            cheat {
                player.mes(
                    if (loaded.isEmpty()) "No custom bosses are loaded."
                    else "Custom bosses: ${loaded.keys.joinToString()}"
                )
            }
        }
    }

    private fun Cheat.spawnBoss() {
        val id = args.firstOrNull()?.lowercase()
        if (id == null || id !in loaded) {
            player.mes("Usage: ::boss <id>. Custom bosses: ${loaded.keys.joinToString().ifEmpty { "none" }}")
            return
        }
        val type = ServerCacheManager.getNpc(npcName(id).asRSCM(RSCMType.NPC)) ?: return
        val npc = Npc(type, player.coords.translate(3, 0))
        npc.respawns = false
        deps.npcRepo.add(npc, SPAWN_DURATION)
        player.mes("Spawned ${loaded.getValue(id).name}. It despawns after 30 minutes.")
    }

    private fun spec(id: String, def: CustomBossDef): BossSpec =
        boss(npcName(id)) {
            stats(attackRate = def.stats.attackRate)
            for (attack in def.attacks) {
                ability(attack.name) { attack(attack) }
            }
            for (phase in def.phases) {
                if (phase.say != null || phase.heal != null) {
                    ability("${phase.name}_entry") {
                        phase.say?.let { say(it) }
                        phase.heal?.let { healSelf(it) }
                    }
                }
            }

            phase("main", lockMovement = def.stats.stationary) {
                pick(if (def.startAttacks.isEmpty()) def.attacks else def.attacks.filter { it.name in def.startAttacks })
            }
            for (phase in def.phases) {
                val attacks = phase.attacks?.let { names -> def.attacks.filter { it.name in names } } ?: def.attacks
                phase(phase.name, entryHp = phase.atHpPercent / 100.0, attackRate = phase.attackRate, lockMovement = def.stats.stationary) {
                    if (phase.say != null || phase.heal != null) entry = "${phase.name}_entry"
                    pick(attacks)
                }
            }
        }

    private fun PhaseBuilder.pick(attacks: List<CustomBossDef.Attack>) {
        weightedSelectorRandom {
            for (attack in attacks) {
                val requires = if (attack.isMelee()) WithinMeleeRange else Always
                +random(attack.name, weight = attack.weight, requires = requires, cooldown = attack.cooldown)
            }
        }
    }

    private fun AbilityBuilder.attack(attack: CustomBossDef.Attack) {
        attack.anim?.let { anim(it) }
        attack.castSpotanim?.let { spotanim(it, height = attack.castHeight) }
        attack.targetSpotanim?.let { spotanim(it, delay = attack.targetSpotanimDelay, target = TargetExpr.CurrentTarget) }
        attack.say?.let { say(it) }
        val damage = Roll(attack.minHit..attack.maxHit)
        val type = attack.hitType()
        when {
            attack.aoe != null -> {
                val aoe = attack.aoe
                debris(
                    telegraph = aoe.telegraph,
                    damage = damage,
                    type = type,
                    impact = aoe.impact,
                    windup = aoe.windup,
                    scatterRadius = aoe.radius,
                    count = aoe.count[0]..aoe.count.getOrElse(1) { aoe.count[0] },
                )
            }
            attack.projectile != null ->
                projectile(
                    spotanim = attack.projectile,
                    travel = attack.travel,
                    impact = attack.impact,
                    hit = Effect.Hit(damage = damage, type = type),
                )
            attack.maxHit > 0 ->
                hit {
                    damage(attack.minHit..attack.maxHit).roll()
                    type(type)
                    delay = attack.hitDelay
                    attack.impact?.let { spotanim(it) }
                }
        }
        attack.poison?.let { poison(it) }
        attack.freeze?.let { freeze(it) }
        attack.drainPrayerPercent?.let { include(statDrainPercent("stat.prayer", percent = it)) }
        attack.heal?.let { healSelf(it) }
        attack.summon?.let { summon(it.npc, count = it.count, radius = it.radius, duration = it.duration) }
    }

    private fun CustomBossDef.Attack.isMelee() = style.equals("melee", ignoreCase = true)

    private fun CustomBossDef.Attack.hitType(): HitType =
        when (style.lowercase()) {
            "melee" -> HitType.Melee
            "ranged", "range" -> HitType.Ranged
            "magic", "mage" -> HitType.Magic
            "dragonfire" -> HitType.Dragonfire
            else -> HitType.Typeless
        }

    private fun bossIds(): List<String> =
        resource("custom-bosses/index.txt")?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun resource(path: String): String? =
        CustomBosses::class.java.classLoader.getResource(path)?.readText()

    private fun npcExists(id: String): Boolean =
        runCatching { ServerCacheManager.getNpc(npcName(id).asRSCM(RSCMType.NPC)) != null }.getOrDefault(false)

    private fun npcName(id: String) = "npc.custom_boss_$id"

    private companion object {
        private const val SPAWN_DURATION = 3000
    }
}
