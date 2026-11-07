package org.rsmod.content.other.grandexchange

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.ItemServerType
import dev.openrune.types.NpcMode
import jakarta.inject.Inject
import java.util.WeakHashMap
import org.rsmod.api.market.LivePrices
import org.rsmod.api.player.output.runClientScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onGameStartup
import org.rsmod.api.script.onIfModalButton
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpc3
import org.rsmod.content.interfaces.bank.tryOpenBank
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.type.uncert
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Our Grand Exchange: our own interface (pack interface `exchange`), every trade done at once at
 * the live Grand Exchange price ([LivePrices], the OSRS Wiki's real-time feed).
 *
 * Buy: search for an item, set the quantity, Buy. The coins come out of your inventory and the
 * items go in (more than one of a notable item comes noted). Sell: pick an item from your
 * inventory on the left, set the quantity (it starts at everything you hold, noted or not), Sell.
 *
 * Opened from the GE clerks (Talk-to, Exchange) and the Exchange booths on the home plaza's
 * counter; the counter's Bank booths open your bank.
 */
class GrandExchange @Inject constructor(private val npcRepo: NpcRepository) : PluginScript() {
    private class Offer(var selling: Boolean = false, var item: ItemServerType? = null, var quantity: Int = 1, var status: String = "")

    private val offers = WeakHashMap<Player, Offer>()

    override fun ScriptContext.startup() {
        onGameStartup { spawnClerks() }
        for (clerk in CLERKS) {
            onOpNpc1(clerk) { open() }
            onOpNpc3(clerk) { open() }
        }
        onOpLoc1("loc.exchange_bank_wall_exchange") { open() }
        onOpLoc1("loc.exchange_bank_wall_bank") { tryOpenBank() }

        onIfModalButton("component.exchange:buytab") { mode(selling = false) }
        onIfModalButton("component.exchange:selltab") { mode(selling = true) }
        onIfModalButton("component.exchange:search") { search() }
        onIfModalButton("component.exchange:invgrid") { pickToSell(it.comsub / 2) }
        onIfModalButton("component.exchange:q_plus1") { quantity { it + 1 } }
        onIfModalButton("component.exchange:q_plus10") { quantity { it + 10 } }
        onIfModalButton("component.exchange:q_plus100") { quantity { it + 100 } }
        onIfModalButton("component.exchange:q_plus1000") { quantity { it + 1000 } }
        onIfModalButton("component.exchange:q_minus1") { quantity { it - 1 } }
        onIfModalButton("component.exchange:q_minus10") { quantity { it - 10 } }
        onIfModalButton("component.exchange:q_reset") { quantity { 1 } }
        onIfModalButton("component.exchange:q_all") { quantityAll() }
        onIfModalButton("component.exchange:q_enter") { enterQuantity() }
        onIfModalButton("component.exchange:confirm") { confirm() }
    }

    /** The four clerks inside the home plaza's counter, one behind each side. */
    private fun spawnClerks() {
        CLERKS.zip(CLERK_SPOTS).forEach { (clerk, spot) ->
            val npc = Npc(clerk, spot)
            npc.mode = NpcMode.None
            npcRepo.add(npc, Int.MAX_VALUE)
        }
    }

    // ------------------------------------------------------------------------------- the window

    private fun ProtectedAccess.open() {
        ifOpenMainModal(INTERFACE)
        ifSetEvents("component.exchange:invgrid", 0..55, IfEvent.Op1)
        offers[player] = Offer()
        mode(selling = false)
    }

    private fun ProtectedAccess.mode(selling: Boolean) {
        val offer = offers.getOrPut(player) { Offer() }
        if (offer.selling != selling) {
            offer.item = null
            offer.quantity = 1
        }
        offer.selling = selling
        offer.status = if (selling) "Pick an item from your inventory to sell." else "Search for an item to buy."
        player.runClientScript(
            script("exchange_mode"),
            if (selling) 1 else 0,
            if (selling) "Sell" else "Buy",
            HINT,
        )
        redraw()
    }

    private fun ProtectedAccess.redraw() {
        val offer = offers[player] ?: return
        val item = offer.item
        val price = item?.let { LivePrices[it.id] }
        val coins = inv.count(COINS).toLong()
        val total = (price ?: 0).toLong() * offer.quantity
        player.runClientScript(
            script("exchange_offer"),
            item?.id ?: -1,
            item?.name ?: if (offer.selling) "Nothing selected" else "No item chosen",
            if (price != null) "Price each: ${gp(price.toLong())}" else "",
            if (item != null) "Quantity: ${"%,d".format(offer.quantity)}" + if (offer.selling) "  (you have ${"%,d".format(held(item))})" else "" else "",
            if (item != null) "${if (offer.selling) "You receive" else "Total cost"}: ${gp(total)}" else "",
            "Coins in inventory: ${gp(coins)}",
            offer.status,
        )
    }

    // ------------------------------------------------------------------------------- choosing

    private suspend fun ProtectedAccess.search() {
        val offer = offers.getOrPut(player) { Offer() }
        val chosen = uncert(objDialog("What would you like to buy?"))
        if (LivePrices[chosen.id] == null) {
            offer.status = "${chosen.name} isn't traded on the Grand Exchange."
        } else {
            offer.item = chosen
            offer.quantity = 1
            offer.status = "Set the quantity, then press Buy."
        }
        redraw()
    }

    private fun ProtectedAccess.pickToSell(slot: Int) {
        val offer = offers.getOrPut(player) { Offer() }
        val obj = inv[slot] ?: return
        val item = uncert(ServerCacheManager.getItem(obj.id) ?: return)
        if (LivePrices[item.id] == null) {
            offer.status = "${item.name} can't be sold on the Grand Exchange."
            redraw()
            return
        }
        offer.item = item
        offer.quantity = held(item).coerceAtLeast(1)
        offer.status = "Set the quantity, then press Sell."
        redraw()
    }

    private fun ProtectedAccess.quantity(change: (Int) -> Int) {
        val offer = offers[player] ?: return
        val next = change(offer.quantity).toLong().coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        offer.quantity = if (offer.selling && offer.item != null) next.coerceAtMost(held(offer.item).coerceAtLeast(1)) else next
        redraw()
    }

    private fun ProtectedAccess.quantityAll() {
        val offer = offers[player] ?: return
        val item = offer.item ?: return
        offer.quantity =
            if (offer.selling) {
                held(item).coerceAtLeast(1)
            } else {
                // as many as your coins buy
                val price = LivePrices[item.id] ?: return
                (inv.count(COINS).toLong() / price).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            }
        redraw()
    }

    private suspend fun ProtectedAccess.enterQuantity() {
        val offer = offers[player] ?: return
        val amount = countDialog("How many do you want to ${if (offer.selling) "sell" else "buy"}?")
        quantity { amount }
    }

    // ------------------------------------------------------------------------------- trading

    private fun ProtectedAccess.confirm() {
        val offer = offers[player] ?: return
        val item = offer.item
        if (item == null) {
            offer.status = if (offer.selling) "Pick an item from your inventory first." else "Search for an item first."
            redraw()
            return
        }
        val price = LivePrices[item.id]
        offer.status =
            when {
                price == null -> "${item.name} isn't traded on the Grand Exchange."
                offer.selling -> sell(item, offer.quantity, price)
                else -> buy(item, offer.quantity, price)
            }
        if (offer.selling && held(item) <= 0) {
            offer.item = null
            offer.quantity = 1
        }
        redraw()
    }

    private fun ProtectedAccess.buy(item: ItemServerType, quantity: Int, price: Int): String {
        val total = price.toLong() * quantity
        val coins = inv.count(COINS).toLong()
        if (total > coins) return "You need ${gp(total)}, and you have ${gp(coins)}."
        // more than one of a notable item comes noted, as the real GE would give it
        val noted = quantity > 1 && !item.isStackable && item.certlink > 0
        if (!invAdd(inv, nameOf(item), quantity, cert = noted).success) {
            return "You don't have enough inventory space."
        }
        invDel(inv, COINS, total.toInt())
        mes("You buy ${"%,d".format(quantity)} x ${item.name} for ${gp(total)}.")
        return "Bought ${"%,d".format(quantity)} x ${item.name} for ${gp(total)}."
    }

    private fun ProtectedAccess.sell(item: ItemServerType, quantity: Int, price: Int): String {
        val have = held(item)
        if (have <= 0) return "You don't have any ${item.name}."
        val selling = quantity.coerceAtMost(have)
        val total = price.toLong() * selling
        if (inv.count(COINS).toLong() + total > Int.MAX_VALUE) {
            return "That would take you over max cash. Sell fewer at a time."
        }
        // unnoted first, then the notes
        val fromUnnoted = selling.coerceAtMost(countOf(item.id))
        if (fromUnnoted > 0) invDel(inv, nameOf(item), fromUnnoted)
        val fromNoted = selling - fromUnnoted
        if (fromNoted > 0 && item.certlink > 0) {
            ServerCacheManager.getItem(item.certlink)?.let { invDel(inv, nameOf(it), fromNoted) }
        }
        invAdd(inv, COINS, total.toInt())
        mes("You sell ${"%,d".format(selling)} x ${item.name} for ${gp(total)}.")
        return "Sold ${"%,d".format(selling)} x ${item.name} for ${gp(total)}."
    }

    // ------------------------------------------------------------------------------- helpers

    /** How many of [item] the player holds, counting notes. */
    private fun ProtectedAccess.held(item: ItemServerType?): Int {
        if (item == null) return 0
        val notes = if (item.certlink > 0) countOf(item.certlink) else 0
        return countOf(item.id) + notes
    }

    private fun ProtectedAccess.countOf(id: Int): Int = inv.objs.sumOf { if (it?.id == id) it.count else 0 }

    private fun nameOf(item: ItemServerType): String = RSCM.getReverseMapping(RSCMType.OBJ, item.id)

    private fun script(name: String): Int = "clientscript.$name".asRSCM(RSCMType.CLIENTSCRIPT)

    private fun gp(n: Long): String = "%,d gp".format(n)

    private companion object {
        const val INTERFACE = "interface.exchange"
        const val COINS = "obj.coins"
        const val HINT =
            "Buy anything that trades on the Grand Exchange, instantly, at its live market price." +
                "<br><br>Search for an item, choose how many, then press Buy." +
                "<br><br>Prices follow the real Grand Exchange and update every 10 minutes."
        val CLERKS = listOf("npc.ge_clerk_1", "npc.ge_clerk_2", "npc.ge_clerk_3", "npc.ge_clerk_4")
        val CLERK_SPOTS =
            listOf(CoordGrid(1984, 3427, 0), CoordGrid(1985, 3425, 0), CoordGrid(1983, 3424, 0), CoordGrid(1982, 3426, 0))
    }
}
