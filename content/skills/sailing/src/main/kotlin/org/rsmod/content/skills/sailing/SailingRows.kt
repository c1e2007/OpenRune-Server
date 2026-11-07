package org.rsmod.content.skills.sailing

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.dbcol.DbHelper
import org.rsmod.map.CoordGrid

/**
 * The Sailing boat tables, read straight from the cache's dbrows by column name.
 *
 * The generated `org.rsmod.api.table.sailing` classes can't decode these rows on this cache (their
 * column codecs no longer match the column types), so the values are read raw: ints for ids, row
 * references and packed coords, strings for names.
 */
internal class RawRow(val id: Int) {
    private val helper: DbHelper? = runCatching { DbHelper.row(id) }.getOrNull()

    fun values(column: String): List<Any> =
        runCatching { helper?.getColumn(column)?.column?.values?.toList() }.getOrNull().orEmpty().filterNotNull()

    fun ints(column: String): List<Int> = values(column).mapNotNull { (it as? Number)?.toInt() }

    fun int(column: String): Int? = ints(column).firstOrNull()

    fun string(column: String): String? = values(column).firstOrNull() as? String

    companion object {
        fun of(name: String): RawRow = RawRow(name.asRSCM(RSCMType.DBROW))
    }
}

/** A loc a part places on the deck template: where (template coords), which loc, angle, shape. */
class PartLocDef(val coord: CoordGrid, val loc: Int, val angle: Int, val shape: Int)

/** One option of a boat part (a hull, keel, mast and sails, sail pattern, helm or trim). */
class PartOption(
    val rowId: Int,
    val name: String,
    val sailing: Int,
    val construction: Int,
    /** (obj id, count) pairs. */
    val materials: List<Pair<Int, Int>>,
    val locs: List<PartLocDef>,
    /** The hull's own loc (hulls are part of the deck template rather than added). */
    val hullLoc: Int?,
    val stats: StatsRow?,
)

class StatsRow(
    val hpMax: Int,
    val baseSpeed: Int,
    val speedCap: Int,
    val acceleration: Int,
    val boostDuration: Int,
)

/** A boat hull's `dbtable.sailing_boat` row and its part options. */
class BoatRow(val rowId: Int) {
    private val raw = RawRow(rowId)

    val typeId: Int = raw.int("dbcol.sailing_boat:type_id") ?: 0
    val name: String = raw.string("dbcol.sailing_boat:name") ?: "Boat"
    val inlineName: String = raw.string("dbcol.sailing_boat:inline_name") ?: "a boat"
    val levelRequired: Int = raw.int("dbcol.sailing_boat:level_required") ?: 1
    val sizeDesc: String = raw.string("dbcol.sailing_boat:size_desc") ?: ""

    val hullOptions: List<PartOption> by lazy { raw.ints("dbcol.sailing_boat:hull_option").map { part(it, "sailing_boat_hull", PartShape.HullLocOnly) } }
    val keelOptions: List<PartOption> by lazy { raw.ints("dbcol.sailing_boat:keel_option").map { part(it, "sailing_boat_keel", PartShape.CoordFirst4) } }
    val sailOptions: List<PartOption> by lazy { raw.ints("dbcol.sailing_boat:sail_option").map { part(it, "sailing_boat_sail", PartShape.LocFirst5) } }
    val sailPatternOptions: List<PartOption> by lazy {
        raw.ints("dbcol.sailing_boat:sail_pattern_option").map { part(it, "sailing_boat_sail_pattern", PartShape.LocFirst5) }
    }
    val steeringOptions: List<PartOption> by lazy { raw.ints("dbcol.sailing_boat:steering_option").map { part(it, "sailing_boat_steering", PartShape.CoordFirst5) } }
    val trimOptions: List<PartOption> by lazy { raw.ints("dbcol.sailing_boat:trim_option").map { part(it, "sailing_boat_trim", PartShape.CoordFirst4) } }

