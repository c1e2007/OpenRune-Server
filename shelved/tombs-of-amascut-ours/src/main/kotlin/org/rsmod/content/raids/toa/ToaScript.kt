package org.rsmod.content.raids.toa

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.script.onAiApPlayer2
import org.rsmod.api.script.onAiOpPlayer2
import org.rsmod.api.script.onModifyNpcHit
import org.rsmod.content.raids.toa.akkha.AkkhaRoom
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.entity.player.PlayerUid
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.statHeal
import org.rsmod.api.script.onCommand
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpc2
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Tombs of Amascut: the lobby's way in, the Nexus' path doors, and the locs every room shares
 * (barriers onto the challenge floor, entries on to the next room, exits, teleport crystals and
 * Osmumten's way back to the Nexus); safe deaths with team lives.
 *
 * Ported from RSPSApp/tsps (BSD-2-Clause) `Raid.TombsOfAmascut.js`, `Nexus.TombsOfAmascut.js`,
 * `Lobby.TombsOfAmascut.js` and `RaidState.TombsOfAmascut.js`. Rooms whose mechanics aren't ported
 * yet are plain [ToaDefRoom]s; `::toaskip` completes the current one so the raid can be walked.
 */
internal class ToaScript
@Inject
constructor(
    private val raids: ToaRaids,
    private val deps: ToaDeps,
    private val players: PlayerList,
) : PluginScript() {
    override fun ScriptContext.startup() {
        raids.onCreated = { raid ->
            raid.partySize = 1
            buildRoom(raid, "MAIN_HALL")
        }
        raids.onTick = { raid -> tickRaid(raid) }

        // Rooms drive their NPCs' attacks and decide their deaths.
        for (name in SCRIPTED_NPCS) {
            val type = npcType(name) ?: continue
            onAiOpPlayer2(type) { npc.noneMode() }
            onAiApPlayer2(type) { npc.noneMode() }
            onModifyNpcHit(type) {
                val raid = raids.raidFor(npc) ?: return@onModifyNpcHit
                val room = raid.rooms.values.firstOrNull { it.owns(npc) } ?: return@onModifyNpcHit
                val attacker = if (hit.isFromPlayer) hit.sourceUid?.let { PlayerUid(it).resolve(players) } else null
                val info = ToaRoom.HitInfo(hit.damage, hit.isFromPlayer, hit.type, attacker)
                room.modifyHit(npc, info)
                hit.damage = info.damage
                // Points for damage dealt to raid NPCs (Wiki: one a hitpoint).
                if (attacker != null && info.damage > 0) raid.addPoints(attacker, minOf(info.damage, npc.hitpoints))
            }
        }

        onOpLoc1("loc.toa_lobby_raid_entry") { lobbyEntry() }
        for (path in ToaRooms.PATHS) {
            for (door in listOf(path.door, path.unselected)) {
                onOpLoc1(door) { choosePath(path, quick = false) }
                onOpLoc2(door) { choosePath(path, quick = true) }
            }
            onOpLoc1(path.closed) { mes("You have already completed this path.") }
        }
        onOpLoc1(ToaRooms.WARDENS_DOOR) { mes("The way is sealed. You must walk all four paths first.") }
        onOpLoc1(ToaRooms.WARDENS_DOOR_OPEN) { enterWardens(quick = false) }
        onOpLoc2(ToaRooms.WARDENS_DOOR_OPEN) { enterWardens(quick = true) }

        onOpLoc1(BARRIER) { passBarrier(it.loc.coords, quick = false) }
        onOpLoc2(BARRIER) { passBarrier(it.loc.coords, quick = true) }
        for (entry in ENTRIES) {
            onOpLoc1(entry) { advance(quick = false) }
            onOpLoc2(entry) { advance(quick = true) }
        }
        for (exit in EXITS) onOpLoc1(exit) { abandon() }
        for (crystal in CRYSTALS) {
            onOpLoc1(crystal) { useTeleportCrystal(quick = false) }
            onOpLoc2(crystal) { useTeleportCrystal(quick = true) }
        }
        // Testing, until every room's mechanics are ported: complete the room you're in.
        onCommand("toadebug") {
            desc = "Show your Tombs of Amascut raid state"
            cheat {
                val raid = raids.raidFor(player)
                if (raid == null) {
                    player.mes("ToA: not in a raid (instance session: ${raids.sessionFor(player) != null}).")
                    return@cheat
                }
                val static = raid.toStatic(player.coords)
                player.mes("ToA: you ${player.coords} = static $static, square room ${ToaLayout.roomAt(static)?.key}.")
                player.mes("ToA: party room ${raid.roomKey}, your room ${raid.roomKeyOf(player)}, built ${raid.rooms.keys}.")
                val room = raid.roomFor(player)
                if (room != null) player.mes("ToA: ${room.key} stage ${room.stage}, destroyed ${room.destroyed}.")
                (room as? AkkhaRoom)?.let {
                    val akkha = runCatching { it.akkha }.getOrNull()
                    player.mes("ToA: Akkha ${akkha?.coords} (static ${akkha?.let { a -> raid.toStatic(a.coords) }}), alive ${akkha?.isSlotAssigned}.")
                }
            }
        }
        onCommand("toaskip") {
            desc = "Complete the Tombs of Amascut room you're in"
            cheat {
                val raid = raids.raidFor(player) ?: return@cheat
                val room = raid.roomFor(player) ?: return@cheat
                if (!room.isStarted) room.start()
                room.complete()
            }
        }
        for (osmumten in OSMUMTENS) {
            onOpNpc1(osmumten) { returnToNexus() }
            onOpNpc2(osmumten) { returnToNexus() }
        }
    }

    // ---------------------------------------------------------------- rooms

    /** Builds [key]'s room, tearing down the one the party leaves. */
    private fun buildRoom(raid: ToaRaid, key: String): ToaRoom {
        val previous = raid.room
        val room = createRoom(raid, key)
        raid.rooms[key]?.destroy()
        raid.rooms[key] = room
        raid.roomKey = key
        if (previous != null && previous !== room) {
            previous.destroy()
            if (previous.key != key) raid.rooms.remove(previous.key)
        }
        room.build()
        return room
    }

    /** The room for [key]: its ported class, or a plain room until its mechanics are ported. */
    private fun createRoom(raid: ToaRaid, key: String): ToaRoom =
        when (key) {
            "MAIN_HALL" -> NexusRoom(raid, deps)
            "HET_BOSS" -> AkkhaRoom(raid, deps)
            else -> ToaDefRoom(raid, deps, ToaRooms.ROOMS.getValue(key))
        }

    /**
     * Moves [player] into [key]'s room, building it first if the party isn't there yet. The leader
     * decides where the party goes; others may only follow.
     */
    private fun ProtectedAccess.enterRoom(raid: ToaRaid, key: String, leaderOnly: Boolean = true, destination: CoordGrid? = null): Boolean {
        val current = raid.rooms[key]
        if (raid.roomKey != key || current == null || current.destroyed) {
            if (leaderOnly && !raid.isLeader(player)) {
                mes("Your leader, ${raid.leaderName}, must enter first.")
                return false
            }
            buildRoom(raid, key)
        }
        if (raid.startCycle == 0 && key != "MAIN_HALL") {
            raid.startCycle = deps.mapClock.cycle
            raid.partySize = raids.members(raid).size
            if (raid.timeLimitMinutes != -1) {
                broadcast(raid, "Overall time to beat: <col=ef1020>${raid.timeLimitMinutes}:00</col>. The timer has started!")
            }
        }
        raid.member(player).roomKey = key
        val room = raid.rooms.getValue(key) as ToaDefRoom
        val target = destination ?: room.arrivalTile(deps.random.of(0, 8))
        telejump(raid.toInstance(target), TeleportType.Exempt)
        room.onArrive(player)
        return true
    }

    /** The room [player] stands in, by position: their room key may be stale after a relog. */
    private fun ProtectedAccess.roomHere(raid: ToaRaid): ToaDefRoom? {
        val here = ToaLayout.roomAt(raid.toStatic(player.coords))?.key
        val key = here ?: raid.roomKeyOf(player)
        val room = key?.let { raid.rooms[it] } as? ToaDefRoom
        if (room != null && !room.destroyed) {
            raid.member(player).roomKey = room.key
            return room
        }
        return null
    }

    private fun broadcast(raid: ToaRaid, message: String, except: Player? = null) {
        for (member in raids.members(raid)) if (member != except) member.mes(message)
    }

    /** Some of the party aren't in the room the party is in. */
    private fun stragglers(raid: ToaRaid): List<Player> = raids.members(raid).filter { raid.member(it).roomKey != raid.roomKey }

    /** "Some of your party don't seem to have arrived yet." Returns false when the player waits. */
    private suspend fun ProtectedAccess.abandonStragglers(raid: ToaRaid, action: String): Boolean {
        val left = stragglers(raid)
        if (left.isEmpty()) return true
        mes("Some of your party don't seem to have arrived yet. If you proceed, they will be abandoned.")
        if (menu("$action?", "No, wait for any stragglers.", "Yes, abandon any stragglers.") != 1) return false
        for (straggler in left) {
            straggler.mes("Your party moved on without you.")
            raids.kick(straggler)
        }
        return true
    }

    // ---------------------------------------------------------------- the lobby

    /** The lobby's raid entrance: straight into a solo raid (no parties). */
    private suspend fun ProtectedAccess.lobbyEntry() {
        val raid = with(raids) { begin(party = false, settings = InvocationSettings()) } ?: return
        raid.member(player).roomKey = "MAIN_HALL"
        mes("You enter the Tombs of Amascut (${raid.settings.modeName} Mode)...")
        if (raid.timeLimitMinutes != -1) {
            mes("Overall time to beat: <col=ef1020>${raid.timeLimitMinutes}:00</col>. The timer starts upon choosing your first path.")
        }
        if (!raid.isLeader(player)) {
            raid.leader.mes("${player.displayName.ifBlank { player.username }} has joined your raid.")
        }
    }

    // ---------------------------------------------------------------- the Nexus

    /** A path door: the leader picks the party's path, the rest follow it. */
    private suspend fun ProtectedAccess.choosePath(path: ToaPathDef, quick: Boolean) {
        val raid = raids.raidFor(player) ?: return
        val nexus = raid.rooms["MAIN_HALL"] as? NexusRoom ?: return
        if (path.key in raid.pathsCompleted) {
            mes("You have already completed this path.")
            return
        }
        val started = nexus.startedPath
        if (started != null) {
            if (started != path.key) {
                mes("You can't proceed as a different path has already been selected.")
                return
            }
            enterRoom(raid, path.first)
            return
        }
        if (!raid.isLeader(player)) {
            mes("Your leader, ${raid.leaderName}, must enter first.")
            return
        }
        if (!abandonStragglers(raid, "Do you wish to walk the Path of ${path.name}")) return
        if (!quick && menu("Do you wish to walk the Path of ${path.name}?", "Yes.", "No.") != 0) return
        nexus.selectPath(path.key)
        val boss = ToaRooms.ROOMS.getValue(path.first)
        // Solo, no puzzles: straight onto the boss's floor with the fight begun.
        if (enterRoom(raid, path.first, destination = boss.challenge)) {
            raid.rooms[path.first]?.let { if (!it.isStarted && !it.isCompleted) it.start() }
        }
    }

    private suspend fun ProtectedAccess.enterWardens(quick: Boolean) {
        val raid = raids.raidFor(player) ?: return
        if (raid.pathsCompleted.size < ToaRooms.PATHS.size) {
            mes("The way is sealed. You must walk all four paths first.")
            return
        }
        if (raid.isLeader(player)) {
            if (!abandonStragglers(raid, "Do you wish to proceed to the lower level")) return
            if (!quick && menu("Do you wish to proceed to the lower level?", "Yes.", "No.") != 0) return
        }
        if (enterRoom(raid, "WARDENS_P1") && raid.isLeader(player)) {
            broadcast(raid, "${player.displayName.ifBlank { player.username }} has proceeded to the lower level. Join them...", player)
        }
    }

    // ---------------------------------------------------------------- shared locs

    /** The barrier onto a room's challenge floor: begins the challenge and lets players through. */
    private suspend fun ProtectedAccess.passBarrier(barrier: CoordGrid, quick: Boolean) {
        val raid = raids.raidFor(player) ?: return
        val room = raid.roomFor(player) as? ToaDefRoom ?: return
        if (raid.member(player).ghost) {
            mes("A mysterious force prevents you from doing that.")
            return
        }
        if (room.isCompleted) {
            walkThrough(barrier)
            return
        }
        val inside = room.inChallenge(player)
        if (inside && room.isStarted) {
            mes("You can't leave until the challenge is over.")
            return
        }
        if (inside) {
            walkThrough(barrier)
            return
        }
        if (!room.isStarted) {
            if (stragglers(raid).isNotEmpty()) {
                if (!abandonStragglers(raid, "Begin the challenge")) return
            } else if (!quick && menu("Begin the challenge?", "Yes.", "No.") != 0) {
                return
            }
            if (!room.isStarted) room.start()
        }
        walkThrough(barrier)
    }

    /** Crosses a barrier two tiles to the far side. */
    private fun ProtectedAccess.walkThrough(barrier: CoordGrid) {
        val dx = if (barrier.x < player.coords.x) -2 else 2
        telejump(player.coords.translate(dx, 0), TeleportType.Exempt)
    }

    /** The Wardens' first phase into the next. */
    private suspend fun ProtectedAccess.advance(quick: Boolean) {
        val raid = raids.raidFor(player) ?: return
        val room = raid.roomFor(player) as? ToaDefRoom ?: return
        val next = room.def.next ?: return
        if (room.def.bounds != null && !room.isCompleted && room.key != "WARDENS_P1") {
            mes("You can't proceed until the challenge is complete.")
            return
        }
        if (!quick && menu("Are you ready to proceed?", "Yes.", "No.") != 0) return
        val before = raid.roomKey
        if (!enterRoom(raid, next, leaderOnly = false)) return
        if (raid.roomKey != before) {
            broadcast(raid, "${player.displayName.ifBlank { player.username }} has proceeded to the next challenge. Join them...", player)
        }
    }

    /** The boss rooms' teleport crystal: straight onto the arena floor, starting the fight. */
    private suspend fun ProtectedAccess.useTeleportCrystal(quick: Boolean) {
        val raid = raids.raidFor(player)
        if (raid == null) {
            mes("The crystal is dormant: you aren't part of a raid. (Leave and re-enter from the lobby.)")
            return
        }
        val room = roomHere(raid)
        if (room == null) {
            mes("The crystal is dormant: this room hasn't been prepared. (Try ::toadebug)")
            return
        }
        val challenge = room.def.challenge ?: return
        if (raid.member(player).ghost) {
            mes("A mysterious force prevents you from doing that.")
            return
        }
        if (room.def.next == "REWARD" && room.isCompleted) {
            advance(quick = true)
            return
        }
        if (!room.def.wardens && !room.isStarted && !room.isCompleted) {
            if (stragglers(raid).isNotEmpty()) {
                if (!abandonStragglers(raid, "Begin the challenge")) return
            } else if (!quick && menu("Begin the challenge?", "Yes.", "No.") != 0) {
                return
            }
            room.start()
        }
        player.soundSynthId(SYNTH_TELEPORT)
        player.spotanim("spotanim.abyssal_demon_teleport")
        telejump(raid.toInstance(challenge), TeleportType.Exempt)
    }

    /** Osmumten, once a boss falls: back to the Nexus. */
    private fun ProtectedAccess.returnToNexus() {
        val raid = raids.raidFor(player) ?: return
        if (raid.roomFor(player)?.let { (it as? ToaDefRoom)?.def?.wardens } == true) return
        val back = raid.pathsCompleted.lastOrNull()?.let { ToaRooms.PATH_BY_KEY[it] }
        val destination = back?.let { it.back.translate(deps.random.of(0, it.spread), 0) }
        val before = raid.roomKey
        enterRoom(raid, "MAIN_HALL", leaderOnly = false, destination = destination)
        if (raid.roomKey != before) {
            broadcast(raid, "${player.displayName.ifBlank { player.username }} has returned to the Nexus. Join them...", player)
        }
    }

    /** The exits: abandoning the raid. */
    private suspend fun ProtectedAccess.abandon() {
        val raid = raids.raidFor(player) ?: return
        if (raid.member(player).ghost) {
            mes("A mysterious force prevents you from doing that.")
            return
        }
        mes("You are about to abandon the raid. If you do this, you will not be able to return to your current run.")
        if (menu("Abandon the raid?", "Yes, abandon the raid.", "No, I want to stay.") != 0) return
        mes("You abandon the raid and leave the Tombs of Amascut.")
        raid.forget(player)
        if (raid.isLeader(player)) raids.members(raid).firstOrNull { it != player }?.let {
            raid.leader = it
            it.mes("You have been promoted to the raid party leader.")
        }
        with(raids) { leave() }
    }

    // ---------------------------------------------------------------- the tick and team wipes

    private fun tickRaid(raid: ToaRaid) {
        for (room in raid.rooms.values.toList()) {
            if (room.destroyed) continue
            room.tick()
            room.updateBossHud()
        }
        val room = raid.room as? ToaDefRoom ?: return
        if (room.isStarted) checkTeamWipe(raid, room)
    }

    /**
     * Everyone in the fight is down (dead or a ghost): spend a team life (reset the room) or fail
     * the raid. The dead come back as the room resets.
     */
    private fun checkTeamWipe(raid: ToaRaid, room: ToaDefRoom) {
        val inRoom = room.roomPlayers()
        if (inRoom.isEmpty()) return
        val standing = inRoom.any { it.hitpoints > 0 && !raid.member(it).ghost }
        if (standing) return
        raid.teamDeaths++
        val retry = raid.permittedTeamDeaths == -1 || raid.teamDeaths < raid.permittedTeamDeaths
        for (player in inRoom) {
            revive(raid, player)
            if (retry) {
                val left = if (raid.permittedTeamDeaths == -1) "You may try again..." else "You have <col=ff0000>${raid.permittedTeamDeaths - raid.teamDeaths}</col> attempts remaining..."
                player.mes("Your party failed to complete the challenge. $left")
            }
        }
        room.reset()
        if (!retry) {
            for (player in raids.members(raid)) {
                player.mes("You failed to survive the Tombs of Amascut.")
                raids.kick(player)
            }
        }
    }

    private fun revive(raid: ToaRaid, player: Player) {
        raid.member(player).ghost = false
        player.statHeal("stat.hitpoints", 255, 100)
    }

    private fun Player.soundSynthId(id: Int) = client.write(net.rsprot.protocol.game.outgoing.sound.SynthSound(id, 1, 0))

    private fun npcType(name: String) = ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC))

    private companion object {
        /** Every NPC a ported room scripts (their forms included: hits key on the type shown). */
        val SCRIPTED_NPCS: List<String> = AkkhaRoom.NPC_TYPES

        const val BARRIER = "loc.toa_path_barrier"
        const val SYNTH_TELEPORT = 198

        val ENTRIES =
            listOf("loc.toa_door_continue", "loc.toa_scabaras_continue", "loc.toa_path_crondis_continue", "loc.toa_path_apmeken_continue")
        val EXITS =
            listOf(
                "loc.toa_door_exit", "loc.toa_door_exit_wardens", "loc.toa_entrance_kephri_main", "loc.toa_crondis_exit",
                "loc.toa_zebak_exit", "loc.toa_entrance_baba02", "loc.toa_entrance_akkha01",
            )
        val CRYSTALS = listOf("loc.kephri_teleport", "loc.zebak_teleport", "loc.wardens_teleport", "loc.baba_teleport", "loc.akkha_teleport")
        val OSMUMTENS =
            listOf("npc.toa_osmumten_akkha", "npc.toa_osmumten_baba", "npc.toa_osmumten_kephri", "npc.toa_osmumten_zebak", "npc.toa_osmumten_vis")
    }
}
