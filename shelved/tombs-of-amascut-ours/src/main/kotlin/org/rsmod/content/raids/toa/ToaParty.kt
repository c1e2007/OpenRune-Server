package org.rsmod.content.raids.toa

import org.rsmod.api.player.output.mes
import org.rsmod.game.entity.Player
import java.util.Collections
import java.util.WeakHashMap

/**
 * Ported from RSPSApp/tsps (BSD-2-Clause), built from rsprox captures of live.
 *
 * Lobby parties: formed at the grouping obelisk in the Jaltevas pyramid lobby.
 * Joined by applying and being accepted. The leader's invocation settings are the party's.
 */
internal class ToaLobbyParty(leader: Player) {
    val players = ArrayList<Player>()
    val applicants = ArrayList<Player>()
    val blocked = ArrayList<Player>()
    val settings = InvocationSettings()
    var raid: ToaRaid? = null

    init {
        addPlayer(leader)
    }

    val leader: Player?
        get() = players.firstOrNull()

    val leaderName: String
        get() = leader?.displayName?.ifBlank { leader?.username } ?: ""

    fun isLeader(player: Player): Boolean = leader == player

    fun insideRaid(): Boolean = raid != null

    fun addPlayer(player: Player) {
        if (player !in players) {
            players.add(player)
            partyOf[player] = this
            broadcastMembers()
        }
    }

    fun removePlayer(player: Player) {
        players.remove(player)
        if (partyOf[player] == this) partyOf.remove(player)
        broadcastMembers()
    }

    fun apply(player: Player): Boolean {
        if (insideRaid() || player in applicants || player in players || player in blocked || applicants.size >= MAX_PARTY_SIZE) {
            return false
        }
        applicants.add(player)
        appliedPartyOf[player] = this
        leader?.mes("${player.displayName} has applied to join your party.")
        return true
    }

    fun withdraw(player: Player): Boolean {
        if (player !in applicants) return false
        applicants.remove(player)
        if (appliedPartyOf[player] == this) appliedPartyOf.remove(player)
        return true
    }

    fun answer(applicant: Player, accept: Boolean): Boolean {
        if (applicant !in applicants) return false
        applicants.remove(applicant)
        if (appliedPartyOf[applicant] == this) appliedPartyOf.remove(applicant)
        if (accept) {
            if (players.size < MAX_PARTY_SIZE) {
                addPlayer(applicant)
                applicant.mes("You have joined $leaderName's party.")
                return true
            } else {
                applicant.mes("The party is full.")
                return false
            }
        } else {
            blocked.add(applicant)
            applicant.mes("$leaderName declined your request to join the party.")
            return false
        }
    }

    fun disband() {
        for (p in players.toList()) {
            removePlayer(p)
            p.mes("The party was disbanded.")
        }
        for (a in applicants.toList()) {
            appliedPartyOf.remove(a)
        }
        lobbyParties.remove(this)
    }

    fun broadcastMembers() {
        val list = players.map { it.displayName }
        for (member in players) {
            // Can update client overlay / member lists
        }
    }

    companion object {
        const val MAX_PARTY_SIZE = 8
        private val partyOf = WeakHashMap<Player, ToaLobbyParty>()
        private val appliedPartyOf = WeakHashMap<Player, ToaLobbyParty>()
        val lobbyParties = Collections.synchronizedList(ArrayList<ToaLobbyParty>())

        fun partyFor(player: Player): ToaLobbyParty? = partyOf[player]
        fun appliedFor(player: Player): ToaLobbyParty? = appliedPartyOf[player]
    }
}
