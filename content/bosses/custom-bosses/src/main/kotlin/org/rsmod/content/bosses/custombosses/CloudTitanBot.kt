package org.rsmod.content.bosses.custombosses

import com.github.michaelbull.logging.InlineLogger
import dev.or2.central.account.Rights
import jakarta.inject.Inject
import org.rsmod.api.account.AccountManager
import org.rsmod.api.account.loader.request.AccountLoadAuth
import org.rsmod.api.account.loader.request.AccountLoadResponse
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.net.rsprot.BotSessions
import org.rsmod.api.player.interact.HeldInteractions
import org.rsmod.api.player.interact.NpcInteractions
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.protect.clearPendingAction
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.prayerLvl
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.player.worn.HeldEquipOp
import org.rsmod.api.registry.account.AccountRegistry
import org.rsmod.api.registry.player.PlayerRegistry
import org.rsmod.api.registry.player.isSuccess
import org.rsmod.api.script.onCommand
import org.rsmod.events.EventBus
import org.rsmod.game.cheat.Cheat
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.player.SessionStateEvent
import org.rsmod.game.interact.HeldOp
import org.rsmod.game.interact.InteractionNpcOp
import org.rsmod.game.interact.InteractionOp
import org.rsmod.game.inv.InvObj
import org.rsmod.game.map.collision.isWalkBlocked
import org.rsmod.game.movement.MoveSpeed
import org.rsmod.game.movement.RouteRequestCoord
import org.rsmod.game.movement.RouteRequestPathingEntity
import org.rsmod.game.type.getInvObj
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * A server-run fighter for showing the Cloud Titan fight, for admins only. `::titanbot` brings the first account in
 * `custom-bosses/bot-accounts.txt` into the world with no client and fights the titan; `::titanbot stop` logs it out, and it saves
 * like any other character. It acts through the game's own routes (attack interactions, equip, eat, prayer varbits): it fights in
 * melee, swaps to Protect from Magic on his left-hand tell, steps out of the shadows, and works his enrage with a 1-tick step pattern. It makes no mistakes. Each run replaces what it wears and carries with
 * a fresh [WORN_KIT] and [PACK_KIT], at full health and prayer; its bank is never touched.
 */
