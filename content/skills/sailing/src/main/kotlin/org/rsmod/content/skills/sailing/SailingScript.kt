package org.rsmod.content.skills.sailing

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.interf.IfSubType
import jakarta.inject.Inject
import org.rsmod.api.game.process.GameLifecycle
import org.rsmod.api.player.events.PlayerOpRemoteLocEvent
import org.rsmod.api.player.events.PlayerSetHeadingEvent
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.script.onCommand
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onIfOverlayButton
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpLoc3
import org.rsmod.api.script.onOpLoc5
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Sailing as on live (see [Boats]): board your boat from a port's gangplank (or the shipyard's),
 * take the helm ("Navigate") and steer by clicking the sea, and set, trim or lower the sails from
 * the mast or the Sailing side panel, which opens in the combat tab while aboard.
 */
class SailingScript
@Inject
constructor(
    private val boats: Boats,
    private val protectedAccess: ProtectedAccessLauncher,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onEvent<GameLifecycle.LateCycle> { boats.tick() }

        onEvent<PlayerSetHeadingEvent> {
            if (!boats.isHelmsman(player)) return@onEvent
            val boat = boats.boatOf(player) ?: return@onEvent
            boats.setHeading(boat, heading)
        }

        // Clicking a dock's gangplank from the deck: the dock is in the root world, so it arrives
        // as a remote loc op rather than an ordinary (walked-to) one.
        onEvent<PlayerOpRemoteLocEvent> {
            val name = runCatching { RSCM.getReverseMapping(RSCMType.LOC, loc.id) }.getOrNull() ?: return@onEvent
            if (!name.startsWith(GANGPLANK_PREFIX) || boats.boatOf(player) == null || op != 1) return@onEvent
            val dock = loc.coords
            protectedAccess.launch(player) { disembarkAt(name, dock, requireNear = true) }
        }

        // A server restart drops boats at sea; clear the boarded state left in the varbits.
        onPlayerLogin { if (boats.boatOf(player) == null) boats.clearBoardedState(player) }

        // Every port's gangplank: Board / Board-previous / Board-friend on the dock, Disembark
        // once the player is aboard. Ops arrive on the port's base loc.
        for (gangplank in portGangplanks()) {
            onOpLoc1(gangplank) { gangplank(gangplank, it.loc.coords, previous = false) }
            onOpLoc2(gangplank) { gangplank(gangplank, it.loc.coords, previous = true) }
            onOpLoc3(gangplank) { mes("Boarding a friend's boat isn't available yet.") }
        }

        for (helm in helmLocs()) {
            onOpLoc1(helm) { navigate() }
        }
        for (sail in sailLocs()) {
            onOpLoc2(sail) { raiseOrLowerSails() }
            onOpLoc5(sail) { lowerSails() }
        }

        onIfOverlayButton(FACILITY_ROWS) { sailButton(it.comsub) }
        onIfOverlayButton("component.combat_interface:switch_button") { openSailingPanel() }
        onIfOverlayButton("component.sailing_sidepanel:switch_button") { openCombatTab() }

        // Testing: launch one of your boats (or, for moderators, a fresh one) on any nearby water.
        onCommand("boat") {
            desc = "Launch a boat on nearby water (::boat raft|skiff|sloop)"
            cheat {
                val type = args.getOrNull(0)?.let(BoatType::byLabel) ?: BoatType.Skiff
                val config = BoatConfig.all(player).firstOrNull { it.type == type } ?: newBoatForTesting(player, type)
                if (config == null) {
                    player.mes("You don't own ${type.row.inlineName}. Build one with ::boatbuild.")
                    return@cheat
                }
                val error = boats.launch(player, config)
                if (error != null) player.mes(error) else player.mes("You launch your ${type.label}. Take the helm and set the sails to sail.")
            }
        }
        onCommand("unboat") {
            desc = "Leave your boat for the nearest land"
            cheat { boats.disembark(player)?.let(player::mes) }
        }
    }

    /** Moderators testing ::boat without owning that hull get one built into a free slot. */
    private fun newBoatForTesting(player: Player, type: BoatType): BoatConfig? {
        if (!Shipyard.isFreeBuilder(player)) return null
        val slot = BoatConfig.freeSlot(player) ?: return null
        val config = BoatConfig(slot = slot, type = type, port = Shipyard.DEFAULT_PORT_DOCK)
        config.save(player)
        return config
    }

    private suspend fun ProtectedAccess.gangplank(gangplank: String, coords: CoordGrid, previous: Boolean) {
        arriveDelay()
        if (boats.boatOf(player) != null) {
            disembarkAt(gangplank, coords, requireNear = false)
            return
        }

        val owned = BoatConfig.all(player)
        if (owned.isEmpty()) {
            mesbox("You don't own a boat. A shipwright or the shipyard can build you one.")
            return
        }
        val dock = BoatConfig.dockFor(gangplank)
        // The shipyard and the home harbour bring any of your boats round; moderators can do so
        // anywhere when testing.
        val anyBoat = gangplank == SHIPYARD_GANGPLANK || gangplank == HOME_GANGPLANK || Shipyard.isFreeBuilder(player)
        val here = if (anyBoat) owned else owned.filter { it.port == dock?.dockId }
        val lastSlot = player.vars["varbit.sailing_last_personal_boat_boarded"]
        val config =
            when {
                here.isEmpty() -> {
                    mesbox("You cannot board your boat as it is currently docked at ${BoatConfig.dockName(owned.first().port)}.")
                    return
                }
                previous -> here.firstOrNull { it.slot == lastSlot } ?: here.first()
                here.size == 1 -> here.first()
                else -> {
                    val choice = menu("Board which boat?", hotkeys = false, choices = here.map { "${it.type.row.name} (${it.hullRow.name}, ${it.sailRow.name})" })
                    here.getOrNull(choice) ?: return
                }
            }

        fadeOut()
        val error = boats.boardAtDock(player, coords, config, dock?.dockId ?: config.port)
        if (error != null) {
            fadeIn()
            mes(error)
            return
        }
        mes("You board your boat.")
        openSailingPanel()
        fadeIn()
    }

    private suspend fun ProtectedAccess.disembarkAt(gangplank: String, coords: CoordGrid, requireNear: Boolean) {
        val boat = boats.boatOf(player) ?: return
        if (requireNear && boat.entity.rootCoords.chebyshevDistance(CoordGrid(coords.x, coords.z, 0)) > DOCK_REACH) {
            mes("You need to bring the boat closer to the dock.")
            return
        }
        if (boat.sailsSet) {
            mes("You need to lower the sails before you can dock.")
            return
        }
        fadeOut()
        val dock = BoatConfig.dockFor(gangplank)?.dockId
        val error = boats.disembark(player, preferred = CoordGrid(coords.x, coords.z, 0), dockId = dock)
        if (error != null) {
            mes(error)
        } else {
            resetAnim()
            openCombatTab()
            mes(
                when {
                    dock != null -> "You dock the boat at ${BoatConfig.dockName(dock)} and disembark."
                    gangplank == HOME_GANGPLANK -> "You tie up at the home harbour and disembark."
                    else -> "You disembark."
                }
            )
        }
        fadeIn()
    }

    private fun ProtectedAccess.fadeOut() {
        ifOpenSub("interface.fade_overlay", FADE_TARGET, IfSubType.Overlay)
        runClientScript(FADE_SCRIPT, 0, 255, 0, 0, FADE_TICKS)
    }

    private suspend fun ProtectedAccess.fadeIn() {
        delay(1)
        runClientScript(FADE_SCRIPT, 0, 0, 0, 255, FADE_TICKS)
        delay(1)
        ifCloseSub("interface.fade_overlay")
    }

    private fun ProtectedAccess.navigate() {
        val boat = boats.boatOf(player) ?: return
        if (boat.helmsman === player) {
            boats.releaseHelm(player)
            resetAnim()
            return
        }
        if (boats.takeHelm(player) == true) {
            anim("${boat.type.playerHelmSeqPrefix}_active01")
            openSailingPanel()
        }
    }

    private fun ProtectedAccess.raiseOrLowerSails() {
        val boat = boats.boatOf(player) ?: return
        if (boat.sailsSet) {
            boats.setMode(boat, Boats.MODE_STOPPED)
            return
        }
        if (boat.helmsman == null) {
            mes("You need someone at the helm before you set sail.")
            return
        }
        boats.setMode(boat, Boats.MODE_FULL)
        trimAnim(boat)
    }

    private fun ProtectedAccess.lowerSails() {
        val boat = boats.boatOf(player) ?: return
        boats.setMode(boat, Boats.MODE_STOPPED)
    }

    /** The side panel's sail buttons: 0 set/lower, 1 trim (half sail), 2 speed boost. */
    private fun ProtectedAccess.sailButton(button: Int) {
        val boat = boats.boatOf(player) ?: return
        when (button) {
            SAIL_MAIN -> {
                if (boat.sailsSet) {
                    boats.setMode(boat, Boats.MODE_STOPPED)
                } else if (boat.helmsman == null) {
                    mes("You need someone at the helm before you set sail.")
                } else {
                    boats.setMode(boat, Boats.MODE_FULL)
                    trimAnim(boat)
                }
            }
            SAIL_SLOW -> {
                if (boat.helmsman == null) {
                    mes("You need someone at the helm before you set sail.")
                    return
                }
                boats.setMode(boat, if (boat.mode == Boats.MODE_SLOW) Boats.MODE_FULL else Boats.MODE_SLOW)
                trimAnim(boat)
            }
            SAIL_SPEED -> mes("You don't have any wind to call on.")
        }
    }

    private fun ProtectedAccess.trimAnim(boat: Boats.Boat) {
        if (boat.helmsman === player) anim("${boat.type.playerHelmSeqPrefix}_trim_sails01")
    }

    private fun ProtectedAccess.openSailingPanel() {
        ifOpenSub("interface.sailing_sidepanel", COMBAT_TAB, IfSubType.Overlay)
        runClientScript(SIDEBUTTON_SWITCH_SCRIPT, 0)
        ifSetEvents("component.sailing_sidepanel:switch_button", 0..12, IfEvent.Op1)
        ifSetEvents(FACILITY_ROWS, 0..FACILITY_ROW_MAX, IfEvent.Op1, IfEvent.Op2, IfEvent.Op3, IfEvent.Op4)
        ifSetEvents("component.sailing_sidepanel:crew_assignation_clicklayer", 0..FACILITY_ROW_MAX, IfEvent.Op1)
    }

    private fun ProtectedAccess.openCombatTab() {
        ifOpenSub("interface.combat_interface", COMBAT_TAB, IfSubType.Overlay)
    }

    private fun portGangplanks(): List<String> =
        ServerCacheManager.getObjects().keys.mapNotNull { id ->
            val name = runCatching { RSCM.getReverseMapping(RSCMType.LOC, id) }.getOrNull() ?: return@mapNotNull null
            name.takeIf { it.startsWith(GANGPLANK_PREFIX) && it.removePrefix(GANGPLANK_PREFIX) !in NOT_PORTS }
        }

    // Read from the boat tables; a table that fails to read leaves those controls unbound rather
    // than stopping the server from starting.
    private fun helmLocs(): Set<String> = runCatching { helmLocNames() }.getOrDefault(emptySet())

    private fun sailLocs(): Set<String> = runCatching { sailLocNames() }.getOrDefault(emptySet())

    private fun helmLocNames(): Set<String> =
        BoatType.entries.flatMap { type -> type.row.steeringOptions.flatMap { it.locs.map { loc -> loc.loc } } }.mapNotNull(::locName).toSet()

    private fun sailLocNames(): Set<String> =
        BoatType.entries.flatMap { type ->
            (type.row.sailOptions + type.row.sailPatternOptions).flatMap { it.locs.map { loc -> loc.loc } }
        }.mapNotNull(::locName).toSet()

    private fun locName(id: Int): String? = runCatching { RSCM.getReverseMapping(RSCMType.LOC, id) }.getOrNull()?.takeIf { it.startsWith("loc.") }

    private companion object {
        const val GANGPLANK_PREFIX = "loc.sailing_gangplank_"
        const val SHIPYARD_GANGPLANK = "loc.sailing_gangplank_shipyard"
        /** The home city harbour's gangplank (content/areas/home-city pack). */
        const val HOME_GANGPLANK = "loc.sailing_gangplank_home"
        val NOT_PORTS = setOf("proxy", "proxy_wide", "proxy_wide_inactive", "proxy_wide_viking", "embark", "disembark", "shipyard_disembark", "shipyard_board")

        const val COMBAT_TAB = "component.toplevel_osrs_stretch:side0"
        const val FACILITY_ROWS = "component.sailing_sidepanel:facilities_content_clicklayer"
        const val FACILITY_ROW_MAX = 16
        const val SAIL_MAIN = 0
        const val SAIL_SLOW = 1
        const val SAIL_SPEED = 2
        const val DOCK_REACH = 12

        const val FADE_TARGET = "component.toplevel_osrs_stretch:overlay_atmosphere"
        const val FADE_SCRIPT = 948
        const val FADE_TICKS = 15
        const val SIDEBUTTON_SWITCH_SCRIPT = 915
    }
}
