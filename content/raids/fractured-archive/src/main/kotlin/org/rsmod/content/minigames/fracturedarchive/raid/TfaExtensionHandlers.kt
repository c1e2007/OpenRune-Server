package org.rsmod.content.minigames.fracturedarchive.raid

import java.util.Collections
import java.util.WeakHashMap
import org.rsmod.api.bosses.runtime.BossExtensionRegistry
import org.rsmod.api.player.output.CamShakeAxis
import org.rsmod.api.player.output.Camera
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import dev.openrune.types.MoveRestrict
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

/**
 * Parameters for the "tfa.exact_move" boss extension handler.
 */
data class TfaExactMoveData(
    val dest: CoordGrid? = null,
    val startDelay: Int = 0,
    val endDelay: Int,
    val dir: Int = 0,
    val onPlayer: Boolean = false,
)

/**
 * Actions for the "tfa.camera_control" boss extension handler.
 */
sealed class TfaCameraAction {
    data class MoveTo(val dest: CoordGrid, val height: Int, val rate: Int, val rate2: Int) : TfaCameraAction()
    data class LookAt(val dest: CoordGrid, val height: Int, val rate: Int, val rate2: Int) : TfaCameraAction()
    data class Shake(val axis: CamShakeAxis, val random: Int, val amplitude: Int, val rate: Int) : TfaCameraAction()
    data object Reset : TfaCameraAction()
}

/**
 * Tracks and restores camera state for players subjected to camera adjustments in TFA encounters.
 */
object TfaCameraHandler {
    private val modifiedPlayers = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Player, Boolean>()))
    private val flaggedLogins = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun track(player: Player) {
        modifiedPlayers.add(player)
        if (player.username.isNotBlank()) {
            flaggedLogins.add(player.username)
        }
    }

    fun restore(player: Player) {
        if (player.isSlotAssigned) {
            Camera.camReset(player)
            Camera.camUnlock(player, false)
        }
        modifiedPlayers.remove(player)
        if (player.username.isNotBlank()) {
            flaggedLogins.remove(player.username)
        }
    }

    fun restoreAll() {
        for (player in modifiedPlayers.toList()) {
            restore(player)
        }
    }

    fun onLogin(player: Player) {
        if (player.username.isNotBlank() && flaggedLogins.remove(player.username)) {
            Camera.camReset(player)
            Camera.camUnlock(player, false)
        }
    }
}

/**
 * Registers TFA extension handlers for capabilities the BossSpec DSL doesn't express natively:
 * - "tfa.walk_through_entities": entity pass-through flag.
 * - "tfa.exact_move": server-authoritative exactMove with cancellation on interrupt/teleport/teardown.
 * - "tfa.camera_control": camera position and shake control with deterministic restore on exit/disconnect/teardown.
 */
internal object TfaExtensionHandlers {
    const val WALK_THROUGH_ENTITIES = "tfa.walk_through_entities"
    const val EXACT_MOVE = "tfa.exact_move"
    const val CAMERA_CONTROL = "tfa.camera_control"

    fun registerAll(registry: BossExtensionRegistry, collision: CollisionFlagMap) {
        // (1) Walk-through-entities
        // Scope: Strictly per-encounter NPC instance (`ctx.npc`). Never modifies global collision flags or maps.
        // Restore path: Restored to `MoveRestrict.Normal` when called with false, on room reset, or on room deactivation.
        // Failure mode: If room deactivates or resets mid-walk, `reset()`/`deactivate()` resets `moveRestrict` or despawns the NPC.
        registry.register(WALK_THROUGH_ENTITIES) { ctx ->
            val enabled = (ctx.params as? Boolean) ?: true
            ctx.npc.moveRestrict = if (enabled) MoveRestrict.PassThru else MoveRestrict.Normal
        }

        // (2) Server-authoritative exactMove
        // Scope: Per-entity move within the encounter.
        // Restore path: Clears `pendingExactMove` on arrival, interrupt, teleport, or room deactivation.
        // Failure mode: If the room deactivates, or if the entity teleports or is interrupted, `pendingExactMove` is voided (`null`).
        registry.register(EXACT_MOVE) { ctx ->
            val data = ctx.params as? TfaExactMoveData
            val dest = data?.dest ?: ctx.tile ?: return@register
            val startDelay = data?.startDelay ?: 0
            val endDelay = data?.endDelay ?: 60
            val dir = data?.dir ?: 0
            val entity: PathingEntity = if (data?.onPlayer == true) ctx.target else ctx.npc
            val start = entity.coords
            PathingEntityCommon.exactMove(
                entity = entity,
                start = start,
                end = dest,
                delay1 = startDelay,
                delay2 = endDelay,
                dir = dir,
                collision = collision,
            )
        }

        // (3) Camera position control
        // Scope: Per-player in the encounter room.
        // Restore path: Restored via `Camera.camReset(player)` and `Camera.camUnlock(player, false)` on room exit (`onPlayerLeave`),
        //               player disconnect (`onPlayerLogout`), and room wipe / teardown (`TfaCameraHandler.restoreAll()`).
        // Failure mode: If player drops connection, `onPlayerLogout` restores camera state; if room terminates abruptly,
        //               `TfaCameraHandler.restoreAll()` ensures no camera lock leaks.
        registry.register(CAMERA_CONTROL) { ctx ->
            val action = ctx.params as? TfaCameraAction ?: return@register
            val player = ctx.target
            when (action) {
                is TfaCameraAction.MoveTo -> {
                    TfaCameraHandler.track(player)
                    Camera.camMoveTo(player, action.dest, action.height, action.rate, action.rate2)
                }
                is TfaCameraAction.LookAt -> {
                    TfaCameraHandler.track(player)
                    Camera.camLookAt(player, action.dest, action.height, action.rate, action.rate2)
                }
                is TfaCameraAction.Shake -> {
                    TfaCameraHandler.track(player)
                    Camera.camShake(player, action.axis, action.random, action.amplitude, action.rate)
                }
                is TfaCameraAction.Reset -> {
                    TfaCameraHandler.restore(player)
                }
            }
        }
    }
}
