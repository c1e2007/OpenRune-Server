package org.rsmod.content.skills.sailing

import dev.openrune.ServerCacheManager
import jakarta.inject.Inject
import jakarta.inject.Singleton
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import net.rsprot.protocol.game.outgoing.camera.CamTargetV4
import net.rsprot.protocol.game.outgoing.misc.client.ResetInteractionMode
import net.rsprot.protocol.game.outgoing.misc.client.SetInteractionMode
import org.rsmod.api.instances.InstanceAttributes
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.registry.worldentity.WorldEntity
import org.rsmod.api.registry.worldentity.WorldEntityRegistry
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.region.RegionRepository
import org.rsmod.api.repo.region.RegionTemplate
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

/**
 * Player boats, sailed as on live (behaviour taken from RSProx recordings of a raft, a skiff and a
 * sloop):
 *
 * - The boat is a world entity whose deck is a copy of its hull's deck template, with the keel,
 *   trim, mast, sail cloth and helm locs of its fitted parts added on top.
 * - "Navigate" at the helm locks the player in and switches the client to heading clicks (the
 *   interaction modes below); clicking the sea then sends Set heading, and the boat turns one
 *   notch (22.5 degrees) a tick towards it.
 * - Sails: set (full), trimmed (half speed) or lowered, from the mast or the side panel's sail
 *   buttons. The boat accelerates by its acceleration stat towards its base speed with full sails,
 *   half of it trimmed, and stops with them lowered. Gusts of wind now and then carry it at its
 *   speed cap for its boost duration.
 * - Leaving the helm lowers the sails.
 */
