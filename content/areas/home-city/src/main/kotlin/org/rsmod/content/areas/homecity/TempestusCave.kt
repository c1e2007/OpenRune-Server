package org.rsmod.content.areas.homecity

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onGameStartup
import org.rsmod.api.script.onOpLoc1
import org.rsmod.game.entity.Npc
import org.rsmod.game.area.AreaIndex
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * The cave on Tempestus's south-west island leads down to the Cloud Titan's lair in the hollow
 * rock under the city (map square 19_150): a wide cloud-shaped cavern with the titan in an alcove
 * in its north wall, his back to the rock. He never leaves that spot (his boss file makes him
 * stationary); he only turns to face whoever he is fighting.
 *
 * The cave mouth is the same loc as the Fremennik Slayer Dungeon's, so it only leads down from
 * Tempestus.
 */
class TempestusCave @Inject constructor(private val npcRepo: NpcRepository, private val areaIndex: AreaIndex) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1(CAVE) { enterLair() }
        onOpLoc1(EXIT) { leaveLair() }
        onOpLoc1(NEXUS_WAY_OUT) { telejump(SURFACE_ARRIVAL) }
        onOpLoc1(NEXUS_TITAN_GATE) {
            mes("You push through the gate, into the Cloud Titan's lair.")
            telejump(LAIR_ARRIVAL)
        }
        onGameStartup {
            // The whole lair is multiway combat; the game's own combat checks and the multi icon read this.
            areaIndex.registerAll(MapSquareKey.from(LAIR_ARRIVAL), listOf("area.multiway".asRSCM(RSCMType.AREA).toShort()).iterator())
            spawnTitan()
        }
    }

    private fun ProtectedAccess.enterLair() {
        if (!player.coords.inTempestus()) return
        mes("You squeeze through the rocks into the hollow beneath the city.")
        telejump(NEXUS_ARRIVAL)
    }

    private fun ProtectedAccess.leaveLair() {
        if (player.coords.x shr 6 != LAIR_SQUARE_X || player.coords.z shr 6 != LAIR_SQUARE_Z) return
        telejump(NEXUS_FROM_TITAN)
    }

    private fun spawnTitan() {
        val type = ServerCacheManager.getNpc(TITAN.asRSCM(RSCMType.NPC)) ?: return
        val npc = Npc(type, TITAN_SPAWN)
        npc.movementLocked = true
        npcRepo.add(npc, Int.MAX_VALUE)
    }

    private fun CoordGrid.inTempestus() = x in 1185..1355 && z in 3182..3320 && level == 0

    private companion object {
        const val CAVE = "loc.slayer_dungeon_entrance"
        const val EXIT = "loc.slayer_cave_kraken_maincave_exit"
        const val TITAN = "npc.custom_boss_cloud_titan_human"
        const val NEXUS_WAY_OUT = "loc.nexus_arch_n"
        const val NEXUS_TITAN_GATE = "loc.nexus_arch_nw"

        /** Just inside the nexus's north wall, and in front of its north-west gate: see nexus_gen.py. */
        val NEXUS_ARRIVAL = CoordGrid(1248, 154 * 64 + 38, 0)
        val NEXUS_FROM_TITAN = CoordGrid(1244, 154 * 64 + 35, 0)

        const val LAIR_SQUARE_X = 19
        const val LAIR_SQUARE_Z = 150

        /** At the foot of the Cave Exit, in the corridor behind the west arch (the exit is at 14,32). */
        val LAIR_ARRIVAL = CoordGrid(LAIR_SQUARE_X * 64 + 15, LAIR_SQUARE_Z * 64 + 32, 0)
        /**
         * South-west tile of his 4x4 footprint, so he covers 1246..1249, 9630..9633 and stands
         * centred on the circle at 1248, 9632.
         */
        val TITAN_SPAWN = CoordGrid(LAIR_SQUARE_X * 64 + 30, LAIR_SQUARE_Z * 64 + 30, 0)
        /** Just east of the cave mouth, which faces east. */
        val SURFACE_ARRIVAL = CoordGrid(1263, 3208, 0)
    }
}
