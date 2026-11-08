package org.rsmod.content.minigames.fracturedarchive.raid

import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

/**
 * The Nexus: three sections of two doors, west (x 4113) and east (x 4141), at y 5584, 5597 and
 * 5610. Section 1's open on the Guardian's level (0) when it falls; back from a boss, the party is
 * on level 2 beside the door it took, with the next section's doors open there. After the third
 * boss the Archive Door to Ocellus (4124, 5621) opens.
 *
 * By the rooms they lead to: section 1 is Ezekiel (west) or Bork (east), section 2 Moia (west) or
 * Dreadnoth (east), section 3 the Dagon'hai (west) or Xarth (east). Taking a door picks that side
 * for the whole party. Rooms that aren't built yet keep their doors shut.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause), built from spectator captures of live.
 */
internal object TfaNexus {
    class Side(val name: String, val x: Int, val face: Int, val returnX: Int)

    class Section(val y: Int, val west: String?, val east: String?) {
        fun leadsTo(side: String): String? = if (side == "west") west else east
    }

    val SIDES = listOf(Side("west", 4113, 3, 4116), Side("east", 4141, 1, 4139))

    /** The rooms each section's doors lead to; null where the room isn't built yet. */
    val SECTIONS =
        mapOf(
            1 to Section(5584, west = null, east = "BORK"),
            2 to Section(5597, west = "DREADNOTH", east = "DREADNOTH"),
            3 to Section(5610, west = null, east = null),
        )

    val OCELLUS_DOOR = CoordGrid(4124, 5621, 2)

    /** The Guardian's doors open three ticks after the kill's "slightly". */
    const val DOOR_OPENS = 3

    const val CLOSED_DOOR = "loc.tfa_nexus_section_door_closed"

    fun doorName(section: Int, side: String, opened: Boolean): String =
        "loc.tfa_nexus_section${section}_door_${side}_slightly" + if (opened) "_opened" else ""

    /** Every door loc a player can take. */
    val OPEN_DOORS: List<String> =
        (1..3).flatMap { section -> listOf("west", "east").flatMap { side -> listOf(doorName(section, side, false), doorName(section, side, true)) } }

    /** Places a section's two doors in [room] on [level]: open where they may be taken, otherwise closed. */
    fun placeSection(room: TfaRoom, section: Int, level: Int, open: Boolean, opened: Boolean = true): Map<String, LocInfo> {
        val def = SECTIONS.getValue(section)
        return SIDES.associate { side ->
            val taken = room.raid.path[section]
            val usable = open && def.leadsTo(side.name) != null && (taken == null || taken == side.name)
            val name = if (usable) doorName(section, side.name, opened) else CLOSED_DOOR
            side.name to room.placeLoc(name, CoordGrid(side.x, def.y, level), LocShape.CentrepieceStraight, LocAngle[side.face])
        }
    }

    /** The door a loc is: its section by row, its side by column. */
    fun doorAt(static: CoordGrid): Pair<Int, String>? {
        val section = SECTIONS.entries.firstOrNull { it.value.y == static.z }?.key ?: return null
        val side = SIDES.firstOrNull { it.x == static.x }?.name ?: return null
        return section to side
    }

    /** The tile beside a door on the Nexus' level 2, where the way back from its boss arrives. */
    fun returnTile(section: Int, side: String): CoordGrid =
        CoordGrid(SIDES.first { it.name == side }.returnX, SECTIONS.getValue(section).y + 2, 2)
}

/** The Nexus between bosses (level 2 of the Guardian's square): the next section's doors open. */
internal class HubRoom(raid: TfaRaid, deps: TfaDeps) : TfaRoom(raid, deps) {
    override val key = "HUB"
    override val name = "The Nexus"
    override val arrival = CoordGrid(4127, 5590, 2)

    private var built = -1
    private val doors = HashMap<Int, Map<String, LocInfo>>()
    private var ocellusDoor: LocInfo? = null

    override fun onBuild() = refresh()

    override fun clearHazards() {
        for (placed in doors.values) placed.values.forEach { removeLoc(it) }
        doors.clear()
        ocellusDoor?.let { removeLoc(it) }
        ocellusDoor = null
        built = -1
    }

    /** The doors as they stand for the sections beaten so far (rebuilt after each boss). */
    fun refresh() {
        if (built == raid.section) return
        built = raid.section
        for (placed in doors.values) placed.values.forEach { removeLoc(it) }
        doors.clear()
        for (section in 1..3) doors[section] = TfaNexus.placeSection(this, section, 2, open = section == raid.section + 1)
        ocellusDoor?.let { removeLoc(it) }
        val door = if (raid.section >= 3) "loc.tfa_nexus_ocellus_door_open" else "loc.tfa_nexus_ocellus_door_closed"
        ocellusDoor = placeLoc(door, TfaNexus.OCELLUS_DOOR)
    }

    /** Once a side is taken, the other door of that section closes. */
    fun closeOtherSide(section: Int, taken: String) {
        val placed = doors[section] ?: return
        val other = if (taken == "west") "east" else "west"
        val loc = placed[other] ?: return
        doors[section] = placed + (other to replaceLoc(loc, TfaNexus.CLOSED_DOOR))
    }
}
