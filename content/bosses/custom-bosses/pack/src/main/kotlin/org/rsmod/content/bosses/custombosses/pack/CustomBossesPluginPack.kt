package org.rsmod.content.bosses.custombosses.pack

import dev.openrune.cache.tools.tasks.CacheTask
import dev.openrune.cache.tools.tasks.impl.PackAnims
import dev.openrune.pack.PluginPack
import java.io.File

/**
 * Npc configs for the custom bosses, generated from the boss files by `createBosses`, and the
 * animations saved from the boss preview (the `.rsanim` frame files in `pack/anims`, with their configs in
 * `pack/configs/custom_anims.toml`).
 */
class CustomBossesPluginPack : PluginPack() {
    override fun extraTasks(): List<CacheTask> {
        val dir = resourceRoot()?.let { File(it, ANIMS_DIR) } ?: return emptyList()
        return if (dir.isDirectory) listOf(PackAnims(dir)) else emptyList()
    }

    private companion object {
        const val ANIMS_DIR = "anims"
    }
}
