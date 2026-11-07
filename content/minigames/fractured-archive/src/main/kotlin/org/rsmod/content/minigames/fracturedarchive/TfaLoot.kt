package org.rsmod.content.minigames.fracturedarchive

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.death.TestLootSource
import org.rsmod.api.player.output.mes
import org.rsmod.api.random.GameRandom
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.type.cert

/**
 * The Archive chest, from the wiki's Chest (The Fractured Archive) page (Drop Rate Project
 * figures). A unique chest holds one unique and nothing from the standard table; otherwise the
 * standard table is rolled three times, each roll with a 1/51 chance to quintuple its quantity.
 * Tertiaries roll on every chest.
 *
 * The wiki has no numbers for the unique chance (it depends on contribution and deaths) or the
 * pet, so [UNIQUE_CHANCE] and [PET_CHANCE] are assumed; the cabbage junk chest for poor raids is
 * left out for the same reason.
 */
internal object TfaLoot {
    /** Assumed: one chest in this many is a unique chest. */
    const val UNIQUE_CHANCE = 10

    /** Assumed: the wiki only says "very rare". */
    const val PET_CHANCE = 2_500

    private const val STANDARD_ROLLS = 3
    private const val QUINTUPLE_CHANCE = 51

    val uniques: List<Pair<String, Int>> =
        listOf(
            "obj.rondache" to 5,
            "obj.zoryas_tome_uncharged" to 4,
            "obj.tfa_zeal_reward" to 3,
            "obj.ascension_crossbows" to 2,
            "obj.obligator_uncharged" to 1,
        )

    private class Standard(val obj: String, val weight: Int, val count: IntRange)

    /** Weights out of 330, as the wiki lists them per roll. */
    private val standard: List<Standard> =
        listOf(
            Standard("obj.battlestaff", 11, 34..37),
            Standard("obj.dragon_platelegs", 11, 1..1),
            Standard("obj.dragon_plateskirt", 11, 1..1),
            Standard("obj.rune_kiteshield", 11, 5..7),
            Standard("obj.naturerune", 11, 301..385),
            Standard("obj.astralrune", 11, 301..385),
            Standard("obj.bloodrune", 11, 301..385),
            Standard("obj.soulrune", 11, 301..380),
            Standard("obj.earthrune", 11, 3_009..3_662),
            Standard("obj.unidentified_harralander", 7, 60..66),
            Standard("obj.unidentified_ranarr", 7, 18..20),
            Standard("obj.unidentified_toadflax", 7, 24..28),
            Standard("obj.snapdragon_seed", 7, 3..4),
            Standard("obj.kwuarm_seed", 7, 7..8),
            Standard("obj.snape_grass_seed", 7, 7..8),
            Standard("obj.yew_seed", 7, 4..5),
            Standard("obj.sapphire", 11, 24..27),
            Standard("obj.emerald", 11, 24..26),
            Standard("obj.ruby", 11, 23..27),
            Standard("obj.diamond", 11, 24..26),
            Standard("obj.iron_ore", 6, 851..915),
            Standard("obj.adamantite_ore", 6, 60..72),
            Standard("obj.runite_ore", 6, 25..26),
            Standard(ASCENSION_SHARDS, 55, 75..82),
            Standard("obj.xbows_bolt_tips_onyx", 11, 50..58),
            Standard("obj.earth_orb", 11, 68..75),
            Standard("obj.wine_of_zamorak", 7, 32..36),
            Standard("obj.desiccated_page", 6, 30..36),
            Standard("obj.cosmic_soul_catalyst", 6, 180..191),
            Standard("obj.blankrune_high", 6, 1_404..1_632),
            Standard("obj.mahogany_logs", 6, 140..152),
            Standard("obj.dragon_arrowheads", 6, 350..369),
            Standard("obj.raw_shark", 6, 80..92),
        )

    private val standardTotal = standard.sumOf { it.weight }

    private const val ELITE_CLUE = "obj.trail_elite_emote_exp1"
    private const val FOLIO = "obj.archivists_folio_empty"
    private const val PET = "obj.ocelluspet"
    val fragments: List<String> =
        listOf("obj.tfa_mote_air", "obj.tfa_mote_water", "obj.tfa_mote_earth", "obj.tfa_mote_fire")

