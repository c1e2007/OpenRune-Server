package org.rsmod.content.areas.homecity

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import java.util.WeakHashMap
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.output.runClientScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onIfModalButton
import org.rsmod.api.script.onOpLoc1
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * The Boss Portal on the home plaza. Using it opens the boss portal interface: every boss on the
 * server down the left in groups; picking one shows its combat level, where it lives, what it is
 * and its notable drops, with a Teleport button that takes you there.
 *
 * To add a boss, add it to [BOSSES]: its npc gameval (for the combat level), drops by in-game name,
 * and where the portal sends you (null shows "Coming soon" instead of the Teleport button).
 */
class BossPortal : PluginScript() {
    private val selected = WeakHashMap<Player, Int>()

    override fun ScriptContext.startup() {
        onOpLoc1("loc.home_boss_portal") { open() }
        onIfModalButton("component.boss_portal:list") { select(it.comsub / 3) }
        onIfModalButton("component.boss_portal:teleport") { teleport() }
    }

    private fun ProtectedAccess.open() {
        ifOpenMainModal(INTERFACE)
        ifSetEvents("component.boss_portal:list", 0 until BOSSES.size * 3, IfEvent.Op1)
        val list = "component.boss_portal:list".asRSCM(RSCMType.COMPONENT)
        var y = 2
        var group: String? = null
        BOSSES.forEachIndexed { index, boss ->
            if (boss.group != group) {
                if (group != null) y += 6
                group = boss.group
                player.runClientScript(script("boss_portal_header"), list, HEADER_ID_BASE + index * 2, y, boss.group)
                y += 22
            }
            player.runClientScript(script("boss_portal_row"), list, index, y, boss.name, boss.levelText)
            y += 20
        }
        player.runClientScript(script("boss_portal_finish"), list, "component.boss_portal:scrollbar".asRSCM(RSCMType.COMPONENT), y + 2)
        selected.remove(player)
        select(0)
    }

    private fun ProtectedAccess.select(index: Int) {
        val boss = BOSSES.getOrNull(index) ?: return
        val previous = selected.put(player, index) ?: -1
        val drops = boss.dropIds.take(4) + List(4) { -1 }
        player.runClientScript(
            script("boss_portal_detail"),
            "component.boss_portal:list".asRSCM(RSCMType.COMPONENT),
            previous,
            index,
            boss.name,
            if (boss.level > 0) "${boss.group}  -  Combat level ${boss.level}" else boss.group,
            boss.area,
            boss.description,
            drops[0], drops[1], drops[2], drops[3],
            if (boss.destination != null) "Teleport" else "Coming soon",
        )
    }

    private suspend fun ProtectedAccess.teleport() {
        val boss = BOSSES.getOrNull(selected[player] ?: return) ?: return
        val destination = boss.destination
        if (destination == null) {
            mes("The portal can't take you to ${boss.name} yet.")
            return
        }
        ifClose()
        anim(TELEPORT_START)
        spotanim(TELEPORT_SPOT, height = 92)
        soundSynth("synth.teleport_all")
        delay(4)
        telejump(destination)
        anim(TELEPORT_END)
        mes("The portal takes you to ${boss.name}.")
    }

    private fun script(name: String): Int = "clientscript.$name".asRSCM(RSCMType.CLIENTSCRIPT)

    private companion object {
        const val INTERFACE = "interface.boss_portal"
        const val HEADER_ID_BASE = 1000
        val TELEPORT_START: String = RSCM.getReverseMapping(RSCMType.SEQ, 714)
        val TELEPORT_END: String = RSCM.getReverseMapping(RSCMType.SEQ, 715)
        val TELEPORT_SPOT: String = RSCM.getReverseMapping(RSCMType.SPOTANIM, 111)
    }
}

/** One boss on the portal: shown in [group], levelled from [npc], sent to [destination]. */
internal class PortalBoss(
    val group: String,
    val name: String,
    val npc: String?,
    val area: String,
    val description: String,
    val drops: List<String>,
    val destination: CoordGrid?,
) {
    val level: Int by lazy {
        val id = npc?.let { RSCM.getRSCMOrNull(it, RSCMType.NPC) } ?: return@lazy 0
        ServerCacheManager.getNpc(id)?.combatLevel ?: 0
    }

    val levelText: String
        get() = if (level > 0) "lvl $level" else ""

    /** The drops by item id, looked up by their in-game names (names the cache doesn't know are skipped). */
    val dropIds: List<Int> by lazy { drops.mapNotNull { ITEMS_BY_NAME[it.lowercase()] } }

    private companion object {
        /** Item name to its first (unnoted) id. */
        val ITEMS_BY_NAME: Map<String, Int> by lazy {
            val map = HashMap<String, Int>()
            for (item in ServerCacheManager.getItems().values.sortedBy { it.id }) {
                val name = item.name.lowercase()
                if (name.isNotBlank() && name != "null") map.putIfAbsent(name, item.id)
            }
            map
        }
    }
}

