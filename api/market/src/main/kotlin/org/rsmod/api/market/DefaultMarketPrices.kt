package org.rsmod.api.market

import dev.openrune.types.ItemServerType
import org.rsmod.game.type.uncert

/**
 * Market prices: the live Grand Exchange price ([LivePrices]) for anything that trades on the real
 * GE, and the item's shop value for everything else (untradeables, our own custom items).
 */
public class DefaultMarketPrices : MarketPrices {
    override fun get(type: ItemServerType): Int {
        val item = uncert(type)
        return LivePrices[item.id] ?: item.cost
    }
}
