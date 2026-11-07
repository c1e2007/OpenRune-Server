package org.rsmod.content.raids.toa

import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.map.loc.MapLocDefinition
import dev.openrune.map.loc.MapLocListDecoder
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import java.io.File
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/**
 * Development aid: lists the scripted ToA locs in each raid map square plus the loc/npc definitions
 * the raid scripts hook, so room code can be written against real positions and ops. Run with env
 * `TOA_DUMP=<output file>`; skipped otherwise.
 */
class ToaMapDumpTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "TOA_DUMP", matches = ".+")
    fun `dump toa locs`() {
        val out = StringBuilder()
        val cache = ServerCacheManager.init(241)
        try {
            for (square in SQUARES) {
                val x = square shr 8
                val z = square and 0xFF
                val data = cache.data(MAPS, square, 1)
                out.appendLine("## square $square (x=${x * 64}, z=${z * 64}) ${if (data == null) "MISSING" else ""}")
                data ?: continue
                val list = MapLocListDecoder.decode(InlineByteBuf(data))
                for (packed in list.spawns) {
                    val loc = MapLocDefinition(packed)
                    val name = reverse(RSCMType.LOC, loc.id) ?: continue
                    if (INTERESTING.none { name.contains(it) }) continue
                    out.appendLine(
                        "$name ${x * 64 + loc.localX} ${z * 64 + loc.localZ} ${loc.level} " +
                            "shape=${loc.shape} angle=${loc.angle}"
                    )
                }
            }
            out.appendLine("## loc definitions")
            for ((id, type) in ServerCacheManager.getObjects()) {
                val name = reverse(RSCMType.LOC, id) ?: continue
                if (!name.startsWith("loc.toa_") && !name.startsWith("loc.akkha")) continue
                if (type.actions == dev.openrune.definition.EntityOpsDefinition.EMPTY) continue
                out.appendLine("$name ${type.width}x${type.length} name=${type.name} ops=${type.actions}")
            }
            out.appendLine("## npc definitions")
            for (name in NPCS) {
                val type = runCatching { ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC)) }.getOrNull()
                out.appendLine("$name $type".take(1200))
            }
        } finally {
            cache.close()
        }
        File(System.getenv("TOA_DUMP")).writeText(out.toString())
    }

    private fun reverse(type: RSCMType, id: Int): String? =
        runCatching { RSCM.getReverseMapping(type, id) }.getOrNull()

    private companion object {
        val SQUARES =
            (listOf(13454, 14160, 14672, 14674, 14676, 14162, 14164, 15184, 15186, 15188, 15696, 15698, 15700) +
                (50..55).flatMap { x -> (40..47).map { z -> (x shl 8) or z } })

        val INTERESTING =
            listOf(
                "toa_lobby", "toa_entrance", "toa_nexus_", "toa_het", "toa_door", "toa_path",
                "toa_teleport", "toa_bank", "toa_akkha", "toa_vault_entry", "toa_rewards",
                "toa_wardens_barrier",
            )

        val NPCS =
            listOf(
                "npc.toa_het_goal", "npc.toa_het_goal_vulnerable", "npc.toa_het_orb", "npc.akkha_spawn",
                "npc.akkha_melee", "npc.akkha_range", "npc.akkha_mage", "npc.akkha_enrage_initial",
                "npc.akkha_enrage", "npc.akkha_shadow", "npc.akkha_trail_orb_burn", "npc.akkha_enrage_orb",
                "npc.toa_het_captured", "npc.toa_lobby_het", "npc.toa_bank_camel",
            )
    }
}
