package org.rsmod.content.minigames.fracturedarchive

internal const val OBLIGATOR_CHARGES = "varobj.obligator_charges"
internal const val ZORYAS_TOME_CHARGES = "varobj.zoryas_tome_charges"
internal const val FOLIO_CHARGES = "varobj.archivists_folio_charges"

internal const val ASCENSION_SHARDS = "obj.ascension_shards"

/**
 * How an Archive item is charged: [chargesPerBatch] charges cost one ascension shard plus any
 * [runes] (obj to count per batch).
 */
internal data class ChargeRecipe(
    val name: String,
    val charged: String,
    val uncharged: String,
    val varobj: String,
    val maxCharges: Int,
    val chargesPerBatch: Int,
    val runes: List<Pair<String, Int>> = emptyList(),
)

internal object ChargeRecipes {
    /** Official: 1 ascension shard, 20 nature runes and 20 death runes per 10 charges. */
    val obligator =
        ChargeRecipe(
            name = "Obligator",
            charged = "obj.obligator",
            uncharged = "obj.obligator_uncharged",
            varobj = OBLIGATOR_CHARGES,
            maxCharges = 10_000,
            chargesPerBatch = 10,
            runes = listOf("obj.naturerune" to 20, "obj.deathrune" to 20),
        )

    /** Assumed: the tome's charging cost is not documented yet, so it uses shards like the rest. */
    val zoryasTome =
        ChargeRecipe(
            name = "Zorya's tome",
            charged = "obj.zoryas_tome",
            uncharged = "obj.zoryas_tome_uncharged",
            varobj = ZORYAS_TOME_CHARGES,
            maxCharges = 10_000,
            chargesPerBatch = 10,
        )

    /** Official: each ascension shard gives 5 charges. */
    val folio =
        ChargeRecipe(
            name = "Archivist's folio",
            charged = "obj.archivists_folio",
            uncharged = "obj.archivists_folio_empty",
            varobj = FOLIO_CHARGES,
            maxCharges = 1_000,
            chargesPerBatch = 5,
        )
}
