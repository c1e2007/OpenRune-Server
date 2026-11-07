package org.rsmod.content.skills.sailing

import dev.or2.central.account.Rights
import dev.openrune.ServerCacheManager
import jakarta.inject.Inject
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.script.onCommand
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpc3
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Boat building. New boats (raft, skiff, sloop) and every core part upgrade are built from the
 * cache's own part rows: each option's Sailing and Construction requirements and materials.
 * A hammer and saw are needed, as at live's shipyard workbench.
 *
 * Players with Jagex moderator rights (or higher) build without materials, tools or levels, so
 * every boat and part can be tried out for testing.
 *
 * Reached from the shipyard's schematics board and workbenches, any port's shipwright, or
 * `::boatbuild` (moderators, anywhere).
 */
class Shipyard @Inject constructor(
    private val boats: Boats,
    private val protectedAccess: ProtectedAccessLauncher,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1("loc.sailing_shipyard_schematics") { shipyardMenu() }
        onOpLoc1("loc.shipwright_workbench") { shipyardMenu() }
        onOpLoc2("loc.shipwright_workbench") { shipyardMenu() }
        onOpLoc1("loc.shipwright_workbench_small") { shipyardMenu() }
        onOpLoc1("loc.crate_hammers") { takeTool("obj.hammer", "hammer") }
        onOpLoc1("loc.crate_saws") { takeTool("obj.saw", "saw") }
        // Port Sarim's shipwright already has his own Talk-to dialogue (port-sarim module).
        for (port in SHIPWRIGHT_PORTS) {
            if (port != "port_sarim") onOpNpc1("npc.sailing_shipwright_$port") { shipyardMenu() }
            onOpNpc3("npc.sailing_shipwright_$port") { shipyardMenu() }
        }

        onCommand("shipyard") {
            desc = "Teleport to the shipyard (schematics board, workbenches and gangplank)"
            cheat { protectedAccess.launch(player) { telejump(SHIPYARD_ARRIVAL) } }
        }
        onCommand("boatbuild") {
            desc = "Open the boat building menu anywhere (moderators build for free)"
            cheat { protectedAccess.launch(player) { shipyardMenu() } }
        }
    }

    private fun ProtectedAccess.takeTool(obj: String, name: String) {
        if (invTotal(inv, obj) > 0) {
            mes("You already have a $name.")
            return
        }
        invAdd(inv, obj, 1)
        mes("You take a $name from the crate.")
    }

    private suspend fun ProtectedAccess.shipyardMenu() {
        val free = isFreeBuilder(player)
        if (free) mes("Moderator: you build without materials, tools or level requirements.")
        when (menu("Shipyard", "Build a new boat", "Upgrade a boat's parts", "View my boats", "Scrap a boat")) {
            0 -> buildBoat(free)
            1 -> upgradeBoat(free)
            2 -> listBoats()
            3 -> scrapBoat()
        }
    }

    private suspend fun ProtectedAccess.buildBoat(free: Boolean) {
        val slot = BoatConfig.freeSlot(player)
        if (slot == null) {
            mesbox("You already own ${BoatConfig.SLOTS} boats. Scrap one to make room for another.")
            return
        }
        val types = BoatType.entries
        val choice =
            menu(
                "Build which boat?",
                hotkeys = false,
                choices = types.map { "${it.row.name} - ${it.row.sizeDesc}, Sailing ${it.row.levelRequired}" },
            )
        val type = types.getOrNull(choice) ?: return
        val config = BoatConfig(slot = slot, type = type, port = DEFAULT_PORT_DOCK)
        val materials = config.baseMaterials()
        if (!free) {
            if (statBase("stat.sailing") < type.row.levelRequired) {
                mesbox("You need a Sailing level of ${type.row.levelRequired} to build ${type.row.inlineName}.")
                return
            }
            if (!hasTools()) return
            val missing = missing(materials)
            if (missing != null) {
                mesbox("To build ${type.row.inlineName} you need: ${describe(materials)}. You are missing $missing.")
                return
            }
            take(materials)
        }
        config.save(player)
        BoatConfig.set(player, slot, "facilities_unaltered", 1)
        mesbox("Your brand new ${type.label} has been built! It is moored at ${BoatConfig.dockName(DEFAULT_PORT_DOCK)}, and can be boarded from there or from the shipyard.")
    }

    private suspend fun ProtectedAccess.upgradeBoat(free: Boolean) {
        val config = chooseBoat("Upgrade which boat?") ?: return
        val parts = Part.entries.filter { it.options(config).isNotEmpty() }
        val partChoice = menu("Upgrade which part of your ${config.type.label}?", hotkeys = false, choices = parts.map { "${it.label}: ${it.current(config)}" })
        val part = parts.getOrNull(partChoice) ?: return
        val options = part.options(config)
        val current = part.index(config)
        val choice =
            menu(
                "${part.label} for your ${config.type.label}",
                hotkeys = false,
                choices =
                    options.mapIndexed { i, o ->
                        val mark = if (i == current) " (fitted)" else ""
                        "${o.name}$mark - Sailing ${o.sailing}, Construction ${o.construction}"
                    },
            )
        val option = options.getOrNull(choice) ?: return
        if (choice == current) {
            mes("That is already fitted to your ${config.type.label}.")
            return
        }
        if (!free) {
            if (statBase("stat.sailing") < option.sailing) {
                mesbox("You need a Sailing level of ${option.sailing} to fit ${option.name}.")
                return
            }
            if (statBase("stat.construction") < option.construction) {
                mesbox("You need a Construction level of ${option.construction} to fit ${option.name}.")
                return
            }
            if (!hasTools()) return
            val missing = missing(option.materials)
            if (missing != null) {
                mesbox("To build ${option.name} you need: ${describe(option.materials)}. You are missing $missing.")
                return
            }
            take(option.materials)
        }
        part.fit(config, choice).save(player)
        BoatConfig.set(player, config.slot, "facilities_unaltered", 0)
        val aboard = boats.ownedBy(player)?.config?.slot == config.slot
        mesbox("You fit ${option.name} to your ${config.type.label}." + if (aboard) " It will be in place next time you board." else "")
    }

    private suspend fun ProtectedAccess.listBoats() {
        val owned = BoatConfig.all(player)
        if (owned.isEmpty()) {
            mesbox("You don't own any boats yet. You can build one here.")
            return
        }
        val text =
            owned.joinToString("<br>") { c ->
                "${c.slot}: ${c.type.row.name} at ${BoatConfig.dockName(c.port)} - ${c.hullRow.name}, ${c.sailRow.name}, ${c.steeringRow.name}"
            }
        mesbox(text)
    }

    private suspend fun ProtectedAccess.scrapBoat() {
        val config = chooseBoat("Scrap which boat? This cannot be undone.") ?: return
        if (boats.ownedBy(player)?.config?.slot == config.slot) {
            mesbox("You can't scrap a boat while it's out at sea.")
            return
        }
        val confirm = menu("Really scrap your ${config.type.label}?", "Yes, scrap it", "No")
        if (confirm != 0) return
        BoatConfig.clear(player, config.slot)
        mes("Your ${config.type.label} has been scrapped.")
    }

    private suspend fun ProtectedAccess.chooseBoat(title: String): BoatConfig? {
        val owned = BoatConfig.all(player)
        if (owned.isEmpty()) {
            mesbox("You don't own any boats yet.")
            return null
        }
        if (owned.size == 1) return owned.first()
        val choice = menu(title, hotkeys = false, choices = owned.map { "${it.type.row.name} (slot ${it.slot}) at ${BoatConfig.dockName(it.port)}" })
        return owned.getOrNull(choice)
    }

    private suspend fun ProtectedAccess.hasTools(): Boolean {
        if (invTotal(inv, "obj.hammer") > 0 && invTotal(inv, "obj.saw") > 0) return true
        mesbox("You need a hammer and a saw to build boat parts.")
        return false
    }

    private fun objName(id: Int): String = ServerCacheManager.getItem(id)?.name ?: "item $id"

    private fun objInternal(id: Int): String? = ServerCacheManager.getItem(id)?.internalName

    private fun ProtectedAccess.missing(materials: List<Pair<Int, Int>>): String? =
        materials.firstOrNull { (obj, count) -> objInternal(obj)?.let { invTotal(inv, it) < count } ?: true }
            ?.let { (obj, count) -> "$count x ${objName(obj)}" }

    private fun ProtectedAccess.take(materials: List<Pair<Int, Int>>) {
        for ((obj, count) in materials) objInternal(obj)?.let { invDel(inv, it, count) }
    }

    private fun describe(materials: List<Pair<Int, Int>>): String =
        if (materials.isEmpty()) "nothing" else materials.joinToString(", ") { (obj, count) -> "$count x ${objName(obj)}" }

    /** A core part that can be upgraded: its options on a boat, which is fitted, and how to fit one. */
    private enum class Part(val label: String) {
        Hull("Hull"),
        Keel("Keel"),
        Sails("Mast and sails"),
        SailPattern("Sail pattern"),
        Helm("Helm"),
        Trim("Trim");

        fun options(c: BoatConfig): List<PartOption> {
            val row = c.row
            return when (this) {
                Hull -> row.hullOptions
                Keel -> row.keelOptions
                Sails -> row.sailOptions
                SailPattern -> row.sailPatternOptions
                Helm -> row.steeringOptions
                Trim -> row.trimOptions
            }
        }

        fun index(c: BoatConfig): Int =
            when (this) {
                Hull -> c.hull
                Keel -> c.keel
                Sails -> c.sail
                SailPattern -> c.sailPattern
                Helm -> c.steering
                Trim -> c.trim
            }

        fun current(c: BoatConfig): String = options(c).getOrNull(index(c))?.name ?: "none"

        /**
         * Fits [option]. The first trim options are "No trim" for each hull wood in hull order, so
         * a plain trim follows the hull (live stores the same index in both, as the recordings show).
         */
        fun fit(c: BoatConfig, option: Int): BoatConfig =
            when (this) {
                Hull -> c.copy(hull = option, trim = if (c.trim < c.row.hullOptions.size) option else c.trim)
                Keel -> c.copy(keel = option)
                Sails -> c.copy(sail = option)
                SailPattern -> c.copy(sailPattern = option)
                Helm -> c.copy(steering = option)
                Trim -> c.copy(trim = if (option < c.row.hullOptions.size) c.hull else option)
            }
    }

    companion object {
        /** New boats are delivered to Port Sarim, as live's Boat Emporium does. */
        val DEFAULT_PORT_DOCK: Int by lazy { BoatConfig.dockFor("loc.sailing_gangplank_port_sarim")?.dockId ?: 0 }

        /** Beside the schematics board, as in the shipyard recording. */
        val SHIPYARD_ARRIVAL = CoordGrid(2083, 2726, 0)

        val SHIPWRIGHT_PORTS =
            listOf(
                "port_sarim", "musa_point", "catherby", "brimhaven", "port_khazard", "lands_end",
                "port_piscarilius", "civitas_illa_fortis", "rellekka", "aldarin",
            )

        /** Jagex moderators and administrators build without materials, tools or levels. */
        fun isFreeBuilder(player: Player): Boolean = player.modLevel.isAtLeast(Rights.MOD)
    }
}
