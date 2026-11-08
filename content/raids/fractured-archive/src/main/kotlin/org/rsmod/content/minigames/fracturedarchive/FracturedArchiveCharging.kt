package org.rsmod.content.minigames.fracturedarchive

import jakarta.inject.Inject
import kotlin.math.min
import org.rsmod.api.obj.charges.ObjChargeManager
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.righthand
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onOpHeld3
import org.rsmod.api.script.onOpHeld4
import org.rsmod.api.script.onOpHeld5
import org.rsmod.api.script.onOpHeldU
import org.rsmod.api.script.onOpWorn2
import org.rsmod.api.utils.format.formatAmount
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** Charge, check and uncharge ops for the Obligator, Zorya's tome and the Archivist's folio. */
class FracturedArchiveCharging
@Inject
constructor(private val charges: ObjChargeManager, private val objRepo: ObjRepository) :
    PluginScript() {
    override fun ScriptContext.startup() {
        for (recipe in listOf(ChargeRecipes.obligator, ChargeRecipes.zoryasTome)) {
            onOpHeld4(recipe.uncharged) { charge(recipe, it.inventory, it.slot) }
            onOpHeld3(recipe.charged) { checkCharges(recipe, it.inventory[it.slot]) }
            onOpHeld4(recipe.charged) { charge(recipe, it.inventory, it.slot) }
            onOpHeld5(recipe.charged) { uncharge(recipe, it.inventory, it.slot) }
            onOpWorn2(recipe.charged) { checkCharges(recipe, player.righthand) }
            registerMaterialUse(recipe)
        }

        val folio = ChargeRecipes.folio
        onOpHeld3(folio.uncharged) { charge(folio, it.inventory, it.slot) }
        onOpHeld3(folio.charged) { charge(folio, it.inventory, it.slot) }
        onOpHeld4(folio.charged) { checkCharges(folio, it.inventory[it.slot]) }
        registerMaterialUse(folio)
    }

    private fun ScriptContext.registerMaterialUse(recipe: ChargeRecipe) {
        val materials = listOf(ASCENSION_SHARDS) + recipe.runes.map { it.first }
        for (item in listOf(recipe.uncharged, recipe.charged)) {
            for (material in materials) {
                onOpHeldU(item, material) { charge(recipe, inv, it.firstSlot) }
            }
        }
    }

    private suspend fun ProtectedAccess.charge(
        recipe: ChargeRecipe,
        inventory: Inventory,
        invSlot: Int,
    ) {
        if (ASCENSION_SHARDS !in inv) {
            mes("You need ascension shards to charge the ${recipe.name}.")
            return
        }
        for ((rune, _) in recipe.runes) {
            if (rune !in inv) {
                mes("You need nature runes and death runes as well as ascension shards to do that.")
                return
            }
        }

        val currCharges = charges.getCharges(inventory[invSlot], recipe.varobj)
        if (currCharges >= recipe.maxCharges) {
            mes("Your ${recipe.name} is already fully charged.")
            return
        }

        val batchesAffordable = affordableBatches(recipe)
        val batchesRoom = (recipe.maxCharges - currCharges) / recipe.chargesPerBatch
        val maxBatches = min(batchesAffordable, batchesRoom)
        if (maxBatches == 0) {
            mes("You don't have enough materials to add any charges.")
            return
        }

        val maxCharges = maxBatches * recipe.chargesPerBatch
        val question = "How many charges do you want to add? (Up to $maxCharges)"
        val requested = min(countDialog(question), maxCharges)
        val batches = requested / recipe.chargesPerBatch
        if (batches == 0) {
            return
        }

        if (invDel(inv, ASCENSION_SHARDS, batches).failure) {
            return
        }
        for ((rune, perBatch) in recipe.runes) {
            invDel(inv, rune, batches * perBatch)
        }

        val added = batches * recipe.chargesPerBatch
        charges.addCharges(inventory, invSlot, added, recipe.varobj, recipe.maxCharges)
        objbox(recipe.charged, 400, "You add $added charges to your ${recipe.name}.")
    }

    private fun ProtectedAccess.affordableBatches(recipe: ChargeRecipe): Int {
        var batches = invTotal(inv, ASCENSION_SHARDS)
        for ((rune, perBatch) in recipe.runes) {
            batches = min(batches, invTotal(inv, rune) / perBatch)
        }
        return batches
    }

    private fun ProtectedAccess.checkCharges(recipe: ChargeRecipe, obj: InvObj?) {
        val count = charges.getCharges(obj, recipe.varobj)
        mes("Your ${recipe.name} has ${count.formatAmount} charges remaining.")
    }

    private suspend fun ProtectedAccess.uncharge(
        recipe: ChargeRecipe,
        inventory: Inventory,
        invSlot: Int,
    ) {
        val currCharges = charges.getCharges(inventory[invSlot], recipe.varobj)
        if (currCharges == 0) {
            charges.removeAllCharges(inventory, invSlot, recipe.varobj)
            return
        }

        val confirmation =
            choice2(
                "Proceed.",
                true,
                "Cancel.",
                false,
                title = "Remove all the charges from your ${recipe.name}?",
            )
        if (!confirmation) {
            return
        }

        val removed = charges.removeAllCharges(inventory, invSlot, recipe.varobj)
        val batches = removed / recipe.chargesPerBatch
        if (batches > 0) {
            invAddOrDrop(objRepo, ASCENSION_SHARDS, batches)
            for ((rune, perBatch) in recipe.runes) {
                invAddOrDrop(objRepo, rune, batches * perBatch)
            }
        }
        objbox(recipe.uncharged, 400, "You remove the charges from your ${recipe.name}.")
    }
}
