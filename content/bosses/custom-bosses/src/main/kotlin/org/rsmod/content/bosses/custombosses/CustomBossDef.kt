package org.rsmod.content.bosses.custombosses

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.dataformat.toml.TomlMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.fasterxml.jackson.module.kotlin.registerKotlinModule

/**
 * The fight half of a boss file (`custom-bosses/<id>.toml`). The look, stats and drops in the
 * same file are turned into cache configs by `createBosses`; see the README for every field.
 */
data class CustomBossDef(
    val name: String,
    val stats: Stats = Stats(),
    val attacks: List<Attack> = emptyList(),
    /** Attacks the boss opens with; all of them when empty. Later phases pick their own. */
    val startAttacks: List<String> = emptyList(),
    val phases: List<Phase> = emptyList(),
) {
    /** [stationary]: the boss never walks, in any phase; it only turns to face its target. */
    data class Stats(val attackRate: Int = 5, val stationary: Boolean = false)

    data class Attack(
        val name: String,
        val style: String = "melee",
        val minHit: Int = 0,
        val maxHit: Int = 0,
        val weight: Int = 1,
        val cooldown: Int = 0,
        val anim: String? = null,
        val castSpotanim: String? = null,
        /** How high [castSpotanim] plays on the boss (0 = his feet). */
        val castHeight: Int = 100,
        /**
         * Played on the target as the attack starts (falling rubble, a lightning strike), so it
         * can't be walked out of; the hit lands [hitDelay] ticks later.
         */
        val targetSpotanim: String? = null,
        val targetSpotanimDelay: Int = 0,
        /** Ticks between the attack starting and its hit landing (no projectile). */
        val hitDelay: Int = 0,
        val projectile: String? = null,
        val travel: String? = null,
        val impact: String? = null,
        val say: String? = null,
        val poison: Int? = null,
        val freeze: Int? = null,
        val drainPrayerPercent: Int? = null,
        val heal: Int? = null,
        val aoe: Aoe? = null,
        val summon: Summon? = null,
    )

    data class Aoe(
        val telegraph: String,
        val impact: String? = null,
        val count: List<Int> = listOf(3, 5),
        val windup: Int = 3,
        val radius: Int = 5,
    )

    data class Summon(val npc: String, val count: Int = 1, val radius: Int = 3, val duration: Int = 100)

    data class Phase(
        val name: String,
        val atHpPercent: Int,
        val attackRate: Int? = null,
        val say: String? = null,
        val heal: Int? = null,
        val attacks: List<String>? = null,
    )

    companion object {
        private val mapper =
            TomlMapper()
                .registerKotlinModule()
                .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

        fun parse(text: String): CustomBossDef = mapper.readValue(text)
    }
}
