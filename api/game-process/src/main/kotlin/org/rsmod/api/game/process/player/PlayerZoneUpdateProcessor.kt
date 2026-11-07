package org.rsmod.api.game.process.player

import it.unimi.dsi.fastutil.ints.IntArrayList
import it.unimi.dsi.fastutil.ints.IntList
import jakarta.inject.Inject
import java.util.ArrayList
import java.util.WeakHashMap
import net.rsprot.protocol.common.client.OldSchoolClientType
import net.rsprot.protocol.game.outgoing.worldentity.SetActiveWorldV2
import net.rsprot.protocol.game.outgoing.zone.header.UpdateZoneFullFollows
import net.rsprot.protocol.game.outgoing.zone.header.UpdateZonePartialEnclosed
import net.rsprot.protocol.message.ZoneProt
import org.rsmod.api.registry.loc.LocRegistry
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.registry.worldentity.WorldEntity
import org.rsmod.api.registry.worldentity.WorldEntityRegistry
import org.rsmod.api.registry.zone.ZoneUpdateMap
import org.rsmod.api.registry.zone.ZoneUpdateTransformer
import org.rsmod.api.utils.map.BuildAreaUtils
import org.rsmod.api.utils.zone.SharedZoneEnclosedBuffers
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.obj.Obj
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey

