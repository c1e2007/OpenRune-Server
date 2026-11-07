package org.rsmod.content.other.ahk

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import dev.openrune.types.aconverted.interf.IfButtonOp
import java.util.WeakHashMap
import org.rsmod.api.attr.AttributeKey
import org.rsmod.api.player.output.runClientScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.worn.HeldEquipOp
import org.rsmod.api.script.onIfModalButton
import org.rsmod.api.script.onIfOverlayButton
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.api.script.advanced.onWearposChange
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * AGS (auto gear swap), built into the game: up to eight saved swaps, each a set of gear (up to 12
 * pieces) and a swap item. Wielding or wearing a swap's item from the inventory equips every other
 * piece of that swap you are carrying, in the same tick.
 *
 * The AGS button on the equipment tab (where the price checker was) opens the editor (pack
 * interface `ahk`): your swaps on the left, your inventory in the middle (click an item to put it
 * in the selected swap or take it out; "Set as swap item" makes it the swap's item), the selected
 * swap on the right. Swaps are saved on the character (the persistent `ags_swaps` attribute).
 */
class AhkScript
@Inject
constructor(private val launcher: ProtectedAccessLauncher, private val equipOp: HeldEquipOp) : PluginScript() {
    private class Swap(var name: String, var trigger: Int = 0, val objs: MutableList<Int> = ArrayList())

    private val selected = WeakHashMap<Player, Int>()

    /** Players whose swap is being put on, so the pieces going on don't set off other swaps. */
    private val swapping = HashSet<Player>()

    override fun ScriptContext.startup() {
        onPlayerLogin { launcher.launch(player) { setUpForLogin() } }
        onWearposChange { swapFor(player, objType.id) }

        onIfOverlayButton("component.wornitems:pricechecker") { launcher.launch(player) { open() } }
        onIfModalButton("component.ahk:presets") { select(it.comsub / 4) }
        onIfModalButton("component.ahk:invgrid") { if (it.op == IfButtonOp.Op2) setTrigger(it.comsub / 2) else toggleFromInv(it.comsub / 2) }
        onIfModalButton("component.ahk:geargrid") { removeGear(it.comsub / 2) }
        onIfModalButton("component.ahk:trigger") { clearTrigger() }
        onIfModalButton("component.ahk:rename") { rename() }
        onIfModalButton("component.ahk:equipnow") { equipNow() }
        onIfModalButton("component.ahk:addworn") { addWorn() }
        onIfModalButton("component.ahk:clearswap") { clearSwap() }
    }

    private suspend fun ProtectedAccess.setUpForLogin() {
        // the equipment tab is opened on the login tick; wait for it
        delay(1)
        player.runClientScript(script("ahk_button"))
    }

    // ------------------------------------------------------------------------------- the swap

    /** A piece just went on: if it's a swap's item, the rest of that swap follows. */
    private fun swapFor(player: Player, obj: Int) {
        if (player in swapping) return
        if (player.worn.objs.none { it?.id == obj }) return
        val swap = player.swaps().firstOrNull { it.trigger == obj && it.objs.isNotEmpty() } ?: return
        swapping += player
        try {
            equipAll(player, swap)
        } finally {
            swapping -= player
        }
    }

    /** Equips every piece of [swap] that's in the inventory; returns the names of the missing ones. */
    private fun equipAll(player: Player, swap: Swap): List<String> {
        val missing = ArrayList<String>()
        for (obj in swap.objs) {
            if (player.worn.objs.any { it?.id == obj }) continue
            val slot = player.inv.objs.indexOfFirst { it?.id == obj }
            if (slot == -1) {
                missing += nameOf(obj)
                continue
            }
            equipOp.equip(player, slot, player.inv)
        }
        return missing
    }

    // ------------------------------------------------------------------------------- the editor

    private fun ProtectedAccess.open() {
        ifOpenMainModal(INTERFACE)
        ifSetEvents("component.ahk:presets", 0 until MAX_SWAPS * 4, IfEvent.Op1)
        ifSetEvents("component.ahk:invgrid", 0..55, IfEvent.Op1, IfEvent.Op2)
        ifSetEvents("component.ahk:geargrid", 0 until MAX_GEAR * 2, IfEvent.Op1)
        invTransmit(inv)
        redraw(if (swapOf().objs.isEmpty()) HELP else "")
    }

    private fun ProtectedAccess.redraw(status: String) {
        val swaps = player.swaps()
        val current = selected[player] ?: 0
        for ((i, swap) in swaps.withIndex()) {
            player.runClientScript(script("ahk_preset"), i, if (i == current) 1 else 0, swap.name, summary(swap))
        }
        val swap = swaps[current]
        val triggerText = if (swap.trigger != 0) nameOf(swap.trigger) else "No swap item yet"
        player.runClientScript(script("ahk_panel"), swap.name, if (swap.trigger != 0) swap.trigger else -1, triggerText, status)
        player.runClientScript(script("ahk_gear"), *Array(MAX_GEAR) { swap.objs.getOrElse(it) { -1 } })
    }

    private fun ProtectedAccess.swapOf(): Swap = player.swaps()[selected[player] ?: 0]

    private fun ProtectedAccess.select(index: Int) {
        if (index !in 0 until MAX_SWAPS) return
        selected[player] = index
        redraw("")
    }

    private fun ProtectedAccess.toggleFromInv(slot: Int) {
        val obj = inv[slot] ?: return
        val item = ServerCacheManager.getItem(obj.id) ?: return
        val swaps = player.swaps()
        val swap = swaps[selected[player] ?: 0]
        val status =
            when {
                swap.objs.remove(obj.id) -> {
                    if (swap.trigger == obj.id) swap.trigger = 0
                    "Took ${item.name} out of ${swap.name}."
                }
                item.wearpos1 < 0 -> "${item.name} can't be worn."
                swap.objs.size >= MAX_GEAR -> "${swap.name} is full ($MAX_GEAR pieces)."
                else -> {
                    swap.objs += obj.id
                    "Put ${item.name} in ${swap.name}."
                }
            }
        player.save(swaps)
        redraw(status)
    }

    /** "Set as swap item": wearing it puts the whole swap on. It joins the swap's gear too. */
    private fun ProtectedAccess.setTrigger(slot: Int) {
        val obj = inv[slot] ?: return
        val item = ServerCacheManager.getItem(obj.id) ?: return
        if (item.wearpos1 < 0) {
            redraw("${item.name} can't be worn, so it can't be a swap item.")
            return
        }
        val swaps = player.swaps()
        val swap = swaps[selected[player] ?: 0]
        // one swap per item
        swaps.filter { it !== swap && it.trigger == obj.id }.forEach { it.trigger = 0 }
        swap.trigger = obj.id
        if (obj.id !in swap.objs && swap.objs.size < MAX_GEAR) swap.objs += obj.id
        player.save(swaps)
        redraw("Wear ${item.name} to put on ${swap.name}.")
    }

    private fun ProtectedAccess.clearTrigger() {
        val swaps = player.swaps()
        val swap = swaps[selected[player] ?: 0]
        if (swap.trigger == 0) return
        swap.trigger = 0
        player.save(swaps)
        redraw("${swap.name} has no swap item now.")
    }

    private fun ProtectedAccess.removeGear(index: Int) {
        val swaps = player.swaps()
        val swap = swaps[selected[player] ?: 0]
        val obj = swap.objs.getOrNull(index) ?: return
        swap.objs.removeAt(index)
        if (swap.trigger == obj) swap.trigger = 0
        player.save(swaps)
        redraw("Took ${nameOf(obj)} out of ${swap.name}.")
    }

    private fun ProtectedAccess.addWorn() {
        val swaps = player.swaps()
        val swap = swaps[selected[player] ?: 0]
        var added = 0
        for (obj in player.worn.objs) {
            val id = obj?.id ?: continue
            if (id in swap.objs || swap.objs.size >= MAX_GEAR) continue
            swap.objs += id
            added++
        }
        player.save(swaps)
        redraw(if (added == 0) "Nothing new to add from what you're wearing." else "Added $added worn piece${if (added == 1) "" else "s"}.")
    }

    private fun ProtectedAccess.clearSwap() {
        val swaps = player.swaps()
        val swap = swaps[selected[player] ?: 0]
        swap.objs.clear()
        swap.trigger = 0
        player.save(swaps)
        redraw("${swap.name} is empty now.")
    }

    private fun ProtectedAccess.equipNow() {
        val swap = swapOf()
        if (swap.objs.isEmpty()) {
            redraw("Put some gear in ${swap.name} first.")
            return
        }
        swapping += player
        val missing =
            try {
                equipAll(player, swap)
            } finally {
                swapping -= player
            }
        redraw(if (missing.isEmpty()) "Equipped ${swap.name}." else "Not carrying: " + missing.joinToString(", "))
    }

    private suspend fun ProtectedAccess.rename() {
        val swaps = player.swaps()
        val index = selected[player] ?: 0
        val name = stringDialog("Name this swap:").replace(Regex("[\\t\\n<>]"), "").trim().take(MAX_NAME)
        if (name.isEmpty()) {
            redraw("")
            return
        }
        swaps[index].name = name
        player.save(swaps)
        redraw("Renamed to $name.")
    }

    // ------------------------------------------------------------------------------- storage

    private fun Player.swaps(): MutableList<Swap> {
        val saved = attr[SWAPS_ATTR].orEmpty().split('\n').filter { it.isNotEmpty() }
        return MutableList(MAX_SWAPS) { i ->
            val parts = saved.getOrNull(i)?.split('\t')
            if (parts == null || parts.size < 3) {
                Swap("Swap ${i + 1}")
            } else {
                Swap(parts[1], parts[0].toIntOrNull() ?: 0, parts[2].split(',').mapNotNull { it.toIntOrNull() }.toMutableList())
            }
        }
    }

    private fun Player.save(swaps: List<Swap>) {
        attr[SWAPS_ATTR] = swaps.joinToString("\n") { "${it.trigger}\t${it.name}\t${it.objs.joinToString(",")}" }
    }

    // ------------------------------------------------------------------------------- helpers

    private fun summary(swap: Swap): String {
        val pieces = "${swap.objs.size} piece${if (swap.objs.size == 1) "" else "s"}"
        return when {
            swap.objs.isEmpty() -> "Empty"
            swap.trigger != 0 -> nameOf(swap.trigger)
            else -> "No swap item  -  $pieces"
        }
    }

    private fun nameOf(obj: Int): String = ServerCacheManager.getItem(obj)?.name ?: "item $obj"

    private fun script(name: String): Int = "clientscript.$name".asRSCM(RSCMType.CLIENTSCRIPT)

    private companion object {
        const val INTERFACE = "interface.ahk"
        const val MAX_SWAPS = 8
        const val MAX_GEAR = 12
        const val MAX_NAME = 16

        val SWAPS_ATTR = AttributeKey<String>("ags_swaps")

        const val HELP = "Click your gear to add it, then right-click one piece: Set as swap item."
    }
}
