package org.rsmod.content.skills.sailing

import com.google.inject.AbstractModule
import jakarta.inject.Inject
import kotlin.math.cos
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.testing.GameTestState
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

class SailingTestDeps @Inject constructor(val boats: Boats, val chart: SeaChart)

/** No network in the test game: boats get avatars that only record where they are. */
class FakeBoatAvatars : BoatAvatars {
    override fun alloc(index: Int, type: Int, owner: Player, sizeX: Int, sizeZ: Int, southWestZoneX: Int, southWestZoneZ: Int, fineX: Int, fineZ: Int, level: Int, angle: Int): BoatAvatar =
        object : BoatAvatar {
            override fun updateAngle(angle: Int) {}

            override fun updateCoord(fineX: Int, fineZ: Int) {}

            override fun release() {}
        }
}

class SailingTestModule : AbstractModule() {
    override fun configure() {
        bind(BoatAvatars::class.java).toInstance(FakeBoatAvatars())
    }
}

@Execution(ExecutionMode.SAME_THREAD)
class BoatSailingTest {
    @Test
    fun GameTestState.`every hull launches with its parts, sails, steers and docks`() =
        runInjectedGameTest(SailingTestDeps::class, SailingTestModule(), SailingScript::class, Shipyard::class) { deps ->
            val boats = deps.boats
            for (type in BoatType.entries) {
                player.telejump(PORT_SARIM_DOCK)
                advance(1)
                val config = BoatConfig(slot = 1, type = type)
                config.save(player)

                assertNull(boats.launch(player, config), "launch ${type.label}")
                val boat = boats.boatOf(player) ?: error("${type.label}: player is not on the deck")
                assertEquals(type.worldEntityType, boat.entity.typeId)
                assertNotNull(boat.mast, "${type.label}: mast placed")
                assertNotNull(boat.helm, "${type.label}: helm placed")
                assertEquals(1, player.vars["varbit.sailing_boarded_boat"])

                // Point the bow at open water so the boat has room to move.
                val heading =
                    (0 until 16).firstOrNull { h -> clearAhead(deps.chart, boat.entity.rootCoords, h * Boats.HEADING_UNITS) }
                        ?: error("${type.label}: no open water around ${boat.entity.rootCoords}")
                boat.entity.angle = heading * Boats.HEADING_UNITS
                boat.targetAngle = boat.entity.angle

                assertEquals(true, boats.takeHelm(player))
                assertTrue(boats.isHelmsman(player))
                assertEquals(3, player.vars["varbit.sailing_boat_facility_lockedin"])

                val startX = boat.entity.fineX
                val startZ = boat.entity.fineZ
                boats.setMode(boat, Boats.MODE_FULL)
                assertEquals(Boats.MODE_FULL, player.vars["varbit.sailing_sidepanel_boat_move_mode"])
                advance(3)
                assertTrue(boat.speed > 0, "${type.label}: picks up speed")
                assertTrue(boat.entity.fineX != startX || boat.entity.fineZ != startZ, "${type.label}: moves")

                // Steering: a new heading turns the boat a notch a tick.
                val before = boat.entity.angle
                boats.setHeading(boat, (heading + 4) and 15)
                advance(1)
                assertNotEquals(before, boat.entity.angle, "${type.label}: turns")

                // Trimmed sails sail slower, lowered sails stop the boat.
                boats.setMode(boat, Boats.MODE_SLOW)
                advance(6)
                assertTrue(boat.speed <= boat.stats.baseSpeed / 2, "${type.label}: slows when trimmed")
                boats.setMode(boat, Boats.MODE_STOPPED)
                advance(8)
                assertEquals(0, boat.speed, "${type.label}: stops with the sails down")

                boats.releaseHelm(player)
                assertEquals(0, player.vars["varbit.sailing_sidepanel_player_at_helm"])

                assertNull(boats.disembark(player, preferred = PORT_SARIM_DOCK, dockId = 0))
                advance(1)
                assertNull(boats.boatOf(player), "${type.label}: back on land")
                assertEquals(0, player.vars["varbit.sailing_boarded_boat"])
            }
        }

    @Test
    fun GameTestState.`boats are kept in the slot varbits`() =
        runInjectedGameTest(SailingTestDeps::class, SailingTestModule(), SailingScript::class, Shipyard::class) { _ ->
            val sloop = BoatConfig(slot = 3, type = BoatType.Sloop, hull = 2, keel = 1, sail = 3, steering = 4, trim = 2, port = 1)
            sloop.save(player)
            assertEquals(sloop, BoatConfig.load(player, 3))
            assertEquals(3, BoatConfig.all(player).single().slot)
            BoatConfig.clear(player, 3)
            assertNull(BoatConfig.load(player, 3))
        }

    @Test
    fun GameTestState.`boarding at a gangplank brings the boat alongside the dock`() =
        runInjectedGameTest(SailingTestDeps::class, SailingTestModule(), SailingScript::class, Shipyard::class) { deps ->
            val boats = deps.boats
            player.telejump(PORT_SARIM_DOCK)
            advance(1)
            val dock = BoatConfig.dockFor("loc.sailing_gangplank_port_sarim") ?: error("no Port Sarim dock row")
            assertEquals("Port Sarim", dock.niceName)
            val sloop = BoatConfig(slot = 2, type = BoatType.Sloop, port = dock.dockId)
            sloop.save(player)
            assertNull(boats.boardAtDock(player, PORT_SARIM_GANGPLANK, sloop, dock.dockId))
            advance(1)
            val boat = boats.boatOf(player) ?: error("not aboard")
            assertTrue(boat.entity.rootCoords.chebyshevDistance(PORT_SARIM_GANGPLANK) <= 10, "boat is alongside the dock")
            assertNull(boats.disembark(player, preferred = PORT_SARIM_DOCK, dockId = dock.dockId))
            advance(1)
            assertEquals(dock.dockId, BoatConfig.load(player, 2)?.port)
        }

    private fun clearAhead(chart: SeaChart, from: CoordGrid, angle: Int): Boolean {
        val radians = Math.toRadians(270.0 - angle / (2048.0 / 360.0))
        return (1..8).all { d ->
            chart.hasRoom(CoordGrid((from.x + cos(radians) * d).toInt(), (from.z + sin(radians) * d).toInt(), 0), radius = 1)
        }
    }

    private companion object {
        val PORT_SARIM_DOCK = CoordGrid(3049, 3193, 0)
        val PORT_SARIM_GANGPLANK = CoordGrid(3051, 3193, 0)
    }
}
