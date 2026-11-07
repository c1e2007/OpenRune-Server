package org.rsmod.content.raids.toa

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.npc.hit.modifier.NpcHitModifier
import org.rsmod.api.player.hit.modifier.PlayerHitModifier
import org.rsmod.api.random.GameRandom
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.game.MapClock
import org.rsmod.game.queue.WorldQueueList
import org.rsmod.routefinder.collision.CollisionFlagMap

@Singleton
internal class ToaDeps
@Inject
constructor(
    val raids: ToaRaids,
    val npcRepo: NpcRepository,
    val locRepo: LocRepository,
    val worldRepo: WorldRepository,
    val worldQueues: WorldQueueList,
    val mapClock: MapClock,
    val collision: CollisionFlagMap,
    val random: GameRandom,
    val playerHitModifier: PlayerHitModifier,
    val npcHitModifier: NpcHitModifier,
    val bossBar: BossHpBarScript,
)
