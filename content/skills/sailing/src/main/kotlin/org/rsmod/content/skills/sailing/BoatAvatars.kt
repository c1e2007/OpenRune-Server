package org.rsmod.content.skills.sailing

import jakarta.inject.Inject
import jakarta.inject.Singleton
import net.rsprot.protocol.api.NetworkService
import net.rsprot.protocol.game.outgoing.info.worldentityinfo.WorldEntityAvatar
import org.rsmod.game.entity.Player
import org.rsmod.plugin.module.PluginModule

/** How a boat appears to clients: its world entity avatar, moved and turned each tick. */
interface BoatAvatar {
    fun updateAngle(angle: Int)

    fun updateCoord(fineX: Int, fineZ: Int)

    fun release()
}

/** Allocates [BoatAvatar]s. Bound to the network's world entity info by [SailingModule]. */
interface BoatAvatars {
    fun alloc(
        index: Int,
        type: Int,
        owner: Player,
        sizeX: Int,
        sizeZ: Int,
        southWestZoneX: Int,
        southWestZoneZ: Int,
        fineX: Int,
        fineZ: Int,
        level: Int,
        angle: Int,
    ): BoatAvatar
}

@Singleton
class NetworkBoatAvatars @Inject constructor(private val network: NetworkService<Player>) : BoatAvatars {
    override fun alloc(
        index: Int,
        type: Int,
        owner: Player,
        sizeX: Int,
        sizeZ: Int,
        southWestZoneX: Int,
        southWestZoneZ: Int,
        fineX: Int,
        fineZ: Int,
        level: Int,
        angle: Int,
    ): BoatAvatar {
        val avatar: WorldEntityAvatar =
            network.worldEntityAvatarFactory.alloc(
                index = index,
                id = type,
                ownerIndex = owner.slotId,
                sizeX = sizeX,
                sizeZ = sizeZ,
                southWestZoneX = southWestZoneX,
                southWestZoneZ = southWestZoneZ,
                minLevel = 0,
                maxLevel = 3,
                fineX = fineX,
                fineZ = fineZ,
                projectedLevel = 0,
                activeLevel = level,
                angle = angle,
            )
        return object : BoatAvatar {
            override fun updateAngle(angle: Int) = avatar.updateAngle(angle)

            override fun updateCoord(fineX: Int, fineZ: Int) = avatar.updateCoord(0, fineX, fineZ, teleport = false)

            override fun release() = network.worldEntityAvatarFactory.release(avatar)
        }
    }
}

class SailingModule : PluginModule() {
    override fun bind() {
        bindBaseInstance<BoatAvatars>(NetworkBoatAvatars::class.java)
    }
}
