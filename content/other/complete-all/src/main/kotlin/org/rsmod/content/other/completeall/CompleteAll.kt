package org.rsmod.content.other.completeall

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.dbcol.DbHelper
import dev.openrune.types.enums.enum
import dev.or2.central.account.Rights
import jakarta.inject.Inject
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.script.onCommand
import org.rsmod.api.table.QuestRow
import org.rsmod.content.interfaces.collectionlog.CollectionLog
import org.rsmod.content.interfaces.prayer.tab.PrayerRepository
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * `::completeall [player]`: marks an account as having done everything the journal tracks:
 * every quest finished, every achievement diary tier done (rewards unlocked), every combat
 * achievement task done (all tiers reached), and every collection log slot filled. With no name
 * it applies to you; otherwise to the named player, who must be online.
 *
 * The client decides what it shows from these vars, so each part sets what its interface reads:
 * - quests: each quest's progress var (from the client's `[proc,quest_progress_get]`, kept in
 *   `quest_progress_vars.txt`) set to that quest's end state, plus quest points and the count;
 * - diaries: each tier's task count var set to its total and its reward var set
 *   (`[proc,diary_completion_info]`);
 * - combat achievements: every task bit set in `ca_task_completed_0..21`, each tier's completed
 *   count, the points, and every tier marked reached (`[proc,script4834]` and friends);
 * - collection log: one of every item, every category complete.
 */
