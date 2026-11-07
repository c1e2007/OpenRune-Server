package org.rsmod.content.skills.sailing

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.game.entity.Player

/**
 * One owned boat: which hull size it is and which option of each core part is fitted. Stored in the
 * player's `sailing_boat_<slot>_*` varbits exactly as live does (the client's side panel, boat
 * selection and customisation screens read them), so boats persist across logins.
 *
 * Part varbits hold the option index + 1, with 0 meaning "the first option": a newly built boat has
 * every part varbit at 0, as the recordings show for a fresh raft.
 */
data class BoatConfig(
    val slot: Int,
    val type: BoatType,
    val hull: Int = 0,
    val keel: Int = 0,
    val sail: Int = 0,
    val sailPattern: Int = 0,
    val steering: Int = 0,
    val trim: Int = 0,
    /** Dock id (`dbtable.sailing_dock`) the boat is moored at. */
    val port: Int = 0,
) {
    val row: BoatRow
        get() = type.row

    val hullRow: PartOption get() = row.hullOptions.getOrElse(hull) { row.hullOptions.first() }
    val keelRow: PartOption? get() = row.keelOptions.getOrNull(keel) ?: row.keelOptions.firstOrNull()
    val sailRow: PartOption get() = row.sailOptions.getOrElse(sail) { row.sailOptions.first() }
    val sailPatternRow: PartOption? get() = row.sailPatternOptions.getOrNull(sailPattern) ?: row.sailPatternOptions.firstOrNull()
    val steeringRow: PartOption get() = row.steeringOptions.getOrElse(steering) { row.steeringOptions.first() }
    val trimRow: PartOption? get() = row.trimOptions.getOrNull(trim) ?: row.trimOptions.firstOrNull()

    private val fitted: List<PartOption>
        get() = listOfNotNull(hullRow, keelRow, sailRow, sailPatternRow, steeringRow, trimRow)

    /** A loc the boat's parts place on the deck: local tile in the deck template, level, loc, angle, shape. */
    class PartLoc(val localX: Int, val localZ: Int, val level: Int, val loc: Int, val angle: Int, val shape: Int)

    /**
     * Every part loc for this configuration. The hull itself is the deck template ([BoatType.templateX]);
     * the keel, trim, mast, sail cloth and helm are added on top at the positions their rows give.
     */
    fun partLocs(): List<PartLoc> =
        fitted.flatMap { it.locs }.map {
            PartLoc(it.coord.x - BoatType.TEMPLATE_BASE_X, it.coord.z - type.templateBaseZ, it.coord.level, it.loc, it.angle, it.shape)
        }

    /** The mast loc (its animations show the sails' state). */
    fun mastLoc(): Int? = sailRow.locs.firstOrNull()?.loc

    /** The sail cloth loc (animated with the `_offset` variants), if the pattern adds one. */
    fun sailClothLoc(): Int? = sailPatternRow?.locs?.firstOrNull()?.loc

    fun helmLoc(): Int? = steeringRow.locs.firstOrNull()?.loc

    /** The boat's stats: the sum of what each fitted part adds, falling back to live's base values. */
    fun stats(): BoatType.Stats {
        val rows = fitted.mapNotNull { it.stats }
        fun sum(get: (StatsRow) -> Int): Int = rows.sumOf(get)
        val d = type.defaults
        return BoatType.Stats(
            hpMax = sum { it.hpMax }.takeIf { it > 0 } ?: d.hpMax,
            baseSpeed = sum { it.baseSpeed }.takeIf { it > 0 } ?: d.baseSpeed,
            speedCap = sum { it.speedCap }.takeIf { it > 0 } ?: d.speedCap,
            acceleration = sum { it.acceleration }.takeIf { it > 0 } ?: d.acceleration,
            boostDuration = sum { it.boostDuration }.takeIf { it > 0 } ?: d.boostDuration,
        )
    }

    /** What building this boat new costs: the materials of every part it comes with. */
    fun baseMaterials(): List<Pair<Int, Int>> =
        fitted.flatMap { it.materials }.groupBy { it.first }.map { (obj, list) -> obj to list.sumOf { it.second } }

    /** Writes this boat into the player's slot varbits. */
    fun save(player: Player) {
        set(player, slot, "owned", 1)
        set(player, slot, "type", type.typeId)
        set(player, slot, "hull", stored(hull))
        set(player, slot, "keel", stored(keel))
        set(player, slot, "sail", stored(sail))
        set(player, slot, "sail_pattern", stored(sailPattern))
        set(player, slot, "steering", stored(steering))
        set(player, slot, "trim", stored(trim))
        set(player, slot, "port", port)
    }

    companion object {
        const val SLOTS = 5

        private fun stored(index: Int): Int = if (index <= 0) 0 else index + 1

        private fun loaded(value: Int): Int = if (value <= 1) 0 else value - 1

        private fun varbit(slot: Int, field: String): String = "varbit.sailing_boat_${slot}_$field"

        private fun exists(name: String): Boolean = RSCM.getRSCMOrNull(name, RSCMType.VARBIT) != null

        fun get(player: Player, slot: Int, field: String): Int {
            val name = varbit(slot, field)
            return if (exists(name)) player.vars[name] else 0
        }

        fun set(player: Player, slot: Int, field: String, value: Int) {
            val name = varbit(slot, field)
            if (exists(name)) runCatching { VarPlayerIntMapSetter.set(player, name, value) }
        }

        fun owned(player: Player, slot: Int): Boolean = get(player, slot, "owned") == 1

        fun load(player: Player, slot: Int): BoatConfig? {
            if (!owned(player, slot)) return null
            val type = BoatType.byTypeId(get(player, slot, "type")) ?: return null
            return BoatConfig(
                slot = slot,
                type = type,
                hull = loaded(get(player, slot, "hull")),
                keel = loaded(get(player, slot, "keel")),
                sail = loaded(get(player, slot, "sail")),
                sailPattern = loaded(get(player, slot, "sail_pattern")),
                steering = loaded(get(player, slot, "steering")),
                trim = loaded(get(player, slot, "trim")),
                port = get(player, slot, "port"),
            )
        }

        fun all(player: Player): List<BoatConfig> = (1..SLOTS).mapNotNull { load(player, it) }

        fun freeSlot(player: Player): Int? = (1..SLOTS).firstOrNull { !owned(player, it) }

        /** Clears a slot (scrapping a boat). */
        fun clear(player: Player, slot: Int) {
            for (field in listOf("owned", "type", "hull", "keel", "sail", "sail_pattern", "steering", "trim", "port")) {
                set(player, slot, field, 0)
            }
        }

        fun dockFor(gangplank: String): DockRow? = DockRow.forGangplank(gangplank)

        fun dockName(dockId: Int): String = DockRow.name(dockId)
    }
}