public class PlayerZoneUpdateProcessor
@Inject
constructor(
    private val updates: ZoneUpdateMap,
    private val locReg: LocRegistry,
    private val objReg: ObjRegistry,
    private val enclosedBuffers: SharedZoneEnclosedBuffers,
    private val worldEntities: WorldEntityRegistry,
) {
    public constructor(
        updates: ZoneUpdateMap,
        locReg: LocRegistry,
        objReg: ObjRegistry,
        enclosedBuffers: SharedZoneEnclosedBuffers,
    ) : this(updates, locReg, objReg, enclosedBuffers, WorldEntityRegistry())

    /** Per player: the world entity whose deck they are on, and whether its zones were sent yet. */
    private val deckSent = WeakHashMap<Player, Pair<Int, Boolean>>()

    public fun computeEnclosedBuffers() {
        enclosedBuffers.computeSharedBuffers()
    }

    public fun process(player: Player) {
        player.processZoneUpdates()
    }

    public fun clearEnclosedBuffers() {
        enclosedBuffers.clear()
    }

    public fun clearPendingZoneUpdates() {
        updates.clear()
    }

    private fun Player.processZoneUpdates() {
        if (regionRebuildPending) {
            regionRebuildPending = false
            visibleZoneKeys.clear()
            lastVisibleZone = ZoneKey.NULL
        }

        // On a world entity deck, the visible root world is the area around the entity at sea.
        val currZone = ZoneKey.from(worldEntities.rootCoords(coords))
        val visibleZones = visibleZoneKeys
        // Kept apart from lastProcessedZone, which tracks the zone the player is registered in:
        // on a deck the two differ, and sharing one field re-registers the player every tick.
        val prevZone = lastVisibleZone
        val buildArea = buildArea

        if (currZone != prevZone) {
            // Compute neighbouring zones based on the player's current zone.
            val currZones =
                currZone.computeVisibleNeighbouringZones().filterWithinBuildArea(buildArea)

            // Determine the newly visible zones that were not previously visible.
            // These are zones that need to be reset and have persistent updates/entities sent.
            val newZones = IntArrayList(currZones).apply { removeAll(visibleZones) }
            processNewVisibleZones(buildArea, newZones)

            // Update the player's cached visible zone keys to reflect the current visible zones.
            refreshVisibleZoneKeys(currZones)

            // Identify zones that have been visible for more than one cycle (or one call to this
            // processor). These zones will have their transient updates sent. This prevents a newly
            // visible zone from immediately sending a transient update (e.g., an `ObjAdd` update)
            // right after a persistent entity update, which could occur if an obj is spawned on the
            // ground the same cycle the zone becomes visible to the player.
            val oldZones = IntArrayList(currZones).apply { removeAll(newZones) }
            processVisibleZoneUpdates(buildArea, oldZones)
        } else {
            // If the player hasn't moved to a new zone, process updates for currently visible
            // zones.
            processVisibleZoneUpdates(buildArea, visibleZones)
        }

        lastVisibleZone = currZone
        lastProcessedZone = ZoneKey.from(coords)

        processDeckZones()
    }

    /**
     * The zones of the world entity the player is aboard (a boat's deck: its helm, mast, sails and
     * their animations). They live in the entity's own world, so they are sent with that world
     * active, relative to the entity's south-west corner, and only from the tick after boarding:
     * the client builds the entity from the `REBUILD_WORLDENTITY` sent at the end of the boarding
     * tick, which would wipe anything sent before it.
     */
    private fun Player.processDeckZones() {
        val entity = worldEntities.at(coords)
        if (entity == null) {
            deckSent.remove(this)
            return
        }
        val sent = deckSent[this]
        if (sent == null || sent.first != entity.index) {
            deckSent[this] = entity.index to false
            return
        }
        val base = entity.region.southWest
        val zones = entity.deckZones()
        client.write(SetActiveWorldV2(SetActiveWorldV2.DynamicWorldType(entity.index, entity.activeLevel)))
        if (!sent.second) {
            for (zone in zones) {
                val zoneBase = zone.toCoords()
                sendZoneResetUpdate(base, zoneBase)
                sendZonePersistentUpdates(base, zoneBase, zone)
            }
            deckSent[this] = entity.index to true
        } else {
            for (zone in zones) {
                val zoneBase = zone.toCoords()
                sendZoneSharedEnclosedUpdates(base, zone, zoneBase)
                sendZonePlayerEnclosedUpdates(base, zone, zoneBase)
            }
        }
        client.write(SetActiveWorldV2.getRoot(worldEntities.rootCoords(coords).level))
    }

    private fun WorldEntity.deckZones(): List<ZoneKey> {
        val sw = ZoneKey.from(region.southWest)
        return (0 until DECK_LEVELS).flatMap { level ->
            (0 until sizeX).flatMap { dx -> (0 until sizeZ).map { dz -> ZoneKey(sw.x + dx, sw.z + dz, level) } }
        }
    }

    private fun Player.processNewVisibleZones(buildArea: CoordGrid, zones: IntList) {
        for (zone in zones.intIterator()) {
            val key = ZoneKey(zone)
            val zoneBase = key.toCoords()
            sendZoneResetUpdate(buildArea, zoneBase)
            sendZonePersistentUpdates(buildArea, zoneBase, key)
        }
    }

    private fun Player.sendZoneResetUpdate(buildArea: CoordGrid, zoneBase: CoordGrid) {
        val deltaX = zoneBase.x - buildArea.x
        val deltaZ = zoneBase.z - buildArea.z
        val message = UpdateZoneFullFollows(deltaX, deltaZ, zoneBase.level)
        client.write(message)
    }

    private fun Player.sendZonePersistentUpdates(
        buildArea: CoordGrid,
        zoneBase: CoordGrid,
        zone: ZoneKey,
    ) {
        val spawnedLocs = locReg.findAllSpawned(zone)
        sendPersistentLocs(spawnedLocs)

        val spawnedObjs = objReg.findAll(zone)
        sendPersistentObjs(buildArea, zoneBase, spawnedObjs, observerUUID)
    }

    private fun Player.sendPersistentLocs(locs: Sequence<LocInfo>) {
        for (loc in locs) {
            val prot = ZoneUpdateTransformer.toPersistentLocChange(loc)
            client.write(prot)
        }
    }

    private fun Player.sendPersistentObjs(
        buildArea: CoordGrid,
        zoneBase: CoordGrid,
        objs: Sequence<Obj>,
        observerId: Long?,
    ) {
        val updates = ArrayList<ZoneProt>()
        for (obj in objs) {
            val prot = ZoneUpdateTransformer.toPersistentObjAdd(obj, observerId) ?: continue
            updates += prot
        }
        if (updates.isNotEmpty()) {
            sendZonePlayerEnclosedUpdates(buildArea, zoneBase, updates)
        }
    }

    private fun Player.refreshVisibleZoneKeys(zones: IntList) {
        visibleZoneKeys.clear()
        visibleZoneKeys.addAll(zones)
    }

    private fun Player.processVisibleZoneUpdates(buildArea: CoordGrid, currZones: List<Int>) {
        for (zone in currZones) {
            val zoneKey = ZoneKey(zone)
            val zoneBase = zoneKey.toCoords()
            sendZoneSharedEnclosedUpdates(buildArea, zoneKey, zoneBase)
            sendZonePlayerEnclosedUpdates(buildArea, zoneKey, zoneBase)
        }
    }

    private fun Player.sendZonePlayerEnclosedUpdates(
        buildArea: CoordGrid,
        zone: ZoneKey,
        zoneBase: CoordGrid,
    ) {
        val updates = updates[zone] ?: return
        check(updates.isNotEmpty) { "`updates` for zone should not be empty: $zone" }
        val playerSpecific = updates.toPlayerSpecificEnclosed(observerUUID)
        sendZonePlayerEnclosedUpdates(buildArea, zoneBase, playerSpecific)
    }

    private fun Player.sendZonePlayerEnclosedUpdates(
        buildArea: CoordGrid,
        zoneBase: CoordGrid,
        updates: List<ZoneProt>,
    ) {
        if (updates.isEmpty()) {
            return
        }
        val buffer = enclosedBuffers.computeBufferForClient(OldSchoolClientType.DESKTOP, updates)
        val deltaX = zoneBase.x - buildArea.x
        val deltaZ = zoneBase.z - buildArea.z
        val message = UpdateZonePartialEnclosed(deltaX, deltaZ, zoneBase.level, buffer)
        client.write(message)
    }

    private fun Player.sendZoneSharedEnclosedUpdates(
        buildArea: CoordGrid,
        zone: ZoneKey,
        zoneBase: CoordGrid,
    ) {
        val enclosed = enclosedBuffers[zone] ?: return
        val buffer = enclosed[OldSchoolClientType.DESKTOP] ?: return
        val deltaX = zoneBase.x - buildArea.x
        val deltaZ = zoneBase.z - buildArea.z
        val prot = UpdateZonePartialEnclosed(deltaX, deltaZ, zoneBase.level, buffer)
        client.write(prot)
    }

    private fun Iterable<ZoneProt>.toPlayerSpecificEnclosed(observerId: Long?): List<ZoneProt> {
        val enclosed = ArrayList<ZoneProt>()
        for (update in this) {
            val prot =
                (update as? ZoneUpdateTransformer.PartialFollowsZoneProt)
                    ?.toEnclosed(observerId)
            if (prot != null) {
                enclosed += prot
            }
        }
        return enclosed
    }

    private fun ZoneUpdateTransformer.PartialFollowsZoneProt.toEnclosed(
        observerId: Long?,
    ): ZoneProt? =
        when (this) {
            is ZoneUpdateTransformer.ObjPrivateZoneProt ->
                if (isVisibleTo(observerId)) backing else null
            is ZoneUpdateTransformer.ObjReveal ->
                if (observerId == obj.receiverId) null else backing
            else -> backing
        }

    private fun ZoneKey.computeVisibleNeighbouringZones(): IntList {
        val zones = IntArrayList(ZONE_VIEW_TOTAL_COUNT)
        for (x in -ZONE_VIEW_RADIUS..ZONE_VIEW_RADIUS) {
            for (z in -ZONE_VIEW_RADIUS..ZONE_VIEW_RADIUS) {
                // Skip zones past the edge of the map rather than failing the whole tick.
                if (this.x + x !in 0..ZONE_MAX || this.z + z !in 0..ZONE_MAX) continue
                val zone = translate(x, z)
                zones.add(zone.packed)
            }
        }
        return zones
    }

    private fun IntList.filterWithinBuildArea(buildArea: CoordGrid): IntList {
        val zones = IntArrayList(size)
        forEach { zone ->
            val zoneBase = ZoneKey(zone).toCoords()
            val deltaX = zoneBase.x - buildArea.x
            val deltaZ = zoneBase.z - buildArea.z
            val viewable = deltaX in BUILD_AREA_BOUNDS && deltaZ in BUILD_AREA_BOUNDS
            if (viewable) {
                zones.add(zone)
            }
        }
        return zones
    }

    public companion object {
        public const val ZONE_VIEW_RADIUS: Int = 3
        private const val ZONE_MAX: Int = 2047
        private const val DECK_LEVELS: Int = 4
        public const val ZONE_VIEW_TOTAL_COUNT: Int =
            (2 * ZONE_VIEW_RADIUS + 1) * (2 * ZONE_VIEW_RADIUS + 1)

        public val BUILD_AREA_BOUNDS: IntRange = 0 until BuildAreaUtils.SIZE
    }
}
