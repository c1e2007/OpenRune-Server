package org.rsmod.api.script

import org.rsmod.api.player.events.interact.LocEvents
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.map.CoordGrid

/**
 * Lets more than one plugin answer op1 on the same loc type, which the event bus allows only
 * once. The loc's owner registers the handler and calls [dispatch] first; other plugins [claim]
 * the copies of the loc that stand where they say (by its coords).
 */
public object SharedLocOp1 {
    private class Claim(
        val loc: String,
        val where: (CoordGrid) -> Boolean,
        val action: suspend ProtectedAccess.(LocEvents.Op1) -> Unit,
    )

    private val claims = ArrayList<Claim>()

    public fun claim(
        loc: String,
        where: (CoordGrid) -> Boolean,
        action: suspend ProtectedAccess.(LocEvents.Op1) -> Unit,
    ) {
        claims += Claim(loc, where, action)
    }

    /** Runs the claim for this copy of [loc], if any; true when one handled it. */
    public suspend fun ProtectedAccess.dispatch(loc: String, event: LocEvents.Op1): Boolean {
        val claim = claims.firstOrNull { it.loc == loc && it.where(event.loc.coords) } ?: return false
        claim.action(this, event)
        return true
    }
}