class CompleteAll
@Inject
constructor(private val players: PlayerList, private val prayerRepository: PrayerRepository) :
    PluginScript() {
    override fun ScriptContext.startup() {
        onCommand("completeall") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Complete every quest, diary, combat achievement, collection log slot and prayer unlock: ::completeall [player]"
            cheat { complete(player, args.joinToString(" ").trim()) }
        }
        onCommand("complete") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Same as ::completeall: ::complete all [player]"
            cheat {
                if (args.firstOrNull()?.lowercase() != "all") {
                    player.mes("Use as ::complete all [player]")
                    return@cheat
                }
                complete(player, args.drop(1).joinToString(" ").trim())
            }
        }
    }

    private fun complete(player: Player, name: String) {
        val target =
            if (name.isEmpty()) player
            else players.firstOrNull { it.displayName.equals(name, ignoreCase = true) || it.username.equals(name, ignoreCase = true) }
        if (target == null) {
            player.mes("No online player called '$name'.")
            return
        }
        val quests = completeQuests(target)
        val diaries = completeDiaries(target)
        val tasks = completeCombatAchievements(target)
        CollectionLog.grantAll(target)
        val prayers = unlockPrayers(target)
        player.mes("${target.displayName}: $quests quests, $diaries diary tiers, $tasks combat tasks, $prayers prayer unlocks and the whole collection log are now complete.")
        val belowLevel = prayerRepository.prayerList.filterNot { it.hasAllRequirements(target) }
        if (belowLevel.isNotEmpty()) {
            player.mes("Still needs levels: ${belowLevel.joinToString { it.nameFor(target) }}. Use ::master.")
        }
        if (target !== player) target.mes("Everything has been completed on your account.")
    }

    // ------------------------------------------------------------------------------- prayers

    /**
     * Prayer unlocks live in their own vars (Knight Waves state, the Chambers of Xeric scrolls), not
     * in any quest var, so they are set from each prayer's own unlock varbit and state. The upgrades
     * that replace a prayer (Deadeye, Mystic Vigour, Zeal) have no entry of their own in the book.
     */
    private fun unlockPrayers(player: Player): Int {
        var done = 0
        for (prayer in prayerRepository.prayerList) {
            val unlock = prayer.unlocked ?: continue
            if (player.vars[unlock] < prayer.unlockState) {
                VarPlayerIntMapSetter.set(player, RSCM.getReverseMapping(RSCMType.VARBIT, unlock.id), prayer.unlockState)
            }
            done++
        }
        for (upgrade in PRAYER_UPGRADES) {
            if (setVar(player, upgrade, 1)) done++
        }
        return done
    }

    // ------------------------------------------------------------------------------- quests

    private val questVars: List<Pair<String, String>> by lazy {
        javaClass.getResourceAsStream("/quest_progress_vars.txt")!!.bufferedReader().readLines()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.substringBefore(' ') to it.substringAfter(' ') }
    }

    private val questRows: Map<String, QuestRow> by lazy {
        DbHelper.table("dbtable.quest").associate { row ->
            RSCM.getReverseMapping(RSCMType.DBROW, row.id).removePrefix("dbrow.") to QuestRow(row)
        }
    }

    private fun completeQuests(player: Player): Int {
        var done = 0
        var points = 0
        for ((rowName, varName) in questVars) {
            val row = questRows[rowName] ?: continue
            if (row.endstate < 0 || !setVar(player, varName, row.endstate)) continue
            done++
            points += row.questpoints
        }
        setVar(player, "qp", points)
        setVar(player, "quests_completed_count", done)
        return done
    }

    // ------------------------------------------------------------------------------- diaries

    /** Each area's four tiers: (count var, tasks in the tier, reward var). */
    private val diaryTiers: List<Triple<String, Int, String>> =
        listOf(
            "karamja" to listOf(10, 19, 10, 5), "ardougne" to listOf(10, 12, 12, 8), "falador" to listOf(11, 14, 11, 6),
            "wilderness" to listOf(12, 11, 10, 7), "western" to listOf(11, 13, 13, 7), "kandarin" to listOf(11, 14, 11, 7),
            "desert" to listOf(11, 12, 10, 6), "morytania" to listOf(11, 11, 10, 6), "fremennik" to listOf(10, 9, 9, 6),
            "lumbridge" to listOf(12, 12, 11, 6), "varrock" to listOf(14, 13, 10, 5), "kourend" to listOf(12, 13, 10, 8),
        ).flatMap { (area, sizes) ->
            listOf("easy", "med", "hard", "elite").mapIndexed { i, tier ->
                val reward =
                    when {
                        area == "karamja" && tier != "elite" -> "atjun_${tier}_reward"
                        tier == "med" -> "${area}_medium_reward"
                        else -> "${area}_${tier}_reward"
                    }
                Triple("${area}_${tier}_count", sizes[i], reward)
            }
        }

    private fun completeDiaries(player: Player): Int {
        var done = 0
        for ((count, size, reward) in diaryTiers) {
            if (setVar(player, count, size)) done++
            setVar(player, reward, 1)
        }
        return done
    }

    // ------------------------------------------------------------------------------- combat achievements

    private fun completeCombatAchievements(player: Player): Int {
        val bits = IntArray(CA_TASK_VARPS)
        var tasks = 0
        var points = 0
        for ((tier, name) in CA_TIERS.withIndex()) {
            val structs = enum<Int, Int>(CA_TIER_ENUM_BASE + tier).backing.values.filterNotNull()
            for (structId in structs) {
                val id = dev.openrune.ServerCacheManager.getStruct(structId)?.params?.get(CA_TASK_ID_PARAM) as? Int ?: continue
                if (id < 0 || id / 32 >= CA_TASK_VARPS) continue
                bits[id / 32] = bits[id / 32] or (1 shl (id % 32))
            }
            setVar(player, "ca_total_tasks_completed_$name", structs.size)
            setVar(player, "ca_tier_status_$name", 1)
            tasks += structs.size
            points += structs.size * (tier + 1)
        }
        for (i in bits.indices) setVar(player, "ca_task_completed_$i", bits[i])
        setVar(player, "ca_points", points)
        return tasks
    }

    // ------------------------------------------------------------------------------- vars

    /** Sets a var by its client name, whichever kind it is; false if there's no such var. */
    private fun setVar(player: Player, name: String, value: Int): Boolean {
        for (kind in listOf("varbit" to RSCMType.VARBIT, "varp" to RSCMType.VARP)) {
            val full = "${kind.first}.$name"
            if (RSCM.getRSCMOrNull(full, kind.second) != null) {
                VarPlayerIntMapSetter.set(player, full, value)
                return true
            }
        }
        return false
    }

    private companion object {
        val PRAYER_UPGRADES = listOf("prayer_deadeye_unlocked", "prayer_mystic_vigour_unlocked", "prayer_zeal_unlocked")
        val CA_TIERS = listOf("easy", "medium", "hard", "elite", "master", "grandmaster")
        const val CA_TIER_ENUM_BASE = 3981
        const val CA_TASK_ID_PARAM = 1306
        const val CA_TASK_VARPS = 22
    }
}