class CloudTitanBot
@Inject
constructor(
    private val deps: BossDeps,
    private val accounts: AccountManager,
    private val accountRegistry: AccountRegistry,
    private val playerRegistry: PlayerRegistry,
    private val botSessions: BotSessions,
    private val eventBus: EventBus,
    private val npcInteractions: NpcInteractions,
    private val heldEquip: HeldEquipOp,
    private val heldInteractions: HeldInteractions,
    private val launcher: ProtectedAccessLauncher,
    private val pilot: CloudTitanPilot,
) : PluginScript() {

    private val logger = InlineLogger()
    private var bot: Player? = null
    private var owner: Player? = null
    private var loading = false
    private var nextConsume = 0
    private var overhead = -1
    private var nextSwing = 0
    private var fought = false
    private var waited = 0
    private var patternHeading = 1
    private var Player.protectFromMelee by intVarBit("varbit.prayer_protectfrommelee")
    private var Player.protectFromMagic by intVarBit("varbit.prayer_protectfrommagic")

    override fun ScriptContext.startup() {
        pilot.listen(this)
        onCommand("titanbot") {
            requiredRights = Rights.ADMINISTRATOR
            desc = "Fight the Cloud Titan by bot: ::titanbot (account), ::titanbot self (your character), ::titanbot stop"
            cheat { command() }
        }
    }

    private fun allowedAccounts(): List<String> =
        CloudTitanBot::class.java.classLoader.getResource("custom-bosses/bot-accounts.txt")?.readText()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("#") }.orEmpty()

    private fun Cheat.command() {
        if (args.firstOrNull()?.lowercase() == "self") {
            pilot.start(player)
            return
        }
        if (args.firstOrNull()?.lowercase() == "stop") {
            if (pilot.stopIfFlying(player)) return
            val current = bot
            if (current == null) {
                player.mes("The bot isn't in the world.")
            } else {
                player.mes("Logging ${current.displayName} out.")
                leave(current)
            }
            return
        }
        if (bot != null || loading) {
            player.mes("The bot is already running. ::titanbot stop to end it.")
            return
        }
        val name = allowedAccounts().firstOrNull()
        if (name == null) {
            player.mes("No bot accounts are listed in custom-bosses/bot-accounts.txt.")
            return
        }
        if (deps.playerList.any { it.username.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true) }) {
            player.mes("$name is already logged in. Log that account out first.")
            return
        }
        owner = player
        loading = true
        player.mes("Bringing $name into the world...")
        // Internal load by name: the account list is the gate, the password isn't involved.
        val queued =
            accounts.load(AccountLoadAuth.UnknownDevice, name.lowercase()) { response ->
                if (response is AccountLoadResponse.Ok) {
                    val fresh = Player()
                    response.transforms.forEach { it.apply(fresh) }
                    fresh.worldType = response.worldType
                    fresh.ui.setWindowStatus(width = 765, height = 503, resizable = false)
                    accountRegistry.queueLogin(fresh, response) { p, _ -> enterWorld(p) }
                } else {
                    logger.warn { "Bot account '$name' could not be loaded: $response" }
                    loading = false
                }
            }
        if (!queued) {
            loading = false
            player.mes("The account loader is busy. Try again in a moment.")
        }
    }

    private fun enterWorld(player: Player) {
        loading = false
        val slot = playerRegistry.nextFreeSlot()
        if (slot == null) {
            owner?.mes("The world is full.")
            return
        }
        eventBus.publish(SessionStateEvent.PrepareLogin(player))
        player.slotId = slot
        botSessions.attach(player)
        if (!playerRegistry.add(player).isSuccess()) {
            botSessions.release(player)
            owner?.mes("The bot could not join the world.")
            return
        }
        eventBus.publish(SessionStateEvent.Login(player))
        eventBus.publish(SessionStateEvent.EngineLogin(player))
        bot = player
        overhead = -1
        fought = false
        waited = 0
        nextSwing = 0
        giveKit(player)
        launcher.launch(player) { telejump(ARRIVAL) }
        owner?.mes("${player.displayName} is walking into the Cloud Titan's lair.")
        schedule(player)
    }

    private fun leave(player: Player) {
        bot = null
        player.pendingLogout = true
    }

    private fun schedule(player: Player) {
        deps.worldQueues.add(1) {
            if (bot === player && player.isSlotAssigned) {
                runCatching { think(player) }.onFailure { logger.error(it) { "The titan bot hit an error" } }
                schedule(player)
            }
        }
    }

    // --- Gear -------------------------------------------------------------------------------------

    private fun nameOf(obj: InvObj?): String = obj?.let { getInvObj(it).name.lowercase() }.orEmpty()

    /** A fresh full set and full supplies every run, so every take starts the same. The bank is never touched. */
    @OptIn(dev.openrune.types.util.UncheckedType::class, org.rsmod.annotations.InternalApi::class)
    private fun giveKit(player: Player) {
        for (slot in player.inv.indices) player.inv[slot] = null
        for (slot in player.worn.indices) player.worn[slot] = null
        // what he wears first, one at a time, so the rest fits in the pack
        for ((id, count) in WORN_KIT) {
            player.inv[0] = InvObj(id, count)
            heldEquip.equip(player, 0, player.inv)
            if (player.inv[0] != null) owner?.mes("${player.displayName} couldn't wear ${nameOf(player.inv[0])}.")
        }
        PACK_KIT.forEachIndexed { slot, (id, count) -> player.inv[slot] = InvObj(id, count) }
        player.rebuildAppearance()
        for (stat in listOf("stat.hitpoints", "stat.prayer")) {
            player.statMap.setCurrentLevel(stat, player.statMap.getBaseLevel(stat))
            player.markStatUpdate(stat)
        }
    }

    // --- The brain, one tick at a time --------------------------------------------------------------

    private fun think(player: Player) {
        if (player.hitpoints <= 0) return
        val inLair = player.coords.x shr 6 == LAIR_X && player.coords.z shr 6 == LAIR_Z
        if (!inLair) {
            // Either it hasn't arrived yet (it logs in wherever it last was), or it fell in the fight and woke up elsewhere.
            if (fought) {
                owner?.mes("${player.displayName} fell. It logs out.")
                leave(player)
            } else {
                launcher.launch(player) { telejump(ARRIVAL) }
            }
            return
        }
        val titan = findTitan()
        if (titan == null) {
            // He may be on his way back from an earlier fight: only a fight this bot was in can end it.
            if (fought) {
                owner?.mes("The Cloud Titan is down. ${player.displayName} logs out.")
                leave(player)
            } else if (++waited == WAIT_NOTICE) {
                owner?.mes("${player.displayName} is waiting for the Cloud Titan to come back.")
            }
            return
        }
        fought = true
        pray(player)
        consume(player)
        val now = deps.mapClock.cycle
        if (CloudTitanIntel.enraged) {
            stepAndSwing(player, titan, now)
            return
        }
        if (dodge(player, now)) return
        attack(player, titan)
    }

    private fun findTitan(): Npc? =
        deps.npcRepo.findAll(ZoneKey.from(DUEL_SPOT), zoneRadius = 1).firstOrNull { it.id == TITAN_ID && it.hitpoints > 0 }

    private fun pray(player: Player) {
        val magicComing = deps.mapClock.cycle <= CloudTitanIntel.lightningLandsAt
        val wanted = if (magicComing) PROTECT_MAGIC else PROTECT_MELEE
        if (overhead == wanted.icon || player.prayerLvl <= 0) return
        player.protectFromMelee = if (wanted === PROTECT_MELEE) 1 else 0
        player.protectFromMagic = if (wanted === PROTECT_MAGIC) 1 else 0
        player.overheadIcon = wanted.icon
        player.softTimer("timer.prayer_drain", 1)
        overhead = wanted.icon
    }

    private fun consume(player: Player) {
        val now = deps.mapClock.cycle
        if (now < nextConsume || player.isDelayed) return
        val pattern =
            when {
                player.hitpoints < EAT_BELOW -> FOOD
                player.prayerLvl < DRINK_BELOW -> PRAYER_POTION
                else -> return
            }
        val slot = player.inv.indices.firstOrNull { pattern.containsMatchIn(nameOf(player.inv[it])) } ?: return
        nextConsume = now + CONSUME_GAP
        launcher.launch(player) { heldInteractions.interact(this, player.inv, slot, HeldOp.Op1) }
    }

    /**
     * The enrage pattern: never on a tile long enough for the lightning to land. Each tick it steps between the row touching him and
     * the row behind it, moving along him and turning back at his edges. The mace is a 4-tick weapon, so every fourth tick the step
     * back in is an attack instead of a plain walk: the attack lands on arrival, the same way clicking him from one tile away does.
     */
    private fun stepAndSwing(player: Player, titan: Npc, now: Int) {
        if (player.isDelayed) return
        val at = player.coords
        val along = at.x in PATTERN_WEST..PATTERN_EAST
        val touching = along && at.z == PATTERN_TOUCHING
        val behind = along && at.z == PATTERN_BEHIND
        when {
            touching -> walk(player, CoordGrid(at.x, PATTERN_BEHIND, 0))
            behind && now >= nextSwing -> {
                nextSwing = now + MACE_SPEED
                attack(player, titan)
            }
            behind -> {
                if (at.x + patternHeading !in PATTERN_WEST..PATTERN_EAST) patternHeading = -patternHeading
                walk(player, CoordGrid(at.x + patternHeading, PATTERN_TOUCHING, 0))
            }
            else -> {
                nextSwing = now + MACE_SPEED
                attack(player, titan)
            }
        }
    }

    private fun walk(player: Player, tile: CoordGrid) {
        player.clearPendingAction(eventBus)
        player.interaction = null
        player.tempMoveSpeed = MoveSpeed.Walk
        player.routeRequest = RouteRequestCoord(tile)
    }

    /** If this tile is about to be hit, runs to the nearest one that won't be. Returns whether it moved. */
    private fun dodge(player: Player, now: Int): Boolean {
        if (!CloudTitanIntel.dangerous(player.coords, now, if (CloudTitanIntel.enraged) 1 else REACT_TICKS)) return false
        val from = player.coords
        for (radius in 1..DODGE_RADIUS) {
            val candidates = ArrayList<CoordGrid>()
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dz)) != radius) continue
                    val tile = from.translate(dx, dz)
                    if (deps.collision.isWalkBlocked(tile)) continue
                    // it takes about radius / 2 ticks to get there at a run, and it has to stay safe after that
                    if (CloudTitanIntel.dangerous(tile, now, radius / 2 + SAFE_MARGIN)) continue
                    candidates += tile
                }
            }
            val pick = candidates.minByOrNull { it.chebyshevDistance(DUEL_SPOT) }
            if (pick != null) {
                player.clearPendingAction(eventBus)
                player.interaction = null
                player.tempMoveSpeed = MoveSpeed.Run
                player.routeRequest = RouteRequestCoord(pick)
                return true
            }
        }
        return false
    }

    private fun attack(player: Player, npc: Npc) {
        val current = player.interaction as? InteractionNpcOp
        if (current?.target === npc) return
        if (player.isDelayed || npc.isDelayed) return
        val op = ATTACK_OPS.firstOrNull { npcInteractions.hasOp(npc, player.vars, it) } ?: return
        player.clearPendingAction(eventBus)
        player.faceNpc(npc)
        player.interaction =
            InteractionNpcOp(
                target = npc,
                op = op,
                hasOpTrigger = npcInteractions.hasOpTrigger(player, npc, op),
                hasApTrigger = npcInteractions.hasApTrigger(player, npc, op),
            )
        player.routeRequest = RouteRequestPathingEntity(npc.avatar, clientRequest = true)
    }

    private data class Protection(val varbit: String, val icon: Int)

    private companion object {
        private val TITAN_ID by lazy { dev.openrune.rscm.RSCM.run { "npc.custom_boss_cloud_titan_human".asRSCM(dev.openrune.rscm.RSCMType.NPC) } }

        private val ARRIVAL = CoordGrid(1231, 9632, 0)
        /** Where it likes to stand when it has a choice: right in front of him. */
        private val DUEL_SPOT = CoordGrid(1247, 9629, 0)

        private val PROTECT_MELEE = Protection("varbit.prayer_protectfrommelee", 0)
        private val PROTECT_MAGIC = Protection("varbit.prayer_protectfrommagic", 2)
        private val ATTACK_OPS = listOf(InteractionOp.Op2, InteractionOp.Op1, InteractionOp.Op3)

        // The two rows on his south side: he covers 1246..1249, 9630..9633.
        private const val PATTERN_WEST = 1246
        private const val PATTERN_EAST = 1249
        private const val PATTERN_TOUCHING = 9629
        private const val PATTERN_BEHIND = 9628
        private const val MACE_SPEED = 4
        private const val LAIR_X = 19
        private const val LAIR_Z = 150
        private const val WAIT_NOTICE = 5

        private const val EAT_BELOW = 55
        private const val DRINK_BELOW = 25
        private const val CONSUME_GAP = 3

        /** How far ahead it reacts, and how long a tile must stay clear. */
        private const val REACT_TICKS = 2
        private const val SAFE_MARGIN = 3
        private const val DODGE_RADIUS = 7

        private val FOOD = Regex("shark|anglerfish|manta|karambwan|monkfish|lobster|saradomin brew")
        private val PRAYER_POTION = Regex("prayer potion|super restore")

        /** id, count. */
        private val WORN_KIT =
            listOf(
                24417 to 1, // inquisitor's mace
                22322 to 1, // avernic defender
                28254 to 1, // sanguine torva full helm
                28256 to 1, // sanguine torva platebody
                28258 to 1, // sanguine torva platelegs
                31097 to 1, // avernic treads (max)
                22981 to 1, // ferocious gloves
                20366 to 1, // amulet of torture (or)
                21285 to 1, // infernal max cape
            )

        private val PACK_KIT =
            List(6) { 3024 to 1 } + // super restore(4)
                List(20) { 385 to 1 } // shark
    }
}