    /**
     * One chest. [owns] says whether the player already has an obj, for the drops that never come
     * twice (the folio and each elemental fragment).
     */
    fun rollChest(random: GameRandom, owns: (String) -> Boolean): List<InvObj> {
        val loot = ArrayList<InvObj>()
        if (random.randomBoolean(UNIQUE_CHANCE)) {
            loot += InvObj(rollUnique(random))
        } else {
            repeat(STANDARD_ROLLS) {
                val entry = rollStandard(random)
                val multiplier = if (random.randomBoolean(QUINTUPLE_CHANCE)) 5 else 1
                loot += InvObj(entry.obj, random.of(entry.count) * multiplier)
            }
        }
        if (random.randomBoolean(12)) loot += InvObj(ELITE_CLUE)
        if (random.randomBoolean(16) && !owns(FOLIO) && !owns(ChargeRecipes.folio.charged)) {
            loot += InvObj(FOLIO)
        }
        for (fragment in fragments) {
            if (random.randomBoolean(80) && !owns(fragment)) loot += InvObj(fragment)
        }
        if (random.randomBoolean(PET_CHANCE)) loot += InvObj(PET)
        return loot
    }

    private fun rollUnique(random: GameRandom): String {
        var pick = random.of(uniques.sumOf { it.second })
        for ((obj, weight) in uniques) {
            if (pick < weight) return obj
            pick -= weight
        }
        return uniques.last().first
    }

    private fun rollStandard(random: GameRandom): Standard {
        var pick = random.of(standardTotal)
        for (entry in standard) {
            if (pick < entry.weight) return entry
            pick -= entry.weight
        }
        return standard.last()
    }
}

/**
 * `::testloot tfa [count]`: opens [count] Archive chests and drops the total at the player's feet
 * (noted where it can be), with a summary of the uniques and rare drops in chat.
 */
internal class TfaTestLoot
@Inject
constructor(private val random: GameRandom, private val objRepo: ObjRepository) : TestLootSource {
    override val name: String = "tfa"

    override fun testLoot(player: Player, count: Int) {
        val totals = LinkedHashMap<Int, Long>()
        val owns = { obj: String -> obj.asRSCM(RSCMType.OBJ) in totals || player.ownsObj(obj) }
        var uniqueChests = 0
        repeat(count) {
            val chest = TfaLoot.rollChest(random, owns)
            if (chest.any { obj -> TfaLoot.uniques.any { it.first.asRSCM(RSCMType.OBJ) == obj.id } }) {
                uniqueChests++
            }
            for (obj in chest) {
                totals.merge(obj.id, obj.count.toLong(), Long::plus)
            }
        }

        for ((id, total) in totals) {
            val amount = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val type = ServerCacheManager.getItem(id) ?: continue
            val stack = if (type.stackable || amount == 1) InvObj(type, amount) else cert(InvObj(type, amount))
            objRepo.add(stack, player.coords, duration = DROP_DURATION, receiver = player)
        }

        player.mes("Opened $count Fractured Archive chest(s): $uniqueChests unique chest(s).")
        val rares =
            totals.filterKeys { id -> id in rareIds }.map { (id, total) ->
                "${ServerCacheManager.getItem(id)?.name ?: id} x$total"
            }
        if (rares.isNotEmpty()) player.mes("Rares: ${rares.joinToString()}")
    }

    private fun Player.ownsObj(obj: String): Boolean =
        obj in inv || obj in worn || obj in invMap.getOrPut("inv.bank")

    private val rareIds: Set<Int> by lazy {
        (TfaLoot.uniques.map { it.first } + TfaLoot.fragments + listOf("obj.archivists_folio_empty", "obj.ocelluspet"))
            .mapTo(HashSet()) { it.asRSCM(RSCMType.OBJ) }
    }

    private companion object {
        /** Long enough to look through a big batch before it disappears. */
        const val DROP_DURATION = 3_000
    }
}
