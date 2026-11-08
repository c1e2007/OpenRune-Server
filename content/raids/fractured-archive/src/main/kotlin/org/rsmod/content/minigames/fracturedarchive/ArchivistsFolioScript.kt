package org.rsmod.content.minigames.fracturedarchive

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import org.rsmod.api.obj.charges.ObjChargeManager
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpHeld1
import org.rsmod.api.script.onPlayerQueueWithArgs
import org.rsmod.game.inv.Inventory
import org.rsmod.game.map.collision.isWalkBlocked
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap

/** "Read" on the Archivist's folio teleports to The Fractured Archive lobby for one charge. */
class ArchivistsFolioScript
@Inject
constructor(private val charges: ObjChargeManager, private val collision: CollisionFlagMap) :
    PluginScript() {
    override fun ScriptContext.startup() {
        onOpHeld1("obj.archivists_folio_empty") { mes(NO_CHARGES) }
        onOpHeld1("obj.archivists_folio") { read(it.inventory, it.slot) }
        onPlayerQueueWithArgs<Int>(TELEPORT_QUEUE) { arrive(CoordGrid(it.args)) }
    }

    private fun ProtectedAccess.read(inventory: Inventory, slot: Int) {
        val current = charges.getCharges(inventory[slot], FOLIO_CHARGES)
        if (current <= 0) {
            mes(NO_CHARGES)
            return
        }
        val destination = lobbyArrival()
        if (destination == null) {
            mes("The folio's pages flicker, but nothing happens.")
            return
        }

        if (current == 1) {
            charges.removeAllCharges(inventory, slot, FOLIO_CHARGES)
        } else {
            charges.addCharges(inventory, slot, -1, FOLIO_CHARGES, ChargeRecipes.folio.maxCharges)
        }
        val left = current - 1
        mes("Your folio has $left ${if (left == 1) "charge" else "charges"} left.")

        anim(RSCM.getReverseMapping(RSCMType.SEQ, 714))
        spotanim(RSCM.getReverseMapping(RSCMType.SPOTANIM, 111), height = 92)
        soundSynth("synth.teleport_all")
        clearQueue(TELEPORT_QUEUE)
        queue(TELEPORT_QUEUE, TELEPORT_DELAY, destination.packed)
    }

    private fun ProtectedAccess.arrive(destination: CoordGrid) {
        telejump(destination)
        anim(RSCM.getReverseMapping(RSCMType.SEQ, 715))
    }

    /** The open floor of the lobby, nudged to the nearest walkable tile. */
    private fun lobbyArrival(): CoordGrid? {
        for (radius in 0..LOBBY_SEARCH_RADIUS) {
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (max(abs(dx), abs(dz)) != radius) {
                        continue
                    }
                    val tile = LOBBY_CENTRE.translate(dx, dz)
                    if (!collision.isWalkBlocked(tile)) {
                        return tile
                    }
                }
            }
        }
        return null
    }

    private companion object {
        /** Between the lobby exit (4126, 5505) and the raid entry (4123, 5562), square 64_86. */
        val LOBBY_CENTRE = CoordGrid(4125, 5530, 0)
        const val LOBBY_SEARCH_RADIUS = 12

        const val TELEPORT_QUEUE = "queue.archivists_folio_teleport"
        const val TELEPORT_DELAY = 4

        const val NO_CHARGES = "The folio has no charges. Charge it with ascension shards."
    }
}
