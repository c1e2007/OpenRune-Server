package org.rsmod.content.bosses.custombosses

import com.github.michaelbull.logging.InlineLogger
import com.sun.net.httpserver.HttpServer
import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.ComponentType
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.interf.IfButtonOp
import jakarta.inject.Inject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedDeque
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.player.interact.HeldInteractions
import org.rsmod.api.player.interact.NpcInteractions
import org.rsmod.api.player.output.ClientScripts
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.protect.clearPendingAction
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.prayerLvl
import org.rsmod.api.player.ui.IfOverlayButton
import org.rsmod.api.player.vars.intVarp
import org.rsmod.api.player.worn.HeldEquipOp
import org.rsmod.api.script.onGameStartup
import org.rsmod.content.interfaces.prayer.tab.PrayerRepository
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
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
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Fights the Cloud Titan on the admin's own character, for filming: `::titanbot self`, `::titanbot stop`. Everything runs here on the
 * server, through the same code a real click reaches (prayer and spec buttons, equip, eat), using what the character already wears
 * and carries. The Titan Cursor plugin only draws: each action is announced on a loopback-only bridge a tick before it happens, so a
 * drawn cursor can get to the button first. Side tabs switch by themselves, as if bound to F-keys. It makes the odd mistake on purpose.
 */