private val GOD_WARS_DUNGEON = CoordGrid(2881, 5310, 2)

internal val BOSSES: List<PortalBoss> =
    listOf(
        PortalBoss("God Wars Dungeon", "General Graardor", "npc.godwars_bandos_avatar", "Bandos' stronghold",
            "The Bandos general and his three bodyguards hit hard and fast. Bring defence and food.",
            listOf("Bandos chestplate", "Bandos tassets", "Bandos boots", "Bandos hilt"), GOD_WARS_DUNGEON),
        PortalBoss("God Wars Dungeon", "Commander Zilyana", "npc.godwars_saradomin_avatar", "Saradomin's encampment",
            "Fast and mobile, she casts magic and melee while her bodyguards heal and harass.",
            listOf("Saradomin sword", "Armadyl crossbow", "Saradomin's light", "Saradomin hilt"), GOD_WARS_DUNGEON),
        PortalBoss("God Wars Dungeon", "Kree'arra", "npc.godwars_armadyl_avatar", "Armadyl's eyrie",
            "Armadyl's general flies above melee range. Bring ranged or magic gear.",
            listOf("Armadyl helmet", "Armadyl chestplate", "Armadyl chainskirt", "Armadyl hilt"), GOD_WARS_DUNGEON),
        PortalBoss("God Wars Dungeon", "K'ril Tsutsaroth", "npc.godwars_zamorak_avatar", "Zamorak's fortress",
            "Zamorak's general poisons and can hit through protection prayers.",
            listOf("Staff of the dead", "Zamorakian spear", "Steam battlestaff", "Zamorak hilt"), GOD_WARS_DUNGEON),

        PortalBoss("Wilderness", "Callisto", "npc.callisto", "Callisto's den",
            "A massive bear deep in the Wilderness. Expect other players.",
            listOf("Tyrannical ring", "Voidwaker hilt", "Dragon pickaxe", "Claws of callisto"), CoordGrid(3115, 3675, 0)),
        PortalBoss("Wilderness", "Artio", "npc.callisto_singles", "Hunter's End",
            "Callisto's singles-combat cousin, a gentler start to Wilderness bossing.",
            listOf("Tyrannical ring", "Voidwaker hilt", "Dragon pickaxe"), CoordGrid(3115, 3675, 0)),
        PortalBoss("Wilderness", "Venenatis", "npc.venenatis", "Silk Chasm",
            "A giant venomous spider that drains prayer. Multi-combat, so watch for PKers.",
            listOf("Treasonous ring", "Voidwaker gem", "Dragon pickaxe", "Fangs of venenatis"), CoordGrid(3320, 3796, 0)),
        PortalBoss("Wilderness", "Spindel", "npc.venenatis_singles", "Silk Chasm",
            "Venenatis' singles-combat counterpart.",
            listOf("Treasonous ring", "Voidwaker gem", "Dragon pickaxe"), CoordGrid(3182, 3745, 0)),
        PortalBoss("Wilderness", "King Black Dragon", "npc.king_dragon", "The King Black Dragon's lair",
            "The three-headed dragon breathes fire, poison, ice and shock. Bring an anti-dragon shield.",
            listOf("Draconic visage", "Kbd heads", "Dragon pickaxe", "Prince black dragon"), CoordGrid(2271, 4680, 0)),

        PortalBoss("Desert Treasure II", "Vardorvis", "npc.vardorvis", "The Stranglewood",
            "A frenzied melee duel. Watch the axes and the tendrils.",
            listOf("Ultor vestige", "Executioner's axe head", "Virtus robe top", "Chromium ingot"), CoordGrid(1128, 3417, 0)),
        PortalBoss("Desert Treasure II", "Duke Sucellus", "npc.duke_sucellus_awake", "Ghorrock Prison",
            "Wake the duke with salts, then dodge the gas vents and his gaze.",
            listOf("Magus vestige", "Eye of the duke", "Virtus mask", "Chromium ingot"), CoordGrid(3036, 6452, 0)),
        PortalBoss("Desert Treasure II", "The Leviathan", "npc.leviathan", "The Scar",
            "A ranged-prayer flicking test against a creature from the deep.",
            listOf("Venator vestige", "Leviathan's lure", "Virtus robe bottom", "Chromium ingot"), CoordGrid(2064, 6369, 0)),
        PortalBoss("Desert Treasure II", "The Whisperer", "npc.whisperer", "Lassar Undercity",
            "A shadow realm puzzle mid-fight, with relentless magic and ranged attacks.",
            listOf("Bellator vestige", "Siren's staff", "Virtus robe top", "Chromium ingot"), CoordGrid(2654, 6369, 0)),

        PortalBoss("The Gauntlet", "Crystalline Hunllef", "npc.crystal_hunllef_melee", "The Gauntlet, Prifddinas",
            "Gather, craft your own gear and fight the Hunllef. No items allowed in.",
            listOf("Crystal armour seed", "Crystal weapon seed", "Enhanced crystal weapon seed", "Youngllef"), CoordGrid(3032, 6127, 1)),
        PortalBoss("The Gauntlet", "Corrupted Hunllef", "npc.crystal_hunllef_melee_hm", "The Corrupted Gauntlet",
            "The hard mode: fewer resources, harder hits, better loot.",
            listOf("Crystal armour seed", "Enhanced crystal weapon seed", "Youngllef"), CoordGrid(3032, 6127, 1)),

        PortalBoss("Other bosses", "Barrows Brothers", null, "Barrows, Morytania",
            "Six brothers in six crypts. Defeat them all for the chest.",
            listOf("Dharok's greataxe", "Ahrim's hood", "Karil's crossbow", "Guthan's warspear"), CoordGrid(3565, 3288, 0)),
        PortalBoss("Other bosses", "Phantom Muspah", "npc.muspah", "Ghorrock Dungeon",
            "Switches between ranged and melee forms and splits its soul.",
            listOf("Venator shard", "Ancient icon", "Frozen cache"), CoordGrid(2846, 4258, 0)),
        PortalBoss("Other bosses", "Scurrius", "npc.rat_boss_normal", "Varrock Sewers",
            "The rat king. A great first boss.",
            listOf("Scurrius' spine", "Scurry"), CoordGrid(3299, 9867, 0)),
        PortalBoss("Other bosses", "Amoxliatl", "npc.amoxliatl", "Neypotzli",
            "An ice-themed fight with shifting hazards.",
            listOf("Glacial temotli", "Moxi"), CoordGrid(1362, 4510, 0)),
        PortalBoss("Other bosses", "Doom of Mokhaiotl", "npc.dom_boss", "The Burrow",
            "Delve deeper for better rewards, if you dare.",
            listOf("Eye of ayak", "Avernic treads", "Mokhaiotl cloth"), CoordGrid(1311, 9551, 0)),
        PortalBoss("Other bosses", "Gemstone Crab", "npc.gemstone_crab", "Tlati Rainforest",
            "A huge crab with a gem-studded shell. Relaxed, social and rewarding.",
            listOf("Uncut diamond", "Uncut dragonstone"), CoordGrid(1277, 3169, 0)),
        PortalBoss("Other bosses", "Brutus", "npc.cowboss", "Lumbridge cow field",
            "One very angry cow.",
            listOf("Cowhide", "Raw beef"), CoordGrid(3252, 3267, 0)),
        PortalBoss("Other bosses", "Tormented Demons", "npc.tormented_demon_1", "Guthixian Temple",
            "Demons that shield against your last attack style.",
            listOf("Tormented synapse", "Burning claw"), null),
        PortalBoss("Other bosses", "Demonic Gorillas", "npc.mm2_demon_gorilla_2_melee", "Crash Site Cavern",
            "Gorillas that switch prayers and attack styles as you fight them.",
            listOf("Zenyte shard", "Ballista limbs"), null),

        PortalBoss("Custom bosses", "Vane", "npc.custom_boss_dezion_savaage", "The Sanctum",
            "Our own raid boss: crossbow and axe in hand, bone rain from above.",
            listOf("Deathplate helm", "Deathplate platebody", "Deathplate platelegs", "Weapon XX"), CoordGrid(3210, 9622, 0)),
        PortalBoss("Custom bosses", "Ashen Warden", "npc.custom_boss_ashen_warden", "The crater",
            "A demon of ash and cinder, bound to guard the crater.",
            emptyList(), null),
        PortalBoss("Custom bosses", "The Flying Willy", "npc.custom_boss_flying_willy", "Unknown",
            "It flies. It strikes. It will not stop.",
            emptyList(), null),
    )
