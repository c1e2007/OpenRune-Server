package org.rsmod.content.raids.toa

import jakarta.inject.Inject
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpLoc1
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** The Necropolis entrance and the lobby exit. */
class ToaLobby @Inject constructor() : PluginScript() {
    override fun ScriptContext.startup() {
        // The overworld entrance is a multiloc; hook the parent and both of its visible states.
        for (entrance in OVERWORLD_ENTRANCES) {
            onOpLoc1(entrance) { enterLobby() }
        }
        onOpLoc1("loc.toa_lobby_exit") { leaveLobby() }
        // The lobby's raid entry is ToaScript's.
    }

    private suspend fun ProtectedAccess.enterLobby() {
        arriveDelay()
        telejump(ToaCoords.LOBBY_ENTRANCE, TeleportType.Exempt)
        mes("You descend into the Tombs of Amascut.")
    }

    private suspend fun ProtectedAccess.leaveLobby() {
        arriveDelay()
        telejump(ToaCoords.NECROPOLIS_EXIT, TeleportType.Exempt)
    }

    private companion object {
        val OVERWORLD_ENTRANCES =
            listOf("loc.toa_entrance", "loc.toa_entrance_open", "loc.toa_entrance_blocked")
    }
}
