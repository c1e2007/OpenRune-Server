package org.rsmod.content.minigames.fracturedarchive.raid

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.script.onAiApPlayer2
import org.rsmod.api.script.onAiOpPlayer2
import org.rsmod.api.script.onModifyNpcHit
import org.rsmod.api.player.output.mes
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpc2
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.entity.player.PlayerUid
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

private var Player.shortcutUnlocked by intVarBit("varbit.wgs_tfa_shortcut_unlocked")

/**
 * The Fractured Archive (Raids 4): getting in through the Chasm of Tears, the lobby's exits, the
 * Archive Door, and the raid's rooms. Ported from RSPSApp/tsps (BSD-2-Clause), which built it from
 * rsprox captures of live; see raid/ for each room.
 *
 * Not ported yet: the Grouping Board's parties (the door asks to go solo, start a party or join
 * one by its leader's name instead), the first visit's cutscene, the records, the gathering
 * rocks, spectating, the Nexus and the bosses after the Guardian.
 */
internal class TfaScript
@Inject
constructor(
    private val raids: TfaRaids,
    private val deps: TfaDeps,
    private val players: PlayerList,
    private val bossDeps: BossDeps,
) : PluginScript() {
    override fun ScriptContext.startup() {
        // The shortcut is a While Guthix Sleeps reward on live; here it's open to everyone.
        onPlayerLogin {
            if (player.shortcutUnlocked == 0) player.shortcutUnlocked = 1
            TfaCameraHandler.onLogin(player)
        }
        // The Guardian waits in the Archive before the party arrives.
        TfaExtensionHandlers.registerAll(deps.extensionRegistry, deps.collision)
        GuardianCombat.register(this, bossDeps, raids)

        raids.onEntered = { raid, enteringPlayer ->
            val room = room(raid, GUARDIAN)
            raid.setRoom(enteringPlayer, GUARDIAN)
            room.onPlayerEnter(enteringPlayer)
        }

        onPlayerLogout {
            val raid = raids.raidFor(player) ?: return@onPlayerLogout
            val room = raid.rooms[raid.roomKeyOf(player)]
            room?.onPlayerLeave(player)
            TfaCameraHandler.restore(player)
        }

        for (cavity in listOf("loc.luc2_raid_entry_multi", "loc.luc2_raid_entry_open")) {
            onOpLoc1(cavity) { crawlIn() }
        }
        onOpLoc1("loc.tfa_lobby_raid_exit") { crawlOut() }
        onOpLoc1("loc.tfa_lobby_raid_entry") { archiveDoor() }
        onOpLoc1("loc.tfa_exit_large") { passageway() }
        onOpNpc1(GuardianRoom.NPC_START) { touchGuardian() }

        // The Nexus: its section doors ("Enter" asks first, "Quick-enter" doesn't), the closed
        // doors, the Archive Door to Ocellus, and the Navigator back from each boss.
        for (door in TfaNexus.OPEN_DOORS) {
            onOpLoc1(door) { takeDoor(it.loc, quick = false) }
            onOpLoc2(door) { takeDoor(it.loc, quick = true) }
        }
        onOpLoc1(TfaNexus.CLOSED_DOOR) { mes(NOT_OPEN) }
        onOpLoc1("loc.tfa_nexus_ocellus_door_open") { mes("Ocellus' chamber isn't open in this world yet.") }
        // The Archive transporter in front of each boss arena puts you in; the first in starts it.
        for (transporter in listOf("loc.tfa_boss_teleporter", "loc.tfa_teleporter_jelly")) {
            onOpLoc1(transporter) { useTransporter() }
            onOpLoc2(transporter) { useTransporter() }
        }
        onOpNpc1(TfaRoom.NAVIGATOR) { followNavigator() }
        onOpNpc2(TfaRoom.NAVIGATOR) { followNavigator() }

        // The rooms drive their NPCs' attacks; their own combat stays off.
        val nonCombatNpcs = (GuardianRoom.NPC_TYPES - GuardianRoom.NPC_GUARDIAN) + BorkRoom.NPC_TYPES + DreadnothRoom.NPC_TYPES
        for (name in nonCombatNpcs) {
            val type = npcType(name)
            onAiOpPlayer2(type) { npc.noneMode() }
            onAiApPlayer2(type) { npc.noneMode() }
        }
        for (name in nonCombatNpcs + HIT_ONLY_TYPES) {
            onModifyNpcHit(npcType(name)) {
                val room = raids.raidFor(npc)?.rooms?.values?.firstOrNull { it.owns(npc) } ?: return@onModifyNpcHit
                val attacker = if (hit.isFromPlayer) hit.sourceUid?.let { PlayerUid(it).resolve(players) } else null
                val info = TfaRoom.HitInfo(hit.damage, hit.isFromPlayer, hit.type, attacker)
                room.modifyHit(npc, info)
                hit.damage = info.damage
            }
        }
    }

    // ---------------------------------------------------------------- getting in

    /** The Chasm's cavity: a long crawl, and two ticks later the lobby. */
    private suspend fun ProtectedAccess.crawlIn() {
        anim("seq.human_longcrawl")
        player.soundSynthId(SYNTH_CRAWL, loops = 4, delay = 4)
        delay(2)
        telejump(TfaCoords.LOBBY_ARRIVAL, TeleportType.Exempt)
    }

    /** The lobby's Opening goes back to the Chasm. */
    private suspend fun ProtectedAccess.crawlOut() {
        anim("seq.human_longcrawl")
        delay(2)
        telejump(TfaCoords.CHASM_EXIT, TeleportType.Exempt)
    }

    /** The Archive Door: alone, a new party, or joining one. */
    private suspend fun ProtectedAccess.archiveDoor() {
        val choice = menu("Enter the Fractured Archive", "Go in alone.", "Start a party.", "Join a party.", "Never mind.")
        when (choice) {
            0 -> with(raids) { begin(party = false) }
            1 -> with(raids) { begin(party = true) }
            2 -> {
                val leader = stringDialog("Whose party do you want to join?").trim()
                if (leader.isNotEmpty()) with(raids) { join(leader) }
            }
            else -> return
        }
    }

    /** The Passageway out: back to the lobby, abandoning the raid. */
    private suspend fun ProtectedAccess.passageway() {
        val raid = raids.raidFor(player)
        if (raid != null && raid.rooms.values.any { it.isStarted && !it.isCompleted }) {
            val choice = menu("Leave while the challenge is under way?", "Yes, leave the raid.", "No.")
            if (choice != 0) return
        }
        with(raids) { leave() }
    }

    /** "Touch" on the Inert Guardian: the challenge, once agreed. */
    private suspend fun ProtectedAccess.touchGuardian() {
        val raid = raids.raidFor(player) ?: return
        val room = raid.rooms[GUARDIAN] as? GuardianRoom ?: return
        if (!room.isInert) return
        if (menu("Begin the challenge?", "Yes.", "No.") != 0) return
        raid.partySize = raids.members(raid).size
        room.touched()
    }

    /** The Guardian's room, built the first time the party gets in. */
    private fun guardianRoom(raid: TfaRaid): GuardianRoom = room(raid, GUARDIAN) as GuardianRoom

    /** A room of the raid, built the first time the party reaches it. */
    private fun room(raid: TfaRaid, key: String): TfaRoom =
        raid.rooms.getOrPut(key) {
            val room =
                when (key) {
                    GUARDIAN -> GuardianRoom(raid, deps)
                    "HUB" -> HubRoom(raid, deps)
                    "BORK" -> BorkRoom(raid, deps)
                    "DREADNOTH" -> DreadnothRoom(raid, deps)
                    else -> error("No room $key")
                }
            room
        }

    /** Moves [player] into [key]'s room, at its arrival or [tile] (real map). */
    private fun ProtectedAccess.moveTo(raid: TfaRaid, key: String, tile: CoordGrid? = null) {
        val prevKey = raid.roomKeyOf(player)
        if (prevKey != key) {
            raid.rooms[prevKey]?.onPlayerLeave(player)
        }
        val room = room(raid, key)
        if (room is HubRoom) room.refresh()
        val static = tile ?: room.arrival ?: return
        raid.setRoom(player, key)
        telejump(raid.toInstance(static), TeleportType.Exempt)
        room.onPlayerEnter(player)
    }

    /** A section door: the party's side for that section, then into its boss's room. */
    private suspend fun ProtectedAccess.takeDoor(loc: org.rsmod.game.loc.BoundLocInfo, quick: Boolean) {
        val raid = raids.raidFor(player) ?: return
        val (section, side) = TfaNexus.doorAt(raid.toStatic(loc.coords)) ?: return
        val bossKey = TfaNexus.SECTIONS.getValue(section).leadsTo(side)
        if (bossKey == null || section != raid.section + 1) {
            mes(NOT_OPEN)
            return
        }
        val taken = raid.path[section]
        if (taken != null && taken != side) {
            mes("Your party has already gone the other way.")
            return
        }
        if (!quick && menu("Enter this chamber?", "Yes.", "No.") != 0) return
        if (raid.path[section] == null) {
            raid.path[section] = side
            (raid.rooms[GUARDIAN] as? GuardianRoom)?.closeOtherSide(section, side)
            (raid.rooms["HUB"] as? HubRoom)?.closeOtherSide(section, side)
        }
        moveTo(raid, bossKey)
    }

    private fun ProtectedAccess.useTransporter() {
        val raid = raids.raidFor(player) ?: return
        val room = raid.rooms[raid.roomKeyOf(player)] ?: return
        val tile = room.transporter ?: return
        telejump(raid.toInstance(tile), TeleportType.Exempt)
        if (!room.isStarted && !room.isCompleted) room.start()
    }

    /** The Alliance Navigator: back to the Nexus, beside the door the party took. */
    private fun ProtectedAccess.followNavigator() {
        val raid = raids.raidFor(player) ?: return
        val room = raid.rooms[raid.roomKeyOf(player)] ?: return
        if (room.section == 0 || !room.isCompleted) return
        moveTo(raid, "HUB", TfaNexus.returnTile(room.section, raid.path[room.section] ?: "east"))
    }

    private fun Player.soundSynthId(id: Int, loops: Int, delay: Int) =
        client.write(net.rsprot.protocol.game.outgoing.sound.SynthSound(id, loops, delay))

    private fun npcType(name: String) =
        requireNotNull(ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC))) { "Missing npc type: $name" }

    private companion object {
        const val GUARDIAN = "GUARDIAN"
        const val SYNTH_CRAWL = 2454
        const val NOT_OPEN = "That way isn't open yet."

        /** Forms the room's NPCs take on (hits key on the type shown). */
        val HIT_ONLY_TYPES =
            listOf("npc.tfa_guardian_unshielded", "npc.tfa_guardian_dead", "npc.tfa_guardian_battery_destroyed")
    }
}