@Singleton
class Boats
@Inject
constructor(
    private val avatars: BoatAvatars,
    private val regions: RegionRepository,
    private val worldEntities: WorldEntityRegistry,
    private val collision: CollisionFlagMap,
    private val players: PlayerList,
    private val chart: SeaChart,
    private val locs: LocRepository,
    private val world: WorldRepository,
) {
    class Boat(
        val config: BoatConfig,
        val stats: BoatType.Stats,
        val owner: Player,
        val entity: WorldEntity,
        val avatar: BoatAvatar,
        /** Where players land when they leave from a dock (the gangplank), if docked. */
        var dock: CoordGrid?,
        /** The dock id the boat set out from (for mooring it back there). */
        var dockId: Int,
        val mast: LocInfo?,
        val cloth: LocInfo?,
        val helm: LocInfo?,
    ) {
        val type: BoatType
            get() = config.type

        var targetAngle: Int = entity.angle
        var mode = MODE_STOPPED
        var helmsman: Player? = null
        /** Current speed in fine units (128 per tile) per tick. */
        var speed = 0
        var boostTicks = 0
        var hp = stats.hpMax

        /** Sail animations to play next tick (the settled state after a transition). */
        var settleSails: String? = null

        var preciseX: Double = entity.fineX.toDouble()
        var preciseZ: Double = entity.fineZ.toDouble()

        val sailsSet: Boolean
            get() = mode != MODE_STOPPED
    }

    private val boats = HashMap<Int, Boat>()

    fun boatOf(player: Player): Boat? = worldEntities.at(player.coords)?.let { boats[it.index] }

    fun ownedBy(player: Player): Boat? = boats.values.firstOrNull { it.owner === player }

    // ----------------------------------------------------------------------------- spawning

    /** Launches [config] on the nearest open water to [player] and puts them on its deck. */
    fun launch(player: Player, config: BoatConfig): String? {
        val water = nearestWater(player.coords, LAUNCH_SEARCH_RADIUS, config.type) ?: return "There is no open water nearby."
        return spawnAndBoard(player, config, water, dock = null, dockId = config.port)
    }

    /** Brings [config] alongside the dock at [gangplank] and walks [player] aboard. */
    fun boardAtDock(player: Player, gangplank: CoordGrid, config: BoatConfig, dockId: Int): String? {
        val water = nearestWater(gangplank, DOCK_SEARCH_RADIUS, config.type) ?: return "There is no room to bring a boat alongside here."
        return spawnAndBoard(player, config, water, dock = CoordGrid(gangplank.x, gangplank.z, 0), dockId = dockId)
    }

    private fun spawnAndBoard(player: Player, config: BoatConfig, water: CoordGrid, dock: CoordGrid?, dockId: Int): String? {
        if (boatOf(player) != null) return "You are already on a boat."
        ownedBy(player)?.let { despawn(it) }
        val type = config.type
        val index = worldEntities.nextFreeIndex() ?: return "There are too many boats out right now."
        val template =
            RegionTemplate.create {
                copyAllLevels(type.templateX(config.hull) shr 3, type.templateBaseZ shr 3) {
                    zoneWidth = BoatType.ZONES_X
                    zoneLength = type.zonesZ
                }
            }
        val region = regions.addWorldEntity(template) ?: return "No space for another boat right now."

        var mast: LocInfo? = null
        var cloth: LocInfo? = null
        var helm: LocInfo? = null
        val mastType = config.mastLoc()
        val clothType = config.sailClothLoc()
        val helmType = config.helmLoc()
        for (part in config.partLocs()) {
            val locType = ServerCacheManager.getObject(part.loc) ?: continue
            val tile = CoordGrid(region.southWest.x + part.localX, region.southWest.z + part.localZ, part.level)
            val angle = LocAngle.entries.firstOrNull { it.id == part.angle } ?: LocAngle.West
            val shape = LocShape.entries.firstOrNull { it.id == part.shape } ?: LocShape.CentrepieceStraight
            @Suppress("DEPRECATION")
            val loc = locs.add(tile, locType, Int.MAX_VALUE, angle, shape)
            when (part.loc) {
                mastType -> mast = loc
                clothType -> cloth = loc
                helmType -> helm = loc
            }
        }

        val fineX = water.x * FINE + FINE / 2
        val fineZ = water.z * FINE + FINE / 2
        val entity =
            WorldEntity(
                index = index,
                typeId = type.worldEntityType,
                region = region,
                sizeX = BoatType.ZONES_X,
                sizeZ = type.zonesZ,
                activeLevel = BoatType.DECK_LEVEL,
                fineX = fineX,
                fineZ = fineZ,
                angle = NORTH,
            )
        val swZone = ZoneKey.from(region.southWest)
        val avatar =
            avatars.alloc(
                index = index,
                type = type.worldEntityType,
                owner = player,
                sizeX = BoatType.ZONES_X,
                sizeZ = type.zonesZ,
                southWestZoneX = swZone.x,
                southWestZoneZ = swZone.z,
                fineX = fineX,
                fineZ = fineZ,
                level = BoatType.DECK_LEVEL,
                angle = NORTH,
            )
        worldEntities.add(entity)
        val boat = Boat(config, config.stats(), player, entity, avatar, dock, dockId, mast, cloth, helm)
        boats[index] = boat
        animateSails(boat, from = null, to = MODE_STOPPED)

        // If the player logs out while sailing, put them back on land where they set off.
        player.attr[InstanceAttributes.LOGIN_EXIT_COORD] = (dock ?: player.coords).packed
        board(player, boat)
        return null
    }

    /** A walkable deck tile near the helm for boarding players. */
    private fun deckTile(boat: Boat): CoordGrid {
        val sw = boat.entity.region.southWest
        val helm = boat.helm?.coords ?: CoordGrid(sw.x + 3, sw.z + 3, BoatType.DECK_LEVEL)
        val candidates =
            (0 until BoatType.ZONES_X * 8).flatMap { x -> (0 until boat.type.zonesZ * 8).map { z -> CoordGrid(sw.x + x, sw.z + z, BoatType.DECK_LEVEL) } }
                .filter { it != helm && isDeckWalkable(it) }
        return candidates.minByOrNull { maxOf(abs(it.x - helm.x), abs(it.z - helm.z)) } ?: helm
    }

    private fun isDeckWalkable(tile: CoordGrid): Boolean {
        if (!collision.isZoneAllocated(tile.x, tile.z, tile.level)) return false
        return collision[tile.x, tile.z, tile.level] and CollisionFlag.BLOCK_WALK == 0 &&
            collision[tile.x, tile.z, tile.level] and CollisionFlag.LOC == 0
    }

    private fun board(player: Player, boat: Boat) {
        player.telejump(deckTile(boat))
        val stats = boat.stats
        set(player, "varbit.sailing_boat_spawned", boat.config.slot)
        set(player, "varbit.sailing_previous_boat_data_slot", boat.config.slot)
        set(player, "varbit.sailing_last_personal_boat_boarded", boat.config.slot)
        set(player, "varbit.sailing_boarded_boat", 1)
        set(player, "varbit.sailing_boarded_boat_type", boat.type.typeId)
        set(player, "varbit.sailing_boarded_boat_world", boat.entity.index)
        set(player, "varbit.sailing_player_is_on_player_boat", 1)
        set(player, "varbit.sailing_sidepanel_player_role", ROLE_CAPTAIN)
        set(player, "varp.sailing_sidepanel_boat_type", boat.type.row.rowId)
        set(player, "varbit.sailing_sidepanel_boat_move_mode", MODE_IDLE)
        set(player, "varbit.sailing_sidepanel_players_on_board_total", playersOn(boat).size.coerceAtLeast(1))
        set(player, "varbit.sailing_sidepanel_boat_hp_max", stats.hpMax)
        set(player, "varbit.sailing_sidepanel_boat_hp", boat.hp)
        set(player, "varbit.sailing_sidepanel_helm_status", HELM_FREE)
        set(player, "varbit.sailing_sidepanel_player_at_helm", 0)
        set(player, "varbit.sailing_sidepanel_sail_button_toggled", 0)
        set(player, "varbit.sailing_boat_facility_lockedin", 0)
        set(player, "varbit.sailing_sidepanel_facility_sail", boat.config.sail)
        set(player, "varbit.sailing_sidepanel_facility_helm", boat.config.steering)
        set(player, "varbit.sailing_sidepanel_facility_hull", boat.config.hull)
        set(player, "varbit.sailing_sidepanel_tabs", 0)
        set(player, "varbit.sailing_sidepanel_visible", 1)
        set(player, "varbit.sailing_sidepanel_visible_from_combat_tab", 1)
        set(player, "varbit.sailing_sidepanel_boat_basespeed", stats.baseSpeed)
        set(player, "varbit.sailing_sidepanel_boat_speedcap", stats.speedCap)
        set(player, "varbit.sailing_sidepanel_boat_acceleration", stats.acceleration)
        set(player, "varbit.sailing_sidepanel_boat_speedboost_duration", stats.boostDuration)
        set(player, "varbit.sailing_sidepanel_boat_stats_needs_update", 1)
        set(player, "varbit.sailing_preloaded_anims", 1)
    }

    private fun leave(player: Player, landing: CoordGrid) {
        val boat = boatOf(player)
        if (boat?.helmsman === player) releaseHelm(player)
        player.telejump(landing)
        set(player, "varbit.sailing_boarded_boat", 0)
        set(player, "varbit.sailing_boarded_boat_type", 0)
        set(player, "varbit.sailing_boarded_boat_world", 0)
        set(player, "varbit.sailing_player_is_on_player_boat", 0)
        set(player, "varbit.sailing_boat_spawned", 0)
        set(player, "varbit.sailing_sidepanel_player_at_helm", 0)
        set(player, "varbit.sailing_boat_facility_lockedin", 0)
        set(player, "varbit.sailing_sidepanel_boat_move_mode", MODE_STOPPED)
        set(player, "varbit.sailing_sidepanel_sail_button_toggled", 0)
        set(player, "varbit.sailing_sidepanel_visible", 0)
        set(player, "varbit.sailing_sidepanel_visible_from_combat_tab", 0)
        set(player, "varp.sailing_sidepanel_boat_type", -1)
        player.attr.remove(InstanceAttributes.LOGIN_EXIT_COORD)
    }

    /** Clears the boarded state a player can be left with if their boat went away (a restart). */
    fun clearBoardedState(player: Player) {
        if (player.vars["varbit.sailing_boarded_boat"] == 0 && player.vars["varbit.sailing_player_is_on_player_boat"] == 0) return
        set(player, "varbit.sailing_boarded_boat", 0)
        set(player, "varbit.sailing_player_is_on_player_boat", 0)
        set(player, "varbit.sailing_boat_spawned", 0)
        set(player, "varbit.sailing_sidepanel_player_at_helm", 0)
        set(player, "varbit.sailing_boat_facility_lockedin", 0)
        set(player, "varbit.sailing_sidepanel_boat_move_mode", MODE_STOPPED)
        set(player, "varbit.sailing_sidepanel_visible", 0)
        set(player, "varbit.sailing_sidepanel_visible_from_combat_tab", 0)
    }

    /**
     * Takes [player] off their boat onto [preferred], the dock it set out from when close enough, or
     * the nearest land, and moors the boat at [dockId] (or where it set out from).
     */
    fun disembark(player: Player, preferred: CoordGrid? = null, dockId: Int? = null): String? {
        val boat = boatOf(player) ?: return "You are not on a boat."
        val nearDock = boat.dock?.takeIf { it.chebyshevDistance(boat.entity.rootCoords) <= DOCK_REACH }
        val landing =
            preferred ?: nearDock ?: nearestLand(boat.entity.rootCoords, DISEMBARK_SEARCH_RADIUS)
                ?: return "You need to be closer to land to disembark."
        val moorAt = dockId ?: boat.dockId
        if (moorAt != boat.config.port && boat.owner === player) {
            BoatConfig.set(player, boat.config.slot, "port", moorAt)
        }
        despawn(boat, landing)
        return null
    }

    fun despawn(boat: Boat, landing: CoordGrid = boat.entity.rootCoords) {
        val safeLanding = if (isLand(landing)) landing else nearestLand(landing, DISEMBARK_SEARCH_RADIUS) ?: landing
        for (player in playersOn(boat)) {
            leave(player, safeLanding)
        }
        boats.remove(boat.entity.index)
        worldEntities.remove(boat.entity)
        boat.avatar.release()
        regions.unregisterWorldEntity(boat.entity.region)
    }

    // ----------------------------------------------------------------------------- controls

    /** Takes the helm. Returns null when [player] is not aboard. */
    fun takeHelm(player: Player): Boolean? {
        val boat = boatOf(player) ?: return null
        boat.helmsman?.takeIf { it !== player }?.let { releaseHelm(it) }
        boat.helmsman = player
        set(player, "varbit.sailing_boat_facility_lockedin", LOCKED_IN_HELM)
        set(player, "varbit.sailing_sidepanel_player_at_helm", 1)
        set(player, "varbit.sailing_sidepanel_helm_status", HELM_MANNED)
        if (!boat.sailsSet) set(player, "varbit.sailing_sidepanel_boat_move_mode", MODE_IDLE)
        // Clicks on the sea become Set heading; clicks on the deck stay normal.
        player.client.write(SetInteractionMode(ROOT_WORLD, TILE_HEADING, ENTITY_NORMAL))
        player.client.write(SetInteractionMode(boat.entity.index, TILE_NORMAL, ENTITY_NORMAL))
        boat.helm?.let { world.locAnim(it, "${boat.type.helmSeqPrefix}_active01") }
        return true
    }

    /** Steps away from the helm; the sails come down with no one steering. */
    fun releaseHelm(player: Player) {
        val boat = boatOf(player)
        if (boat?.helmsman === player) {
            boat.helmsman = null
            setMode(boat, MODE_STOPPED)
            boat.helm?.let { world.locAnim(it, "${boat.type.helmSeqPrefix}_inactive01") }
        }
        set(player, "varbit.sailing_boat_facility_lockedin", 0)
        set(player, "varbit.sailing_sidepanel_player_at_helm", 0)
        set(player, "varbit.sailing_sidepanel_helm_status", HELM_FREE)
        set(player, "varbit.sailing_sidepanel_boat_move_mode", MODE_STOPPED)
        if (boat != null) player.client.write(ResetInteractionMode(boat.entity.index))
        player.client.write(SetInteractionMode(ROOT_WORLD, TILE_NORMAL, ENTITY_NORMAL))
        player.client.write(CamTargetV4(CamTargetV4.PlayerCamTarget(player.slotId)))
    }

    fun isHelmsman(player: Player): Boolean = boatOf(player)?.helmsman === player

    fun setHeading(boat: Boat, heading: Int) {
        boat.targetAngle = (heading and 15) * HEADING_UNITS
    }

    /**
     * Sets the sails: [MODE_FULL], [MODE_SLOW] (trimmed to half) or [MODE_STOPPED]. Plays the mast
     * and sail transitions and updates everyone aboard.
     */
    fun setMode(boat: Boat, mode: Int) {
        if (boat.mode == mode) return
        val from = boat.mode
        boat.mode = mode
        if (mode != MODE_STOPPED) boat.dock = null
        animateSails(boat, from, mode)
        boat.helm?.takeIf { boat.helmsman != null }?.let { world.locAnim(it, "${boat.type.helmSeqPrefix}_trim_sails01") }
        for (player in playersOn(boat)) {
            set(player, "varbit.sailing_sidepanel_boat_move_mode", mode)
            set(player, "varbit.sailing_sidepanel_sail_button_toggled", if (mode == MODE_STOPPED) 0 else 1)
        }
    }

    private fun sailState(mode: Int?): String =
        when (mode) {
            MODE_FULL -> "full"
            MODE_SLOW -> "half"
            else -> "down"
        }

    private fun animateSails(boat: Boat, from: Int?, to: Int) {
        val size = boat.type.sailSize
        val target = sailState(to)
        val seq = if (from == null) target else "${sailState(from)}_to_$target"
        boat.mast?.let { world.locAnim(it, "seq.sailing_boat_sail_kandarin_${size}_$seq") }
        boat.cloth?.let { world.locAnim(it, "seq.sailing_boat_sail_kandarin_${size}_${seq}_offset") }
        boat.settleSails = if (from == null) null else target
    }

    // ----------------------------------------------------------------------------- movement

    /** Advances every boat by one game tick. */
    fun tick() {
        for (boat in boats.values.toList()) {
            if (!boat.owner.isSlotAssigned || playersOn(boat).isEmpty()) {
                despawn(boat)
                continue
            }
            boat.settleSails?.let { state ->
                boat.settleSails = null
                val size = boat.type.sailSize
                boat.mast?.let { world.locAnim(it, "seq.sailing_boat_sail_kandarin_${size}_$state") }
                boat.cloth?.let { world.locAnim(it, "seq.sailing_boat_sail_kandarin_${size}_${state}_offset") }
            }
            wind(boat)
            step(boat)
        }
    }

    private fun wind(boat: Boat) {
        if (boat.boostTicks > 0) {
            if (--boat.boostTicks == 0 || boat.mode != MODE_FULL) {
                boat.boostTicks = 0
                playersOn(boat).forEach { it.mes("The wind dies down and your sails with it.") }
            }
            return
        }
        if (boat.mode == MODE_FULL && boat.speed > 0 && Random.nextInt(GUST_CHANCE) == 0) {
            boat.boostTicks = boat.stats.boostDuration
            playersOn(boat).forEach { it.mes("You feel a gust of wind.") }
        }
    }

    private fun playersOn(boat: Boat): List<Player> = players.filter { worldEntities.at(it.coords) === boat.entity }

    private fun step(boat: Boat) {
        val entity = boat.entity

        // Turning: one notch (22.5 degrees) per tick towards the target, the short way round.
        if (entity.angle != boat.targetAngle) {
            val diff = ((boat.targetAngle - entity.angle) % FULL_TURN + FULL_TURN) % FULL_TURN
            val turn = if (diff <= FULL_TURN / 2) minOf(diff, HEADING_UNITS) else -minOf(FULL_TURN - diff, HEADING_UNITS)
            entity.angle = ((entity.angle + turn) % FULL_TURN + FULL_TURN) % FULL_TURN
            boat.avatar.updateAngle(entity.angle)
        }

        // Speed: accelerate towards the sails' speed, coast to a stop with them lowered.
        val stats = boat.stats
        val cap =
            when (boat.mode) {
                MODE_FULL -> if (boat.boostTicks > 0) stats.speedCap else stats.baseSpeed
                MODE_SLOW -> stats.baseSpeed / 2
                else -> 0
            }
        boat.speed = if (boat.speed < cap) minOf(cap, boat.speed + stats.acceleration) else maxOf(cap, boat.speed - stats.acceleration)
        if (boat.speed <= 0) return

        val radians = Math.toRadians(DEGREES_OFFSET - entity.angle / ANGLE_PER_DEGREE)
        val dx = quarterTile(cos(radians) * boat.speed)
        val dz = quarterTile(sin(radians) * boat.speed)
        val nextX = boat.preciseX + dx
        val nextZ = boat.preciseZ + dz

        // Stop dead against land, docks or rocks: check the pivot tile and a tile ahead of the bow.
        val reach = BOW_REACH + (boat.type.zonesZ - 1) * 2
        val pivot = CoordGrid(nextX.toInt() shr 7, nextZ.toInt() shr 7, 0)
        val bow =
            CoordGrid(
                (nextX + cos(radians) * reach * FINE).toInt() shr 7,
                (nextZ + sin(radians) * reach * FINE).toInt() shr 7,
                0,
            )
        if (!chart.isNavigable(pivot) || !chart.isNavigable(bow)) {
            boat.speed = 0
            boat.boostTicks = 0
            return
        }
        boat.preciseX = nextX
        boat.preciseZ = nextZ
        entity.fineX = nextX.roundToInt()
        entity.fineZ = nextZ.roundToInt()
        boat.avatar.updateCoord(entity.fineX, entity.fineZ)
    }

    // ----------------------------------------------------------------------------- helpers

    private fun isLand(coords: CoordGrid): Boolean {
        if (chart.isNavigable(coords)) return false
        if (!collision.isZoneAllocated(coords.x, coords.z, coords.level)) return false
        val flags = collision[coords.x, coords.z, coords.level]
        return flags and (CollisionFlag.BLOCK_WALK or CollisionFlag.LOC) == 0
    }

    private fun nearestWater(from: CoordGrid, radius: Int, type: BoatType): CoordGrid? =
        nearest(from, radius) { chart.hasRoom(it, radius = if (type == BoatType.Sloop) 2 else 1) }

    private fun nearestLand(from: CoordGrid, radius: Int): CoordGrid? = nearest(from, radius, ::isLand)

    private fun nearest(from: CoordGrid, radius: Int, test: (CoordGrid) -> Boolean): CoordGrid? {
        val origin = CoordGrid(from.x, from.z, 0)
        for (r in 0..radius) {
            for (dx in -r..r) {
                for (dz in -r..r) {
                    if (maxOf(abs(dx), abs(dz)) != r) continue
                    val tile = origin.translate(dx, dz)
                    if (test(tile)) return tile
                }
            }
        }
        return null
    }

    private fun quarterTile(value: Double): Double = (value / QUARTER).roundToInt() * QUARTER

    private fun Player.telejump(dest: CoordGrid) {
        PathingEntityCommon.telejump(this, collision, dest)
    }

    private fun set(player: Player, name: String, value: Int) {
        runCatching { VarPlayerIntMapSetter.set(player, name, value) }
    }

    companion object {
        const val FINE = 128
        const val HEADING_UNITS = 128
        const val FULL_TURN = 2048
        const val NORTH = 1024

        /** `sailing_sidepanel_boat_move_mode`: sails lowered, trimmed, set, or at the helm idle. */
        const val MODE_STOPPED = 0
        const val MODE_SLOW = 1
        const val MODE_FULL = 2
        const val MODE_IDLE = 4

        private const val HELM_FREE = 1
        private const val HELM_MANNED = 2
        private const val LOCKED_IN_HELM = 3
        private const val ROLE_CAPTAIN = 10

        /** Interaction modes: -2 is the root world; tile mode 2 turns sea clicks into headings. */
        private const val ROOT_WORLD = -2
        private const val TILE_NORMAL = 1
        private const val TILE_HEADING = 2
        private const val ENTITY_NORMAL = 1

        private const val GUST_CHANCE = 90
        private const val QUARTER = 32.0
        private const val DEGREES_OFFSET = 270.0
        private const val ANGLE_PER_DEGREE = 2048.0 / 360.0
        private const val BOW_REACH = 2.0
        private const val LAUNCH_SEARCH_RADIUS = 15
        private const val DOCK_SEARCH_RADIUS = 10
        private const val DOCK_REACH = 12
        private const val DISEMBARK_SEARCH_RADIUS = 10
    }
}