    private enum class PartShape(val stride: Int, val coordFirst: Boolean) {
        HullLocOnly(1, false),
        CoordFirst4(4, true),
        CoordFirst5(5, true),
        LocFirst5(5, false),
    }

    private fun part(id: Int, table: String, shape: PartShape): PartOption {
        val row = RawRow(id)
        val locValues = row.ints("dbcol.$table:loc")
        val locs = ArrayList<PartLocDef>()
        var hullLoc: Int? = null
        if (shape == PartShape.HullLocOnly) {
            hullLoc = locValues.firstOrNull()
        } else {
            var i = 0
            while (i + 3 <= locValues.lastIndex) {
                val a = locValues[i]
                val b = locValues[i + 1]
                val (coord, loc) = if (shape.coordFirst) a to b else b to a
                locs += PartLocDef(unpack(coord), loc, locValues[i + 2], locValues[i + 3])
                i += shape.stride
            }
        }
        val mats = row.ints("dbcol.$table:material").chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }
        val statsId = row.int("dbcol.$table:facility_stats")
        return PartOption(
            rowId = id,
            name = row.string("dbcol.$table:name") ?: "Unknown",
            sailing = row.int("dbcol.$table:sailing_requirement") ?: 1,
            construction = row.int("dbcol.$table:construction_requirement") ?: 1,
            materials = mats,
            locs = locs,
            hullLoc = hullLoc,
            stats = statsId?.let(::stats),
        )
    }

    private fun stats(id: Int): StatsRow {
        val row = RawRow(id)
        fun v(col: String) = row.int("dbcol.sailing_boat_facility_stats:$col") ?: 0
        return StatsRow(
            hpMax = v("boat_hp_max"),
            baseSpeed = v("boat_basespeed"),
            speedCap = v("boat_speedcap"),
            acceleration = v("boat_acceleration"),
            boostDuration = v("boat_speedboost_duration"),
        )
    }

    companion object {
        fun unpack(packed: Int): CoordGrid = CoordGrid((packed shr 14) and 0x3FFF, packed and 0x3FFF, packed ushr 28)
    }
}

/** A port's `dbtable.sailing_dock` row. */
class DockRow(val dockId: Int, val niceName: String) {
    companion object {
        /** The dock for a port's gangplank loc (`loc.sailing_gangplank_<port>`), or null. */
        fun forGangplank(gangplank: String): DockRow? {
            val port = gangplank.removePrefix("loc.sailing_gangplank_")
            val id = runCatching { "dbrow.sailing_dock_$port".asRSCM(RSCMType.DBROW) }.getOrNull() ?: return null
            val row = RawRow(id)
            val dockId = row.int("dbcol.sailing_dock:dock_id") ?: return null
            return DockRow(dockId, row.string("dbcol.sailing_dock:nice_name") ?: port)
        }

        private val names = HashMap<Int, String>()

        fun name(dockId: Int): String =
            names.getOrPut(dockId) {
                PORTS.firstNotNullOfOrNull { forGangplank("loc.sailing_gangplank_$it")?.takeIf { d -> d.dockId == dockId }?.niceName }
                    ?: "an unknown port"
            }

        private val PORTS =
            listOf(
                "port_sarim", "the_pandemonium", "lands_end", "musa_point", "hosidius", "rimmington", "catherby",
                "port_piscarilius", "brimhaven", "ardougne", "port_khazard", "witchaven", "entrana",
                "civitas_illa_fortis", "corsair_cove", "cairn_isle", "sunset_coast", "the_summer_shore",
                "aldarin", "ruins_of_unkah", "void_knights_outpost", "port_roberts", "red_rock", "rellekka",
                "etceteria", "port_tyras", "deepfin_point", "jatizso", "neitiznot", "prifddinas",
                "piscatoris", "lunar_isle", "wyrmscraig",
            )
    }
}
