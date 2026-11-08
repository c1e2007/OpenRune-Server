package org.rsmod.content.minigames.fracturedarchive.raid

import dev.openrune.types.NpcServerType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.bosses.runtime.BossEncounter
import org.rsmod.api.bosses.validation.SpecValidator
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.map.CoordGrid

class GuardianSpecTest {
    @Test
    fun `guardian builds a valid boss spec`() {
        val spec = GuardianCombat.buildSpec()
        val errors = SpecValidator.validate(spec)
        assertTrue(errors.isEmpty(), "Expected no validation errors, got: ${errors.map { it.message }}")
    }

    @Test
    fun `guardian has expected phases and abilities`() {
        val spec = GuardianCombat.buildSpec()

        assertEquals(listOf("flying", "grounded", "enraged"), spec.phases.keys.toList())
        assertTrue(spec.abilities.containsKey("melee"))
        assertTrue(spec.abilities.containsKey("ranged"))
        assertTrue(spec.abilities.containsKey("special"))
        assertTrue(spec.abilities.containsKey("enrage_special"))

        assertEquals(5, spec.abilityAttackDelays["melee"])
        assertEquals(5, spec.abilityAttackDelays["ranged"])
        assertEquals(5, spec.abilityAttackDelays["special"])
        assertEquals(20, spec.abilityAttackDelays["enrage_special"])

        val groundedPhase = spec.phases["grounded"]
        assertNotNull(groundedPhase)
        assertEquals("npc.tfa_guardian_unshielded", groundedPhase?.transmog)
        assertEquals(true, groundedPhase?.lockMovement)

        val enragedPhase = spec.phases["enraged"]
        assertNotNull(enragedPhase)
        assertEquals(20, enragedPhase?.attackRate)
    }

    @Test
    fun `guardian attack sequence forces special on every 5th attack`() {
        val spec = GuardianCombat.buildSpec()
        val clock = MapClock()
        val type = NpcServerType(id = 1, name = "Guardian", size = 5, hitpoints = 1000)
        val npc = Npc(type, CoordGrid(4125, 5597, 0))
        val encounter = BossEncounter(npc, spec, clock) { null }

        val phase = spec.phases.getValue("flying")
        val attacks = mutableListOf<String>()

        for (i in 1..10) {
            val selected = encounter.selectAbility(phase.selector, tick = i * 5)
            assertNotNull(selected)
            attacks += selected!!
        }

        assertEquals(
            listOf(
                "ranged", "ranged", "ranged", "ranged", "special",
                "ranged", "ranged", "ranged", "ranged", "special",
            ),
            attacks,
        )
    }
}
