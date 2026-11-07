package org.rsmod.content.bosses.dezion

import dev.or2.central.account.Rights
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.suppressAttacks
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.stat.statRestoreAll
import org.rsmod.api.script.onCommand
import org.rsmod.api.script.onOpLoc1
import org.rsmod.content.interfaces.bank.tryOpenBank
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * The Sanctum raid's static rooms (built by `custom-bosses/tools/RaidDesigner.java`):
 *
 * - entrance: the manhole in the Lumbridge castle cellar (3209,9622) leads to the lobby;
 * - lobby, the Vestibule (square 11_13): bank chest, Pool of Rejuvenation, recruiting board, and the
 *   ladder back up. Built from the Sanctum's own architecture (see the dezion pack);
 * - hub, the Grand Foyer (11_14): doors to the lobby (south) and the three demi-boss rooms, the
 *   Ossuary Library (west, 12_13), the Rotten Banquet Hall (east, 12_14) and the Surgeon's Cellar
 *   (north, 12_15); the spiral stairs in the middle go down to the final room;
 * - final, the Chapel of the Bound (10_14): Dezion. Its south door returns to the foyer.
 *
 * Doors work by position (every room uses the same Deathly Mansion double doors). Party,
 * instancing and demi-boss progress come later.
 */
class SanctumRaid
@Inject
constructor(
    private val deps: BossDeps,
    private val bossHpBar: BossHpBarScript,
    private val aiPlayerInteractions: AiPlayerInteractions,
    private val protectedAccess: ProtectedAccessLauncher,
) : PluginScript() {

    private val dezionId by lazy { DEZION.asRSCM(RSCMType.NPC) }

    override fun ScriptContext.startup() {
        onOpLoc1(MANHOLE) {
            if (it.loc.coords == MANHOLE_COORDS) {
                mes("You climb down into the darkness beneath the castle...")
                telejump(LOBBY_ARRIVAL, TeleportType.Exempt)
            } else {
                mes("Nothing interesting happens.")
            }
        }
        onOpLoc1(LADDER_UP) { telejump(MANHOLE_EXIT, TeleportType.Exempt) }
        for (door in listOf(DOOR_LEFT, DOOR_RIGHT, SANCTUM_DOOR_LEFT, SANCTUM_DOOR_RIGHT)) {
            onOpLoc1(door) { useDoor(it.loc.coords) }
        }
        onOpLoc1(STAIRS_DOWN) { descendToChapel() }
        onOpLoc1(BANK_CHEST) { tryOpenBank() }
        onOpLoc1(DEPOSIT_BOX) { tryOpenBank() }
        onOpLoc1(POOL) { drinkFromPool() }
        onOpLoc1(INFO_BOARD) { readBoard() }

        onCommand("raid") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Go to the Sanctum raid lobby"
            cheat { protectedAccess.launch(player) { telejump(LOBBY_ARRIVAL, TeleportType.Exempt) } }
        }
        onCommand("dezion") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Go straight to Vane's chapel and wake him"
            cheat {
                val player = player
                protectedAccess.launch(player) { enterChapel() }
            }
        }
    }

    private suspend fun ProtectedAccess.useDoor(coords: CoordGrid) {
        val dest = DOORS[coords]
        if (dest == null) {
            mes("The door won't budge.")
            return
        }
        telejump(dest, TeleportType.Exempt)
    }

    private suspend fun ProtectedAccess.descendToChapel() {
        mes("You descend the stairs. Something waits below.")
        enterChapel()
    }

    private suspend fun ProtectedAccess.enterChapel() {
        telejump(CHAPEL_ARRIVAL, TeleportType.Exempt)
        if (findDezion() == null) {
            val player = player
            deps.worldQueues.add(SPAWN_DELAY_TICKS) { spawnDezion(player) }
        }
    }

    private fun ProtectedAccess.drinkFromPool() {
        player.statRestoreAll(RESTORED_STATS)
        player.runEnergy = RUN_ENERGY_MAX
        mes("You drink from the pool. You feel renewed.")
    }

    private suspend fun ProtectedAccess.readBoard() {
        mesbox(
            "<col=7f0000>The Sanctum</col><br>Three horrors guard the mansion: the Ossuary Library to " +
                "the west, the Rotten Banquet Hall to the east, and the Surgeon's Cellar to the north. " +
                "Beneath the foyer, in the Chapel of the Bound, Vane waits."
        )
    }

    private fun findDezion(): Npc? =
        deps.npcRepo.findAll(ZoneKey.from(DEZION_SPAWN), zoneRadius = 4).firstOrNull {
            it.id == dezionId && it.hitpoints > 0
        }

    private fun spawnDezion(player: Player) {
        if (findDezion() != null) return
        val type = ServerCacheManager.getNpc(dezionId) ?: return
        val npc = Npc(type, DEZION_SPAWN)
        npc.respawns = false
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        npc.say(SPAWN_SAY)
        deps.suppressAttacks(npc, SPAWN_SUPPRESS_TICKS)
        bossHpBar.onOpen(player, npc)
        npc.apPlayer2(player, aiPlayerInteractions)
        player.mes("<col=7f0000>Vane rises from his throne.</col>")
    }

    private companion object {
        private const val DEZION = "npc.custom_boss_dezion_savaage"
        private const val SPAWN_SAY = "Another lamb for the slaughter."
        private const val SPAWN_DELAY_TICKS = 4
        private const val SPAWN_SUPPRESS_TICKS = 3

        private const val MANHOLE = "loc.manholeopen"
        private const val LADDER_UP = "loc.fai_varrock_manhole_ladder"
        private const val DOOR_LEFT = "loc.deathly_poh_double_doorl"
        private const val DOOR_RIGHT = "loc.deathly_poh_double_door"
        private const val SANCTUM_DOOR_LEFT = "loc.sanctum_door_l"
        private const val SANCTUM_DOOR_RIGHT = "loc.sanctum_door_r"
        private const val STAIRS_DOWN = "loc.castle_drakan_spiral_stairs_down"
        private const val BANK_CHEST = "loc.amenity_bankchest_sangvesti_built"
        private const val DEPOSIT_BOX = "loc.burgh_bank_deposit_box"
        private const val POOL = "loc.poh_pool_rejuvenation"
        private const val INFO_BOARD = "loc.shayzien_crimefighting_noticeboard"

        private const val RUN_ENERGY_MAX = 10_000
        private val RESTORED_STATS =
            listOf("stat.attack", "stat.strength", "stat.defence", "stat.ranged", "stat.magic", "stat.prayer", "stat.hitpoints")

        /** Map square [x]_[z] local tile -> world coordinate. */
        private fun at(x: Int, z: Int, lx: Int, lz: Int) = CoordGrid(x * 64 + lx, z * 64 + lz, 0)

        private val MANHOLE_COORDS = CoordGrid(3209, 9622, 0)
        private val MANHOLE_EXIT = CoordGrid(3210, 9622, 0)

        private val LOBBY_ARRIVAL = at(11, 13, 31, 29)
        private val CHAPEL_ARRIVAL = CoordGrid(671, 908, 0)
        private val DEZION_SPAWN = CoordGrid(671, 933, 0)

        // Where each room's doors put you.
        private val TO_FOYER_FROM_LOBBY = at(11, 14, 31, 18)
        private val TO_LOBBY = at(11, 13, 32, 36)
        private val TO_LIBRARY = at(12, 13, 44, 30)
        private val TO_FOYER_FROM_LIBRARY = at(11, 14, 20, 30)
        private val TO_BANQUET = at(12, 14, 20, 30)
        private val TO_FOYER_FROM_BANQUET = at(11, 14, 44, 30)
        private val TO_CELLAR = at(12, 15, 31, 20)
        private val TO_FOYER_FROM_CELLAR = at(11, 14, 31, 42)
        private val TO_FOYER_FROM_CHAPEL = at(11, 14, 32, 28)

        /** Both leaves of each double door. */
        private val DOORS: Map<CoordGrid, CoordGrid> =
            buildMap {
                fun door(a: CoordGrid, b: CoordGrid, dest: CoordGrid) {
                    put(a, dest)
                    put(b, dest)
                }
                door(at(11, 13, 32, 38), at(11, 13, 31, 38), TO_FOYER_FROM_LOBBY)
                door(at(11, 14, 31, 16), at(11, 14, 32, 16), TO_LOBBY)
                door(at(11, 14, 18, 31), at(11, 14, 18, 30), TO_LIBRARY)
                door(at(11, 14, 46, 30), at(11, 14, 46, 31), TO_BANQUET)
                door(at(11, 14, 32, 44), at(11, 14, 31, 44), TO_CELLAR)
                door(at(12, 13, 46, 30), at(12, 13, 46, 31), TO_FOYER_FROM_LIBRARY)
                door(at(12, 14, 18, 31), at(12, 14, 18, 30), TO_FOYER_FROM_BANQUET)
                door(at(12, 15, 31, 18), at(12, 15, 32, 18), TO_FOYER_FROM_CELLAR)
                door(at(10, 14, 31, 8), at(10, 14, 32, 8), TO_FOYER_FROM_CHAPEL)
            }
    }
}