@OptIn(org.rsmod.annotations.InternalApi::class)
class CloudTitanPilot
@Inject
constructor(
    private val deps: BossDeps,
    private val eventBus: EventBus,
    private val npcInteractions: NpcInteractions,
    private val heldEquip: HeldEquipOp,
    private val heldInteractions: HeldInteractions,
    private val launcher: ProtectedAccessLauncher,
    private val prayers: PrayerRepository,
) {
    private val logger = InlineLogger()

    private class Step(val delay: Int, val before: () -> Unit, val action: () -> Unit)

    private var pilot: Player? = null
    private val steps = ArrayDeque<Step>()
    private var running: Step? = null
    private var runAt = 0
    private var handledTell = 0
    private var ignoredTell = 0
    private var ignoreDangerUntil = 0
    private var lastDangerRoll = 0
    private var nextConsume = 0
    private var nextIdle = 0
    private var eatAt = 55
    private var seenTitan = false
    private var mainWeapon = 0
    private var shield = 0
    private var specWatchUntil = -1
    private var specArmed = false

    private val cues = ConcurrentLinkedDeque<String>()
    @Volatile private var cueSeq = 0L

    private var Player.specialEnergy by intVarp("varp.sa_energy")
    private var Player.specialType by intVarp("varp.sa_attack")

    fun listen(ctx: ScriptContext) {
        with(ctx) { onGameStartup { openBridge() } }
    }

    fun start(player: Player) {
        if (pilot != null) {
            player.mes("It's already running. ::titanbot stop to take over.")
            return
        }
        if (player.coords.x shr 6 != LAIR_X || player.coords.z shr 6 != LAIR_Z) {
            player.mes("Go into the Cloud Titan's lair first.")
            return
        }
        val inv = player.inv
        val hasSword = inv.indices.any { isSword(inv[it]) } || isSword(player.worn[WEAPON_SLOT])
        val worn = player.worn[WEAPON_SLOT]
        val main = if (worn != null && !isSword(worn)) worn else inv.indices.mapNotNull { inv[it] }.firstOrNull { MAIN_WEAPON.containsMatchIn(nameOf(it)) && !isSword(it) }
        if (main == null) {
            player.mes("Wield your main weapon first.")
            return
        }
        mainWeapon = main.id
        shield = player.worn[SHIELD_SLOT]?.id ?: 0
        steps.clear()
        running = null
        handledTell = 0
        ignoredTell = 0
        seenTitan = false
        specWatchUntil = -1
        eatAt = roll(48, 60)
        nextIdle = 0
        pilot = player
        player.mes("Fighting with ${nameOf(main)}${if (hasSword) ", speccing with the Bandos godsword" else " (no Bandos godsword found, so no specs)"}. ::titanbot stop to take over.")
        schedule(player)
    }

    /** Hands the character back. Returns false if the pilot wasn't flying [player], so the account bot can have the command. */
    fun stopIfFlying(player: Player): Boolean {
        if (pilot !== player) return false
        finish("You take over.")
        return true
    }

    private fun finish(message: String) {
        val player = pilot ?: return
        pilot = null
        steps.clear()
        running = null
        cue("end")
        player.mes(message)
    }

    private fun schedule(player: Player) {
        deps.worldQueues.add(1) {
            if (pilot === player) {
                if (!player.isSlotAssigned) {
                    pilot = null
                    cue("end")
                } else {
                    runCatching { think(player) }.onFailure { logger.error(it) { "The titan pilot hit an error" } }
                    schedule(player)
                }
            }
        }
    }

    // --- Items --------------------------------------------------------------------------------------

    private fun nameOf(obj: InvObj?): String = obj?.let { getInvObj(it).name.lowercase() }.orEmpty()

    private fun isSword(obj: InvObj?) = nameOf(obj).contains("bandos godsword")

    private fun slotOf(player: Player, match: (InvObj?) -> Boolean): Int? = player.inv.indices.firstOrNull { player.inv[it] != null && match(player.inv[it]) }

    // --- One tick ------------------------------------------------------------------------------------

    private fun think(player: Player) {
        val now = deps.mapClock.cycle
        if (player.hitpoints <= 0) {
            finish("You fell. ::titanbot self to go again.")
            return
        }
        val titan = findTitan(player)
        if (titan == null) {
            if (seenTitan) finish("The Cloud Titan has fallen.")
            else finish("The Cloud Titan isn't here.")
            return
        }
        seenTitan = true

        // Dodging can't wait in line: whatever was planned, the feet go first.
        if (dodge(player, now)) return

        if (!advance(now)) return
        specCheck(player, now)
        if (steps.isNotEmpty()) return

        if (prayerChoice(player, now)) return
        if (supplies(player, now)) return
        if (startSpec(player, titan, now)) return
        attack(player, titan, now)
    }

    /** Runs what's planned. Returns true once nothing is left waiting. */
    private fun advance(now: Int): Boolean {
        val step = running
        if (step != null) {
            if (now < runAt) return false
            runCatching(step.action).onFailure { logger.warn(it) { "A pilot step failed" } }
            running = null
        }
        val next = steps.removeFirstOrNull() ?: return true
        next.before()
        running = next
        runAt = now + next.delay
        return false
    }

    private fun plan(delay: Int = 1, before: () -> Unit = {}, action: () -> Unit) {
        steps.addLast(Step(delay, before, action))
    }

    private fun findTitan(player: Player): Npc? =
        deps.npcRepo.findAll(ZoneKey.from(player.coords), zoneRadius = 4).firstOrNull { it.id == TITAN && it.hitpoints > 0 }

    // --- Prayer ---------------------------------------------------------------------------------------

    private fun prayerComponent(varbit: String): ComponentType? = prayers.prayerComponents.entries.firstOrNull { it.value.enabled == varbit }?.key

    /** Moves to a prayer and presses it. Every so often it goes for the wrong button first. */
    private fun press(player: Player, varbit: String, delay: Int) {
        val component = prayerComponent(varbit) ?: return
        if (chance(MISCLICK)) {
            val near = prayers.prayerComponents.keys.minByOrNull { if (it == component) Int.MAX_VALUE else kotlin.math.abs(it.packed - component.packed) }
            if (near != null) plan(before = { tab(player, TAB_PRAYER); cue("widget ${near.packed}") }) {}
        }
        plan(delay, before = { tab(player, TAB_PRAYER); cue("widget ${component.packed}") }) {
            if (player.vars[varbit] == 0) button(player, component)
        }
    }

    private fun button(player: Player, component: ComponentType) {
        launcher.launchBeside(player) { eventBus.publish(this, IfOverlayButton(component, -1, null, IfButtonOp.Op1)) }
    }

    private fun prayerChoice(player: Player, now: Int): Boolean {
        if (player.prayerLvl <= 0) return false
        val landsAt = CloudTitanIntel.lightningLandsAt
        if (landsAt > now && landsAt != handledTell && landsAt != ignoredTell) {
            if (chance(MISS_TELL)) {
                ignoredTell = landsAt                  // eyes elsewhere: this one hits
            } else {
                handledTell = landsAt
                if (player.vars[MAGIC] == 0) {
                    press(player, MAGIC, if (chance(LATE_SWAP)) 2 else 1)
                    return true
                }
            }
        }
        val magicComing = now <= landsAt && landsAt == handledTell
        if (!magicComing && player.vars[MELEE] == 0) {
            press(player, MELEE, roll(1, 2))
            return true
        }
        if (player.vars[PIETY] == 0 && prayerComponent(PIETY) != null) {
            press(player, PIETY, 1)
            return true
        }
        return false
    }

    // --- Supplies --------------------------------------------------------------------------------------

    private fun use(player: Player, slot: Int) {
        plan(before = { tab(player, TAB_INV); cue("inv $slot") }) {
            launcher.launch(player) { heldInteractions.interact(this, player.inv, slot, HeldOp.Op1) }
        }
    }

    private fun supplies(player: Player, now: Int): Boolean {
        if (now < nextConsume) return false
        val slot =
            when {
                player.hitpoints < eatAt -> slotOf(player) { FOOD.containsMatchIn(nameOf(it)) }
                player.prayerLvl < DRINK_BELOW -> slotOf(player) { RESTORE.containsMatchIn(nameOf(it)) }
                boostGone(player) && player.hitpoints > 30 -> slotOf(player) { BOOST.containsMatchIn(nameOf(it)) }
                else -> null
            } ?: return false
        eatAt = roll(48, 60)
        nextConsume = now + CONSUME_GAP
        use(player, slot)
        return true
    }

    private fun boostGone(player: Player): Boolean =
        player.statMap.getCurrentLevel("stat.strength") <= player.statMap.getBaseLevel("stat.strength") + BOOST_AT

    // --- The spec ---------------------------------------------------------------------------------------

    private fun startSpec(player: Player, titan: Npc, now: Int): Boolean {
        if (specWatchUntil >= 0 || player.specialEnergy < SPEC_COST || now <= CloudTitanIntel.lightningLandsAt) return false
        if (player.coords.chebyshevDistance(titan.coords) > SPEC_REACH) return false
        val slot = slotOf(player) { isSword(it) } ?: return false
        plan(before = { tab(player, TAB_INV); cue("inv $slot") }) { heldEquip.equip(player, slot, player.inv) }
        val orb = runCatching { ServerCacheManager.fromComponent("component.orbs:specbutton".asRSCM(RSCMType.COMPONENT)) }.getOrNull()
        if (orb != null) {
            plan(before = { cue("widget ${orb.packed}") }) {
                if (player.specialType == 0) button(player, orb)
                specWatchUntil = deps.mapClock.cycle + SPEC_WAIT
                specArmed = false
            }
        }
        return true
    }

    /** The spec's gone off, or it's been too long: back to the main weapon. */
    private fun specCheck(player: Player, now: Int) {
        if (specWatchUntil < 0) return
        if (player.specialType != 0) specArmed = true
        val spent = specArmed && player.specialType == 0
        if (!spent && now < specWatchUntil) return
        specWatchUntil = -1
        val main = slotOf(player) { it?.id == mainWeapon } ?: return
        plan(before = { tab(player, TAB_INV); cue("inv $main") }) { heldEquip.equip(player, main, player.inv) }
        if (shield != 0) {
            plan(before = { slotOf(player) { it?.id == shield }?.let { cue("inv $it") } }) {
                slotOf(player) { it?.id == shield }?.let { heldEquip.equip(player, it, player.inv) }
            }
        }
    }

    // --- Moving and hitting -----------------------------------------------------------------------------

    private fun dodge(player: Player, now: Int): Boolean {
        if (now < ignoreDangerUntil) return false
        if (!CloudTitanIntel.dangerous(player.coords, now, if (CloudTitanIntel.enraged) 1 else REACT_TICKS)) return false
        if (now > lastDangerRoll + WAVE_GAP) {
            lastDangerRoll = now
            if (chance(MISS_DODGE)) {
                ignoreDangerUntil = now + REACT_TICKS + 1          // didn't see it: this one lands
                return false
            }
        }
        val from = player.coords
        if (CloudTitanIntel.enraged) {
            sidestep(player, now)?.let { pick ->
                cue("tile ${pick.x} ${pick.z}")
                player.clearPendingAction(eventBus)
                player.interaction = null
                player.tempMoveSpeed = MoveSpeed.Run
                player.routeRequest = RouteRequestCoord(pick)
                return true
            }
        }
        for (radius in 1..DODGE_RADIUS) {
            val options = ArrayList<CoordGrid>()
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dz)) != radius) continue
                    val tile = from.translate(dx, dz)
                    if (deps.collision.isWalkBlocked(tile)) continue
                    if (CloudTitanIntel.dangerous(tile, now, radius / 2 + SAFE_MARGIN)) continue
                    options += tile
                }
            }
            val pick = options.minByOrNull { it.chebyshevDistance(player.coords) + it.chebyshevDistance(FIGHT_SPOT) * 2 } ?: continue
            cue("tile ${pick.x} ${pick.z}")
            player.clearPendingAction(eventBus)
            player.interaction = null
            player.tempMoveSpeed = MoveSpeed.Run
            player.routeRequest = RouteRequestCoord(pick)
            return true
        }
        return false
    }

    /** The nearest clear tile, as close to him as it can be without standing on him. */
    private fun sidestep(player: Player, now: Int): CoordGrid? {
        val from = player.coords
        val options = ArrayList<CoordGrid>()
        for (dx in -2..2) {
            for (dz in -2..2) {
                if (dx == 0 && dz == 0) continue
                val tile = from.translate(dx, dz)
                if (tile.x in 1246..1249 && tile.z in 9630..9633) continue
                if (deps.collision.isWalkBlocked(tile) || CloudTitanIntel.dangerous(tile, now, 2)) continue
                options += tile
            }
        }
        return options.minByOrNull { it.chebyshevDistance(TITAN_MIDDLE) * 4 + it.chebyshevDistance(from) }
    }

    private fun attack(player: Player, npc: Npc, now: Int) {
        val current = player.interaction as? InteractionNpcOp
        if (current?.target === npc) {
            if (now >= nextIdle) {
                nextIdle = now + roll(6, 13)
                cue("hover ${npc.slotId}")
            }
            return
        }
        if (player.isDelayed || npc.isDelayed) return
        val op = ATTACK_OPS.firstOrNull { npcInteractions.hasOp(npc, player.vars, it) } ?: return
        cue("npc ${npc.slotId}")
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

    // --- Little things ----------------------------------------------------------------------------------

    private fun tab(player: Player, side: Int) = ClientScripts.toplevelSidebuttonSwitch(player, side)

    private fun roll(min: Int, max: Int) = min + deps.random.of(max - min + 1)

    private fun chance(percent: Int) = deps.random.of(100) < percent

    // --- The bridge: loopback only, and all it can do is say what's coming --------------------------------

    private fun cue(text: String) {
        val seq = ++cueSeq
        cues.addLast("$seq $text")
        while (cues.size > CUE_HISTORY) cues.pollFirst()
    }

    private fun openBridge() {
        val server =
            runCatching { HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), BRIDGE_PORT), 0) }.getOrElse {
                logger.warn(it) { "Titan pilot bridge couldn't open port $BRIDGE_PORT" }
                return
            }
        server.createContext("/cues") { ex ->
            val since = ex.requestURI.query?.substringAfter("since=", "")?.toLongOrNull() ?: 0L
            val lines = cues.filter { it.substringBefore(' ').toLong() > since }
            val body = (listOf("active ${if (pilot != null) 1 else 0}") + lines).joinToString(NEWLINE).toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.executor = null
        server.start()
    }

    private companion object {
        private val NEWLINE = 10.toChar().toString()
        private val TITAN by lazy { "npc.custom_boss_cloud_titan_human".asRSCM(RSCMType.NPC) }
        private const val LAIR_X = 19
        private const val LAIR_Z = 150
        private const val BRIDGE_PORT = 43613
        private const val CUE_HISTORY = 64

        private const val MELEE = "varbit.prayer_protectfrommelee"
        private const val MAGIC = "varbit.prayer_protectfrommagic"
        private const val PIETY = "varbit.prayer_piety"

        private const val TAB_INV = 3
        private const val TAB_PRAYER = 5
        private const val WEAPON_SLOT = 3
        private const val SHIELD_SLOT = 5

        private val ATTACK_OPS = listOf(InteractionOp.Op2, InteractionOp.Op1, InteractionOp.Op3)
        private val FIGHT_SPOT = CoordGrid(1247, 9629, 0)
        private val TITAN_MIDDLE = CoordGrid(1248, 9632, 0)

        private val FOOD = Regex("manta ray")
        private val RESTORE = Regex("super restore")
        private val BOOST = Regex("divine super combat")
        private val MAIN_WEAPON = Regex("sword|scimitar|whip|mace|maul|bludgeon|axe|blade|rapier|hammer|spear|halberd|scythe")

        private const val DRINK_BELOW = 25
        private const val BOOST_AT = 3
        private const val CONSUME_GAP = 3
        private const val SPEC_COST = 500
        private const val SPEC_REACH = 5
        private const val SPEC_WAIT = 10
        private const val REACT_TICKS = 2
        private const val SAFE_MARGIN = 3
        private const val DODGE_RADIUS = 7
        private const val WAVE_GAP = 4

        // The mistakes, in percent: a few, not many.
        private const val MISS_TELL = 8
        private const val LATE_SWAP = 10
        private const val MISS_DODGE = 7
        private const val MISCLICK = 5
    }
}
